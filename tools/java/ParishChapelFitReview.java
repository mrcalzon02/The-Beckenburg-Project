package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

/** Compares the retained vestry package and the cumulative chapel fit. */
final class ParishChapelFitReview {
    private static final String FURNISHING = "Parish chapel fit ";
    private static final String OLD_PEW = "357:level_blockout_pew.001";
    private static final String CHANCEL_ALTAR = "358:level_blockout_stone_altar.001";
    private static final String VESTRY = "beckenburg.review.parishVestryFit";
    private static final String CHAPEL = "beckenburg.review.parishChapelFit";
    private static final String MODEL = "parish-chapel-fit.glb";
    private static final String PHYSICS = "parish-chapel-fit.hcs2";
    private static final Set<Integer> DOORS = Set.of(1503, 1508);

    public static void main(String[] args) throws Exception {
        if (args.length < 2 || args.length > 3 || args.length == 3 && !args[2].equals("--packaged"))
            throw new IllegalArgumentException("ParishChapelFitReview <packet> <output> [--packaged]");
        boolean packaged = args.length == 3;
        Path packet = Path.of(args[0]);
        Path output = Files.createDirectories(Path.of(args[1]));
        var hashes = identities(packet);
        System.clearProperty(ParishNativeLevel.REVIEW_PROPERTY);
        System.clearProperty(CHAPEL);
        System.clearProperty(VESTRY);
        var legacy = packaged ? new HouseMap(HouseMap.Site.CHURCH) : null;
        System.setProperty(VESTRY, "true");
        var baseline = new HouseMap(HouseMap.Site.CHURCH);
        var original = baseline.nativeInvestigation();
        require(original != null && baseline.valid(), "Missing original named vestry fit");
        var fitted = packaged ? selectPackaged(baseline, legacy, output, hashes.get(PHYSICS)) : load(packet, hashes, baseline);
        var scene = fitted.nativeInvestigation();
        require(fitted.valid() && RitualSites.valid(fitted) && original.spaces().equals(scene.spaces()),
            "Chapel fit changed searchable rooms, vaults or rites");
        require(scene.physics().componentCount() == original.physics().componentCount() + 4,
            "Expected one replacement and four additional native components");
        var rows = new ArrayList<>(List.of("check\tresult", "baseline_revision\t" + baseline.level().revision(),
            "fitted_scene_revision\t" + scene.revision(), "collision_sha256\t" + scene.physics().sha256()));
        if (packaged) {
            rows.add("standard_fitted_revision\t" + fitted.level().revision());
            pass(rows, "packaged_dispatch", "Exact chapel property selects a distinct native archive revision, and saved and default sources stay available");
        }

        checkDoors(baseline);
        checkDoors(fitted);
        pass(rows, "doors", "The chapel garden and crypt leaves pass their sweep and closed/open state checks");
        routes(packet, baseline, fitted, rows);
        orientations(original.physics(), scene.physics());
        pass(rows, "fitted_fronts", "The reversed nave pew was replaced, three pews face north, the chapel altar faces south, and the votive rows face the aisle");
        collisionControls(baseline, fitted);
        pass(rows, "furniture_collision", "Pew, altar and votive fixtures physically occupy their installed space and stop swept equipment");
        for (var spot : List.of(new Seat(24, 16.70, new Vec(20.392, 1.52, 6.75), CHANCEL_ALTAR),
                new Seat(32.35, 17.05, new Vec(32.35, 1.52, 15), FURNISHING + "altar 01"),
                new Seat(32.35, 18.30, new Vec(32.35, 1.52, 15), FURNISHING + "altar 01"))) {
            checkSight(scene.physics(), spot);
        }
        pass(rows, "altar_sight", "All nine sampled seating positions see their actual altar at both seated and standing eye height");

        for (var map : List.of(baseline, fitted)) {
            String label = map == baseline ? "original" : "fitted";
            capture(map, new Vec(22, 0, 22.5), new Vec(23.15, 1.25, 14), output.resolve("nave-" + label + ".png"));
            capture(map, new Vec(30.3, 0, 22.3), new Vec(32.35, 1, 15.5), output.resolve("chapel-" + label + ".png"));
            capture(map, new Vec(31.25, 0, 21.9), new Vec(32.83, .91, 23.8), output.resolve("votive-" + label + ".png"));
        }
        pass(rows, "matched_views", "Three pairs share supported player feet, gaze and inspection lighting");
        Files.write(output.resolve("chapel-fit.tsv"), rows);
    }

