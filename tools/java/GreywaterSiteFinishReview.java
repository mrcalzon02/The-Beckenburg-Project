package org.beckenburg;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.TreeMap;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

/** Captures the exact furnished Greywater source and the isolated site finish candidate. */
public final class GreywaterSiteFinishReview {
    private static final String PROCESSING = "beckenburg.review.greywaterProcessingFurnishings";
    private static final String FINISHES = "beckenburg.review.greywaterSiteFinishes";
    private static final String MATERIAL = "Beckenburg site finish / Greywater / ";
    private static final String COLLISION = "efae3593f5503f9da3306cec072725f339b5080776feb8af9ecb09344fbb3bba";
    private record View(String name, Vec eye, Vec target, boolean elevated) {}
    private static final List<View> CAMERAS = List.of(
        new View("processing", new Vec(38.6,1.62,48.9), new Vec(42.35,.85,43.3), false),
        new View("rinse-wet-route", new Vec(40.8,1.62,34.6), new Vec(39.2,.65,31.2), false),
        new View("cold-receiving", new Vec(56,1.62,34.1), new Vec(57.8,.60,29.2), false),
        new View("wash", new Vec(16,1.62,50), new Vec(12.9,.85,53.05), false),
        new View("boiler", new Vec(16,1.62,35), new Vec(21.7,.75,35.15), false),
        new View("gallery", new Vec(27,4.62,41), new Vec(26.45,3.05,35.2), false),
        new View("loading-approach", new Vec(36,1.62,59.7), new Vec(36,.30,55.4), false),
        new View("east-slate", new Vec(41.0,13.1,50.1), new Vec(40.25,8.82,45.6), true),
        new View("west-slate", new Vec(29,13.5,51.5), new Vec(29.6,8.1,46.0), true),
        new View("south-eave", new Vec(42,13.8,61), new Vec(37,9.8,54), true));

    private GreywaterSiteFinishReview() {}

    public static void main(String[] args) throws Exception {
        if(args.length!=2||!List.of("parent","overlay","packaged").contains(args[1])) {
            throw new IllegalArgumentException("GreywaterSiteFinishReview <output> <parent|overlay|packaged>");
        }
        var output = Files.createDirectories(Path.of(args[0]));
        System.setProperty(PROCESSING, "true");
        if (args[1].equals("packaged")) System.setProperty(FINISHES, "true");
        var map = new HouseMap(HouseMap.Site.GREYWATER);
        var scene = map.nativeInvestigation();
        require(map.valid() && RitualSites.valid(map) && scene != null && scene.physics().sha256().equals(COLLISION),
            "Greywater collision or mission authority differs");
        require(HouseMap.forNetworkRevision(HouseMap.Site.GREYWATER,map.level().revision()).level().equals(map.level()),
            "The native Greywater revision is unavailable to the network constructor");
        var roles = new TreeMap<String,Integer>();
        for(var face: scene.model().triangles()) {
            String name=GlbProps.materialName(face.material());
            if(name.startsWith(MATERIAL))roles.merge(name.substring(MATERIAL.length()),1,Integer::sum);
        }
        if (args[1].equals("parent")) require(roles.isEmpty(), "The stock source must be plain");
        else require(roles.size()==9 && roles.values().stream().mapToInt(Integer::intValue).sum()==883,
            "Missing Greywater role or native face coverage " + roles);
        for(var door:scene.doors()) map.toggleDoor(door.spec().portal().id(),System.nanoTime()-2_000_000_000L);
        var renderer = new SceneRenderer();
        renderer.setRenderSize(880,552);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.setLampHardware(EquipmentTiers.Tier.III,false);
        renderer.roomLights = new RoomLighting();
        renderer.environmentLight = 1.35;
        renderer.lamp = true;
        try(var counts=Files.newBufferedWriter(output.resolve("readback.tsv"))) {
            counts.write("view\trgb_sha256\tdepth_sha256\n");
            for(var camera:CAMERAS) {
                var eye=camera.eye();var target=camera.target();
                var feet=new Vec(eye.x(),eye.y()-HunterPosture.STANDING_EYE,eye.z());
                require(camera.elevated||HunterPosture.fits(map,feet,false),"Unsupported supported review camera " + camera.name());
                renderer.x=eye.x();renderer.z=eye.z();renderer.eyeHeight=eye.y();
                renderer.yaw=Math.atan2(target.x()-eye.x(),target.z()-eye.z());
                renderer.pitch=Math.atan2(target.y()-eye.y(),Math.hypot(eye.x()-target.x(),eye.z()-target.z()));
                renderer.drawNetwork(map,List.of(),-1,2.5);
                var color=ByteBuffer.allocate(renderer.pixels().length*Integer.BYTES);
                for(int pixel:renderer.pixels())color.putInt(pixel);
                var depth=ByteBuffer.allocate(renderer.depths().length*Long.BYTES);
                int covered=0;
                for(double d:renderer.depths()){
                    if(Double.isFinite(d))covered++;
                    depth.putLong(Double.doubleToRawLongBits(d));
                }
                require(covered>renderer.depths().length/4,"Insufficient actual geometry in " + camera.name());
                require(ImageIO.write(renderer.image(),"png",output.resolve(camera.name()+".png").toFile()),"Missing PNG encoder");
                var sha=MessageDigest.getInstance("SHA-256");
                counts.write(camera.name()+"\t"+HexFormat.of().formatHex(sha.digest(color.array()))+"\t"
                    +HexFormat.of().formatHex(sha.digest(depth.array()))+"\n");
            }
        }
        Files.writeString(output.resolve("revision.txt"),map.level().revision()+"\n"+roles+"\n");
        System.out.println("PASS " + map.level().revision() + " " + CAMERAS.size() + " native views " + roles);
    }

    private static void require(boolean value,String reason) {
        if(!value)throw new IllegalStateException(reason);
    }
}
