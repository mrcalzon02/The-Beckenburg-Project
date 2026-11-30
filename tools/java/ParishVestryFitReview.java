package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

/** Compares the original Parish runtime and independently signed vestry fittings. */
public final class ParishVestryFitReview {
    private static final Set<String> LINKS = Set.of("L12", "L13", "L14", "L15", "L18");
    private static final int EXTERIOR_DOOR = 1509;

    public static void main(String[] args) throws Exception {
        Path packet = Path.of(args[0]);
        Path output = Files.createDirectories(Path.of(args[1]));
        System.setProperty(ParishNativeLevel.REVIEW_PROPERTY, "true");
        var baseline = new HouseMap(HouseMap.Site.CHURCH);
        var before = baseline.nativeInvestigation();
        require(before != null && baseline.valid(), "Select the original signed Parish before comparing the fittings");
        var fitted = load(packet, baseline);
        var after = fitted.nativeInvestigation();
        require(fitted.valid() && RitualSites.valid(fitted) && after.spaces().equals(before.spaces()),
            "Vestry fit lost original room, inspection or ritual ownership");
        require(after.physics().componentCount() == before.physics().componentCount() + 4,
            "Expected four additional collision components");
        require(after.doors().stream().map(NativeInvestigationDoor::spec).toList().equals(
            before.doors().stream().map(NativeInvestigationDoor::spec).toList()), "Fitted door schedule changed");

        var rows = new ArrayList<>(List.of("check\tresult"));
        rows.add("original_revision\t" + baseline.level().revision());
        rows.add("fitted_scene_revision\t" + after.revision());
        rows.add("fitted_collision_sha256\t" + after.physics().sha256());
        for (var map : List.of(baseline, fitted)) {
            var exterior = map.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec)
                .filter(door -> door.portal().id() == EXTERIOR_DOOR).findFirst().orElseThrow();
            require(NativeSchoolInteriorReview.sweep(map.nativeInvestigation().physics(), exterior),
                "Vestry exterior door sweep blocked");
            NativeSchoolInteriorReview.audit(map, exterior, false);
            map.toggleDoor(EXTERIOR_DOOR, System.nanoTime() - 2_000_000_000L);
            NativeSchoolInteriorReview.audit(map, exterior, true);
        }
        pass(rows, "exterior_door", "Closed and open body, object, sight and acoustic states pass in both scenes");
        var seen = new HashSet<String>();
        for (String line : Files.readAllLines(packet.resolve("vestry-routes.tsv"))) {
            var columns = line.split("\t");
            require(seen.add(columns[0]), "Repeated route " + columns[0]);
            var route = new ArrayList<Vec>();
            for (int i = 1; i < columns.length; i += 3)
                route.add(new Vec(Double.parseDouble(columns[i]), Double.parseDouble(columns[i+1]),
                    Double.parseDouble(columns[i+2])));
            for (var map : List.of(baseline, fitted)) {
                var reverse = new ArrayList<>(route);
                Collections.reverse(reverse);
                for (double height : new double[]{HunterPosture.STANDING_HEIGHT, HunterPosture.CROUCH_HEIGHT}) {
                    sweep(map, route, height, columns[0]);
                    sweep(map, reverse, height, columns[0] + " return");
                }
            }
            pass(rows, columns[0], "Original and furnished sources pass both directions and postures");
        }
        require(seen.equals(LINKS), "Vestry incident routes incomplete " + seen);
        physicalControls(baseline, fitted);
        pass(rows, "furniture_geometry", "Press stops native body, equipment and sight; table supports the fitted sewing tin");
        pass(rows, "mesh_orientation", orientation(fitted));