    private static HashMap<String, String> identities(Path packet) throws Exception {
        var hashes = new HashMap<String, String>();
        for (var line : Files.readAllLines(packet.resolve("source-hashes.tsv"))) {
            var value = line.split("\t");
            require(value.length == 2 && hashes.putIfAbsent(value[0], value[1]) == null, "Invalid chapel manifest");
        }
        return hashes;
    }

    private static HouseMap selectPackaged(HouseMap baseline, HouseMap legacy, Path output, String hash) throws Exception {
        require(!legacy.nativeSite() && legacy.valid(), "Default Parish map lost its original source");
        var site = HouseMap.Site.CHURCH;
        System.clearProperty(VESTRY);
        System.setProperty(ParishNativeLevel.REVIEW_PROPERTY, "true");
        var originalNamed = new HouseMap(site);
        require(originalNamed.nativeSite() && !originalNamed.level().revision().equals(baseline.level().revision()),
            "Original named Parish and the signed vestry must remain separately selectable");
        System.clearProperty(ParishNativeLevel.REVIEW_PROPERTY);
        System.setProperty(CHAPEL, "true");
        var fitted = new HouseMap(site);
        require(fitted.nativeSite() && fitted.nativeInvestigation().physics().sha256().equals(hash)
                && !fitted.level().revision().equals(baseline.level().revision()), "Chapel property did not select the measured fitted package");
        require(HouseMap.forNetworkRevision(site, fitted.level().revision()).nativeInvestigation() == fitted.nativeInvestigation(),
            "Fitted network revision did not select the packaged chapel");
        boolean rejected = false;
        try {
            HouseMap.forNetworkRevision(site, baseline.level().revision());
        } catch (IllegalArgumentException incompatible) {
            rejected = true;
        }
        require(rejected, "Fitted network revision accepted its prior vestry scene");
        String originalHome = System.getProperty("user.home");
        try {
            System.setProperty("user.home", Files.createDirectories(output.resolve("saved-parish-home")).toString());
            new LevelAuthoringSession(site).save();
            var saved = new HouseMap(site);
            require(!saved.nativeSite() && saved.level().rooms().equals(legacy.level().rooms()),
                "Fitted review superseded a saved legacy scene");
        } finally {
            System.setProperty("user.home", originalHome);
        }
        return fitted;
    }

    private static HouseMap load(Path packet, HashMap<String, String> hashes, HouseMap baseline) throws Exception {
        var steps = new HashSet<String>();
        try (var schedule = ParishChapelFitReview.class.getResourceAsStream("/org/beckenburg/sites/church/runtime-input.tsv")) {
            require(schedule != null, "Missing retained Parish schedule");
            for (var row : WharfNativeLevel.rows(schedule)) if (row[0].equals("STEP")) steps.add(row[1]);
        }
        var original = baseline.nativeInvestigation();
        try (var glb = Files.newInputStream(packet.resolve(MODEL)); var hcs = Files.newInputStream(packet.resolve(PHYSICS))) {
            var fitted = NativeInvestigationScene.read(glb, hashes.get(MODEL), hcs, hashes.get(PHYSICS), steps,
                original.spaces(), original.doors().stream().map(NativeInvestigationDoor::spec).toList());
            return new HouseMap(HouseMap.Site.CHURCH, baseline.level(), null, fitted);
        }
    }

