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

/** Captures matched floor-level views of the Greywater refuse spaces. */
public final class GreywaterRefuseReview {
    private static final String REFUSE = "beckenburg.review.greywaterRefuse";
    private static final String EQUIPMENT = "beckenburg.review.greywaterProductionEquipment";
    private static final String MATERIAL = "Beckenburg site finish / Greywater / ";
    private static final String EQUIPMENT_COLLISION = "05345fa5049f7447e460428f9b0ee5623e042bd4adc4996713526b2286527d1e";
    private static final String REFUSE_COLLISION = "481844bb4dddc8867c227a4f376ac4afa2d5474e104d7b5199b0abd1d4b801df";
    private record View(String name, Vec eye, Vec target) {}
    private static final List<View> CAMERAS = List.of(
        new View("line-wide", new Vec(38.5,1.62,48.4), new Vec(42.20,.56,46.42)),
        new View("line-reject", new Vec(39.5,1.62,47.25), new Vec(41.77,.26,47.27)),
        new View("line-close", new Vec(41.03,1.62,46.91), new Vec(41.90,.20,47.46)),
        new View("wash-context", new Vec(19.35,1.62,48.14), new Vec(21.82,.49,45.40)),
        new View("wash-close", new Vec(22.30,1.62,46.84), new Vec(22.285,.43,45.43)),
        new View("receiving-context", new Vec(57.8,1.62,33.25), new Vec(60.14,.43,29.20)),
        new View("receiving-close", new Vec(60.31,1.62,30.88), new Vec(60.48,.15,29.22)));

    private GreywaterRefuseReview() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 2 || !List.of("locked","overlay","packaged").contains(args[1])) {
            throw new IllegalArgumentException("GreywaterRefuseReview <output> <locked|overlay|packaged>");
        }
        var output = Files.createDirectories(Path.of(args[0]));
        boolean locked = args[1].equals("locked");
        System.setProperty(EQUIPMENT, "true");
        if (args[1].equals("packaged")) System.setProperty(REFUSE, "true");
        else System.clearProperty(REFUSE);
        var map = new HouseMap(HouseMap.Site.GREYWATER);
        var scene = map.nativeInvestigation();
        require(map.valid() && RitualSites.valid(map) && scene != null && scene.physics().sha256().equals(locked ? EQUIPMENT_COLLISION : REFUSE_COLLISION),
            "Greywater collision or mission authority differs");
        require(HouseMap.forNetworkRevision(HouseMap.Site.GREYWATER,map.level().revision()).level().equals(map.level()),
            "The native Greywater revision is unavailable to the network constructor");
        var roles = new TreeMap<String,Integer>();
        for(var face: scene.model().triangles()) {
            String name=GlbProps.materialName(face.material());
            if(name.startsWith(MATERIAL))roles.merge(name.substring(MATERIAL.length()),1,Integer::sum);
        }
        require(roles.size()==9 && roles.values().stream().mapToInt(Integer::intValue).sum()==883,
            "Missing Greywater role or native face coverage " + roles);
        for (double z : new double[]{45.335, 46.63}) {
            var feet = new Vec(40.30, 0, z);
            double tinX = z < 46 ? 41.79 : 41.85;
            require(HunterPosture.fits(map, feet, false)
                && map.clearLineOfSight(feet.x(), HunterPosture.eye(false), feet.z(), tinX, .948, z),
                "The west reject-tin approach is blocked at " + feet);
        }
        for(var door:scene.doors()) map.toggleDoor(door.spec().portal().id(),System.nanoTime()-2_000_000_000L);
        var renderer = new SceneRenderer();
        renderer.setRenderSize(880,552);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.setLampHardware(EquipmentTiers.Tier.III,false);
        renderer.roomLights = new RoomLighting();
        renderer.environmentLight = 1.12;
        renderer.lamp = true;
        try(var counts=Files.newBufferedWriter(output.resolve("readback.tsv"))) {
            counts.write("view\trgb_sha256\tdepth_sha256\n");
            for(var camera:CAMERAS) {
                var eye=camera.eye();var target=camera.target();
                var feet=new Vec(eye.x(),eye.y()-HunterPosture.STANDING_EYE,eye.z());
                require(HunterPosture.fits(map,feet,false),"Unsupported supported review camera " + camera.name());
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
