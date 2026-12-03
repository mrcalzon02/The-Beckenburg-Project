package org.beckenburg;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.editor.DefaultPlayerMotion;

/** Replays the signed North Ridge corner escapes against the two fitted returns. */
final class EightPinesCornerReturnsReview {
    private static final HouseMap.Site SITE = HouseMap.Site.PINES;
    private static final String PROPERTY = "beckenburg.review.eightPinesCornerReturns";
    private static final String RESOURCE = "/org/beckenburg/sites/wld-16/corner-returns/";
    private static final String PARENT_RESOURCE = "/org/beckenburg/sites/wld-16/north-ridge/";
    private static final String STEM = "motor-lodge-corner-returns";
    private static final String RIDGE_REVISION = "dc8403bbf16ee3bbab3808cb69a1daafea450b45d410ca39c51f151202d60623-9397893568f4d284";
    private static final String RIDGE_COLLISION = "b3fecbfdc3d312ae9d8878e379edabe8913929502b8edfdbeb5202b98023d6f3";
    private static final String EAST_VERGE_REVISION = "2d8dcfc726ae90a52febf8ac79c7f5b7b190d7f84b98c3555ffe07404a836e17-9397893568f4d284";
    private static final double RADIUS = .22;
    private static final int OUTDOORS = 12;
    private static final boolean[] POSTURES = {false, true};

    private record Aim(String name, double x, double z, double dx, double dz) {
        Aim {
            double length = Math.hypot(dx, dz);
            dx /= length;
            dz /= length;
        }
    }

    private record Walk(Vec end, int room, boolean leftRoom, String blocker, String sight) {}
    private record Jump(Vec end, int room, boolean leftRoom, boolean landed) {}
    private record Spectral(LanGhostSpatial.Pose end, String blocker) {}
    private record View(String name, double x, double z, double targetX, double targetZ, boolean crouch, boolean lamp) {}
    private record Width(double north, double south) { double span() { return south - north; } }

    private static final List<Aim> CORNERS = List.of(
            new Aim("northwest-west", 14.6, 18.85, -1, 0),
            new Aim("northwest-outer-walk", 14.6, 19.35, -1, 0),
            new Aim("northwest-wing-join", 14.6, 19.72, -1, 0),
            new Aim("northwest-inner-walk", 14.5, 18.05, -1, 0),
            new Aim("northwest-diagonal", 14.5, 18.5, -1, -1),
            new Aim("northwest-wall-angle", 14.35, 19.15, -1, -.35),
            new Aim("northwest-ridge-angle", 15.15, 18.75, -.45, -1),
            new Aim("northeast-east", 50.5, 18.5, 1, 0),
            new Aim("northeast-outer-walk", 50.6, 19.35, 1, 0),
            new Aim("northeast-yard-join", 50.7, 19.75, 1, 0),
            new Aim("northeast-inner-walk", 50.6, 18.05, 1, 0),
            new Aim("northeast-diagonal", 51.5, 18.5, 1, -1),
            new Aim("northeast-service-angle", 50.9, 19.15, 1, -.35),
            new Aim("northeast-ridge-angle", 50.6, 18.9, .48, -1));

    private static Aim control(String name) {
        return CORNERS.stream().filter(aim -> aim.name().equals(name)).findFirst().orElseThrow();
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 3 || !List.of("--isolated", "--packaged").contains(args[1])) {
            throw new IllegalArgumentException("EightPinesCornerReturnsReview <output> --isolated|--packaged <signed-packet>");
        }
        var out = Files.createDirectories(Path.of(args[0]));
        var packet = Path.of(args[2]);
        boolean packaged = args[1].equals("--packaged");
        clearSelectors();
        System.setProperty(PinesNativeLevel.EAST_VERGE_PROPERTY, "true");
        var eastVerge = new HouseMap(SITE);
        check(eastVerge.level().revision().equals(EAST_VERGE_REVISION)
                        && HouseMap.forNetworkRevision(SITE, EAST_VERGE_REVISION).nativeInvestigation() == eastVerge.nativeInvestigation(),
                "The historical reference must be signed East Verge");
        System.clearProperty(PinesNativeLevel.EAST_VERGE_PROPERTY);
        System.setProperty(PinesNativeLevel.NORTH_RIDGE_PROPERTY, "true");
        var parent = new HouseMap(SITE);
        check(parent.level().revision().equals(RIDGE_REVISION)
                        && parent.nativeInvestigation().physics().sha256().equals(RIDGE_COLLISION),
                "The reference must be the signed North Ridge");
        var fitted = fitted(packet, packaged, eastVerge, parent);
        verifyAuthority(parent, fitted);

