package org.beckenburg;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.editor.DefaultPlayerMotion;

/** Tests the fitted west return from the office threshold to the south cut. */
final class EightPinesWestArrivalReview {
    private static final HouseMap.Site SITE = HouseMap.Site.PINES;
    private static final String PROPERTY = "beckenburg.review.eightPinesWestArrival";
    private static final String RESOURCE = "/org/beckenburg/sites/wld-16/west-arrival/";
    private static final String STEM = "motor-lodge-west-arrival";
    private static final String WEST_RETURN = "Eight Pines west arrival return";
    private static final String TURN_DECLARATION = "SPACE\twest office turn\t13\t17.35\t57\t19.4\t58.08\t0\t3\ttrue";
    private static final String CORNER_REVISION = "c93f483712de4212b39be7df0ef0cadf243476508966fd8530d28c9e4157e296-9397893568f4d284";
    private static final String CORNER_COLLISION = "1b9d3334e75be2f697547db83f59b2de1c09265df744a1f050b172b5166bc372";
    private static final String EAST_VERGE_REVISION = "2d8dcfc726ae90a52febf8ac79c7f5b7b190d7f84b98c3555ffe07404a836e17-9397893568f4d284";
    private static final int STAGING = 13, COURT = 12, OFFICE = 4, OFFICE_DOOR = 1401;
    private static final double RADIUS = .22;
    private static final boolean[] POSTURES = {false, true};
    private static final double[] SPEEDS = {3.1, 4.65};

    private record Aim(String name, double x, double z, double dx, double dz, boolean terminal) {
        private Aim {
            double length = Math.hypot(dx, dz);
            dx /= length;
            dz /= length;
        }

        private Aim turned(double angle) {
            return new Aim(name, x, z, dx * Math.cos(angle) - dz * Math.sin(angle),
                    dx * Math.sin(angle) + dz * Math.cos(angle), terminal);
        }
    }

    private record Walk(Vec end, int room, boolean leftRoom, List<String> contact, String sight) {}
    private record Jump(Vec end, int room, boolean leftRoom, boolean landed, double leftmost) {}
    private record Spectral(LanGhostSpatial.Pose end, List<String> contact) {}
    private record Point(double x, double z) {}
    private record Trace(Vec end, Point rejected, List<Integer> owners, double minimumY, double maximumY) {
        private boolean complete() { return rejected == null; }
    }
    private record View(String name, double x, double z, double targetX, double targetZ, boolean crouch, boolean lamp) {}

    private static final List<Aim> WEST = List.of(
            new Aim("office-joint", 18.35, 50.40, -1, 0, true),
            new Aim("office-sill-side", 18.5, 50.72, -1, 0, false),
            new Aim("office-drive", 19.5, 52.25, -1, 0, false),
            new Aim("office-drive-mid", 19.5, 54.0, -1, 0, false),
            new Aim("crossover-in", 19.5, 56.45, -1, 0, false),
            new Aim("crossover-near", 19.5, 56.75, -1, 0, false),
            new Aim("crossover-north", 19.5, 56.94, -1, 0, false),
            new Aim("crossover-south", 19.5, 57.08, -1, 0, false),
            new Aim("crossover-out", 19.5, 57.25, -1, 0, false),
            new Aim("crossover-diagonal-north", 19.5, 57.85, -1, -.34, false),
            new Aim("crossover-diagonal-south", 19.5, 56.25, -1, .34, false),
            new Aim("west-entry", 19.5, 59, -1, 0, false),
            new Aim("west-stage-entry", 19.5, 62, -1, 0, false),
            new Aim("west-stage", 19.5, 65, -1, 0, false),
            new Aim("west-van-flank", 19.5, 68, -1, 0, false),
            new Aim("west-rear-flank", 19.5, 70.5, -1, 0, false),
            new Aim("south-toe-approach", 19.5, 71.8, -1, 0, true),
            new Aim("south-toe", 20.5, 72.15, -1, 0, true),
            new Aim("south-toe-diagonal", 20.5, 71.40, -1, .21, true));

