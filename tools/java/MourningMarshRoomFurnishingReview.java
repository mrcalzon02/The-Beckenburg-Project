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

/** Verifies the actual room fixtures, door swings, refuge and raised routes in the selected packet. */
public final class MourningMarshRoomFurnishingReview {
    private static final HouseMap.Site SITE = HouseMap.Site.MOURNING_MARSH;
    private static final String MODEL = "/org/beckenburg/sites/wld-11/marsh-review.glb";
    private static final double[] HEIGHTS = {HunterPosture.STANDING_HEIGHT, HunterPosture.CROUCH_HEIGHT};

    public static void main(String[] args) throws Exception {
        Path probes = Path.of(args[0]), output = Files.createDirectories(Path.of(args[1]));
        boolean fitted = Boolean.parseBoolean(args[2]);
        String resource = args.length > 3 ? args[3] : MODEL;
        var map = new HouseMap(SITE);
        var scene = map.nativeInvestigation();
        var peer = HouseMap.forNetworkRevision(SITE, map.level().revision());
        require(scene != null && scene == peer.nativeInvestigation() && map.valid() && RitualSites.valid(map),
            "Native map, rites or network identity changed");
        require(scene.doors().size() == 7 && scene.spaces().size() == 15, "Keep measured Marsh rooms and seven fitted frames");
        int meshes = inspectActiveMeshes(scene, resource, fitted);
        openAndAudit(map, peer, 981);
        openAndAudit(map, peer, 985);
        checkRefuge(map);
        checkSwitch(map, 1, new Vec(53.3, 1.2, 43.1));
        checkSwitch(map, 6, new Vec(53.3, 1.2, 27.5));

        var routes = new LinkedHashMap<String, List<Vec>>();
        int bodies = 0, faces = 0;
        for (String row : Files.readAllLines(probes)) {
            var fields = row.split("\t");
            switch (fields[0]) {
                case "BODY" -> {
                    var at = point(fields, 2);
                    require(map.traversable(at.x(), at.y(), at.z()) != fitted, "Unexpected occupancy at " + fields[1]);
                    bodies++;
                }
                case "ROUTE" -> routes.computeIfAbsent(fields[1], ignored -> new ArrayList<>()).add(point(fields, 2));
                case "FACE" -> {
                    checkFace(map, fields);
                    faces++;
                }
                default -> throw new AssertionError(row);
            }
        }
        require(bodies == 10 && faces == 5 && routes.size() == 14, "Incomplete room proof");
        for (var route : routes.entrySet()) bothWays(map, route.getValue(), route.getKey());
        capture(map, output.resolve("east-stilt-house.png"), new Vec(53.9, 1.2, 45.95), new Vec(61.0, 2.1, 42.5));
        capture(map, output.resolve("fishing-shack.png"), new Vec(53.8, 1.2, 24.9), new Vec(60.3, 2.1, 25.5));
        capture(map, output.resolve("fishing-shack-sorting.png"), new Vec(56.8, 1.2, 22.75), new Vec(59.65, 2.20, 20.25));
        var report = List.of("check\tvalue", "revision\t" + map.level().revision(), "collision_sha256\t" + scene.physics().sha256(),
            "native_triangles\t" + scene.model().triangles().size(), "furnishing_assemblies\t" + (fitted ? 11 : 0),
            "furnishing_meshes\t" + meshes, "floor_contacts\t" + (fitted ? bodies : 0),
            "routes\t" + routes.size() + " both directions and postures", "working_faces\t" + faces + " reached in both postures",
            "retained_doors\t981 and 985 passed open/closed swings, optical and movement replay",
            "retained_refuge\teast house entry, rear and reversible exterior access passed in both postures",
            "retained_switches\tboth wall switch faces reachable in both postures");
        Files.write(output.resolve("rooms-runtime.tsv"), report);
        report.forEach(System.out::println);
    }

    private static int inspectActiveMeshes(NativeInvestigationScene scene, String resource, boolean fitted) throws Exception {
        try (var stream = MourningMarshRoomFurnishingReview.class.getResourceAsStream(resource)) {
            require(stream != null, "Missing selected Marsh GLB");
            var glb = EditorGlbReader.readLevel(stream.readAllBytes());
            require(glb.faces().size() == scene.model().triangles().size(), "Proof must read the actual loaded GLB");
            var nodes = (List<?>)glb.root().get("nodes");
            var placements = new HashSet<String>();
            var meshes = new HashSet<Integer>();
            for (var face : glb.faces()) {
                int index = face.primitive().node();
                var raw = (Map<?, ?>)nodes.get(index);
                if (!(raw.get("extras") instanceof Map<?, ?> extra) || !(extra.get("placement_id") instanceof String id)) continue;
                if (!id.startsWith("WLD-11:house-b:") && !id.startsWith("WLD-11:shack:")) continue;
                placements.add(id);
                meshes.add(index);
            }
            require(placements.size() == (fitted ? 11 : 0) && meshes.size() == (fitted ? 12 : 0), "Incorrect active room furnishing coverage");
            return meshes.size();
        }
    }

