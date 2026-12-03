package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.editor.EditorGlbReader;

/** Reviews the actual packaged lecture room, contact geometry and hunter routes. */
public final class AcademyLectureFurnishingReview {
    private static final Vec SPAWN = new Vec(51, 0, 38.5);
    private static final String RESOURCE = "/org/beckenburg/sites/academy/surveyed-thresholds.glb";
    private static final String PREFIX = "ACADEMY:lecture:r";

    public static void main(String[] args) throws Exception {
        Path output = Files.createDirectories(Path.of(args[0]));
        int expectedStations = Integer.parseInt(args[1]);
        var map = new HouseMap(HouseMap.Site.ACADEMY);
        var scene = map.nativeInvestigation();
        require(scene != null && map.valid() && RitualSites.valid(map), "Select the measured Academy packet");
        require(scene.spaces().size() == 61 && scene.spaces().stream().filter(NativeInvestigationScene.Space::accessible).count() == 38,
            "Keep measured Academy ownership and context");
        require(scene.doors().size() == 4 && SPAWN.equals(map.spawn(2)), "Keep all fitted doors and the measured lecture spawn");
        var stations = furniture(map, expectedStations);
        var entrance = List.of(new Vec(43.5, 0, 37), new Vec(45, 0, 38), SPAWN);
        bothWays(map, entrance, "measured east cloister approach");
        bothWays(map, List.of(new Vec(51, 0, 33.75), SPAWN, new Vec(51, 0, 44)), "front and rear central aisle");
        bothWays(map, List.of(new Vec(45.8, 0, 38.5), SPAWN, new Vec(56.1, 0, 38.5)), "cross aisle");
        for (var entry : stations.entrySet()) {
            var chair = entry.getValue();
            double x = chair.x() + .95;
            bothWays(map, List.of(SPAWN, new Vec(x, 0, 38.5), new Vec(x, 0, chair.z())), entry.getKey());
        }
        capture(map, output.resolve("academy-lecture-rear.png"), 51, 43.90, 50.5, 35.9, -.15);
        capture(map, output.resolve("academy-lecture-threshold.png"), 45.72, 38.42, 52.4, 40.65, -.13);
        String result = "revision\t" + map.level().revision() + "\ncollision_sha256\t" + scene.physics().sha256()
            + "\nlecture_stations\t" + stations.size() + "\nnative_triangles\t" + scene.model().triangles().size()
            + "\nswept_route_segments\t" + (3 + stations.size()) + " routes in both directions and postures\n";
        Files.writeString(output.resolve("review.tsv"), result);
        System.out.print(result);
    }

    private static Map<String, Vec> furniture(HouseMap map, int expectedStations) throws Exception {
        var scene = map.nativeInvestigation();
        try (var stream = AcademyLectureFurnishingReview.class.getResourceAsStream(RESOURCE)) {
            require(stream != null, "Missing packaged Academy geometry");
            var document = EditorGlbReader.readLevel(stream.readAllBytes());
            require(document.faces().size() == scene.model().triangles().size(), "Reviewing a different model than the scene loaded");
            var nodes = (List<?>)document.root().get("nodes");
            var meshes = new TreeMap<String, List<EditorGlbReader.Primitive>>();
            boolean lectern = false;
            for (var primitive : document.primitives()) {
                var node = (Map<?, ?>)nodes.get(primitive.node());
                if (!(node.get("extras") instanceof Map<?, ?> extras)) continue;
                if (!(extras.get("placement_id") instanceof String id)) continue;
                if (id.equals("ACADEMY:lecture:2:0")) lectern = true;
                if (id.startsWith(PREFIX)) meshes.computeIfAbsent(id, ignored -> new ArrayList<>()).add(primitive);
            }
            require(lectern && meshes.size() == expectedStations * 2, "Incorrect number of fitted objects or missing lectern");
            var seats = new TreeMap<String, Vec>();
            for (var entry : meshes.entrySet()) {
                String id = entry.getKey();
                var vertices = entry.getValue().stream().flatMap(p -> p.world().stream()).toList();
                double x0 = vertices.stream().mapToDouble(v -> v.x()).min().orElseThrow();
                double x1 = vertices.stream().mapToDouble(v -> v.x()).max().orElseThrow();
                double z0 = vertices.stream().mapToDouble(v -> v.z()).min().orElseThrow();
                double z1 = vertices.stream().mapToDouble(v -> v.z()).max().orElseThrow();
                double y = vertices.stream().mapToDouble(v -> v.y()).min().orElseThrow();
                Vec centre = new Vec((x0 + x1) / 2, 0, (z0 + z1) / 2);
                require(Math.abs(y) < .001 && scene.ownerAt(centre.x(), .05, centre.z()) == 2,
                    "Furnishing must bear on the lecture slab and belong to owner 2: " + id);
                require(!map.traversable(centre.x(), centre.y(), centre.z()), "Furniture must block occupation: " + id);
                if (id.endsWith(":chair")) {
                    String station = id.substring(0, id.lastIndexOf(':'));
                    require(meshes.containsKey(station + ":desk"), "Unpaired chair " + id);
                    seats.put(station, centre);
                }
            }
            require(seats.size() == expectedStations, "Count each paired student station once");
            return seats;
        }
    }

    private static void bothWays(HouseMap map, List<Vec> points, String label) {
        var reverse = new ArrayList<>(points);
        Collections.reverse(reverse);
        for (double height : new double[]{HunterPosture.STANDING_HEIGHT, HunterPosture.CROUCH_HEIGHT}) {
            sweep(map, points, height, label);
            sweep(map, reverse, height, label);
        }
    }

    private static void sweep(HouseMap map, List<Vec> route, double height, String label) {
        Vec from = route.get(0);
        require(map.traversable(from.x(), from.y(), from.z(), height), label + " starts blocked at " + from);
        for (int segment = 1; segment < route.size(); segment++) {
            Vec to = route.get(segment);
            Vec start = from;
            int steps = Math.max(1, (int)Math.ceil(Math.hypot(to.x() - from.x(), to.z() - from.z()) / .45));
            for (int i = 1; i <= steps; i++) {
                double x = start.x() + (to.x() - start.x()) * i / steps;
                double z = start.z() + (to.z() - start.z()) * i / steps;
                Vec next = map.resolveMove(from, x, z, height);
                require(next != null && Math.abs(next.y()) < .01, label + " at " + x + " " + z + " height " + height);
                from = next;
            }
        }
    }

    private static void capture(HouseMap map, Path target, double x, double z, double aimX, double aimZ, double pitch) throws Exception {
        require(map.traversable(x, 0, z), "Capture must use a supported standing position");
        var view = new SceneRenderer();
        view.setRenderSize(768, 480);
        view.setPsxPreset(PsxPipeline.Preset.OFF);
        view.roomLights = new RoomLighting();
        view.x = x;
        view.z = z;
        view.eyeHeight = HunterPosture.STANDING_EYE;
        view.yaw = Math.atan2(aimX - x, aimZ - z);
        view.pitch = pitch;
        view.lamp = true;
        view.setLampHardware(EquipmentTiers.Tier.III, false);
        view.drawNetwork(map, List.of(), -1, 2.5);
        ImageIO.write(view.image(), "png", target.toFile());
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