    public static void main(String[] args) throws Exception {
        if (args.length != 3 || !List.of("--isolated", "--packaged").contains(args[1])) {
            throw new IllegalArgumentException("EightPinesWestArrivalReview <output> --isolated|--packaged <signed-packet>");
        }
        Path out = Files.createDirectories(Path.of(args[0]));
        Path packet = Path.of(args[2]);
        boolean packaged = args[1].equals("--packaged");
        System.getProperties().stringPropertyNames().stream().filter(key -> key.startsWith("beckenburg.review.eightPines"))
                .forEach(System::clearProperty);
        System.setProperty(PinesNativeLevel.EAST_VERGE_PROPERTY, "true");
        var eastVerge = new HouseMap(SITE);
        check(eastVerge.level().revision().equals(EAST_VERGE_REVISION)
                        && HouseMap.forNetworkRevision(SITE, EAST_VERGE_REVISION).nativeInvestigation() == eastVerge.nativeInvestigation(),
                "The historical reference must be signed East Verge");
        System.clearProperty(PinesNativeLevel.EAST_VERGE_PROPERTY);
        System.setProperty(PinesNativeLevel.CORNER_RETURNS_PROPERTY, "true");
        var parent = new HouseMap(SITE);
        check(parent.level().revision().equals(CORNER_REVISION) && physics(parent).sha256().equals(CORNER_COLLISION),
                "The reference must be exact signed Corner Returns");
        var fitted = loadFitted(packet, packaged, eastVerge, parent);
        authority(parent, fitted);

        var failures = new ArrayList<String>();
        int walks = westWalks(parent, fitted, out, failures);
        int jumps = westJumps(parent, fitted, out, failures);
        int spectral = westSpectral(parent, fitted, out, failures);
        int routes = inheritedRoutes(parent, fitted, packet.resolve("runtime-input.tsv"), failures);
        int south = retainedSouth(parent, fitted, failures);
        int corners = retainedCorners(parent, fitted, failures);
        protectedRoutes(parent, fitted, out, failures);
        captures(parent, fitted, out);

        System.out.println("PINES " + parent.level().revision() + " -> " + fitted.level().revision());
        System.out.println("COLLISION " + physics(parent).sha256() + " -> " + physics(fitted).sha256());
        System.out.println("WEST ARRIVAL walks=" + walks + " jumps=" + jumps + " spectral approaches=" + spectral
                + " inherited posture samples=" + routes + " retained south jumps=" + south
                + " retained corner controls=" + corners + " failures=" + failures.size());
        for (String failure : failures) System.err.println(failure);
        check(failures.isEmpty(), "Eight Pines west arrival failed a runtime control");
    }

    private static HouseMap loadFitted(Path packet, boolean packaged, HouseMap eastVerge, HouseMap parent) throws Exception {
        String folder = packaged ? RESOURCE : "/";
        for (String file : List.of(STEM + ".glb", STEM + ".hcs2", "runtime-input.tsv", "door-schedule.tsv", "source-hashes.tsv")) {
            var resource = PinesNativeLevel.class.getResource(folder + file);
            check(resource != null && (!packaged || resource.getProtocol().equals("jar")), "Missing loaded west arrival member " + file);
            try (var stream = resource.openStream()) {
                check(Arrays.equals(stream.readAllBytes(), Files.readAllBytes(packet.resolve(file))), "Wrong loaded west arrival member " + file);
            }
        }
        String priorDirectory = PinesNativeLevel.CORNER_RETURNS_DIRECTORY;
        String inherited = resourceText(priorDirectory + "runtime-input.tsv");
        String layout = Files.readString(packet.resolve("runtime-input.tsv"));
        String payload = layout.substring(layout.indexOf('\n'));
        String turn = TURN_DECLARATION + (payload.contains(TURN_DECLARATION + "\r\n") ? "\r\n" : "\n");
        check(payload.contains(turn) && inherited.substring(inherited.indexOf('\n')).equals(payload.replace(turn, ""))
                        && payload.indexOf(turn) == payload.lastIndexOf(turn),
                "The signed runtime must add exactly the supported office turn and preserve every inherited declaration");
        check(resourceText(priorDirectory + "door-schedule.tsv").equals(Files.readString(packet.resolve("door-schedule.tsv"))),
                "Changed inherited door schedule");
        HouseMap fitted;
        if (packaged) {
            System.setProperty(PROPERTY, "true");
            fitted = new HouseMap(SITE);
            check(HouseMap.forNetworkRevision(SITE, fitted.level().revision()).nativeInvestigation() == fitted.nativeInvestigation(),
                    "Active case did not serve the fitted West Arrival scene");
            for (var stale : List.of(eastVerge, parent)) {
                try {
                    HouseMap.forNetworkRevision(SITE, stale.level().revision());
                    throw new AssertionError("Accepted inactive network map " + stale.level().revision());
                } catch (IllegalArgumentException rejected) {
                    check("incompatible level revision".equals(rejected.getMessage()), "Unexpected revision error " + rejected);
                }
            }
        } else {
            var source = SurveyedNativeLevel.load("wld-16", STEM, "pines", "domestic", folder);
            fitted = new HouseMap(SITE, source.level(), null, source.scene());
        }
        var hash = Files.readAllLines(packet.resolve("source-hashes.tsv")).stream()
                .filter(line -> line.startsWith(STEM + ".hcs2\t")).findFirst().orElseThrow().split("\t")[1];
        check(physics(fitted).sha256().equals(hash), "Loaded collision differs from the signed packet");
        check(!fitted.level().revision().equals(EAST_VERGE_REVISION) && !fitted.level().revision().equals(CORNER_REVISION),
                "West Arrival served a prior revision");
        return fitted;
    }

