package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

/** Verifies table-facing chairs and retained dining circulation on the real map kernel. */
final class BlackthornDiningFurnishingReview {
    private static final String SERVANTS = "beckenburg.review.mansionServantsFurnishings";
    private static final String DINING = "beckenburg.review.mansionDiningFurnishings";
    private static final HouseMap.Site SITE = HouseMap.Site.MANSION;

    public static void main(String[] args) throws Exception {
        Path output = Path.of(args[1]);
        var report = new ArrayList<>(List.of("check\tresult"));
        require(!new HouseMap(SITE).nativeSite(), "Default Manor must still dispatch legacy geometry");
        System.setProperty(SERVANTS, "true");
        var previous = new HouseMap(SITE);
        require(previous.nativeSite() && previous.valid(), "The servants-only option must remain available");
        System.clearProperty(SERVANTS);
        System.setProperty(DINING, "true");
        var map = new HouseMap(SITE);
        require(map.nativeSite() && map.valid() && RitualSites.valid(map), "Invalid cumulative dining mission");
        require(previous.level().rooms().equals(map.level().rooms()) && previous.level().portals().equals(map.level().portals())
                && previous.nativeInvestigation().spaces().equals(map.nativeInvestigation().spaces()),
            "Dining fit altered an existing owner, ritual or route");
        require(HouseMap.forNetworkRevision(SITE, map.level().revision()).level().equals(map.level()),
            "Ordinary revision dispatch missed the cumulative dining version");
        pass(report, "dispatch", "Legacy and servants-only remain accessible alongside a distinct dining revision");
        report.add("collision_sha256\t" + map.nativeInvestigation().physics().sha256());

        var parts = vertices(map.nativeInvestigation().physics());
        var old = vertices(previous.nativeInvestigation().physics());
        var doors = new ArrayList<String[]>();
        var chairs = new ArrayList<String[]>();
        var paths = new LinkedHashMap<String, List<Vec>>();
        var work = new LinkedHashMap<String, List<Vec>>();
        int count = 0, drawers = 0;
        for (String line : Files.readAllLines(Path.of(args[0]))) {
            var row = line.split("\t");
            switch (row[0]) {
                case "DOOR" -> doors.add(row);
                case "CHAIR" -> chairs.add(row);
                case "PATH" -> paths.computeIfAbsent(row[1], k -> new ArrayList<>()).add(point(row, 2));
                case "CHAIRPATH" -> work.computeIfAbsent(row[1], k -> new ArrayList<>()).add(point(row, 2));
                case "DRAWER" -> {
                    drawer(map, row);
                    drawers++;
                }
                case "PART" -> {
                    require(parts.containsKey(row[1]) && !old.containsKey(row[1]), "Missing or duplicate new part " + row[1]);
                    count++;
                }
                default -> throw new AssertionError("Unknown dining fixture probe " + row[0]);
            }
        }
        require(count == 15 && doors.size() == 4 && paths.size() == 4 && work.size() == 12 && chairs.size() == 12 && drawers == 3,
            "Dining footprint or route inventory is incomplete");
        require(parts.keySet().containsAll(old.keySet()) && parts.size() == old.size() + count,
            "The dining derivative displaced prior architectural or servants meshes");
        for (var row : doors) threshold(map, row);
        for (var entry : paths.entrySet()) bothWays(map, entry.getKey(), entry.getValue());
        pass(report, "door_lanes", "Four thresholds, 12 side/centre lanes and all approach paths pass both ways in both postures");
        for (var row : chairs) chair(map, parts, row, work.get(row[1]));
        pass(report, "working_seats", "All 12 actual chairs face their tables and have clear work approaches");
        pass(report, "sideboard", "Three real drawer faces are accessible from supported aisle positions");
        pass(report, "retained_fittings", "All " + old.size() + " original parts retained and " + count + " fitted meshes added");

        compare(previous, map, output, report, "dining", 34, 41.10, Math.PI, -.10);
        compare(previous, map, output, report, "dining-work-aisle", 34.16, 36.46,
            Math.atan2(30.80 - 34.16, 34.4 - 36.46), -.19);
        Files.writeString(output.resolve("dining-checks.tsv"), String.join("\n", report) + "\n");
    }

    private static void compare(HouseMap previous, HouseMap map, Path output, List<String> report,
                                String view, double x, double z, double yaw, double pitch) throws Exception {
        var before = capture(previous, output.resolve("blackthorn-" + view + "-original.png"), x, z, yaw, pitch);
        var after = capture(map, output.resolve("blackthorn-" + view + "-furnished.png"), x, z, yaw, pitch);
        int changed = 0;
        for (int i = 0; i < before.length; i++) if (before[i] != after[i]) changed++;
        require(changed > 5000, "Same-pose comparison shows no fitted geometry at " + view);
        pass(report, "render_" + view, changed + " pixels changed at the same supported camera");
    }