    private static void checkDoors(HouseMap map) {
        var found = new HashSet<Integer>();
        for (var door : map.nativeInvestigation().doors()) {
            var frame = door.spec();
            int id = frame.portal().id();
            if (!DOORS.contains(id)) continue;
            found.add(id);
            require(NativeSchoolInteriorReview.sweep(map.nativeInvestigation().physics(), frame), "Blocked chapel door sweep " + id);
            NativeSchoolInteriorReview.audit(map, frame, false);
            map.toggleDoor(id, System.nanoTime() - 2_000_000_000L);
            NativeSchoolInteriorReview.audit(map, frame, true);
        }
        require(found.equals(DOORS), "Missing a chapel transition door");
    }

    private static void routes(Path packet, HouseMap baseline, HouseMap fitted, List<String> rows) throws Exception {
        int measured = 0;
        int access = 0;
        for (var line : Files.readAllLines(packet.resolve("routes.tsv"))) {
            var row = line.split("\t");
            var route = new ArrayList<Vec>();
            for (int i = 1; i < row.length; i += 3) route.add(new Vec(Double.parseDouble(row[i]),
                Double.parseDouble(row[i+1]), Double.parseDouble(row[i+2])));
            var reverse = new ArrayList<>(route);
            Collections.reverse(reverse);
            boolean original = row[0].startsWith("L");
            for (var map : original ? List.of(baseline, fitted) : List.of(fitted)) {
                for (double height : new double[]{HunterPosture.STANDING_HEIGHT, HunterPosture.CROUCH_HEIGHT}) {
                    sweep(map, route, height, row[0]);
                    sweep(map, reverse, height, row[0] + " return");
                }
            }
            if (original) measured++; else access++;
        }
        require(measured == 8 && access == 7, "Route coverage changed");
        pass(rows, "route_access", "Eight signed approaches and seven aisle and furniture access paths pass both directions and postures");
    }

    private static void sweep(HouseMap map, List<Vec> route, double height, String label) {
        var start = route.get(0);
        var support = map.supportNear(start.x(), start.z(), start.y());
        require(support != null, "Unfounded start at " + start + " for " + label);
        var feet = new Vec(start.x(), support, start.z());
        require(map.traversable(feet.x(), feet.y(), feet.z(), height), "Blocked start for " + label);
        for (var dest : route.subList(1, route.size())) {
            var origin = feet;
            int steps = Math.max(1, (int)Math.ceil(Math.hypot(dest.x() - origin.x(), dest.z() - origin.z()) / .05));
            for (int i = 1; i <= steps; i++) {
                double t = (double)i / steps;
                var next = map.resolveMove(feet, origin.x() + (dest.x() - origin.x()) * t,
                    origin.z() + (dest.z() - origin.z()) * t, height);
                require(next != null && map.roomAt(next.x(), next.y(), next.z()) >= 0,
                    "Blocked or unowned " + label + " near " + feet + " to " + dest);
                feet = next;
            }
        }
    }

    private static void orientations(AuthoredSitePhysics old, AuthoredSitePhysics fitted) {
        var inherited = vertices(old, OLD_PEW);
        double centre = coordinate(inherited, false).getAverage();
        require(inherited.stream().filter(p -> p.y() > 1.2).mapToDouble(Vec::z).max().orElseThrow() < centre - .1,
            "Original nave pew reversal no longer reproduces");
        require(vertices(fitted, OLD_PEW).isEmpty(), "Reversed pew survived its replacement");
        for (String name : List.of("nave chancel pew", "north pew", "south pew")) {
            var mesh = vertices(fitted, FURNISHING + name + " 01");
            var z = coordinate(mesh, false);
            require(mesh.stream().filter(p -> p.y() > 1.2).mapToDouble(Vec::z).min().orElseThrow()
                    > (z.getMin() + z.getMax()) / 2 + .15,
                "Pew backrest faces the actual altar " + name);
        }
        var altar = vertices(fitted, FURNISHING + "altar 01");
        require(altar.stream().filter(p -> p.y() > 1.6).mapToDouble(Vec::z).min().orElseThrow() > 15,
            "Altar accents are on the wall side");
        var votive = vertices(fitted, FURNISHING + "votive stand 01");
        var x = coordinate(votive, true);
        require(votive.stream().filter(p -> p.y() > 1.24).mapToDouble(Vec::x).average().orElseThrow()
                < (x.getMin() + x.getMax()) / 2 - .012, "Votive candle rows face away from the working aisle");
    }