    private static String resourceText(String name) throws Exception {
        try (var stream = PinesNativeLevel.class.getResourceAsStream(name)) {
            check(stream != null, "Cannot read inherited package member " + name);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void authority(HouseMap parent, HouseMap fitted) {
        var before = parent.level();
        var after = fitted.level();
        var previousSpaces = parent.nativeInvestigation().spaces();
        var candidateSpaces = new ArrayList<>(fitted.nativeInvestigation().spaces());
        var supportedTurn = new NativeInvestigationScene.Space("west office turn", STAGING, 17.35, 57, 19.4, 58.08, 0, 3, true, true);
        check(parent.valid() && fitted.valid() && RitualSites.valid(parent) && RitualSites.valid(fitted)
                        && before.rooms().equals(after.rooms()) && before.portals().equals(after.portals())
                        && before.sockets().equals(after.sockets()) && before.dock().equals(after.dock())
                        && before.sounds().equals(after.sounds()) && before.water().equals(after.water())
                        && parent.van().placement().equals(fitted.van().placement())
                        && candidateSpaces.remove(supportedTurn) && previousSpaces.equals(candidateSpaces)
                        && parent.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec).toList()
                        .equals(fitted.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec).toList()),
                "Inherited rooms, services, doors, rites or van placement changed");
    }

    private static int westWalks(HouseMap parent, HouseMap fitted, Path out, List<String> failures) throws Exception {
        var rows = new ArrayList<>(List.of("probe\tx\tz\tcrouch\tparent_end_x\tparent_end_z\tparent_room\tparent_left_room"
                + "\tparent_contact\tparent_optical\tfitted_end_x\tfitted_end_z\tfitted_room\tfitted_left_room\tfitted_contact\tfitted_optical"));
        for (var aim : WEST) for (boolean crouch : POSTURES) {
            var before = walk(parent, aim, crouch, STAGING);
            var after = walk(fitted, aim, crouch, STAGING);
            rows.add(String.format(Locale.ROOT, "%s\t%.3f\t%.3f\t%b\t%.4f\t%.4f\t%d\t%b\t%s\t%s\t%.4f\t%.4f\t%d\t%b\t%s\t%s",
                    aim.name(), aim.x(), aim.z(), crouch, before.end().x(), before.end().z(), before.room(), before.leftRoom(),
                    String.join("|", before.contact()), before.sight(), after.end().x(), after.end().z(), after.room(),
                    after.leftRoom(), String.join("|", after.contact()), after.sight()));
            boolean hitsReturn = after.contact().contains(WEST_RETURN) && after.sight().startsWith(WEST_RETURN + "@");
            boolean joined = aim.terminal() && !after.contact().isEmpty() && !after.sight().equals("NONE");
            if (after.room() != STAGING || after.leftRoom() || !hitsReturn && !joined)
                failures.add("West walk " + aim.name() + " crouch=" + crouch + " " + before + " -> " + after);
        }
        Files.write(out.resolve("west-walks.tsv"), rows);
        for (String name : List.of("office-drive", "west-stage", "west-van-flank")) {
            for (boolean crouch : POSTURES) check(walk(parent, aim(name), crouch, STAGING).leftRoom(),
                    "The signed parent no longer reproduces the open west arrival at " + name);
        }
        return rows.size() - 1;
    }

    private static Walk walk(HouseMap map, Aim aim, boolean crouch, int owner) {
        var start = standing(map, aim.x(), aim.z(), crouch);
        if (start == null || map.roomAt(start.x(), start.y(), start.z()) != owner)
            return new Walk(new Vec(aim.x(), 0, aim.z()), -1, true, List.of(), "NONE");
        var at = start;
        boolean outside = false;
        List<String> contact = List.of();
        double height = HunterPosture.height(crouch);
        for (int step = 1; step <= 420; step++) {
            double x = aim.x() + step * .05 * aim.dx(), z = aim.z() + step * .05 * aim.dz();
            var next = map.resolveMove(at, x, z, height);
            if (next == null) {
                contact = blockers(map, new Vec(x, at.y(), z), aim, height);
                break;
            }
            outside |= map.roomAt(next.x(), next.y(), next.z()) != owner;
            at = next;
        }
        var eye = new Vec(start.x(), start.y() + HunterPosture.eye(crouch), start.z());
        var hit = physics(map).firstOpticalHit(eye, new Vec(eye.x() + aim.dx() * 20, eye.y(), eye.z() + aim.dz() * 20));
        String sight = hit == null ? "NONE" : hit.component() + "@" + String.format(Locale.ROOT, "%.4f", hit.fraction() * 20);
        return new Walk(at, map.roomAt(at.x(), at.y(), at.z()), outside, contact, sight);
    }

