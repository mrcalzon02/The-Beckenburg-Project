package org.beckenburg;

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

/** Reviews the north walk and service return against the signed Eight Pines east verge. */
final class EightPinesNorthRidgeReview {
    private static final HouseMap.Site SITE = HouseMap.Site.PINES;
    private static final String PROPERTY = "beckenburg.review.eightPinesNorthRidge";
    private static final String RESOURCE = "/org/beckenburg/sites/wld-16/north-ridge/";
    private static final String STEM = "motor-lodge-north-ridge";
    private static final String PARENT_REVISION = "2d8dcfc726ae90a52febf8ac79c7f5b7b190d7f84b98c3555ffe07404a836e17-9397893568f4d284";
    private static final String PARENT_COLLISION = "133272714c9449d343298f56dc4abd43b9a32db81750585e2c9b15c385bd0e1b";
    private static final double RADIUS = .22;
    private static final double[] NORTH_STATIONS = {14.5, 16, 19, 22, 26, 30, 34, 37.5, 39.25, 42, 46, 50, 51.6};
    private static final boolean[] POSTURES = {false, true};

    private record Lane(double x, double z, double dx, double dz) {}
    private record Walk(Vec end, int room, double rejection, String blocker, String sight) {}
    private record Jump(Vec end, double northmost, int room, boolean landed) {}
    private record Width(double north, double south) { double traversable() { return south - north; } }
    private record View(String title, double x, double z, double tx, double tz, boolean crouch, boolean lamp, boolean daylight) {}

    public static void main(String[] args) throws Exception {
        if (args.length != 3 || !List.of("--isolated", "--packaged").contains(args[1])) {
            throw new IllegalArgumentException("EightPinesNorthRidgeReview <output> --isolated|--packaged <signed-packet>");
        }
        var output = Files.createDirectories(Path.of(args[0]));
        var packet = Path.of(args[2]);
        var parent = parent();
        HouseMap fitted;
        if (args[1].equals("--packaged")) {
            verifyResources(packet, RESOURCE, true);
            check(new HouseMap(SITE).nativeInvestigation() == parent.nativeInvestigation(),
                    "The staged ridge changed ordinary Eight Pines selection");
            System.setProperty(PROPERTY, "true");
            fitted = new HouseMap(SITE);
            check(HouseMap.forNetworkRevision(SITE, fitted.level().revision()).nativeInvestigation() == fitted.nativeInvestigation(),
                    "The named north ridge did not serve its own native scene");
            try {
                HouseMap.forNetworkRevision(SITE, parent.level().revision());
                throw new AssertionError("The named ridge accepted the ordinary east-verge network revision");
            } catch (IllegalArgumentException expected) {
                check(expected.getMessage().equals("incompatible level revision"), "Unexpected network revision error " + expected);
            }
            System.setProperty(PinesNativeLevel.EAST_VERGE_PROPERTY, "true");
            check(new HouseMap(SITE).nativeInvestigation() == fitted.nativeInvestigation(),
                    "The eastern review took precedence over the cumulative north ridge");
            System.clearProperty(PinesNativeLevel.EAST_VERGE_PROPERTY);
        } else {
            verifyResources(packet, "/", false);
            var source = SurveyedNativeLevel.load("wld-16", STEM, "pines", "domestic", "/");
            fitted = new HouseMap(SITE, source.level(), null, source.scene());
        }
        var hash = Files.readAllLines(packet.resolve("source-hashes.tsv")).stream()
                .filter(line -> line.startsWith(STEM + ".hcs2\t"))
                .findFirst().orElseThrow().split("\t")[1];
        check(fitted.nativeInvestigation().physics().sha256().equals(hash), "The native ridge used the wrong collision source");
        check(!parent.level().revision().equals(fitted.level().revision()), "The fitted ridge retained its parent's revision");
        verifyMapAuthority(parent, fitted);

        var findings = new ArrayList<String>();
        int walks = reviewWalks(parent, fitted, output, findings);
        int jumps = reviewJumps(parent, fitted, output, findings);
        int routes = verifyRoutes(parent, fitted, packet.resolve("runtime-input.tsv"));
        verifyPreservedEdges(parent, fitted);
        var width = verifyCorridor(parent, fitted, output);
        verifySpectralApproach(parent, fitted);
        reviewAdjacentEdges(parent, fitted, output);
        captureComparisons(parent, fitted, output);

        System.out.println("PINES " + parent.level().revision() + " -> " + fitted.level().revision());
        System.out.println("COLLISION " + PARENT_COLLISION + " -> " + hash);
        System.out.println("NORTH walks=" + walks + " paired jumps=" + jumps + " retained posture samples=" + routes
                + " failures=" + findings.size());
        System.out.printf(Locale.ROOT, "CORRIDOR minimum supported capsule-centre span %.3f m standing and %.3f m crouched%n",
                width[0], width[1]);
        for (var finding : findings) System.err.println(finding);
        check(findings.isEmpty(), "The north ridge failed movement or optical controls");
    }

