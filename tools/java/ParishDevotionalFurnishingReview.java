package org.beckenburg;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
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

final class ParishDevotionalFurnishingReview {
    private static final Vec COVER = new Vec(11.65,0,19.04);
    private static final String STEM = "parish-devotional-furnishings";
    private static final Path PACKET = Path.of(System.getProperty("beckenburg.review.devotionalPacket",
        "development/levels/rebuild/parish-devotional-pass"));
    private static final List<Vec> APPROACH = List.of(
        new Vec(16,0,22), new Vec(15.05,0,20), new Vec(14,0,20), new Vec(12.55,0,20),
        new Vec(12.55,0,19.10), COVER);
    private static final List<Vec> RETAINED = List.of(
        new Vec(16,0,22), new Vec(15.05,0,20), new Vec(14,0,20), new Vec(12,0,20));

    private record Pose(String name, Vec feet, Vec target, boolean lamp, boolean power) {}

    private static final List<Pose> POSES = List.of(
        new Pose("confessional",new Vec(13.24,0,21.28),new Vec(11.97,1.20,19.44),true,true),
        new Pose("confessional-opening",new Vec(12.55,0,21.25),new Vec(12.18,1.20,19.40),true,true),
        new Pose("chapel-north-prayer",new Vec(28.75,0,16.20),new Vec(26.45,1.25,15.70),true,true),
        new Pose("chapel-south-prayer",new Vec(28.68,0,23.20),new Vec(26.45,1.24,23.70),true,true),
        new Pose("chapel-wall-candle",new Vec(27.95,0,16.4),new Vec(26.41,2.42,15.70),true,false),
        new Pose("nave-wall-candles",new Vec(21.92,0,24.15),new Vec(21.93,2.5,14.85),false,false)
    );