    private static List<String> blockers(HouseMap map, Vec attempted, Aim aim, double height) {
        var hits = new LinkedHashSet<String>();
        for (int i = 0; i <= 6; i++) hits.addAll(physics(map).diagnosticBodyBlockers(
                new Vec(attempted.x() + aim.dx() * i * .05, attempted.y(), attempted.z() + aim.dz() * i * .05), height, RADIUS));
        return hits.stream().sorted().toList();
    }

    private static int westJumps(HouseMap parent, HouseMap fitted, Path out, List<String> failures) throws Exception {
        var rows = new ArrayList<>(List.of("probe\tx\tz\tdx\tdz\tspeed\traw\tparent_end_x\tparent_end_y\tparent_end_z\tparent_room"
                + "\tparent_left_room\tparent_landed\tfitted_end_x\tfitted_end_y\tfitted_end_z\tfitted_room\tfitted_left_room\tfitted_landed"));
        for (var aim : WEST) {
            for (double angle : new double[]{-.16, 0, .16}) for (double speed : SPEEDS) for (boolean raw : POSTURES) {
                var angled = aim.turned(angle);
                var before = jump(parent, angled, speed, raw, STAGING, .01);
                var after = jump(fitted, angled, speed, raw, STAGING, .01);
                rows.add(String.format(Locale.ROOT, "%s\t%.3f\t%.3f\t%.4f\t%.4f\t%.2f\t%b\t%.5f\t%.5f\t%.5f\t%d\t%b\t%b"
                                + "\t%.5f\t%.5f\t%.5f\t%d\t%b\t%b", aim.name(), aim.x(), aim.z(), angled.dx(), angled.dz(), speed,
                        raw, before.end().x(), before.end().y(), before.end().z(), before.room(), before.leftRoom(), before.landed(),
                        after.end().x(), after.end().y(), after.end().z(), after.room(), after.leftRoom(), after.landed()));
                if (!after.landed() || after.leftRoom() || after.room() != STAGING)
                    failures.add("West jump " + angled + " speed=" + speed + " raw=" + raw + " " + before + " -> " + after);
            }
        }
        Files.write(out.resolve("west-jumps.tsv"), rows);
        for (String name : List.of("office-drive", "west-stage", "west-van-flank")) {
            var before = jump(parent, aim(name), 4.65, false, STAGING, .01);
            check(before.landed() && before.leftRoom(), "The signed parent sprint escape did not reproduce at " + name);
            System.out.println("CONTROL " + name + " " + before + " -> " + jump(fitted, aim(name), 4.65, false, STAGING, .01));
        }
        return rows.size() - 1;
    }

    private static Jump jump(HouseMap map, Aim aim, double speed, boolean raw, int owner, double seconds) {
        var start = standing(map, aim.x(), aim.z(), false);
        if (start == null || map.roomAt(start.x(), start.y(), start.z()) != owner)
            return new Jump(new Vec(aim.x(), 0, aim.z()), -1, true, false, aim.x());
        var collision = new DefaultPlayerMotion.Collision() {
            public boolean clear(double x, double y, double z, double height) {
                return raw ? !physics(map).bodyBlocked(new Vec(x, y, z), height, RADIUS) : map.airborneClear(x, y, z, height);
            }
            public double landing(double x, double z, double from, double to) { return map.jumpLanding(x, z, from, to); }
        };
        double height = HunterPosture.CROUCH_HEIGHT;
        if (!collision.clear(start.x(), start.y() + DefaultPlayerMotion.TUCK, start.z(), height))
            return new Jump(start, owner, false, false, start.x());
        var motion = new DefaultPlayerMotion();
        motion.jump(start.x(), start.y(), start.z(), aim.dx() * speed, aim.dz() * speed, height, collision);
        boolean outside = false;
        double leftmost = start.x();
        for (int tick = 0; tick < Math.ceil(2.5 / seconds) && motion.airborne(); tick++) {
            motion.advance(seconds, height, collision);
            outside |= map.roomAt(motion.x(), motion.y(), motion.z()) != owner;
            leftmost = Math.min(leftmost, motion.x());
        }
        var end = new Vec(motion.x(), motion.y(), motion.z());
        return new Jump(end, map.roomAt(end.x(), end.y(), end.z()), outside, !motion.airborne(), leftmost);
    }