        var failures = new ArrayList<String>();
        int walks = walks(parent, fitted, out, failures);
        int jumps = jumps(parent, fitted, out, failures);
        int routes = routes(parent, fitted, packet.resolve("runtime-input.tsv"), failures);
        int endJumps = northEnd(parent, fitted, out, failures);
        int spectral = spectral(parent, fitted, out, failures);
        captureComparisons(parent, fitted, out);

        System.out.println("PINES " + parent.level().revision() + " -> " + fitted.level().revision());
        System.out.println("COLLISION " + RIDGE_COLLISION + " -> " + fitted.nativeInvestigation().physics().sha256());
        System.out.println("CORNERS walks=" + walks + " paired jumps=" + jumps + " spectral approaches=" + spectral
                + " inherited posture samples=" + routes + " retained north-end jumps=" + endJumps + " failures=" + failures.size());
        for (String failure : failures) System.err.println(failure);
        check(failures.isEmpty(), "Eight Pines corner returns failed a runtime control");
    }

    private static void clearSelectors() {
        System.getProperties().stringPropertyNames().stream().filter(key -> key.startsWith("beckenburg.review.eightPines"))
                .forEach(System::clearProperty);
    }

    private static HouseMap fitted(Path packet, boolean packaged, HouseMap eastVerge, HouseMap parent) throws Exception {
        String folder = packaged ? RESOURCE : "/";
        for (String name : List.of(STEM + ".glb", STEM + ".hcs2", "runtime-input.tsv", "door-schedule.tsv", "source-hashes.tsv")) {
            var member = PinesNativeLevel.class.getResource(folder + name);
            check(member != null && (!packaged || member.getProtocol().equals("jar")),
                    "Missing corner packet member " + name + (packaged ? " in the JAR" : " on the classpath"));
            try (var stream = member.openStream()) {
                check(Arrays.equals(stream.readAllBytes(), Files.readAllBytes(packet.resolve(name))),
                        "Loaded member differs from the signed corner packet " + name);
            }
        }
        String parentLayout = resourceText(PARENT_RESOURCE + "runtime-input.tsv");
        String candidateLayout = Files.readString(packet.resolve("runtime-input.tsv"));
        check(parentLayout.substring(parentLayout.indexOf('\n')).equals(candidateLayout.substring(candidateLayout.indexOf('\n'))),
                "The corner terrain changed inherited map declarations");
        check(resourceText(PARENT_RESOURCE + "door-schedule.tsv").equals(Files.readString(packet.resolve("door-schedule.tsv"))),
                "The corner terrain changed the door schedule");
        HouseMap map;
        if (packaged) {
            System.setProperty(PROPERTY, "true");
            map = new HouseMap(SITE);
            check(HouseMap.forNetworkRevision(SITE, map.level().revision()).nativeInvestigation() == map.nativeInvestigation(),
                    "Named corner revision did not serve its own scene");
            for (var stale : List.of(eastVerge, parent)) {
                try {
                    HouseMap.forNetworkRevision(SITE, stale.level().revision());
                    throw new AssertionError("The corner scene accepted inactive revision " + stale.level().revision());
                } catch (IllegalArgumentException expected) {
                    check("incompatible level revision".equals(expected.getMessage()), "Unexpected revision error " + expected);
                }
            }
        } else {
            var source = SurveyedNativeLevel.load("wld-16", STEM, "pines", "domestic", folder);
            map = new HouseMap(SITE, source.level(), null, source.scene());
        }
        var digest = Files.readAllLines(packet.resolve("source-hashes.tsv")).stream()
                .filter(line -> line.startsWith(STEM + ".hcs2\t")).findFirst().orElseThrow().split("\t")[1];
        check(map.nativeInvestigation().physics().sha256().equals(digest), "Collision hash differs from the signed corner packet");
        check(!eastVerge.level().revision().equals(map.level().revision()) && !parent.level().revision().equals(map.level().revision()),
                "Corner dispatch retained the wrong scene revision");
        return map;
    }

    private static String resourceText(String path) throws Exception {
        try (var resource = PinesNativeLevel.class.getResourceAsStream(path)) {
            check(resource != null, "Cannot read parent resource " + path);
            return new String(resource.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void verifyAuthority(HouseMap parent, HouseMap fitted) {
        var before = parent.level();
        var after = fitted.level();
        check(parent.valid() && fitted.valid() && RitualSites.valid(parent) && RitualSites.valid(fitted)
                        && before.rooms().equals(after.rooms()) && before.portals().equals(after.portals())
                        && before.sockets().equals(after.sockets()) && before.dock().equals(after.dock())
                        && before.sounds().equals(after.sounds()) && before.water().equals(after.water())
                        && parent.nativeInvestigation().spaces().equals(fitted.nativeInvestigation().spaces())
                        && parent.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec).toList()
                        .equals(fitted.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec).toList()),
                "Corner terrain changed room, door, service, rite or van authority");
    }

    private static int walks(HouseMap parent, HouseMap fitted, Path out, List<String> failures) throws Exception {
        var rows = new ArrayList<>(List.of("probe\tx\tz\tdx\tdz\tcrouch\tparent_end_x\tparent_end_z\tparent_room\tparent_left_room"
                + "\tparent_blocker\tparent_sight\tfitted_end_x\tfitted_end_z\tfitted_room\tfitted_left_room\tfitted_blocker\tfitted_sight"));
        for (var aim : CORNERS) for (boolean crouch : POSTURES) {
            var before = walk(parent, aim, crouch);
            var after = walk(fitted, aim, crouch);
            rows.add(String.format(Locale.ROOT, "%s\t%.3f\t%.3f\t%.4f\t%.4f\t%b\t%.4f\t%.4f\t%d\t%b\t%s\t%s"
                            + "\t%.4f\t%.4f\t%d\t%b\t%s\t%s",
                    aim.name(), aim.x(), aim.z(), aim.dx(), aim.dz(), crouch, before.end().x(), before.end().z(),
                    before.room(), before.leftRoom(), before.blocker(), before.sight(), after.end().x(), after.end().z(),
                    after.room(), after.leftRoom(), after.blocker(), after.sight()));
            if (after.room() != OUTDOORS || after.leftRoom() || after.blocker().equals("NONE") || after.sight().equals("NONE")) {
                failures.add("Walk " + aim + " crouch=" + crouch + " " + before + " -> " + after);
            }
        }
        Files.write(out.resolve("corner-walks.tsv"), rows);
        var west = walk(parent, control("northwest-west"), false);
        var northeast = walk(parent, control("northeast-diagonal"), true);
        check(west.room() == OUTDOORS && west.end().x() < 13.1 && west.blocker().equals("NONE")
                        && northeast.leftRoom() && northeast.end().x() > 54.0 && northeast.end().z() < 16,
                "The prior numerical northwest stop and open northeast excursion did not reproduce");
        return rows.size() - 1;
    }

    private static Walk walk(HouseMap map, Aim aim, boolean crouch) {
        var start = grounded(map, aim.x(), aim.z(), crouch);
        if (start == null) return new Walk(new Vec(aim.x(), 0, aim.z()), -1, true, "NONE", "NONE");
        var feet = start;
        boolean outside = false;
        String blocker = "NONE";
        for (int step = 1; step <= 260; step++) {
            double d = step * .05;
            double x = aim.x() + d * aim.dx(), z = aim.z() + d * aim.dz();
            var next = map.resolveMove(feet, x, z, HunterPosture.height(crouch));
            if (next == null) {
                blocker = physicalContact(map, feet.y(), x, z, aim.dx(), aim.dz(), HunterPosture.height(crouch));
                break;
            }
            feet = next;
            outside |= map.roomAt(feet.x(), feet.y(), feet.z()) != OUTDOORS;
        }
        var eye = new Vec(start.x(), start.y() + HunterPosture.eye(crouch), start.z());
        var ray = map.nativeInvestigation().physics().firstOpticalHit(eye,
                new Vec(eye.x() + aim.dx() * 20, eye.y(), eye.z() + aim.dz() * 20));
        String sight = ray == null ? "NONE" : ray.component() + "@" + String.format(Locale.ROOT, "%.4f", ray.fraction() * 20);
        return new Walk(feet, map.roomAt(feet.x(), feet.y(), feet.z()), outside, blocker, sight);
    }

    private static String physicalContact(HouseMap map, double y, double x, double z, double dx, double dz, double height) {
        for (int i = 0; i <= 6; i++) {
            var hits = map.nativeInvestigation().physics().diagnosticBodyBlockers(new Vec(x + dx * .05 * i, y, z + dz * .05 * i), height, RADIUS);
            if (!hits.isEmpty()) return String.join(",", hits);
        }
        return "NONE";
    }

    private static int jumps(HouseMap parent, HouseMap fitted, Path out, List<String> failures) throws Exception {
        var rows = new ArrayList<>(List.of("probe\tx\tz\tdx\tdz\tspeed\traw\tparent_end_x\tparent_end_y\tparent_end_z\tparent_room"
                + "\tparent_left_room\tparent_landed\tfitted_end_x\tfitted_end_y\tfitted_end_z\tfitted_room\tfitted_left_room\tfitted_landed"));
        for (var aim : CORNERS) for (double spread : new double[]{-.16, 0, .16}) {
            // Spread around diagonal runs only so west/east edge controls retain their exact bearing.
            if (spread != 0 && aim.dz() == 0) continue;
            double sin = Math.sin(spread), cos = Math.cos(spread);
            var angled = new Aim(aim.name(), aim.x(), aim.z(), cos * aim.dx() - sin * aim.dz(), sin * aim.dx() + cos * aim.dz());
            for (double speed : new double[]{3.1, 4.65}) for (boolean raw : POSTURES) {
                var before = jump(parent, angled, speed, raw);
                var after = jump(fitted, angled, speed, raw);
                rows.add(String.format(Locale.ROOT, "%s\t%.3f\t%.3f\t%.4f\t%.4f\t%.2f\t%b\t%.5f\t%.5f\t%.5f\t%d\t%b\t%b"
                                + "\t%.5f\t%.5f\t%.5f\t%d\t%b\t%b",
                        angled.name(), angled.x(), angled.z(), angled.dx(), angled.dz(), speed, raw,
                        before.end().x(), before.end().y(), before.end().z(), before.room(), before.leftRoom(), before.landed(),
                        after.end().x(), after.end().y(), after.end().z(), after.room(), after.leftRoom(), after.landed()));
                if (!after.landed() || after.room() != OUTDOORS || after.leftRoom()) {
                    failures.add("Jump " + angled + " speed=" + speed + " raw=" + raw + " " + before + " -> " + after);
                }
            }
        }
        Files.write(out.resolve("corner-jumps.tsv"), rows);
        for (String name : List.of("northwest-west", "northwest-diagonal", "northeast-diagonal")) {
            var aim = control(name);
            var old = jump(parent, aim, 4.65, false);
            check(old.landed() && old.room() < 0, "The signed parent no longer reproduces the sprint escape " + aim);
            System.out.println("CONTROL " + aim.name() + " " + old + " -> " + jump(fitted, aim, 4.65, false));
        }
        return rows.size() - 1;
    }

    private static Jump jump(HouseMap map, Aim aim, double speed, boolean raw) {
        var start = grounded(map, aim.x(), aim.z(), false);
        if (start == null) return new Jump(new Vec(aim.x(), 0, aim.z()), -1, true, false);
        var shape = map.nativeInvestigation().physics();
        var collision = new DefaultPlayerMotion.Collision() {
            public boolean clear(double x, double y, double z, double height) {
                return raw ? !shape.bodyBlocked(new Vec(x, y, z), height, RADIUS) : map.airborneClear(x, y, z, height);
            }
            public double landing(double x, double z, double from, double to) { return map.jumpLanding(x, z, from, to); }
        };
        double height = HunterPosture.CROUCH_HEIGHT;
        if (!collision.clear(start.x(), start.y() + DefaultPlayerMotion.TUCK, start.z(), height)) {
            return new Jump(start, map.roomAt(start.x(), start.y(), start.z()), false, false);
        }
        var motion = new DefaultPlayerMotion();
        motion.jump(start.x(), start.y(), start.z(), aim.dx() * speed, aim.dz() * speed, height, collision);
        boolean outside = false;
        for (int step = 0; step < 250 && motion.airborne(); step++) {
            motion.advance(.01, height, collision);
            outside |= map.roomAt(motion.x(), motion.y(), motion.z()) != OUTDOORS;
        }
        var end = new Vec(motion.x(), motion.y(), motion.z());
        return new Jump(end, map.roomAt(end.x(), end.y(), end.z()), outside, !motion.airborne());
    }

    private static int routes(HouseMap parent, HouseMap fitted, Path layout, List<String> failures) throws Exception {
        var routes = new LinkedHashMap<String, List<Vec>>();
        for (String line : Files.readAllLines(layout)) {
            String[] fields = line.split("\t");
            if (fields[0].equals("POINT")) routes.computeIfAbsent(fields[1], key -> new ArrayList<>())
                    .add(new Vec(Double.parseDouble(fields[2]), Double.parseDouble(fields[3]), Double.parseDouble(fields[4])));
        }
        int samples = 0;
        for (var route : routes.entrySet()) for (int i = 1; i < route.getValue().size(); i++) {
            var a = route.getValue().get(i - 1);
            var b = route.getValue().get(i);
            int steps = (int) Math.ceil(Math.hypot(a.x() - b.x(), a.z() - b.z()) / .125);
            for (int step = 0; step <= steps; step++) for (boolean crouch : POSTURES) {
                double t = step / (double)steps;
                double x = a.x() + (b.x() - a.x()) * t, z = a.z() + (b.z() - a.z()) * t;
                double y = a.y() + (b.y() - a.y()) * t, h = HunterPosture.height(crouch);
                if (parent.traversable(x, y, z, h) != fitted.traversable(x, y, z, h)) {
                    failures.add("Changed inherited route " + route.getKey() + " at " + x + ", " + z + " crouch=" + crouch);
                }
                samples++;
            }
        }
        check(routes.size() == 22 && samples == 4518, "Unexpected inherited route or posture sample count " + samples);
        for (boolean crouch : POSTURES) for (var segment : List.of(new double[]{26, 18, 50, 18}, new double[]{50, 18, 50, 22},
                new double[]{14.5, 18.5, 14.5, 22.5}, new double[]{50, 21.05, 54.35, 21.05})) {
            if (!walkRoute(fitted, segment[0], segment[1], segment[2], segment[3], crouch)
                    || !walkRoute(fitted, segment[2], segment[3], segment[0], segment[1], crouch)) {
                failures.add("Blocked retained two-way service or lodge route " + Arrays.toString(segment) + " crouch=" + crouch);
            }
        }
        var retained = List.of(new Aim("retained-north-ridge", 26, 18.5, 0, -1),
                new Aim("retained-east-verge-north", 54.05, 20.5, 1, 0), new Aim("retained-east-verge", 54.05, 37, 1, 0),
                new Aim("retained-south-roadhead", 29, 70.8, 0, 1));
        for (var aim : retained) for (boolean crouch : POSTURES) {
            if (!walk(parent, aim, crouch).equals(walk(fitted, aim, crouch))) failures.add("Changed " + aim.name() + " crouch=" + crouch);
        }
        for (double x : new double[]{54.35, 54.45}) for (boolean crouch : POSTURES) {
            var aim = new Aim("retained-east-return", x, 21.05, 0, -1);
            var start = grounded(fitted, x, aim.z(), crouch);
            var before = walk(parent, aim, crouch);
            var after = walk(fitted, aim, crouch);
            if (start == null || after.room() != OUTDOORS || after.leftRoom()
                    || after.blocker().equals("NONE") || after.sight().equals("NONE")) {
                failures.add("Lost retained east return " + aim + " crouch=" + crouch + " " + before + " -> " + after);
            }
        }
        return samples;
    }

    private static boolean walkRoute(HouseMap map, double x, double z, double targetX, double targetZ, boolean crouch) {
        var feet = grounded(map, x, z, crouch);
        if (feet == null) return false;
        int steps = (int)Math.ceil(Math.hypot(targetX - x, targetZ - z) / .075);
        for (int i = 1; i <= steps; i++) {
            double t = i / (double)steps;
            feet = map.resolveMove(feet, x + t * (targetX - x), z + t * (targetZ - z), HunterPosture.height(crouch));
            if (feet == null || map.roomAt(feet.x(), feet.y(), feet.z()) != OUTDOORS) return false;
        }
        return true;
    }

    private static int northEnd(HouseMap parent, HouseMap fitted, Path out, List<String> failures) throws Exception {
        var widths = new ArrayList<>(List.of("station_x\tcrouch\tparent_north_z\tparent_south_z\tparent_span_m"
                + "\tfitted_north_z\tfitted_south_z\tfitted_span_m"));
        for (double x : new double[]{50, 51.3, 51.5, 51.6}) for (boolean crouch : POSTURES) {
            var before = width(parent, x, crouch);
            var after = width(fitted, x, crouch);
            widths.add(String.format(Locale.ROOT, "%.2f\t%b\t%.3f\t%.3f\t%.3f\t%.3f\t%.3f\t%.3f",
                    x, crouch, before.north(), before.south(), before.span(), after.north(), after.south(), after.span()));
            if (!before.equals(after)) failures.add("Changed support span at service corridor X" + x + " crouch=" + crouch);
        }
        Files.write(out.resolve("corner-service-width.tsv"), widths);
        var jumps = new ArrayList<>(List.of("x\tz\tangle\tspeed\traw\tprior_room\tprior_landed\tfitted_room"
                + "\tfitted_landed\tfitted_left_room\tfitted_end_x\tfitted_end_y\tfitted_end_z"));
        for (double angle : new double[]{-.42, -.2, 0}) for (double speed : new double[]{3.1, 4.65}) for (boolean raw : POSTURES) {
            var stance = new Aim("north-ridge-end", 51.6, 19, Math.sin(angle), -Math.cos(angle));
            var before = jump(parent, stance, speed, raw);
            var after = jump(fitted, stance, speed, raw);
            jumps.add(String.format(Locale.ROOT, "%.2f\t%.2f\t%.3f\t%.2f\t%b\t%d\t%b\t%d\t%b\t%b\t%.5f\t%.5f\t%.5f",
                    stance.x(), stance.z(), angle, speed, raw, before.room(), before.landed(),
                    after.room(), after.landed(), after.leftRoom(), after.end().x(), after.end().y(), after.end().z()));
            if (!before.landed() || !after.landed() || after.room() != OUTDOORS || after.leftRoom()) {
                failures.add("Changed north-end jump " + stance + " speed=" + speed + " raw=" + raw + " " + before + " -> " + after);
            }
        }
        Files.write(out.resolve("corner-north-end-jumps.tsv"), jumps);
        return jumps.size() - 1;
    }

    private static Width width(HouseMap map, double x, boolean crouch) {
        var start = grounded(map, x, 18, crouch);
        if (start == null) return new Width(18, 18);
        return new Width(widthEnd(map, start, 17, crouch), widthEnd(map, start, 20, crouch));
    }

    private static double widthEnd(HouseMap map, Vec start, double limit, boolean crouch) {
        var feet = start;
        int steps = (int)Math.ceil(Math.abs(limit - start.z()) / .025);
        for (int i = 1; i <= steps; i++) {
            double z = start.z() + (limit - start.z()) * i / steps;
            var next = map.resolveMove(feet, start.x(), z, HunterPosture.height(crouch));
            if (next == null || map.roomAt(next.x(), next.y(), next.z()) != OUTDOORS) break;
            feet = next;
        }
        return feet.z();
    }

    private static int spectral(HouseMap parent, HouseMap fitted, Path out, List<String> failures) throws Exception {
        var data = new ArrayList<>(List.of("probe\tparent_end_x\tparent_end_z\tparent_room\tparent_blocker"
                + "\tfitted_end_x\tfitted_end_z\tfitted_room\tfitted_blocker"));
        for (String name : List.of("northwest-west", "northwest-diagonal", "northeast-east", "northeast-diagonal")) {
            var aim = control(name);
            try {
                var before = spectral(parent, aim);
                var after = spectral(fitted, aim);
                data.add(String.format(Locale.ROOT, "%s\t%.5f\t%.5f\t%d\t%s\t%.5f\t%.5f\t%d\t%s", aim.name(),
                        before.end().x(), before.end().z(), before.end().room(), before.blocker(), after.end().x(),
                        after.end().z(), after.end().room(), after.blocker()));
                if (after.end().room() != OUTDOORS || after.blocker().equals("NONE")) failures.add("Unbacked spectral stop " + aim + " " + after);
            } catch (IllegalArgumentException noApproach) {
                failures.add("Spectral approach could not reach " + aim + " " + noApproach.getMessage());
            }
        }
        Files.write(out.resolve("corner-spectral.tsv"), data);
        return data.size() - 1;
    }

    private static Spectral spectral(HouseMap map, Aim aim) {
        var ghost = new LanGhostSpatial(map, OUTDOORS);
        int tick = approach(ghost, 26, 18.8, 0);
        tick = approach(ghost, aim.x(), aim.z(), tick);
        int dx = (int)Math.round(100 * aim.dx()), dz = (int)Math.round(100 * aim.dz());
        for (int step = 0; step < 65; step++) {
            try {
                ghost.step(dx, dz, ++tick);
            } catch (IllegalArgumentException blocked) {
                if (!"spectral room boundary; use DRIFT".equals(blocked.getMessage())) throw blocked;
                var pose = ghost.pose();
                var hit = physicalContact(map, pose.y(), pose.x() + aim.dx() * .31, pose.z() + aim.dz() * .31,
                        aim.dx(), aim.dz(), HunterPosture.STANDING_HEIGHT);
                return new Spectral(pose, hit);
            }
        }
        throw new IllegalArgumentException("The host-owned ghost did not reach a corner boundary");
    }

    private static int approach(LanGhostSpatial ghost, double x, double z, int tick) {
        for (int step = 0; step < 120; step++) {
            double dx = x - ghost.pose().x(), dz = z - ghost.pose().z(), distance = Math.hypot(dx, dz);
            if (distance <= .16) return tick;
            ghost.step((int)Math.round(100 * dx / distance), (int)Math.round(100 * dz / distance), ++tick);
        }
        throw new IllegalArgumentException("The ghost did not reach its supported approach waypoint");
    }

    private static Vec grounded(HouseMap map, double x, double z, boolean crouch) {
        var support = map.nativeInvestigation().physics().support(x, z, 0, .45);
        if (support == null) return null;
        var feet = new Vec(x, support.y(), z);
        return HunterPosture.fits(map, feet, crouch) ? feet : null;
    }

    private static void captureComparisons(HouseMap parent, HouseMap fitted, Path out) throws Exception {
        for (var view : List.of(new View("northwest-join", 16.2, 19.25, 12.6, 17.5, false, false),
                new View("northwest-join-lamp", 14.6, 18.85, 12.1, 18.55, true, true),
                new View("northeast-join", 49.4, 20.9, 52.2, 17.7, false, false),
                new View("northeast-join-lamp", 50.65, 18.95, 52.15, 17.7, true, true))) {
            capture(parent, out.resolve(view.name() + "-before.png"), view);
            capture(fitted, out.resolve(view.name() + "-fitted.png"), view);
        }
    }

    private static void capture(HouseMap map, Path output, View view) throws Exception {
        var feet = grounded(map, view.x(), view.z(), view.crouch());
        check(feet != null && map.roomAt(feet.x(), feet.y(), feet.z()) == OUTDOORS, "Camera lost supported walk " + view);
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
        check(ImageIO.write(renderer.image(), "png", output.toFile()), "Could not render " + output);
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