    private static void openAndAudit(HouseMap map, HouseMap peer, int portal) {
        var scene = map.nativeInvestigation();
        var spec = scene.doors().stream().map(NativeInvestigationDoor::spec).filter(s -> s.portal().id() == portal).findFirst().orElseThrow();
        require(NativeSchoolInteriorReview.sweep(scene.physics(), spec), "Furnishings obstruct door swing " + portal);
        NativeSchoolInteriorReview.audit(map, spec, false);
        map.toggleDoor(portal, System.nanoTime() - 2_000_000_000L);
        peer.applyDoorSnapshot(map.doorSnapshot());
        NativeSchoolInteriorReview.audit(map, spec, true);
        NativeSchoolInteriorReview.audit(peer, spec, true);
    }

    private static void checkRefuge(HouseMap map) {
        var refuge = map.level().socket("hide", 1);
        require(refuge != null && refuge.id().equals("marsh-house-b-cupboard"), "East house refuge changed identity");
        var outside = LevelClosets.world(refuge, 0, 0, 1.24);
        var entry = LevelClosets.world(refuge, 0, 0, .22);
        var rear = LevelClosets.world(refuge, 0, 0, -.20);
        require(!SafeAreaBarrier.protectedAt(map, outside.x(), outside.y(), outside.z())
            && SafeAreaBarrier.protectedAt(map, entry.x(), entry.y(), entry.z())
            && SafeAreaBarrier.protectedAt(map, rear.x(), rear.y(), rear.z()), "Check the original physical refuge interior and boundary");
        bothWays(map, List.of(new Vec(59, 1.2, 46), new Vec(61.5, 1.2, 49), outside, entry, rear), "east house hiding route");
    }

    private static void checkSwitch(HouseMap map, int owner, Vec stance) {
        var control = map.level().socket("switch", owner);
        require(control != null, "Missing retained room switch " + owner);
        var target = new Vec(control.x() + .035, control.y(), control.z());
        for (boolean crouched : new boolean[]{false, true}) {
            require(HunterPosture.fits(map, stance, crouched) && sight(map, stance, crouched, target), "Furnishings block retained switch " + owner);
        }
    }

    private static void checkFace(HouseMap map, String[] fields) {
        Vec stance = point(fields, 4), hit = point(fields, 9);
        double dx = Double.parseDouble(fields[7]), dz = Double.parseDouble(fields[8]);
        Vec target = new Vec(hit.x() + .018 * dx, hit.y(), hit.z() + .018 * dz);
        String label = fields[1] + " " + fields[2];
        require(fields[3].equals(map.architecturalRoomAt(stance.x(), stance.y(), stance.z())), "Misowned " + label);
        for (boolean crouched : new boolean[]{false, true}) {
            require(HunterPosture.fits(map, stance, crouched) && sight(map, stance, crouched, target), "Blocked working face " + label);
        }
    }

    private static boolean sight(HouseMap map, Vec stance, boolean crouched, Vec hit) {
        return map.clearLineOfSight(stance.x(), stance.y() + HunterPosture.eye(crouched), stance.z(), hit.x(), hit.y(), hit.z());
    }

    private static void bothWays(HouseMap map, List<Vec> forward, String label) {
        var reverse = new ArrayList<>(forward);
        Collections.reverse(reverse);
        for (double height : HEIGHTS) {
            NativeSchoolInteriorReview.walk(map, forward, height, label);
            NativeSchoolInteriorReview.walk(map, reverse, height, label);
        }
    }

    private static void capture(HouseMap map, Path path, Vec feet, Vec target) throws Exception {
        require(map.traversable(feet.x(), feet.y(), feet.z()), "Capture must stand on the raised deck");
        var view = new SceneRenderer();
        view.setRenderSize(768, 480);
        view.setPsxPreset(PsxPipeline.Preset.OFF);
        view.roomLights = new RoomLighting();
        view.x = feet.x();
        view.z = feet.z();
        view.eyeHeight = feet.y() + HunterPosture.STANDING_EYE;
        view.yaw = Math.atan2(target.x() - feet.x(), target.z() - feet.z());
        view.pitch = Math.atan2(target.y() - view.eyeHeight, Math.hypot(target.x() - feet.x(), target.z() - feet.z()));
        view.lamp = true;
        view.setLampHardware(EquipmentTiers.Tier.III, false);
        view.drawNetwork(map, List.of(), -1, 2.5);
        ImageIO.write(view.image(), "png", path.toFile());
    }

    private static Vec point(String[] fields, int index) {
        return new Vec(Double.parseDouble(fields[index]), Double.parseDouble(fields[index + 1]), Double.parseDouble(fields[index + 2]));
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