    private static int westSpectral(HouseMap parent, HouseMap fitted, Path out, List<String> failures) throws Exception {
        var rows = new ArrayList<>(List.of("probe\tparent_end_x\tparent_end_z\tparent_room\tparent_contact"
                + "\tfitted_end_x\tfitted_end_z\tfitted_room\tfitted_contact"));
        for (String name : List.of("office-drive", "crossover-north", "crossover-south", "west-stage", "west-van-flank", "south-toe-approach")) {
            var aim = aim(name);
            try {
                var before = spectral(parent, aim);
                var after = spectral(fitted, aim);
                rows.add(String.format(Locale.ROOT, "%s\t%.5f\t%.5f\t%d\t%s\t%.5f\t%.5f\t%d\t%s", name,
                        before.end().x(), before.end().z(), before.end().room(), String.join("|", before.contact()),
                        after.end().x(), after.end().z(), after.end().room(), String.join("|", after.contact())));
                if (after.end().room() != STAGING || !after.contact().contains(WEST_RETURN) && (!aim.terminal() || after.contact().isEmpty()))
                    failures.add("Unbacked spectral stop " + aim + " " + after);
            } catch (IllegalArgumentException rejected) {
                failures.add("Spectral route could not reach " + aim + " " + rejected.getMessage());
            }
        }
        Files.write(out.resolve("west-spectral.tsv"), rows);
        return rows.size() - 1;
    }

    private static Spectral spectral(HouseMap map, Aim aim) {
        var ghost = new LanGhostSpatial(map, STAGING);
        int tick = approach(ghost, 26, 60, 0);
        tick = approach(ghost, 20.4, 60, tick);
        tick = approach(ghost, aim.x(), aim.z(), tick);
        int dx = (int)Math.round(aim.dx() * 100), dz = (int)Math.round(aim.dz() * 100);
        for (int step = 0; step < 100; step++) {
            try {
                ghost.step(dx, dz, ++tick);
            } catch (IllegalArgumentException rejected) {
                if (!"spectral room boundary; use DRIFT".equals(rejected.getMessage())) throw rejected;
                var pose = ghost.pose();
                var attempted = new Vec(pose.x() + aim.dx() * .31, pose.y(), pose.z() + aim.dz() * .31);
                return new Spectral(pose, blockers(map, attempted, aim, HunterPosture.STANDING_HEIGHT));
            }
        }
        throw new IllegalArgumentException("Host-owned ghost never reached the west edge");
    }

    private static int approach(LanGhostSpatial ghost, double x, double z, int tick) {
        for (int step = 0; step < 120; step++) {
            double dx = x - ghost.pose().x(), dz = z - ghost.pose().z(), length = Math.hypot(dx, dz);
            if (length <= .16) return tick;
            ghost.step((int)Math.round(dx / length * 100), (int)Math.round(dz / length * 100), ++tick);
        }
        throw new IllegalArgumentException("Ghost never reached approach waypoint");
    }

    private static int inheritedRoutes(HouseMap parent, HouseMap fitted, Path layout, List<String> failures) throws Exception {
        var routes = new LinkedHashMap<String, List<Vec>>();
        for (String line : Files.readAllLines(layout)) {
            var row = line.split("\t");
            if (row[0].equals("POINT")) routes.computeIfAbsent(row[1], key -> new ArrayList<>())
                    .add(new Vec(Double.parseDouble(row[2]), Double.parseDouble(row[3]), Double.parseDouble(row[4])));
        }
        int samples = 0;
        for (var route : routes.entrySet()) for (int i = 1; i < route.getValue().size(); i++) {
            var a = route.getValue().get(i - 1);
            var b = route.getValue().get(i);
            int count = (int)Math.ceil(Math.hypot(a.x() - b.x(), a.z() - b.z()) / .125);
            for (int sample = 0; sample <= count; sample++) for (boolean crouch : POSTURES) {
                double t = sample / (double)count;
                double x = a.x() + (b.x() - a.x()) * t, y = a.y() + (b.y() - a.y()) * t, z = a.z() + (b.z() - a.z()) * t;
                double height = HunterPosture.height(crouch);
                if (parent.traversable(x, y, z, height) != fitted.traversable(x, y, z, height))
                    failures.add("Changed posture on " + route.getKey() + " at " + x + ", " + z + " crouch=" + crouch);
                samples++;
            }
        }
        check(routes.size() == 22 && samples == 4518, "Unexpected inherited route sample count " + samples);
        return samples;
    }

