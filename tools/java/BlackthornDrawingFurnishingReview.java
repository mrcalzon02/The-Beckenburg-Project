package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

/** Native face, reach, route and matched-camera proof for Blackthorn's reception furniture. */
final class BlackthornDrawingFurnishingReview {
    private static final HouseMap.Site SITE = HouseMap.Site.MANSION;
    private static final String DINING = "beckenburg.review.mansionDiningFurnishings";
    private static final String DRAWING = "beckenburg.review.mansionDrawingFurnishings";

    public static void main(String[] args) throws Exception {
        Path output = Path.of(args[1]);
        var results = new ArrayList<>(List.of("check\tresult"));
        require(!new HouseMap(SITE).nativeSite(), "Stock Manor dispatch changed");
        System.setProperty(DINING, "true");
        var original = new HouseMap(SITE);
        System.clearProperty(DINING);
        System.setProperty(DRAWING, "true");
        var map = new HouseMap(SITE);
        require(original.nativeSite() && map.nativeSite() && original.valid() && map.valid() && RitualSites.valid(map),
            "Cumulative Manor dispatch became invalid");
        require(original.level().rooms().equals(map.level().rooms()) && original.level().portals().equals(map.level().portals())
                && original.nativeInvestigation().spaces().equals(map.nativeInvestigation().spaces())
                && HouseMap.forNetworkRevision(SITE, map.level().revision()).level().equals(map.level()),
            "Drawing correction changed mission rooms, doors or revision dispatch");
        pass(results, "dispatch", "Legacy, dining and drawing selections keep their own geometry and measured mission rooms");

        var before = vertices(original.nativeInvestigation().physics());
        var after = vertices(map.nativeInvestigation().physics());
        var paths = new LinkedHashMap<String, List<Vec>>();
        var approaches = new LinkedHashMap<String, List<Vec>>();
        var chairRows = new ArrayList<String[]>();
        var doors = new ArrayList<String[]>();
        var installed = new java.util.HashSet<String>();
        int cleared = 0;
        for (String line : Files.readAllLines(Path.of(args[0]))) {
            var row = line.split("\t");
            switch (row[0]) {
                case "REMOVED" -> {
                    require(before.remove(row[1]) != null && !after.containsKey(row[1]), "The old rough remains collidable");
                    cleared++;
                }
                case "DOOR" -> doors.add(row);
                case "ROUTE" -> paths.computeIfAbsent(row[1], name -> new ArrayList<>()).add(point(row, 2));
                case "APPROACH" -> approaches.computeIfAbsent(row[1], name -> new ArrayList<>()).add(point(row, 2));
                case "CHAIR" -> chairRows.add(row);
                case "PART" -> {
                    var at = point(row, 2);
                    require(installed.add(row[1]) && after.containsKey(row[1]) && !before.containsKey(row[1]),
                        "Missing or duplicated newly installed drawing part " + row[1]);
                    if (at.y() == 0) require(!map.traversable(at.x(), at.y(), at.z()), "New floor object does not collide at " + at);
                }
                default -> throw new AssertionError("Unknown drawing probe " + row[0]);
            }
        }
        require(cleared == 1 && installed.size() == 6 && chairRows.size() == 3 && paths.size() == 2 && doors.size() == 2,
            "Drawing furniture or doorway probe inventory changed");
        require(before.size() == 699 && after.size() == before.size() + installed.size()
                && before.entrySet().stream().allMatch(e -> e.getValue().equals(after.get(e.getKey()))),
            "Unrelated native geometry changed during drawing furniture substitution");
        require(!original.traversable(11.06, 0, 36.5) && map.traversable(11.06, 0, 36.5),
            "Original memorial pedestal footprint did not clear");
        results.add("collision_sha256\t" + map.nativeInvestigation().physics().sha256());
        pass(results, "collision", "Original pedestal footprint clears, 699 records stay exact and six new meshes match the fitting");

        for (var door : doors) doorway(map, door);
        for (var route : paths.entrySet()) bothWays(map, route.getKey(), route.getValue());
        pass(results, "doors", "Hall and library thresholds and their three lanes each remain passable both ways in both postures");
        for (var row : chairRows) chair(map, after, row, approaches.get(row[1]));
        pass(results, "reception", "Three actual armchair fronts face the shared table with unobstructed sight and reachable tabletop");

        compare(original, map, output, results, "drawing", 14.10, 44.50, 10.62, 39.9);
        compare(original, map, output, results, "drawing-reception", 13.28, 43.40, 10.50, 43.1);
        Files.writeString(output.resolve("drawing-checks.tsv"), String.join("\n", results) + "\n");
    }

    private static Map<String, List<Vec>> vertices(AuthoredSitePhysics physics) {
        var rows = new LinkedHashMap<String, List<Vec>>();
        for (int i = 0; i < physics.triangleCount(); i++) {
            var t = physics.triangle(i);
            var found = rows.computeIfAbsent(physics.componentName(t.component()), key -> new ArrayList<>());
            found.add(t.a());
            found.add(t.b());
            found.add(t.c());
        }
        return rows;
    }

