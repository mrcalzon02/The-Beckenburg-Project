package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.editor.EditorGlbReader;

/** Checks the measured Academy residential fit on the real named native loader. */
final class AcademyResidentialFurnishingReview {
    private static final String DINING = "beckenburg.review.academyDiningFurnishings";
    private static final String RESIDENTIAL = "beckenburg.review.academyResidentialFurnishings";
    private static final Set<String> ROOMS = Set.of("visitor-wc","student-wc","student-change","student-shower","study","dorm-3");
    private static final double[] POSTURES = {HunterPosture.STANDING_HEIGHT, HunterPosture.CROUCH_HEIGHT};

    public static void main(String[] args) throws Exception {
        if (args.length != 4 || !Set.of("parent","overlay","residential").contains(args[0])) {
            throw new IllegalArgumentException("AcademyResidentialFurnishingReview <parent|overlay|residential> <packet> <collision-sha> <output>");
        }
        boolean fitted = !args[0].equals("parent");
        boolean packaged = args[0].equals("residential");
        Path packet = Path.of(args[1]);
        Path output = Files.createDirectories(Path.of(args[3]));
        System.clearProperty(DINING);
        System.clearProperty(RESIDENTIAL);
        System.setProperty(packaged ? RESIDENTIAL : DINING, "true");
        var map = new HouseMap(HouseMap.Site.ACADEMY);
        var scene = map.nativeInvestigation();
        require(scene != null && map.valid() && RitualSites.valid(map), "Invalid measured Academy");
        require(scene.physics().sha256().equals(args[2]), "Unexpected collision authority " + scene.physics().sha256());
        require(scene == HouseMap.forNetworkRevision(HouseMap.Site.ACADEMY, map.level().revision()).nativeInvestigation(),
            "Named network revision does not bind the same measured scene");
        require(scene.spaces().size() == 61 && scene.spaces().stream().filter(NativeInvestigationScene.Space::accessible).count() == 38
                && scene.doors().size() == 4, "Accessibility, context or real door count changed");
        require(map.spawn(9).equals(new Vec(37,3.6,10)) && map.spawn(10).equals(new Vec(51,3.6,38.5))
                && map.traversable(51,3.6,38), "Sleeping/study spawn or study ritual stance moved");

        String prefix = "/org/beckenburg/sites/academy/" + (packaged ? "residential/" : "dining/");
        verifyFurniture(scene, prefix, fitted);
        if (fitted) {
            for (String member : List.of("source-hashes.tsv","surveyed-thresholds.glb","surveyed-thresholds.hcs2")) {
                try (var resource = AcademyResidentialFurnishingReview.class.getResourceAsStream(prefix + member)) {
                    require(resource != null && Arrays.equals(resource.readAllBytes(),Files.readAllBytes(packet.resolve(member))),
                        "Mounted Academy asset does not equal source " + member);
                }
            }
        }

        var study = scene.doors().stream().map(NativeInvestigationDoor::spec).filter(d -> d.portal().id() == 1702)
            .findFirst().orElseThrow();
        require(NativeSchoolInteriorReview.sweep(scene.physics(),study), "Study door full swing intersects furnishing");
        NativeSchoolInteriorReview.audit(map,study,false);
        map.toggleDoor(1702,System.nanoTime()-2_000_000_000L);
        NativeSchoolInteriorReview.audit(map,study,true);

        var routes = new LinkedHashMap<String,List<Vec>>();
        int faces = 0;
        for (String line : Files.readAllLines(packet.resolve("runtime-probes.tsv"))) {
            String[] row = line.split("\t");
            switch (row[0]) {
                case "ROUTE" -> routes.computeIfAbsent(row[1],key -> new ArrayList<>()).add(point(row,2));
                case "FACE" -> {
                    workingFace(map,row);
                    faces++;
                }
                default -> throw new AssertionError("Unknown probe " + line);
            }
        }
        require(faces == 18 && routes.size() == 28, "Incomplete residential probe coverage");
        for (var route : routes.entrySet()) {
            walkBothWays(map, route.getValue(), route.getKey());
        }
        verifyPrivacyAndShowers(scene, fitted);
        if (fitted) {
            for (double x : new double[]{14.67,17.63}) {
                var entrance = new Vec(x,3.6,10.62);
                var inside = new Vec(x,3.602,9.83);
                walkBothWays(map,List.of(entrance,inside),"shower tray " + x);
            }
        }
        for (var camera : List.of(
            new Camera("visitor-wc", new Vec(32.32,0,47.04), new Vec(34.72,.92,47.04)),
            new Camera("student-wc", new Vec(10,3.6,13.35), new Vec(9.84,4.51,9.95)),
            new Camera("student-handwash", new Vec(10.08,3.6,12.33), new Vec(7.60,4.58,12.48)),
            new Camera("student-change", new Vec(17,3.6,15.19), new Vec(11.96,4.72,18.52)),
            new Camera("student-shower", new Vec(16,3.6,13.36), new Vec(16,4.67,9.80)),
            new Camera("study", new Vec(47.1,3.6,38.51), new Vec(53.60,4.29,38.61)),
            new Camera("study-desks", new Vec(52.30,3.6,37.75), new Vec(49.00,4.38,34.42)),
            new Camera("dormitory", new Vec(37,3.6,11.22), new Vec(37,4.54,7.48))
        )) {
            capture(map,camera,output);
        }
        String status = "revision\t" + map.level().revision() + "\ncollision\t" + scene.physics().sha256()
            + "\nworking_faces\t" + faces + "\nroutes\t" + routes.size()
            + "\nshower_access\t" + (fitted ? "two enterable flush trays" : "bare parent slabs") + "\n";
        Files.writeString(output.resolve("residential-runtime.tsv"),status);
        System.out.println("PASS 18 working faces, 28 bidirectional standing/crouched routes, study door sweep/open/closed, eight supported cameras");
        System.out.print(status);
    }