        // Both frames in each pair have identical supported player feet, gaze and inspection light.
        for (var map : List.of(baseline, fitted)) {
            var label = map == baseline ? "original" : "fitted";
            capture(map, new Vec(29.70, 0, 10.10), new Vec(26.8, .98, 11.8), output.resolve("worktop-" + label + ".png"));
            capture(map, new Vec(28.95, 0, 8.90), new Vec(26.66, 1.20, 7.2), output.resolve("linen-press-" + label + ".png"));
        }
        pass(rows, "matched_views", "Two original and fitted player-height camera pairs rendered with identical settings");
        Files.write(output.resolve("vestry-fit.tsv"), rows);
    }

    private static HouseMap load(Path packet, HouseMap baseline) throws Exception {
        var hashes = new HashMap<String, String>();
        for (String line : Files.readAllLines(packet.resolve("source-hashes.tsv"))) {
            var row = line.split("\t");
            require(row.length == 2 && hashes.putIfAbsent(row[0], row[1]) == null, "Invalid vestry packet manifest");
        }
        var original = baseline.nativeInvestigation();
        var steps = new HashSet<String>();
        try (var schedule = ParishVestryFitReview.class.getResourceAsStream("/org/beckenburg/sites/church/runtime-input.tsv")) {
            require(schedule != null, "Missing named Parish runtime");
            for (var row : WharfNativeLevel.rows(schedule)) if (row[0].equals("STEP")) steps.add(row[1]);
        }
        String model = "parish-vestry-fit.glb";
        String collision = "parish-vestry-fit.hcs2";
        try (var visual = Files.newInputStream(packet.resolve(model)); var physical = Files.newInputStream(packet.resolve(collision))) {
            var fitted = NativeInvestigationScene.read(visual, hashes.get(model), physical, hashes.get(collision), steps,
                original.spaces(), original.doors().stream().map(NativeInvestigationDoor::spec).toList());
            return new HouseMap(HouseMap.Site.CHURCH, baseline.level(), null, fitted);
        }
    }

    private static void sweep(HouseMap map, List<Vec> points, double height, String label) {
        var start = points.get(0);
        var initial = map.supportNear(start.x(), start.z(), start.y());
        require(initial != null, "No support at " + label + " from " + start);
        var feet = new Vec(start.x(), initial, start.z());
        for (var target : points.subList(1, points.size())) {
            var segment = feet;
            int count = Math.max(1, (int)Math.ceil(Math.hypot(target.x() - segment.x(), target.z() - segment.z()) / .05));
            for (int i = 1; i <= count; i++) {
                double t = (double) i / count;
                var next = map.resolveMove(feet, segment.x() + (target.x() - segment.x()) * t,
                    segment.z() + (target.z() - segment.z()) * t, height);
                require(next != null, "Blocked " + label + " at " + feet + " heading to " + target);
                require(map.roomAt(next.x(), next.y(), next.z()) >= 0, "Route loses supported owner at " + next);
                feet = next;
            }
        }
    }

    private static void physicalControls(HouseMap before, HouseMap after) {
        var approach = new Vec(27.65, 0, 7.2);
        require(before.resolveMove(approach, 26.65, 7.2) != null && after.resolveMove(approach, 26.65, 7.2) == null,
            "Fitted press does not stop a hunter");
        for (var map : List.of(before, after)) {
            boolean clear = map == before;
            require(map.clearLineOfSight(27.65, 1.2, 7.2, 26.24, 1.2, 7.2) == clear, "Press sight mismatch");
            require(map.clearObjectPath(27.65, 1.2, 7.2, 26.24, 1.2, 7.2, .035, .035) == clear,
                "Press equipment obstruction mismatch");
        }
        var physics = after.nativeInvestigation().physics();
        var tabletop = physics.support(26.8, 11.68, .86, .006);
        require(tabletop != null && physics.componentName(physics.triangle(tabletop.triangle()).component())
            .startsWith("Parish vestry preparation table"), "Worktop has no native support surface");
        require(!after.traversable(26.8, 0, 11.89) && before.traversable(26.8, 0, 11.89),
            "Worktop does not occupy its real standing clearance");
    }

    private static String orientation(HouseMap map) {
        var physics = map.nativeInvestigation().physics();
        var chair = vertices(physics, "Parish vestry mending chair 01");
        var table = vertices(physics, "Parish vestry preparation table 01");
        var press = vertices(physics, "Parish vestry linen press 01");
        double chairWest = chair.stream().mapToDouble(Vec::x).min().orElseThrow();
        double chairEast = eastEdge(chair);
        double backrestWest = chair.stream().filter(point -> point.y() > .70).mapToDouble(Vec::x).min().orElseThrow();
        double workEdge = eastEdge(table);
        double chairZ = chair.stream().mapToDouble(Vec::z).average().orElseThrow();
        var seatWorktop = physics.support(workEdge - .03, chairZ, .86, .006);
        require(backrestWest > (chairWest + chairEast) / 2 + .10 && chairWest > workEdge
                && seatWorktop != null && physics.componentName(physics.triangle(seatWorktop.triangle()).component())
                    .equals("Parish vestry preparation table 01"),
            "Chair backrest is on the worktop side or its seat faces past the table");

        double pressFront = eastEdge(press);
        require(press.stream().anyMatch(point -> point.x() > pressFront - .018
                && point.y() >= .94 && point.y() <= 1.11), "Linen press pulls face the wall");
        var pressStance = new Vec(27.70, 0, 7.2);
        var tableStance = new Vec(28.10, 0, 11.70);
        for (double height : new double[]{HunterPosture.STANDING_HEIGHT, HunterPosture.CROUCH_HEIGHT}) {
            sweep(map, List.of(new Vec(28.5, 0, 10), new Vec(28.5, 0, 7.2), pressStance), height, "linen press access");
            sweep(map, List.of(new Vec(28.5, 0, 10), new Vec(28.5, 0, 11.70), tableStance), height, "long worktop edge");
        }
        require(map.clearLineOfSight(pressStance.x(), 1.63, pressStance.z(), pressFront + .025, 1.02, 7.2),
            "The press pulls cannot be reached from the supported aisle stance");
        require(map.clearLineOfSight(tableStance.x(), 1.63, tableStance.z(), workEdge - .035, .90, 11.70),
            "Working edge is occluded from its supported stance");
        return String.format(Locale.ROOT,
            "Chair backrest is east of the seat (x %.3f) and chair front faces the worktop (x %.3f). "
                + "Linen press pulls project east (x %.3f). Both working stances are supported and unobstructed.",
            backrestWest, workEdge, pressFront);
    }

    private static List<Vec> vertices(AuthoredSitePhysics physics, String component) {
        var vertices = new ArrayList<Vec>();
        for (int index = 0; index < physics.triangleCount(); index++) {
            var face = physics.triangle(index);
            if (physics.componentName(face.component()).equals(component))
                vertices.addAll(List.of(face.a(), face.b(), face.c()));
        }
        return vertices;
    }

    private static double eastEdge(List<Vec> vertices) {
        return vertices.stream().mapToDouble(Vec::x).max().orElseThrow();
    }

    private static void capture(HouseMap map, Vec feet, Vec look, Path output) throws Exception {
        require(map.traversable(feet.x(), feet.y(), feet.z()), "Unsupported vestry camera " + feet);
        var renderer = new SceneRenderer();
        renderer.setRenderSize(880, 580);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.x = feet.x();
        renderer.z = feet.z();
        renderer.eyeHeight = feet.y() + HunterPosture.STANDING_EYE;
        renderer.yaw = Math.atan2(look.x() - feet.x(), look.z() - feet.z());
        renderer.pitch = Math.atan2(look.y() - renderer.eyeHeight, Math.hypot(look.x() - feet.x(), look.z() - feet.z()));
        renderer.environmentLight = 1.35;
        renderer.lamp = true;
        renderer.setLampHardware(EquipmentTiers.Tier.III, false);
        renderer.drawNetwork(map, List.of(), -1, 0);
        require(Arrays.stream(renderer.pixels()).distinct().count() > 100, "Empty player view");
        require(ImageIO.write(renderer.image(), "png", output.toFile()), "Could not write matched view");
    }

    private static void pass(List<String> rows, String check, String detail) {
        String row = check + "\tPASS " + detail;
        rows.add(row);
        System.out.println(row);
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
