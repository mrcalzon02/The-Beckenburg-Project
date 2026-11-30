package org.beckenburg;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

/** Scratch runtime witness for Blackwater's existing records table. */
public final class BlackwaterShiftRegisterReview {
    private record View(String name, Vec feet, Vec target) {}
    private static final List<View> CAMERAS = List.of(
        new View("records-approach",new Vec(15.24,0,28.05),new Vec(12.58,.97,25.53)),
        new View("register-close",new Vec(13.17,0,26.22),new Vec(13.19,.987,25.61)),
        new View("records-oblique",new Vec(11.45,0,27.10),new Vec(12.88,.97,25.58)));
    private static final String POLISH = "beckenburg.review.blackwaterPropPolish";
    private static final String REGISTER = "beckenburg.review.blackwaterShiftRegister";

    private BlackwaterShiftRegisterReview() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 2 || !List.of("before", "packaged").contains(args[1])) {
            throw new IllegalArgumentException("BlackwaterShiftRegisterReview <output> <before|packaged>");
        }
        System.setProperty(POLISH,"true");
        if (args[1].equals("packaged")) System.setProperty(REGISTER,"true");
        else System.clearProperty(REGISTER);
        var output = Files.createDirectories(Path.of(args[0]));
        var map = new HouseMap(HouseMap.Site.BLACKWATER);
        var scene = map.nativeInvestigation();
        require(map.valid() && RitualSites.valid(map) && scene != null && scene.doors().size()==14
                && HouseMap.forNetworkRevision(HouseMap.Site.BLACKWATER,map.level().revision()).level().equals(map.level()),
            "Named Blackwater runtime or network revision changed");
        String expectedCollision = args[1].equals("packaged")
            ? "a178f13a735849473d57a5d2963bc3fabdbe07ce1c13607d7569e591129913b4"
            : "4af7b4be531ed864ff0d941600e2bc6735cac659fec28f50ec196b09f262f50c";
        require(scene.physics().sha256().equals(expectedCollision),"Incorrect named collision");
        for (var door:scene.doors()) {
            var spec = door.spec();
            require(NativeSchoolInteriorReview.sweep(scene.physics(),spec), "Blocked door swing "+spec.frameId());
            map.toggleDoor(spec.portal().id(),System.nanoTime()-2_000_000_000L);
        }
        for (var route : List.of(
                List.of(new Vec(25.5,0,28),new Vec(17,0,28),new Vec(14.2,0,27),new Vec(12.43,0,26.50),new Vec(13.19,0,26.50)),
                List.of(new Vec(17,0,28),new Vec(15,0,30.1),new Vec(11.3,0,30.8)))) {
            var reverse = new ArrayList<>(route);
            Collections.reverse(reverse);
            for (var height : new double[]{HunterPosture.STANDING_HEIGHT,HunterPosture.CROUCH_HEIGHT}) {
                NativeSchoolInteriorReview.walk(map,route,height,"records office work/refuge approach");
                NativeSchoolInteriorReview.walk(map,reverse,height,"records office work/refuge return");
            }
        }
        for (double x:new double[]{12.43,13.19}) {
            var stance=new Vec(x,0,26.50);
            require(HunterPosture.fits(map,stance,false) && map.roomAt(x,0,26.50)==1
                && map.clearLineOfSight(x,HunterPosture.eye(false),26.50,x,1.018,25.59),"Occluded archive reach "+x);
        }
        var renderer = new SceneRenderer();
        renderer.setRenderSize(880,552);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.setLampHardware(EquipmentTiers.Tier.III,false);
        renderer.roomLights = new RoomLighting();
        renderer.environmentLight=1.18;
        renderer.lamp=true;
        try(var out=Files.newBufferedWriter(output.resolve("readback.tsv"))) {
            out.write("view\trgb_sha256\tdepth_sha256\n");
            for(var view:CAMERAS) {
                var pos=view.feet();
                var target=view.target();
                require(HunterPosture.fits(map,pos,false),"Unsupported camera "+pos);
                renderer.x=pos.x();
                renderer.z=pos.z();
                renderer.eyeHeight=pos.y()+HunterPosture.eye(false);
                renderer.yaw=Math.atan2(target.x()-pos.x(),target.z()-pos.z());
                renderer.pitch=Math.atan2(target.y()-renderer.eyeHeight,Math.hypot(target.x()-pos.x(),target.z()-pos.z()));
                renderer.drawNetwork(map,List.of(),-1,2.5);
                require(ImageIO.write(renderer.image(),"png",output.resolve(view.name()+".png").toFile()),"Missing PNG writer");
                var rgb=ByteBuffer.allocate(renderer.pixels().length*Integer.BYTES);
                for(int pixel:renderer.pixels()) rgb.putInt(pixel);
                var depth=ByteBuffer.allocate(renderer.depths().length*Long.BYTES);
                for(double value:renderer.depths()) depth.putLong(Double.doubleToRawLongBits(value));
                var sha=MessageDigest.getInstance("SHA-256");
                out.write(view.name()+"\t"+HexFormat.of().formatHex(sha.digest(rgb.array()))+"\t"
                    +HexFormat.of().formatHex(sha.digest(depth.array()))+"\n");
            }
        }
        Files.writeString(output.resolve("revision.txt"),map.level().revision()+"\n");
        System.out.println("PASS "+map.level().revision()+" all 14 door sweeps, desk and refuge routes in both postures, 2 clear reach rays, 3 floor-level views");
    }

    private static void require(boolean condition,String reason) {
        if(!condition)throw new AssertionError(reason);
    }
}