    private static HouseMap parent() {
        System.clearProperty(PROPERTY);
        System.clearProperty(PinesNativeLevel.ROADHEAD_PROPERTY);
        System.clearProperty(PinesNativeLevel.LAUNDRY_PROPERTY);
        System.clearProperty(PinesNativeLevel.BASELINE_PROPERTY);
        System.setProperty(PinesNativeLevel.EAST_VERGE_PROPERTY, "true");
        var parent = new HouseMap(SITE);
        System.clearProperty(PinesNativeLevel.EAST_VERGE_PROPERTY);
        check(parent.level().revision().equals(PARENT_REVISION)
                        && parent.nativeInvestigation().physics().sha256().equals(PARENT_COLLISION),
                "The reference is not the signed east verge");
        return parent;
    }

    private static void verifyResources(Path packet, String resourceDirectory, boolean packaged) throws Exception {
        for (String name : List.of(STEM + ".glb", STEM + ".hcs2", "runtime-input.tsv", "door-schedule.tsv", "source-hashes.tsv")) {
            var member = PinesNativeLevel.class.getResource(resourceDirectory + name);
            check(member != null && (!packaged || member.getProtocol().equals("jar")),
                    "Missing north ridge resource " + name + (packaged ? " in the game archive" : "; add the packet to the classpath"));
            try (var stream = member.openStream()) {
                check(Arrays.equals(stream.readAllBytes(), Files.readAllBytes(packet.resolve(name))),
                        "North ridge resource differs from signed file " + name);
            }
        }
    }