    record InheritedControls(int routeSamples, int cornerControls, int westControls, int southJumps) {}

    static InheritedControls verifyInheritedApproaches(HouseMap parent, HouseMap fitted, Path layout,
                                                       Path out, List<String> failures) throws Exception {
        int routeSamples = inheritedRoutes(parent, fitted, layout, failures);
        int corners = retainedCorners(parent, fitted, failures);
        int west = 0;
        for (var probe : WEST) {
            for (boolean crouch : POSTURES) {
                if (!walk(parent, probe, crouch, STAGING).equals(walk(fitted, probe, crouch, STAGING)))
                    failures.add("Changed inherited west walk " + probe.name() + " crouch=" + crouch);
                west++;
            }
            for (double angle : new double[]{-.16, 0, .16}) for (double speed : SPEEDS) for (boolean raw : POSTURES) {
                var angled = probe.turned(angle);
                var before = jump(parent, angled, speed, raw, STAGING, .01);
                var after = jump(fitted, angled, speed, raw, STAGING, .01);
                if (!before.equals(after)) failures.add("Changed inherited west jump " + angled + " " + before + " -> " + after);
                west++;
            }
        }
        for (String name : List.of("office-drive", "crossover-north", "crossover-south", "west-stage", "west-van-flank", "south-toe-approach")) {
            var probe = aim(name);
            if (!spectral(parent, probe).equals(spectral(fitted, probe))) failures.add("Changed inherited west ghost approach " + name);
            west++;
        }
        protectedRoutes(parent, fitted, out, failures);
        return new InheritedControls(routeSamples, corners, west, retainedSouth(parent, fitted, failures, true));
    }

    private static int retainedSouth(HouseMap parent, HouseMap fitted, List<String> failures) {
        return retainedSouth(parent, fitted, failures, false);
    }

    private static int retainedSouth(HouseMap parent, HouseMap fitted, List<String> failures, boolean townRoad) {
        int count = 0;
        for (double x : new double[]{20.8, 21.6, 22.7, 24, 26, 28, 29, 30, 30.8, 32.4, 33.1}) {
            for (double z : new double[]{70.8, 71.5, 72.15, 72.45}) {
                var before = standing(parent, x, z, false);
                if (before == null || parent.roomAt(x, before.y(), z) != STAGING
                        || !parent.airborneClear(x, before.y() + DefaultPlayerMotion.TUCK, z, HunterPosture.CROUCH_HEIGHT)) continue;
                if (!townRoad && !Objects.equals(before, standing(fitted, x, z, false)))
                    failures.add("Changed south launch support " + x + ", " + z);
                for (double heading : new double[]{Math.PI / 2 - .20, Math.PI / 2, Math.PI / 2 + .20}) for (double speed : SPEEDS) for (boolean raw : POSTURES) {
                    var probe = new Aim("retained-south", x, z, Math.cos(heading), Math.sin(heading), false);
                    var a = jump(parent, probe, speed, raw, STAGING, .1);
                    var b = jump(fitted, probe, speed, raw, STAGING, .1);
                    boolean unchangedShoulder = x >= 32.4 || x == 20.8 && probe.dx() <= 1e-6;
                    boolean same = townRoad ? !unchangedShoulder || sameSouthLanding(a, b) : a.equals(b);
                    boolean safe = !townRoad || !b.leftRoom()
                            && fitted.traversable(b.end().x(), b.end().y(), b.end().z(), HunterPosture.CROUCH_HEIGHT);
                    if (!same || !safe || !b.landed() || b.room() != STAGING) {
                        String contact = townRoad ? southLandingSurface(fitted, b.end()) : "";
                        failures.add("Changed south jump " + probe + " " + a + " -> " + b + contact);
                    }
                    count++;
                }
            }
        }
        check(count == 444, "Expected 444 retained roadhead jumps; got " + count);
        return count;
    }

    private static boolean sameSouthLanding(Jump a, Jump b) {
        return a.room() == b.room() && a.leftRoom() == b.leftRoom() && a.landed() == b.landed()
                && Math.abs(a.end().x() - b.end().x()) < .001 && Math.abs(a.end().y() - b.end().y()) < .001
                && Math.abs(a.end().z() - b.end().z()) < .001 && Math.abs(a.leftmost() - b.leftmost()) < .001;
    }

