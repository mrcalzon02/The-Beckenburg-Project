package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

/** Checks the walking routes, cabinet and basin reaches, and standing views in the Parish service rooms. */
final class ParishServiceFurnishingReview {
    private static final String DETAIL_PROPERTY = "beckenburg.review.parishDetail";
    private static final String STEM = "parish-service-furnishings";
    private static final int VESTRY_DOOR = 1509;

    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("Expected packet and evidence directory");
        Path packet = Path.of(args[0]);
        Path output = Files.createDirectories(Path.of(args[1]));
        System.setProperty(DETAIL_PROPERTY, "true");
        System.clearProperty(ParishNativeLevel.SERVICE_FURNISHINGS_PROPERTY);
        var before = new HouseMap(HouseMap.Site.CHURCH);
        var after = packaged(packet, before);
        require(before.valid() && after.valid() && RitualSites.valid(after), "Parish definition lost ritual validity");
        require(after.nativeInvestigation().physics().componentCount()
                == before.nativeInvestigation().physics().componentCount() + 17, "Vault and furnishings collision count");
        var cases = new ArrayList<>(List.of("check\tresult", "native_after\t" + after.nativeInvestigation().revision()));
        for (var map : List.of(before, after)) {
            var outside = map.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec)
                .filter(spec -> spec.portal().id() == VESTRY_DOOR).findFirst().orElseThrow();
            require(NativeSchoolInteriorReview.sweep(map.nativeInvestigation().physics(), outside), "Vestry door sweep");
            NativeSchoolInteriorReview.audit(map, outside, false);
            map.toggleDoor(VESTRY_DOOR, System.nanoTime() - 2_000_000_000L);
            NativeSchoolInteriorReview.audit(map, outside, true);
        }
        pass(cases, "vestry-door", "Original doorway and fully swept open and closed source");

        var routeNames = new java.util.HashSet<String>();
        for (String line : Files.readAllLines(packet.resolve("service-routes.tsv"))) {
            String[] parts = line.split("\t");
            require(routeNames.add(parts[0]), "Duplicate service route " + parts[0]);
            var route = new ArrayList<Vec>();
            for (int index=1; index<parts.length; index+=3) {
                route.add(new Vec(Double.parseDouble(parts[index]), Double.parseDouble(parts[index+1]),
                    Double.parseDouble(parts[index+2])));
            }
            var back = new ArrayList<>(route);
            Collections.reverse(back);
            for (var map : List.of(before, after)) {
                for (double height : new double[]{HunterPosture.STANDING_HEIGHT, HunterPosture.CROUCH_HEIGHT}) {
                    walk(map, route, height, parts[0]);
                    walk(map, back, height, parts[0] + " return");
                }
            }
            pass(cases, parts[0], "Both postures and directions in the exact baseline and fitted mount");
        }
        require(routeNames.size() == 19, "Expected all 19 service approaches");

        require(!after.traversable(14.22,0,26.56) && before.traversable(14.22,0,26.56), "Filing cabinet collision");
        require(!after.traversable(33.49,0,12.70) && before.traversable(33.49,0,12.70), "Vestment wardrobe collision");
        require(after.clearLineOfSight(11.32,1.13,23.08,11.32,1.13,24.92), "Mutual visitor sightline");
        workingFace(after, "filing cabinet", new Vec(14.22,1.643,27.70), new Vec(14.22,1.643,26.77));
        workingFace(after, "side table", new Vec(11.32,.65,24), new Vec(10.65,.65,24));
        workingFace(after, "pedestal basin", new Vec(32.58,.867,8), new Vec(33.50,.867,8));
        workingFace(after, "vestment wardrobe", new Vec(32.55,.91,12.15), new Vec(33.41,.91,12.15));
        pass(cases,"working-geometry", "Opposing visitor sightline, four accessible collision faces, and storage occupancy");

        for (var map : List.of(before, after)) {
            String suffix = map == before ? "before" : "fitted";
            capture(map, new Vec(13.45,0,28.85),new Vec(12.01,.95,27.00),output.resolve("office-" + suffix + ".png"));
            capture(map, new Vec(13.10,0,24.04),new Vec(11.23,.9,24),output.resolve("consultation-" + suffix + ".png"));
            capture(map, new Vec(31.56,0,7.95),new Vec(33.4,.9,8),output.resolve("wash-" + suffix + ".png"));
            capture(map, new Vec(31.70,0,11.68),new Vec(33.49,1.10,12.70),output.resolve("vestments-" + suffix + ".png"));
        }
        pass(cases,"matched-views", "Four exact player-height before and fitted camera pairs");
        Files.write(output.resolve("receipt.tsv"), cases);
    }

    private static HouseMap packaged(Path packet, HouseMap before) throws Exception {
        String folder = "/org/beckenburg/sites/church/service-furnishings/";
        for (String member : List.of(STEM + ".glb", STEM + ".hcs2", "source-hashes.tsv", "runtime-input.tsv")) {
            try (var input = ParishServiceFurnishingReview.class.getResourceAsStream(folder + member)) {
                require(input != null && Arrays.equals(input.readAllBytes(), Files.readAllBytes(packet.resolve(member))),
                    "Packaged Parish resource differs from " + member);
            }
        }
        System.setProperty(ParishNativeLevel.SERVICE_FURNISHINGS_PROPERTY, "true");
        var after = new HouseMap(HouseMap.Site.CHURCH);
        var scene = after.nativeInvestigation();
        String hcsSha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
            .digest(Files.readAllBytes(packet.resolve(STEM + ".hcs2"))));
        require(scene.physics().sha256().equals(hcsSha) && !after.level().revision().equals(before.level().revision())
            && HouseMap.forNetworkRevision(HouseMap.Site.CHURCH, after.level().revision()).nativeInvestigation() == scene,
            "Packaged dispatch did not select the revision-bound native scene");
        return after;
    }

    private static void walk(HouseMap map, List<Vec> points, double height, String name) {
        Vec start = points.get(0);
        Double support = map.supportNear(start.x(),start.z(),start.y());
        require(support != null, "Missing support for " + name + " at " + start);
        Vec feet = new Vec(start.x(),support,start.z());
        for (Vec target : points.subList(1,points.size())) {
            Vec from = feet;
            int count = Math.max(1,(int)Math.ceil(Math.hypot(target.x()-from.x(),target.z()-from.z())/.05));
            for (int hop=1;hop<=count;hop++) {
                double t = (double)hop/count;
                double x = from.x() + (target.x()-from.x())*t;
                double z = from.z() + (target.z()-from.z())*t;
                feet = map.resolveMove(feet,x,z,height);
                require(feet!=null && Math.hypot(feet.x()-x,feet.z()-z)<.015 && map.roomAt(feet.x(),feet.y(),feet.z())>=0,
                    "Blocked " + name + " at " + x + ", " + z);
            }
        }
    }

    private static void workingFace(HouseMap map, String label, Vec start, Vec end) {
        require(map.traversable(start.x(),0,start.z()), "No stance at " + label);
        require(!map.clearObjectPath(start.x(),start.y(),start.z(),end.x(),end.y(),end.z(),.012,.012), "Missing " + label + " face");
        Vec shortOfFace = new Vec(start.x()+(end.x()-start.x())*.38,start.y(),start.z()+(end.z()-start.z())*.38);
        require(map.clearLineOfSight(start.x(),start.y(),start.z(),shortOfFace.x(),shortOfFace.y(),shortOfFace.z()),
            "Obstructed approach to " + label);
    }

    private static void capture(HouseMap map, Vec feet, Vec look, Path path) throws Exception {
        require(map.traversable(feet.x(),feet.y(),feet.z()), "Unsupported camera " + feet);
        var renderer = new SceneRenderer();
        renderer.setRenderSize(880,580);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.x = feet.x();
        renderer.z = feet.z();
        renderer.eyeHeight = feet.y()+HunterPosture.STANDING_EYE;
        renderer.yaw = Math.atan2(look.x()-feet.x(),look.z()-feet.z());
        renderer.pitch = Math.atan2(look.y()-renderer.eyeHeight,Math.hypot(look.x()-feet.x(),look.z()-feet.z()));
        renderer.environmentLight = 1.35;
        renderer.lamp = true;
        renderer.setLampHardware(EquipmentTiers.Tier.III,false);
        renderer.drawNetwork(map,List.of(),-1,0);
        require(Arrays.stream(renderer.pixels()).distinct().count()>100,"Empty camera capture");
        require(ImageIO.write(renderer.image(),"png",path.toFile()),"Unable to write " + path);
    }

    private static void pass(List<String> cases, String name, String result) {
        String line = name + "\tPASS " + result;
        cases.add(line);
        System.out.println(line);
    }

    private static void require(boolean valid, String reason) {
        if (!valid) throw new IllegalStateException(reason);
    }
}
