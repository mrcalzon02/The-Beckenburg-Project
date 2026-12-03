package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.editor.EditorGlbReader;

/** Mounts the selected Academy packet and verifies the food-service furniture in play. */
public final class AcademyDiningFurnishingReview {
    private static final double[] HEIGHTS = {HunterPosture.STANDING_HEIGHT, HunterPosture.CROUCH_HEIGHT};
    private static final Vec SPAWN = new Vec(28, 0, 14);

    public static void main(String[] args) throws Exception {
        Path output = Files.createDirectories(Path.of(args[1]));
        String resource = args[2];
        boolean fitted = Boolean.parseBoolean(args[3]);
        var map = new HouseMap(HouseMap.Site.ACADEMY);
        var scene = map.nativeInvestigation();
        require(scene != null && map.valid() && RitualSites.valid(map), "Academy requires its measured scene");
        require(scene.spaces().size() == 61 && scene.spaces().stream().filter(NativeInvestigationScene.Space::accessible).count() == 38,
            "Preserve ownership and context boundaries");
        require(scene.doors().size() == 4 && SPAWN.equals(map.spawn(4)), "Preserve fitted frames and dining spawn");
        int fixtures = inspectModel(scene, resource, fitted);
        var routes = new LinkedHashMap<String, List<Vec>>();
        int bodies = 0;
        int faces = 0;
        for (String row : Files.readAllLines(Path.of(args[0]))) {
            var fields = row.split("\t");
            switch (fields[0]) {
                case "BODY" -> {
                    var p = point(fields, 2);
                    require(map.traversable(p.x(), p.y(), p.z()) != fitted, fields[1] + " centre has wrong contact state");
                    bodies++;
                }
                case "ROUTE" -> routes.computeIfAbsent(fields[1], ignored -> new ArrayList<>()).add(point(fields, 2));
                case "FACE" -> {
                    checkFace(map, fields);
                    faces++;
                }
                default -> throw new AssertionError("Unknown probe " + row);
            }
        }
        require(bodies == 10 && faces == 8 && routes.size() == 23, "Incomplete dining proof probes");
        for (var entry : routes.entrySet()) {
            var backwards = new ArrayList<>(entry.getValue());
            Collections.reverse(backwards);
            for (double height : HEIGHTS) {
                sweep(map, entry.getValue(), height, entry.getKey());
                sweep(map, backwards, height, entry.getKey());
            }
        }
        capture(map, output.resolve("academy-dining.png"), 28, 17.90, 28.1, 11.95, -.19);
        capture(map, output.resolve("academy-kitchen.png"), 37, 14.60, 37.0, 10.85, -.19);
        capture(map, output.resolve("academy-serving.png"), 35.15, 16.92, 38.1, 18.56, -.16);
        String result = "revision\t" + map.level().revision() + "\ncollision_sha256\t" + scene.physics().sha256()
            + "\nretained_lecture_stations\t16\nnative_triangles\t" + scene.model().triangles().size()
            + "\nnew_dining_and_service_meshes\t" + fixtures + "\nbody_contacts\t" + (fitted ? bodies : 0)
            + "\nwork_approaches\t" + faces + " unobstructed in both postures\nswept_routes\t" + routes.size()
            + " both directions and postures\n";
        Files.writeString(output.resolve("dining-runtime.tsv"), result);
        System.out.print(result);
    }

    private static int inspectModel(NativeInvestigationScene scene, String resource, boolean fitted) throws Exception {
        try (var stream = AcademyDiningFurnishingReview.class.getResourceAsStream(resource)) {
            require(stream != null, "Missing packaged Academy export " + resource);
            var glb = EditorGlbReader.readLevel(stream.readAllBytes());
            require(glb.faces().size() == scene.model().triangles().size(), "Verify the same GLB that rendered");
            var nodes = (List<?>)glb.root().get("nodes");
            var lecture = new HashSet<String>();
            var dining = new HashSet<String>();
            for (var face : glb.faces()) {
                var node = (Map<?, ?>)nodes.get(face.primitive().node());
                if (!(node.get("extras") instanceof Map<?, ?> extra) || !(extra.get("placement_id") instanceof String id)) continue;
                if (id.startsWith("ACADEMY:lecture:r")) lecture.add(id);
                if (id.startsWith("ACADEMY:dining:") || id.startsWith("ACADEMY:kitchen:") || id.startsWith("ACADEMY:serving:")) dining.add(id);
            }
            require(lecture.size() == 32 && dining.size() == (fitted ? 11 : 0), "Unexpected number of active furnishing meshes");
            return dining.size();
        }
    }

    private static void checkFace(HouseMap map, String[] fields) {
        var stance = point(fields, 4);
        double dx = Double.parseDouble(fields[7]), dz = Double.parseDouble(fields[8]);
        var hit = point(fields, 9);
        String label = fields[1] + " " + fields[2];
        require(fields[3].equals(map.architecturalRoomAt(stance.x(), stance.y(), stance.z())), label + " stance is misowned");
        for (boolean crouched : new boolean[]{false, true}) {
            require(HunterPosture.fits(map, stance, crouched), label + " blocked stance " + crouched);
            require(map.clearLineOfSight(stance.x(), stance.y() + HunterPosture.eye(crouched), stance.z(),
                hit.x() + .018 * dx, hit.y(), hit.z() + .018 * dz), label + " obscured face " + crouched);
        }
    }

    private static void sweep(HouseMap map, List<Vec> road, double height, String label) {
        var from = road.get(0);
        require(map.traversable(from.x(), from.y(), from.z(), height), "Blocked route start " + label);
        for (int i = 1; i < road.size(); i++) {
            var to = road.get(i);
            var start = from;
            int n = Math.max(1, (int)Math.ceil(Math.hypot(to.x() - start.x(), to.z() - start.z()) / .30));
            for (int j = 1; j <= n; j++) {
                double f = j / (double)n;
                double x = start.x() + (to.x() - start.x()) * f;
                double z = start.z() + (to.z() - start.z()) * f;
                var next = map.resolveMove(from, x, z, height);
                require(next != null && Math.abs(next.y()) < .01, "Blocked swept route " + label + " at " + x + " " + z);
                from = next;
            }
        }
    }

    private static void capture(HouseMap map, Path file, double x, double z, double aimX, double aimZ, double pitch) throws Exception {
        require(map.traversable(x, 0, z), "Capture camera must stand on an accessible floor");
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
        ImageIO.write(view.image(), "png", file.toFile());
    }

    private static Vec point(String[] row, int start) {
        return new Vec(Double.parseDouble(row[start]), Double.parseDouble(row[start + 1]), Double.parseDouble(row[start + 2]));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