    private static void verifyFurniture(NativeInvestigationScene scene,String prefix,boolean fitted) throws Exception {
        try (var resource = AcademyResidentialFurnishingReview.class.getResourceAsStream(prefix + "surveyed-thresholds.glb")) {
            require(resource != null, "Missing packaged Academy GLB");
            var level = EditorGlbReader.readLevel(resource.readAllBytes());
            require(level.faces().size() == scene.model().triangles().size(), "Renderer did not mount the checked GLB");
            var nodes = (List<?>)level.root().get("nodes");
            var present = new LinkedHashMap<String,Set<String>>();
            for (var face : level.faces()) {
                var node = (Map<?,?>)nodes.get(face.primitive().node());
                if (node.get("extras") instanceof Map<?,?> data && data.get("placement_id") instanceof String id
                        && id.startsWith("ACADEMY:")) {
                    String room = id.split(":")[1];
                    present.computeIfAbsent(room,key -> new HashSet<>()).add(id);
                }
            }
            require(present.get("lecture").size() == 33 && present.get("dining").size() == 5
                    && present.get("kitchen").size() == 4 && present.get("serving").size() == 2,
                "The cumulative lecture or dining furnishings were replaced");
            int count = ROOMS.stream().mapToInt(room -> present.getOrDefault(room,Set.of()).size()).sum();
            require(count == (fitted ? 22 : 0), "Wrong new fixture count " + count);
            if (fitted) {
                require(present.keySet().containsAll(ROOMS),"One residential room is still empty");
            }
        }
    }

    private static void workingFace(HouseMap map,String[] row) {
        var stance = point(row,4);
        var target = point(row,9);
        var near = new Vec(target.x() + .024 * Double.parseDouble(row[7]),target.y(),
            target.z() + .024 * Double.parseDouble(row[8]));
        require(row[3].equals(map.architecturalRoomAt(stance.x(),stance.y(),stance.z())), "Working stance changed owner " + row[1]);
        for (boolean crouched : new boolean[]{false,true}) {
            require(HunterPosture.fits(map,stance,crouched),"Blocked work stance " + row[1] + " " + crouched);
            require(map.clearLineOfSight(stance.x(),stance.y()+HunterPosture.eye(crouched),stance.z(),near.x(),near.y(),near.z()),
                "Working face obscured " + row[1] + " " + row[2] + " " + crouched);
        }
    }

    private static void verifyPrivacyAndShowers(NativeInvestigationScene scene,boolean fitted) {
        for (double y : new double[]{4.52,5.08,5.22}) {
            boolean open = scene.physics().clearSight(new Vec(8.70,y,9.95),new Vec(11.30,y,9.95));
            require(open != fitted,"Screened WC does not separate the two bays at " + y);
        }
        for (double x : new double[]{14.67,17.63}) {
            var bearing = scene.physics().support(x,9.83,3.6,.2);
            require(bearing != null && Math.abs(bearing.y()-(fitted ? 3.602 : 3.6))<.002,
                "Missing real receiving floor at shower " + x);
        }
    }

    private static void walkBothWays(HouseMap map,List<Vec> points,String label) {
        var reversed = new ArrayList<>(points);
        Collections.reverse(reversed);
        for (double posture : POSTURES) {
            NativeSchoolInteriorReview.walk(map,points,posture,label);
            NativeSchoolInteriorReview.walk(map,reversed,posture,label + " return");
        }
    }

    private record Camera(String label, Vec from, Vec aim) {}

    private static void capture(HouseMap map,Camera camera,Path output) throws Exception {
        Vec from = camera.from(), aim = camera.aim();
        require(map.traversable(from.x(),from.y(),from.z()), "Unsupported camera " + camera.label());
        var view = new SceneRenderer();
        view.setRenderSize(880,580);
        view.setPsxPreset(PsxPipeline.Preset.OFF);
        view.roomLights = new RoomLighting();
        view.x = from.x();
        view.z = from.z();
        view.eyeHeight = from.y()+HunterPosture.STANDING_EYE;
        view.yaw = Math.atan2(aim.x()-from.x(),aim.z()-from.z());
        view.pitch = Math.atan2(aim.y()-view.eyeHeight,Math.hypot(aim.x()-from.x(),aim.z()-from.z()));
        view.lamp = true;
        view.setLampHardware(EquipmentTiers.Tier.III,false);
        view.environmentLight = 1.35;
        view.drawNetwork(map,List.of(),-1,2.5);
        require(ImageIO.write(view.image(),"png",output.resolve("academy-"+camera.label()+".png").toFile()), "PNG codec unavailable");
    }

    private static Vec point(String[] row,int index) {
        return new Vec(Double.parseDouble(row[index]),Double.parseDouble(row[index+1]),Double.parseDouble(row[index+2]));
    }

    private static void require(boolean condition,String detail) {
        if (!condition) throw new AssertionError(detail);
    }
}