    private static void verifyMapAuthority(HouseMap parent, HouseMap fitted) {
        var before = parent.level();
        var after = fitted.level();
        check(parent.valid() && fitted.valid() && RitualSites.valid(parent) && RitualSites.valid(fitted)
                        && before.rooms().equals(after.rooms()) && before.portals().equals(after.portals())
                        && before.sockets().equals(after.sockets()) && before.dock().equals(after.dock())
                        && before.sounds().equals(after.sounds()) && before.water().equals(after.water())
                        && parent.nativeInvestigation().spaces().equals(fitted.nativeInvestigation().spaces())
                        && parent.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec).toList()
                        .equals(fitted.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec).toList()),
                "The north ridge changed room, door, service, rite or van authority");
    }

    private static int reviewWalks(HouseMap parent, HouseMap fitted, Path output, List<String> findings) throws Exception {
        var rows = new ArrayList<>(List.of("station_x\tstart_z\tcrouch\tparent_end_z\tparent_room\tparent_blocker\tparent_sight"
                + "\tfitted_end_z\tfitted_y\tfitted_room\tfitted_blocker\tfitted_sight"));
        for (double x : NORTH_STATIONS) for (boolean crouch : POSTURES) {
            var lane = new Lane(x, 18.5, 0, -1);
            var before = walk(parent, lane, crouch);
            var after = walk(fitted, lane, crouch);
            rows.add(String.format(Locale.ROOT, "%.2f\t%.2f\t%b\t%.5f\t%d\t%s\t%s\t%.5f\t%.5f\t%d\t%s\t%s",
                    x, lane.z(), crouch, before.end().z(), before.room(), before.blocker(), before.sight(),
                    after.end().z(), after.end().y(), after.room(), after.blocker(), after.sight()));
            if (after.room() != 12 || after.end().z() < 17 || !terrain(after.blocker()) || !terrain(after.sight())) {
                findings.add("North walk X" + x + " crouch=" + crouch + " " + before + " -> " + after);
            }
        }
        Files.write(output.resolve("north-walks.tsv"), rows);
        return rows.size() - 1;
    }

    private static int reviewJumps(HouseMap parent, HouseMap fitted, Path output, List<String> findings) throws Exception {
        var rows = new ArrayList<>(List.of("start_x\tstart_z\tangle\tspeed\traw\tparent_min_z\tparent_end_z\tparent_room\tparent_landed"
                + "\tfitted_min_z\tfitted_end_x\tfitted_end_y\tfitted_end_z\tfitted_room\tfitted_landed"));
        for (double x : NORTH_STATIONS) for (double z : new double[]{18, 18.25, 18.5, 19.0}) {
            if (x >= 39.25 && x <= 46 && z > 18.5) continue;
            for (double angle : new double[]{-.42, -.2, 0, .2, .42}) {
                // Angled jumps at each end point back along the inspected ridge.
                if ((x < 16 && angle < 0) || (x > 49 && angle > 0)) continue;
                for (double speed : new double[]{3.1, 4.65}) for (boolean raw : POSTURES) {
                    var lane = new Lane(x, z, Math.sin(angle), -Math.cos(angle));
                    var before = jump(parent, lane, speed, raw);
                    var after = jump(fitted, lane, speed, raw);
                    if (before == null || after == null) {
                        findings.add("Lost jump launch at " + lane + " parent=" + before + " fitted=" + after);
                        continue;
                    }
                    rows.add(String.format(Locale.ROOT, "%.2f\t%.2f\t%.3f\t%.2f\t%b\t%.5f\t%.5f\t%d\t%b"
                                    + "\t%.5f\t%.5f\t%.5f\t%.5f\t%d\t%b",
                            x, z, angle, speed, raw, before.northmost(), before.end().z(), before.room(), before.landed(),
                            after.northmost(), after.end().x(), after.end().y(), after.end().z(), after.room(), after.landed()));
                    if (!after.landed() || after.room() != 12 || after.northmost() < 17) {
                        findings.add("North jump " + lane + " speed=" + speed + " raw=" + raw + " " + before + " -> " + after);
                    }
                }
            }
        }
        Files.write(output.resolve("north-jumps.tsv"), rows);
        var sprint = new Lane(26, 18.5, 0, -1);
        var before = jump(parent, sprint, 4.65, false);
        var after = jump(fitted, sprint, 4.65, false);
        check(before != null && before.landed() && before.room() < 0 && before.end().z() < 16,
                "Failed to reproduce the original north sprint escape");
        System.out.println("CONTROL north sprint " + before + " -> " + after);
        return rows.size() - 1;
    }

    private static int verifyRoutes(HouseMap parent, HouseMap fitted, Path layout) throws Exception {
        var routes = new LinkedHashMap<String, List<Vec>>();
        for (String line : Files.readAllLines(layout)) {
            String[] cell = line.split("\t");
            if (cell[0].equals("POINT")) routes.computeIfAbsent(cell[1], key -> new ArrayList<>())
                    .add(new Vec(Double.parseDouble(cell[2]), Double.parseDouble(cell[3]), Double.parseDouble(cell[4])));
        }
        check(routes.size() == 22, "The fitted packet lost authored routes");
        int samples = 0;
        for (var route : routes.entrySet()) for (int i = 1; i < route.getValue().size(); i++) {
            var a = route.getValue().get(i - 1);
            var b = route.getValue().get(i);
            int steps = (int)Math.ceil(Math.hypot(a.x() - b.x(), a.z() - b.z()) / .125);
            for (int step = 0; step <= steps; step++) for (boolean crouch : POSTURES) {
                double t = step / (double)steps;
                double x = a.x() + (b.x() - a.x()) * t;
                double z = a.z() + (b.z() - a.z()) * t;
                double height = HunterPosture.height(crouch);
                check(parent.traversable(x, a.y(), z, height) == fitted.traversable(x, a.y(), z, height),
                        "Changed route " + route.getKey() + " at " + x + ", " + z);
                samples++;
            }
        }
        check(samples == 4518, "Unexpected inherited route sample count " + samples);
        for (boolean crouch : POSTURES) {
            verifyNorthRoute(fitted, 26, 50, crouch);
            verifyNorthRoute(fitted, 50, 26, crouch);
        }
        return samples;
    }

    private static void verifyNorthRoute(HouseMap map, double from, double to, boolean crouch) {
        var feet = grounded(map, from, 18, crouch);
        check(feet != null, "Lost supported north service route start");
        int steps = 240;
        for (int step = 1; step <= steps; step++) {
            double x = from + (to - from) * step / steps;
            feet = map.resolveMove(feet, x, 18, HunterPosture.height(crouch));
            check(feet != null && map.roomAt(feet.x(), feet.y(), feet.z()) == 12,
                    "Blocked north service route at X" + x + " crouch=" + crouch);
        }
    }

    private static void verifyPreservedEdges(HouseMap parent, HouseMap fitted) {
        for (boolean crouch : POSTURES) {
            for (double z : new double[]{23.5, 29.5, 37, 43, 48.5, 53.5}) {
                var lane = new Lane(54.05, z, 1, 0);
                check(walk(parent, lane, crouch).equals(walk(fitted, lane, crouch)), "Changed fitted east verge at Z" + z);
            }
            for (double x : new double[]{22, 29, 31}) {
                var lane = new Lane(x, 70.8, 0, 1);
                check(walk(parent, lane, crouch).equals(walk(fitted, lane, crouch)), "Changed fitted south roadhead at X" + x);
            }
        }
    }

    private static double[] verifyCorridor(HouseMap parent, HouseMap fitted, Path output) throws Exception {
        var rows = new ArrayList<>(List.of("station_x\tcrouch\tparent_north_z\tparent_south_z\tparent_span_m"
                + "\tfitted_north_z\tfitted_south_z\tfitted_span_m"));
        double[] minimum = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
        for (double x : NORTH_STATIONS) for (boolean crouch : POSTURES) {
            var before = corridor(parent, x, crouch);
            var after = corridor(fitted, x, crouch);
            int posture = crouch ? 1 : 0;
            minimum[posture] = Math.min(minimum[posture], after.traversable());
            rows.add(String.format(Locale.ROOT, "%.2f\t%b\t%.3f\t%.3f\t%.3f\t%.3f\t%.3f\t%.3f",
                    x, crouch, before.north(), before.south(), before.traversable(),
                    after.north(), after.south(), after.traversable()));
        }
        Files.write(output.resolve("north-corridor-width.tsv"), rows);
        check(minimum[0] >= 1.8 && minimum[1] >= 1.8, "North corridor pinched below 1.8 m of supported capsule-centre travel");
        return minimum;
    }

    private static Width corridor(HouseMap map, double x, boolean crouch) {
        var center = grounded(map, x, 18, crouch);
        check(center != null, "North corridor width needs supported Z18 at X" + x);
        return new Width(corridorEnd(map, center, 17, crouch), corridorEnd(map, center, 20, crouch));
    }

    private static double corridorEnd(HouseMap map, Vec from, double limit, boolean crouch) {
        var feet = from;
        int steps = (int)(Math.abs(limit - from.z()) / .025);
        for (int step = 1; step <= steps; step++) {
            double target = from.z() + (limit - from.z()) * step / steps;
            var next = map.resolveMove(feet, from.x(), target, HunterPosture.height(crouch));
            if (next == null || map.roomAt(next.x(), next.y(), next.z()) != 12) break;
            feet = next;
        }
        return feet.z();
    }

    private static void verifySpectralApproach(HouseMap parent, HouseMap fitted) {
        var before = northGhost(parent);
        var after = northGhost(fitted);
        check(after.z() >= 17 && after.z() < 18.2 && after.room() == 12,
                "The host-owned ghost lost its north approach " + after);
        System.out.println("SPECTRAL northern endpoints " + before + " -> " + after);
    }

    private static LanGhostSpatial.Pose northGhost(HouseMap map) {
        var ghost = new LanGhostSpatial(map, 12);
        for (int tick = 1; tick <= 75; tick++) {
            try {
                ghost.step(0, -100, tick);
            } catch (IllegalArgumentException blocked) {
                check(blocked.getMessage().equals("spectral room boundary; use DRIFT"), "Unexpected spectral rejection " + blocked);
                return ghost.pose();
            }
        }
        throw new AssertionError("The spectral approach left the inspected north corridor");
    }

    private static void reviewAdjacentEdges(HouseMap parent, HouseMap fitted, Path output) throws Exception {
        var rows = new ArrayList<>(List.of("edge\tcrouch\tparent_end_x\tparent_end_z\tparent_room\tparent_sight"
                + "\tfitted_end_x\tfitted_end_z\tfitted_room\tfitted_blocker\tfitted_sight"
                + "\tparent_sprint_room\tfitted_sprint_room"));
        var lanes = new LinkedHashMap<String, Lane>();
        lanes.put("northwalk-west", new Lane(14.6, 18.85, -1, 0));
        lanes.put("northwest-diagonal", new Lane(14.5, 18.5, -.70710678, -.70710678));
        lanes.put("northeast-diagonal", new Lane(51.5, 18.5, .70710678, -.70710678));
        lanes.put("arrival-west", new Lane(19.5, 57.5, -1, 0));
        for (var entry : lanes.entrySet()) for (boolean crouch : POSTURES) {
            var lane = entry.getValue();
            var before = walk(parent, lane, crouch);
            var after = walk(fitted, lane, crouch);
            var priorJump = jump(parent, lane, 4.65, false);
            var fittedJump = jump(fitted, lane, 4.65, false);
            rows.add(String.format(Locale.ROOT, "%s\t%b\t%.4f\t%.4f\t%d\t%s\t%.4f\t%.4f\t%d\t%s\t%s\t%s\t%s",
                    entry.getKey(), crouch, before.end().x(), before.end().z(), before.room(), before.sight(),
                    after.end().x(), after.end().z(), after.room(), after.blocker(), after.sight(),
                    priorJump == null ? "UNAVAILABLE" : priorJump.room(), fittedJump == null ? "UNAVAILABLE" : fittedJump.room()));
        }
        Files.write(output.resolve("adjacent-edges.tsv"), rows);
    }

    private static Walk walk(HouseMap map, Lane lane, boolean crouch) {
        var shape = map.nativeInvestigation().physics();
        var start = grounded(map, lane.x(), lane.z(), crouch);
        check(start != null, "Unsupported walking control at " + lane + " crouch=" + crouch);
        var feet = start;
        double height = HunterPosture.height(crouch);
        String blocker = "NONE";
        double rejection = Double.NaN;
        for (double d = .075; d <= 22; d += .075) {
            var next = map.resolveMove(feet, lane.x() + lane.dx() * d, lane.z() + lane.dz() * d, height);
            if (next != null) {
                feet = next;
                continue;
            }
            rejection = d;
            for (double offset = 0; offset <= .30; offset += .05) {
                double reach = d + offset;
                var blocked = shape.diagnosticBodyBlockers(
                        new Vec(lane.x() + lane.dx() * reach, feet.y(), lane.z() + lane.dz() * reach), height, RADIUS);
                if (blocked.isEmpty()) continue;
                blocker = String.join(",", blocked);
                break;
            }
            break;
        }
        double y = start.y() + HunterPosture.eye(crouch);
        var hit = shape.firstOpticalHit(new Vec(start.x(), y, start.z()),
                new Vec(start.x() + lane.dx() * 20, y, start.z() + lane.dz() * 20));
        String sight = hit == null ? "NONE" : hit.component() + "@" + String.format(Locale.ROOT, "%.4f", hit.fraction() * 20);
        return new Walk(feet, map.roomAt(feet.x(), feet.y(), feet.z()), rejection, blocker, sight);
    }

    private static Jump jump(HouseMap map, Lane lane, double speed, boolean raw) {
        var start = grounded(map, lane.x(), lane.z(), false);
        if (start == null) return null;
        var shape = map.nativeInvestigation().physics();
        var collision = new DefaultPlayerMotion.Collision() {
            public boolean clear(double x, double y, double z, double height) {
                return raw ? !shape.bodyBlocked(new Vec(x, y, z), height, RADIUS) : map.airborneClear(x, y, z, height);
            }
            public double landing(double x, double z, double from, double to) { return map.jumpLanding(x, z, from, to); }
        };
        var physics = new DefaultPlayerMotion();
        double height = HunterPosture.CROUCH_HEIGHT;
        if (!collision.clear(start.x(), start.y() + DefaultPlayerMotion.TUCK, start.z(), height)) return null;
        physics.jump(start.x(), start.y(), start.z(), lane.dx() * speed, lane.dz() * speed, height, collision);
        if (!physics.airborne()) return null;
        double northmost = start.z();
        for (int tick = 0; tick < 25 && physics.active(); tick++) {
            physics.advance(.1, height, collision);
            northmost = Math.min(northmost, physics.z());
        }
        var end = new Vec(physics.x(), physics.y(), physics.z());
        return new Jump(end, northmost, map.roomAt(end.x(), end.y(), end.z()), !physics.airborne());
    }

    private static Vec grounded(HouseMap map, double x, double z, boolean crouch) {
        var support = map.nativeInvestigation().physics().support(x, z, 0, .45);
        if (support == null) return null;
        var feet = new Vec(x, support.y(), z);
        return HunterPosture.fits(map, feet, crouch) ? feet : null;
    }

    private static void captureComparisons(HouseMap parent, HouseMap fitted, Path output) throws Exception {
        for (var view : List.of(new View("north-court", 26, 24, 26, 13, false, false, false),
                new View("northwalk-oblique", 27, 26.5, 17, 17.5, false, false, true),
                new View("northwalk-standing", 26, 18.5, 26, 12, false, false, false),
                new View("northwalk-crouched", 26, 18.5, 26, 12, true, false, false),
                new View("northwest-return", 14.5, 18.5, 8, 14, false, false, false),
                new View("northeast-return", 50, 18.5, 53, 12, false, false, false),
                new View("north-bank-lamp", 34, 18.5, 34, 15, false, true, false))) {
            capture(parent, output.resolve(view.title() + "-before.png"), view);
            capture(fitted, output.resolve(view.title() + "-fitted.png"), view);
        }
    }

    private static void capture(HouseMap map, Path path, View view) throws Exception {
        var feet = grounded(map, view.x(), view.z(), view.crouch());
        check(feet != null && map.roomAt(feet.x(), feet.y(), feet.z()) == 12, "Camera lacks supported walking space " + view);
        var renderer = new SceneRenderer();
        renderer.setRenderSize(880, 580);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.x = feet.x();
        renderer.z = feet.z();
        renderer.eyeHeight = feet.y() + HunterPosture.eye(view.crouch());
        renderer.yaw = Math.atan2(view.tx() - feet.x(), view.tz() - feet.z());
        renderer.pitch = Math.atan2(1.2 - renderer.eyeHeight, Math.hypot(view.tx() - feet.x(), view.tz() - feet.z()));
        renderer.environmentLight = 1.45;
        if (view.daylight()) renderer.weatherModule().setTimeOfDay(.52);
        renderer.lamp = view.lamp();
        renderer.lampIntensity = .91;
        renderer.drawNetwork(map, List.of(), -1, 0);
        check(ImageIO.write(renderer.image(), "png", path.toFile()), "Could not render " + path);
    }

    private static boolean terrain(String hit) {
        return hit.startsWith("terrain-site:");
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