    private static void doorway(HouseMap map, String[] row) {
        var centre = point(row, 5);
        boolean normalX = row[4].equals("x");
        for (double lane : new double[]{-.17, 0, .17}) {
            double x = centre.x() + (normalX ? 0 : lane), z = centre.z() + (normalX ? lane : 0);
            double dx = normalX ? .68 : 0, dz = normalX ? 0 : .68;
            var one = new Vec(x - dx, centre.y(), z - dz);
            var two = new Vec(x + dx, centre.y(), z + dz);
            require(Set.of(row[2], row[3]).equals(Set.of(map.architecturalRoomAt(one.x(),one.y(),one.z()),
                    map.architecturalRoomAt(two.x(),two.y(),two.z()))), "Wrong receiving rooms at " + row[1]);
            bothWays(map, row[1] + " lane " + lane, List.of(one, two));
        }
    }

    private static void chair(HouseMap map, Map<String, List<Vec>> parts, String[] row, List<Vec> approach) {
        var position = point(row, 3);
        double fx = n(row, 6), fz = n(row, 7);
        var target = point(row, 8);
        var shell = parts.get(row[2]);
        double back = shell.stream().filter(v -> v.y() > .94).mapToDouble(v -> projection(v, position, fx, fz)).max().orElseThrow();
        double front = shell.stream().filter(v -> v.y() >= .36 && v.y() <= .56)
            .mapToDouble(v -> projection(v, position, fx, fz)).max().orElseThrow();
        require(back < -.22 && front > .32 && projection(target, position, fx, fz) > 1.1,
            "Installed shell of " + row[1] + " faces away from its table");
        bothWays(map, row[1], approach);
        var use = approach.get(approach.size() - 1);
        double reach = Math.hypot(use.x() - target.x(), use.z() - target.z());
        var support = map.nativeInvestigation().physics().support(target.x(), target.z(), target.y(), .015);
        require(reach >= .36 && reach <= .64 && support != null && Math.abs(support.y() - target.y()) < .005,
            "Actual shared table is out of reach or poorly supported for " + row[1]);
        require(map.clearLineOfSight(use.x(), 1.35, use.z(), target.x(), target.y() + .025, target.z()),
            "Tabletop sight is occluded from " + row[1]);
    }

    private static double projection(Vec point, Vec origin, double dx, double dz) {
        return (point.x() - origin.x()) * dx + (point.z() - origin.z()) * dz;
    }

    private static void compare(HouseMap original, HouseMap map, Path output, List<String> report,
                                String view, double x, double z, double targetX, double targetZ) throws Exception {
        var before = capture(original, output.resolve("blackthorn-" + view + "-original.png"), x, z, targetX, targetZ);
        var after = capture(map, output.resolve("blackthorn-" + view + "-furnished.png"), x, z, targetX, targetZ);
        int changed = 0;
        for (int i = 0; i < before.length; i++) if (before[i] != after[i]) changed++;
        require(changed > 3500, "Drawing comparison frame did not capture the fitout at " + view);
        pass(report, "render_" + view, changed + " pixels changed at the same supported game camera");
    }

    private static int[] capture(HouseMap map, Path output, double x, double z, double targetX, double targetZ) throws Exception {
        var view = new SceneRenderer();
        view.setRenderSize(640, 400);
        view.setLampHardware(EquipmentTiers.Tier.III, false);
        view.x = x;
        view.z = z;
        view.eyeHeight = HunterPosture.STANDING_EYE;
        view.yaw = Math.atan2(targetX - x, targetZ - z);
        view.pitch = Math.atan2(.72 - view.eyeHeight, Math.hypot(targetX - x, targetZ - z));
        require("drawing".equals(map.architecturalRoomAt(x, 0, z)) && map.traversable(x, 0, z), "Unsupported drawing camera");
        view.drawNetwork(map, List.of(), -1, 0);
        require(ImageIO.write(view.image(), "png", output.toFile()), "Drawing capture failed");
        return view.pixels().clone();
    }

    private static void bothWays(HouseMap map, String label, List<Vec> route) {
        var reverse = new ArrayList<>(route);
        Collections.reverse(reverse);
        for (double height : new double[]{HunterPosture.STANDING_HEIGHT, HunterPosture.CROUCH_HEIGHT}) {
            NativeSchoolInteriorReview.walk(map, route, height, label);
            NativeSchoolInteriorReview.walk(map, reverse, height, label + " return");
        }
    }

    private static Vec point(String[] values, int at) { return new Vec(n(values, at), n(values, at + 1), n(values, at + 2)); }
    private static double n(String[] row, int at) { return Double.parseDouble(row[at]); }

    private static void pass(List<String> rows, String key, String text) {
        String line = key + "\tPASS " + text;
        rows.add(line);
        System.out.println(line);
    }

    private static void require(boolean valid, String error) {
        if (!valid) throw new AssertionError(error);
    }
}