    private static String southLandingSurface(HouseMap map, Vec end) {
        var ground = physics(map).support(end.x(), end.z(), 0, .45);
        if (ground == null) return " ground support missing";
        var feet = new Vec(end.x(), ground.y(), end.z());
        var blockers = physics(map).diagnosticBodyBlockers(feet, HunterPosture.CROUCH_HEIGHT, RADIUS);
        return " ground support=" + ground + " blockers=" + blockers;
    }

    private static int retainedCorners(HouseMap parent, HouseMap fitted, List<String> failures) {
        int count = 0;
        for (var probe : List.of(new Aim("northwest-west", 14.6, 18.85, -1, 0, false),
                new Aim("northwest-diagonal", 14.5, 18.5, -1, -1, false),
                new Aim("northeast-east", 50.5, 18.5, 1, 0, false),
                new Aim("northeast-diagonal", 51.5, 18.5, 1, -1, false),
                new Aim("northeast-service", 51.6, 19, 0, -1, false),
                new Aim("east-verge", 54.05, 37, 1, 0, false), new Aim("north-ridge", 26, 18.5, 0, -1, false))) {
            for (boolean crouch : POSTURES) {
                if (!walk(parent, probe, crouch, COURT).equals(walk(fitted, probe, crouch, COURT)))
                    failures.add("Changed inherited corner or verge walk " + probe.name());
                count++;
            }
            for (double speed : SPEEDS) for (boolean raw : POSTURES) {
                var expected = jump(parent, probe, speed, raw, COURT, .01);
                var actual = jump(fitted, probe, speed, raw, COURT, .01);
                if (!expected.equals(actual) || !actual.landed() || actual.leftRoom())
                    failures.add("Changed inherited corner or verge jump " + probe.name() + " " + expected + " -> " + actual);
                count++;
            }
        }
        return count;
    }

    private static void protectedRoutes(HouseMap parent, HouseMap fitted, Path out, List<String> failures) throws Exception {
        var rows = new ArrayList<>(List.of("route\tcrouch\tparent_complete\tparent_rooms\tparent_min_y\tparent_max_y"
                + "\tfitted_complete\tfitted_rooms\tfitted_min_y\tfitted_max_y"));
        for (boolean crouch : POSTURES) {
            var office = List.of(new Point(26, 57), new Point(18, 57), new Point(18, 46));
            var cargo = List.of(new Point(26, 66.322), new Point(26, 64.372), new Point(26, 57));
            var apron = List.of(new Point(19.5, 52.25), new Point(19.5, 57.10), new Point(20, 65), new Point(20, 71.8));
            route(rows, failures, "office-leaf-closed", parent, fitted, office, crouch, false, List.of(STAGING));
            parent.toggleDoor(OFFICE_DOOR, System.nanoTime() - 1_000_000_000L);
            fitted.toggleDoor(OFFICE_DOOR, System.nanoTime() - 1_000_000_000L);
            route(rows, failures, "office-door-open", parent, fitted, office, crouch, true, List.of(STAGING, OFFICE));
            route(rows, failures, "office-door-open-return", parent, fitted, reversed(office), crouch, true, List.of(OFFICE, STAGING));
            parent.toggleDoor(OFFICE_DOOR, System.nanoTime() - 1_000_000_000L);
            fitted.toggleDoor(OFFICE_DOOR, System.nanoTime() - 1_000_000_000L);
            route(rows, failures, "cargo-ramp", parent, fitted, cargo, crouch, true, List.of(HouseMap.EXTRACTION_ROOM, STAGING));
            route(rows, failures, "cargo-ramp-return", parent, fitted, reversed(cargo), crouch, true, List.of(STAGING, HouseMap.EXTRACTION_ROOM));
            parent.van().setCargoDoorClosed(true);
            fitted.van().setCargoDoorClosed(true);
            route(rows, failures, "cargo-shutter-closed", parent, fitted, reversed(cargo), crouch, false, List.of(STAGING));
            parent.van().setCargoDoorClosed(false);
            fitted.van().setCargoDoorClosed(false);
            route(rows, failures, "west-apron", parent, fitted, apron, crouch, true, List.of(STAGING));
            route(rows, failures, "west-apron-return", parent, fitted, reversed(apron), crouch, true, List.of(STAGING));
        }
        Files.write(out.resolve("west-protected-routes.tsv"), rows);
    }

    private static List<Point> reversed(List<Point> route) {
        var reversed = new ArrayList<>(route);
        java.util.Collections.reverse(reversed);
        return reversed;
    }