    private static void ensure(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static List<Vec> reverse(List<Vec> path) {
        var result = new ArrayList<>(path);
        Collections.reverse(result);
        return result;
    }

    private static void trace(AuthoredSitePhysics physics, List<Vec> path, double height, String label) {
        Vec current = path.get(0);
        for (int i=1; i<path.size(); i++) {
            var from = path.get(i-1);
            var to = path.get(i);
            int samples = (int)Math.ceil(Math.hypot(to.x()-from.x(),to.z()-from.z())/.035);
            for (int j=1; j<=samples; j++) {
                double t = (double)j/samples;
                double x = from.x()+t*(to.x()-from.x()), z = from.z()+t*(to.z()-from.z());
                current = physics.resolveMove(current,x,z,height);
                if (current == null || Math.hypot(current.x()-x,current.z()-z)>=.004 || Math.abs(current.y()-to.y())>=.01) {
                    var blockers = physics.diagnosticBodyBlockers(new Vec(x,to.y(),z),height,AuthoredSitePhysics.RADIUS);
                    throw new AssertionError(label+" clearance at "+x+" / "+z+" from "+from+" to "+to+" reached "+current+" "+blockers);
                }
            }
        }
        System.out.println("PASS "+label+" "+height+" m body height");
    }

    private static void physical(AuthoredSitePhysics physics) {
        for (double height : new double[]{HunterPosture.STANDING_HEIGHT,HunterPosture.CROUCH_HEIGHT}) {
            trace(physics,RETAINED,height,"retained confessional passage");
            trace(physics,APPROACH,height,"booth approach and offset entry");
            trace(physics,reverse(APPROACH),height,"booth offset exit");
            for (double z : new double[]{15.70,23.70}) {
                var aisle = new Vec(28.56,0,z);
                var kneeler = new Vec(27.27,0,z);
                trace(physics,List.of(aisle,kneeler),height,"chapel prayer approach z="+z);
                trace(physics,List.of(kneeler,aisle),height,"chapel prayer exit z="+z);
            }
        }
        for (double dx : new double[]{-.28,0,.28}) for (double dz : new double[]{-.30,0,.32}) {
            Vec stance = new Vec(COVER.x()+dx,COVER.y(),COVER.z()+dz);
            ensure(physics.traversable(stance,HunterPosture.STANDING_HEIGHT),"Cover pocket point "+stance);
        }
        for (Vec from : List.of(new Vec(11.35,1.58,20.11),new Vec(11.85,1.58,20.50),new Vec(12.10,1.58,20.63))) {
            Vec tucked = new Vec(COVER.x(),1.17,COVER.z());
            ensure(!physics.clearSight(from,tucked),"Aisle can see tucked player through screen from "+from);
            ensure(!physics.clearEquipmentSegment(from,tucked),"Screen admitted equipment sweep from "+from);
        }
        ensure(physics.clearSight(new Vec(12.55,1.55,20.73),new Vec(12.55,1.55,19.09)),"Offset entry is visually blocked");
        System.out.println("PASS nine standing pocket points, three optical/equipment block pairs and one clear entry ray");
    }

    private static String sha(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static void exactResources() throws Exception {
        String root = "/org/beckenburg/sites/church/devotional-furnishings/";
        for (String file : List.of(STEM+".glb",STEM+".hcs2","runtime-input.tsv","source-hashes.tsv")) {
            try (var stream = ParishDevotionalFurnishingReview.class.getResourceAsStream(root+file)) {
                ensure(stream != null && Arrays.equals(stream.readAllBytes(),Files.readAllBytes(PACKET.resolve(file))),
                    "Exact packaged resource differs from signed source " + file);
            }
        }
        System.out.println("PASS four named archive resources match signed files byte for byte");
    }

    private static void saveFrames(HouseMap map, Path output) throws Exception {
        Files.createDirectories(output);
        var renderer = new SceneRenderer();
        renderer.setRenderSize(880,620);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.setLampHardware(EquipmentTiers.Tier.III,false);
        renderer.roomLights = new RoomLighting();
        renderer.environmentLight = 1.35;
        var receipt = new StringBuilder("pose\tpng_sha256\n");
        for (var pose : POSES) {
            var start = pose.feet();
            var support = map.nativeInvestigation().physics().support(start.x(),start.z(),start.y(),.22);
            ensure(support != null && map.traversable(start.x(),support.y(),start.z()),"Unsupported camera "+pose.name());
            renderer.x = start.x();
            renderer.z = start.z();
            renderer.eyeHeight = support.y()+HunterPosture.STANDING_EYE;
            var target = pose.target();
            renderer.pitch = Math.atan2(target.y()-renderer.eyeHeight,Math.hypot(target.x()-start.x(),target.z()-start.z()));
            renderer.yaw = Math.atan2(target.x()-start.x(),target.z()-start.z());
            renderer.lamp = pose.lamp();
            renderer.roomLights.setBreaker(pose.power());
            renderer.environmentPowerOn = renderer.roomLights.supplied();
            renderer.drawNetwork(map,List.of(),-1,2.5);
            Path png = output.resolve(pose.name()+".png");
            ensure(ImageIO.write(renderer.image(),"png",png.toFile()),"PNG encoder missing");
            receipt.append(pose.name()).append('\t').append(sha(Files.readAllBytes(png))).append('\n');
            if (Boolean.getBoolean("beckenburg.review.captureDepth")) {
                var stream = new BufferedOutputStream(Files.newOutputStream(output.resolve(pose.name()+".depth")));
                try (var depths = new DataOutputStream(stream)) {
                    for (double depth : renderer.depths()) depths.writeDouble(depth);
                }
            }
        }
        Files.writeString(output.resolve("capture-hashes.tsv"),receipt);
        System.out.println("PASS "+POSES.size()+" player-height Parish views with measured support");
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 2 && args[0].equals("physics")) {
            Path source = Path.of(args[1]);
            try (var stream = Files.newInputStream(source)) {
                physical(AuthoredSitePhysics.read(stream,sha(Files.readAllBytes(source)),List.of()));
            }
            return;
        }
        if (args.length != 3 || !List.of("before","fitted").contains(args[0]))
            throw new IllegalArgumentException("ParishDevotionalFurnishingReview (before|fitted) HCS2_SHA256 OUTPUT");
        var map = new HouseMap(HouseMap.Site.CHURCH);
        var scene = map.nativeInvestigation();
        ensure(map.valid() && scene != null && scene.physics().sha256().equals(args[1]),"Wrong packaged Parish revision");
        if (args[0].equals("fitted")) {
            exactResources();
            ensure(HouseMap.forNetworkRevision(HouseMap.Site.CHURCH,map.level().revision()).nativeInvestigation()==scene,
                "Named network lookup did not select exact devotional scene");
            physical(scene.physics());
        }
        saveFrames(map,Path.of(args[2]));
        System.out.println(map.level().revision()+" collision="+scene.physics().sha256()
            +" triangles="+scene.model().triangles().size()+" physicalComponents="+scene.physics().componentCount());
    }
}