    private static java.util.DoubleSummaryStatistics coordinate(List<Vec> mesh, boolean x) {
        return mesh.stream().mapToDouble(x ? Vec::x : Vec::z).summaryStatistics();
    }

    private static List<Vec> vertices(AuthoredSitePhysics physics, String name) {
        var found = new ArrayList<Vec>();
        for (int i = 0; i < physics.triangleCount(); i++) {
            var face = physics.triangle(i);
            if (physics.componentName(face.component()).equals(name)) found.addAll(List.of(face.a(), face.b(), face.c()));
        }
        return found;
    }

    private record Seat(double x, double z, Vec focus, String name) {}

    private static void checkSight(AuthoredSitePhysics physics, Seat seat) {
        for (double across : new double[]{-.50, 0, .50}) {
            for (double eyes : new double[]{1.25, HunterPosture.STANDING_EYE}) {
                var from = new Vec(seat.x() + across, eyes, seat.z() - .03);
                var hit = physics.firstOpticalHit(from, seat.focus());
                require(hit != null && hit.component().equals(seat.name()), "Altar not visible from " + from + " " + hit);
            }
        }
    }

    private record Crossing(Vec from, Vec to, double objectHeight) {}

    private static void collisionControls(HouseMap original, HouseMap fitted) {
        for (var control : List.of(
                new Crossing(new Vec(24, 0, 16.05), new Vec(24, 0, 17.15), .98),
                new Crossing(new Vec(32.35, 0, 16), new Vec(32.35, 0, 15), .96),
                new Crossing(new Vec(31.85, 0, 23.8), new Vec(33.20, 0, 23.8), .82))) {
            var a = control.from();
            var b = control.to();
            double height = control.objectHeight();
            require(original.resolveMove(a, b.x(), b.z()) != null && fitted.resolveMove(a, b.x(), b.z()) == null,
                "New chapel furnishing does not stop a crossing body from " + a);
            require(original.clearObjectPath(a.x(), height, a.z(), b.x(), height, b.z(), .035, .035)
                    && !fitted.clearObjectPath(a.x(), height, a.z(), b.x(), height, b.z(), .035, .035),
                "New chapel furnishing does not stop swept equipment from " + a);
        }
    }

    private static void capture(HouseMap map, Vec eye, Vec look, Path target) throws Exception {
        require(map.traversable(eye.x(), eye.y(), eye.z()), "Unsupported camera stance " + eye);
        var renderer = new SceneRenderer();
        renderer.setRenderSize(880, 580);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.x = eye.x();
        renderer.z = eye.z();
        renderer.eyeHeight = eye.y() + HunterPosture.STANDING_EYE;
        renderer.yaw = Math.atan2(look.x() - eye.x(), look.z() - eye.z());
        renderer.pitch = Math.atan2(look.y() - renderer.eyeHeight, Math.hypot(look.x() - eye.x(), look.z() - eye.z()));
        renderer.environmentLight = 1.35;
        renderer.lamp = true;
        renderer.setLampHardware(EquipmentTiers.Tier.III, false);
        renderer.drawNetwork(map, List.of(), -1, 0);
        require(Arrays.stream(renderer.pixels()).distinct().count() > 100, "Empty camera capture");
        require(ImageIO.write(renderer.image(), "png", target.toFile()), "Missing PNG encoder");
    }

    private static void pass(List<String> rows, String key, String message) {
        String line = key + "\tPASS " + message;
        rows.add(line);
        System.out.println(line);
    }

    private static void require(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }
}