    private static void route(List<String> rows, List<String> failures, String name, HouseMap parent, HouseMap fitted,
            List<Point> points, boolean crouch, boolean complete, List<Integer> owners) {
        var before = trace(parent, points, crouch);
        var after = trace(fitted, points, crouch);
        rows.add(String.format(Locale.ROOT, "%s\t%b\t%b\t%s\t%.4f\t%.4f\t%b\t%s\t%.4f\t%.4f", name, crouch,
                before.complete(), before.owners(), before.minimumY(), before.maximumY(), after.complete(), after.owners(),
                after.minimumY(), after.maximumY()));
        if (!before.equals(after) || after.complete() != complete || !after.owners().equals(owners)
                || name.startsWith("cargo-ramp") && after.maximumY() < VanStaging.FLOOR_Y - .0001) {
            failures.add("Changed protected route " + name + " crouch=" + crouch + " " + before + " -> " + after);
        }
    }

    private static Trace trace(HouseMap map, List<Point> points, boolean crouch) {
        var start = points.get(0);
        var feet = standing(map, start.x(), start.z(), crouch);
        if (feet == null) return new Trace(null, start, List.of(), Double.NaN, Double.NaN);
        var owners = new ArrayList<>(List.of(map.roomAt(feet.x(), feet.y(), feet.z())));
        double min = feet.y(), max = feet.y();
        for (int i = 1; i < points.size(); i++) {
            var a = points.get(i - 1);
            var b = points.get(i);
            int steps = (int)Math.ceil(Math.hypot(b.x() - a.x(), b.z() - a.z()) / .04);
            for (int step = 1; step <= steps; step++) {
                double t = step / (double)steps;
                double x = a.x() + (b.x() - a.x()) * t, z = a.z() + (b.z() - a.z()) * t;
                var moved = map.resolveMove(feet, x, z, HunterPosture.height(crouch));
                if (moved == null) return new Trace(feet, new Point(x, z), owners, min, max);
                feet = moved;
                min = Math.min(min, feet.y());
                max = Math.max(max, feet.y());
                int owner = map.roomAt(feet.x(), feet.y(), feet.z());
                if (owner != owners.get(owners.size() - 1)) owners.add(owner);
            }
        }
        return new Trace(feet, null, owners, min, max);
    }

    private static void captures(HouseMap parent, HouseMap fitted, Path out) throws Exception {
        for (var view : List.of(new View("west-office-joint", 22.5, 54.4, 17.0, 50.4, false, false),
                new View("west-crossover", 23.0, 61, 17.8, 57, false, false),
                new View("west-crossover-lamp", 20.0, 58.8, 17.8, 57, true, true),
                new View("west-stage-and-van", 23, 63, 22, 69.8, false, false),
                new View("west-south-join", 21.5, 68.2, 17.9, 72.55, false, false))) {
            capture(parent, out.resolve(view.name() + "-before.png"), view);
            capture(fitted, out.resolve(view.name() + "-fitted.png"), view);
        }
    }

    private static void capture(HouseMap map, Path path, View view) throws Exception {
        var feet = standing(map, view.x(), view.z(), view.crouch());
        check(feet != null && map.roomAt(feet.x(), feet.y(), feet.z()) == STAGING, "Camera lost protected staging support " + view);
        var renderer = new SceneRenderer();
        renderer.setRenderSize(880, 580);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.x = feet.x();
        renderer.z = feet.z();
        renderer.eyeHeight = feet.y() + HunterPosture.eye(view.crouch());
        renderer.yaw = Math.atan2(view.targetX() - feet.x(), view.targetZ() - feet.z());
        renderer.pitch = Math.atan2(1.15 - renderer.eyeHeight, Math.hypot(view.targetX() - feet.x(), view.targetZ() - feet.z()));
        renderer.environmentLight = 1.45;
        if (!view.lamp()) renderer.weatherModule().setTimeOfDay(.52);
        renderer.lamp = view.lamp();
        renderer.lampIntensity = .91;
        renderer.drawNetwork(map, List.of(), -1, 0);
        check(ImageIO.write(renderer.image(), "png", path.toFile()), "Could not render " + path);
    }

    private static Vec standing(HouseMap map, double x, double z, boolean crouch) {
        Double van = map.van().supportHeight(x, z);
        var support = physics(map).support(x, z, 0, .45);
        if (van == null && support == null) return null;
        var feet = new Vec(x, van == null ? support.y() : van, z);
        return HunterPosture.fits(map, feet, crouch) ? feet : null;
    }

    private static Aim aim(String name) {
        return WEST.stream().filter(probe -> probe.name().equals(name)).findFirst().orElseThrow();
    }

    private static AuthoredSitePhysics physics(HouseMap map) { return map.nativeInvestigation().physics(); }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