    private static HashMap<String, List<Vec>> vertices(AuthoredSitePhysics collision) {
        var entries = new HashMap<String, List<Vec>>();
        for (int i = 0; i < collision.triangleCount(); i++) {
            var triangle = collision.triangle(i);
            String name = collision.componentName(triangle.component());
            var vertices = entries.computeIfAbsent(name, ignored -> new ArrayList<>());
            vertices.add(triangle.a());
            vertices.add(triangle.b());
            vertices.add(triangle.c());
        }
        return entries;
    }

    private static void threshold(HouseMap map, String[] row) {
        var p = point(row, 5);
        boolean normalX = row[4].equals("x");
        for (double offset : new double[]{-.17, 0, .17}) {
            double dx = normalX ? .67 : 0, dz = normalX ? 0 : .67;
            double x = p.x() + (normalX ? 0 : offset), z = p.z() + (normalX ? offset : 0);
            var a = new Vec(x - dx, p.y(), z - dz);
            var b = new Vec(x + dx, p.y(), z + dz);
            require(Set.of(row[2], row[3]).equals(Set.of(map.architecturalRoomAt(a.x(), a.y(), a.z()),
                    map.architecturalRoomAt(b.x(), b.y(), b.z()))), "Wrong dining threshold rooms " + row[1]);
            bothWays(map, row[1] + " lane " + offset, List.of(a, b));
        }
    }

    private static void chair(HouseMap map, HashMap<String, List<Vec>> parts, String[] row, List<Vec> approach) {
        var centre = point(row, 3);
        double fx = n(row, 6), fz = n(row, 7);
        var table = point(row, 8);
        require((table.x() - centre.x()) * fx + (table.z() - centre.z()) * fz > .8, "Chair points away from its table " + row[1]);
        var vertices = parts.get(row[2]);
        double back = vertices.stream().filter(p -> p.y() > .74)
            .mapToDouble(p -> (p.x() - centre.x()) * fx + (p.z() - centre.z()) * fz).max().orElseThrow();
        double front = vertices.stream().filter(p -> p.y() > .36 && p.y() < .56)
            .mapToDouble(p -> (p.x() - centre.x()) * fx + (p.z() - centre.z()) * fz).max().orElseThrow();
        require(back < -.12 && front > .19 && !map.traversable(centre.x(), centre.y(), centre.z()),
            "Packaged chair front or footprint is wrong: " + row[1]);
        var end = approach.get(approach.size() - 1);
        require((end.x() - centre.x()) * fx + (end.z() - centre.z()) * fz < -.55, "No usable chair pull approach " + row[1]);
        bothWays(map, row[1], approach);
    }

    private static void drawer(HouseMap map, String[] row) {
        var stand = point(row, 2);
        var hit = point(row, 5);
        require(map.traversable(stand.x(), stand.y(), stand.z(), HunterPosture.STANDING_HEIGHT)
                && map.traversable(stand.x(), stand.y(), stand.z(), HunterPosture.CROUCH_HEIGHT)
                && map.clearLineOfSight(stand.x(), hit.y(), stand.z(), hit.x() + .018, hit.y(), hit.z())
                && !map.clearLineOfSight(stand.x(), hit.y(), stand.z(), hit.x() - .018, hit.y(), hit.z()),
            "Dining sideboard drawer is inaccessible " + row[1]);
    }

    private static int[] capture(HouseMap map, Path output, double x, double z, double yaw, double pitch) throws Exception {
        var view = new SceneRenderer();
        view.setRenderSize(640, 400);
        view.setLampHardware(EquipmentTiers.Tier.III, false);
        view.x = x;
        view.z = z;
        view.eyeHeight = HunterPosture.STANDING_EYE;
        view.yaw = yaw;
        view.pitch = pitch;
        require("dining".equals(map.architecturalRoomAt(view.x, 0, view.z)) && map.traversable(view.x, 0, view.z),
            "Dining comparison camera has no real support");
        view.drawNetwork(map, List.of(), -1, 0);
        require(ImageIO.write(view.image(), "png", output.toFile()), "Could not write dining viewport");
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

    private static Vec point(String[] values, int i) { return new Vec(n(values, i), n(values, i + 1), n(values, i + 2)); }
    private static double n(String[] values, int i) { return Double.parseDouble(values[i]); }

    private static void pass(List<String> report, String kind, String result) {
        String line = kind + "\tPASS " + result;
        report.add(line);
        System.out.println(line);
    }

    private static void require(boolean condition, String text) {
        if (!condition) throw new AssertionError(text);
    }
}
