package org.beckenburg;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

final class GallowsSiteFinishReview {
    private static final String TRACK_STORES = "beckenburg.review.gallowsTrackStores";
    private static final String PREFIX = "Beckenburg site finish / Gallows / ";
    private static final String ORIGINAL = "a79733566b131b71553e9ad93c96c31910ad26e9a892cbf8cc490367152e20e7-38616998adde8fae";
    private static final String PHYSICS = "fb6b83fe7f1ca73f192f4926fe308243fdaa46224e6c43c159bfe98d42eaeb79";
    private static final HouseMap.Site SITE = HouseMap.Site.GALLOWS;
    private static final String FINISHES = "beckenburg.review.gallowsSiteFinishes";
    private static final String RESOURCE = "/org/beckenburg/sites/wld-12/site-finishes/";
    private static final String RAILWAY = "a23b9550e9da1f9d9e60e9d97178e509849848fe1c185c8fbc2a20d5a779b832-38616998adde8fae";
    private static final String RAILWAY_PHYSICS = "7985938b07ea8512b6b80c6503c395bfb228f06e92a97ae48e7ce75c9f6307ea";
    private static final String FINISHED = "ec9db9368e0433ff5702ea68c026c76a5f1d0c51c2379dde6a3915f4adefd53a-38616998adde8fae";

    private record Pose(String name, int room, Vec feet, Vec focus) {}
    private record Corner(double x, double y, double z, double nx, double ny, double nz) {
        static Corner of(GlbProps.Vertex v) { return new Corner(v.x(),v.y(),v.z(),v.nx(),v.ny(),v.nz()); }
    }
    private record Face(Corner a, Corner b, Corner c) {}
    private record Frame(int[] pixels, double[] depth) {}

    public static void main(String[] args) throws Exception {
        require(args.length==2,"GallowsSiteFinishReview <output> <signed-packet>");
        var output=Files.createDirectories(Path.of(args[0]));
        verifyBundledSource(Path.of(args[1]));
        System.clearProperty(TRACK_STORES);
        System.clearProperty(FINISHES);
        System.clearProperty(GallowsNativeLevel.BASELINE_PROPERTY);
        System.clearProperty(GallowsNativeLevel.ROADHEAD_PROPERTY);
        String roadhead="449c31ca20f8cc641ef808b356144deeb2c21976607edf6b95187310fa837711-38616998adde8fae";
        String roadheadPhysics="1e4b55c88bab48bb0fa07f1f6c57d4025ca44f1f58667325aa4fb18acc59b250";
        var ordinary=checkDispatch(roadhead,roadheadPhysics,RAILWAY,ORIGINAL,FINISHED);
        System.setProperty(GallowsNativeLevel.BASELINE_PROPERTY,"true");
        var railway=checkDispatch(RAILWAY,RAILWAY_PHYSICS,ORIGINAL,FINISHED);
        System.setProperty(TRACK_STORES,"true");
        var before=checkDispatch(ORIGINAL,PHYSICS,RAILWAY,FINISHED);
        System.clearProperty(TRACK_STORES);
        System.setProperty(FINISHES,"true");
        var after=checkDispatch(FINISHED,PHYSICS,RAILWAY,ORIGINAL);
        System.setProperty(TRACK_STORES,"true");
        var both=checkDispatch(FINISHED,PHYSICS,RAILWAY,ORIGINAL);
        require(both.nativeInvestigation()==after.nativeInvestigation(),
                "Cumulative Site Finishes selector scene binding changed");
        System.clearProperty(FINISHES);
        require(checkDispatch(ORIGINAL,PHYSICS,RAILWAY,FINISHED).nativeInvestigation()==before.nativeInvestigation(),
                "Prior Track Stores dispatch changed");
        System.clearProperty(TRACK_STORES);
        require(checkDispatch(RAILWAY,RAILWAY_PHYSICS,ORIGINAL,FINISHED).nativeInvestigation()==railway.nativeInvestigation(),
                "Original Gallows dispatch changed");
        System.clearProperty(GallowsNativeLevel.BASELINE_PROPERTY);
        require(checkDispatch(roadhead,roadheadPhysics,RAILWAY,ORIGINAL,FINISHED).nativeInvestigation()==ordinary.nativeInvestigation(),
                "Ordinary Gallows dispatch changed");
        System.out.println("PASS ordinary and three explicit Gallows selections, cumulative precedence and inactive network rejection");
        require(after.valid() && RitualSites.valid(after) && before.level().sockets().equals(after.level().sockets())
                && before.level().rooms().equals(after.level().rooms()) && before.level().portals().equals(after.level().portals())
                && before.level().dock().equals(after.level().dock()) && before.level().sounds().equals(after.level().sounds())
                && before.level().water().equals(after.level().water()), "A signed Gallows schedule differs");
        var a=before.nativeInvestigation();
        var b=after.nativeInvestigation();
        require(a.physics().sha256().equals(PHYSICS)&&b.physics().sha256().equals(PHYSICS)
                && a.spaces().equals(b.spaces()) && a.doors().stream().map(NativeInvestigationDoor::spec).toList()
                .equals(b.doors().stream().map(NativeInvestigationDoor::spec).toList()),"Signed geometry authority differs");
        require(geometry(a.model()).equals(geometry(b.model())),"World render vertices, normals or winding differ");
        var inherited=new HashSet<String>();
        for(var f:a.model().triangles()) inherited.add(GlbProps.materialName(f.material()));
        var retainedFittings=0;
        var roles=new TreeMap<String,Integer>();
        var ids=new HashSet<Integer>();
        for(var f:b.model().triangles()){
            String name=GlbProps.materialName(f.material());
            if(name.equals(PREFIX+"railway stores fittings")) retainedFittings++;
            if(name.startsWith(PREFIX)&&!inherited.contains(name)){
                ids.add(f.material());
                roles.merge(name.substring(PREFIX.length()),1,Integer::sum);
            }
        }
        require(retainedFittings==1456&&ids.size()==4&&roles.size()==4&&roles.values().stream().mapToInt(Integer::intValue).sum()==36,
                "Unexpected bound railway roles "+roles);
        try(var metadata=Files.newBufferedWriter(output.resolve("mip-budgets.tsv"))) {
            metadata.write("role\twidth\theight\tlevels\testimated_extra_diffuse_rgba_bytes\n");
            for(int id:ids.stream().sorted().toList()){
                int w=GlbProps.textureWidth(id), h=GlbProps.textureHeight(id);
                require(RuntimeTextureMipPolicy.authoredSiteFinish(id)
                        && RuntimeTextureMipPolicy.eligible(id,w,h,false,false)
                        && !RuntimeTextureMipPolicy.eligible(id,w,h,true,false)
                        && !RuntimeTextureMipPolicy.eligible(id,w,h,false,true),
                        "Incorrect static opaque Gallows mip scope "+id);
                metadata.write(GlbProps.materialName(id).substring(PREFIX.length())+"\t"+w+"\t"+h+"\t"+
                    RuntimeTextureMipPolicy.levels(w,h)+"\t"+RuntimeTextureMipPolicy.extraRgbaBytes(w,h)+"\n");
            }
        }

        try(var summary=Files.newBufferedWriter(output.resolve("matched-views.tsv"))) {
            summary.write("view\tvisible_depth_pixels\tchanged_rgb_pixels\tcommon_depth_sha256\tbaseline_png_sha256\tfinish_png_sha256\n");
            for(var pose:List.of(
                    new Pose("stores-main-aisle",3,new Vec(57.8,0,26.2),new Vec(57.7,.55,16.24)),
                    new Pose("stores-bench-and-floor",3,new Vec(56.6,0,19.95),new Vec(58,.53,16.7)),
                    new Pose("stores-siding-threshold",3,new Vec(57.88,0,26.35),new Vec(58,.53,29.80)),
                    new Pose("signal-approach",4,new Vec(20,0,74.4),new Vec(18.8,.50,64.04)),
                    new Pose("signal-desk",4,new Vec(19.7,0,67.4),new Vec(17.36,.87,64.21)),
                    new Pose("signal-power-and-floor",4,new Vec(22.55,0,72),new Vec(25.2,.63,75.7)))) {
                Path baseline=output.resolve(pose.name()+"-before.png"), finish=output.resolve(pose.name()+"-finished.png");
                var first=capture(before,pose,baseline);
                var second=capture(after,pose,finish);
                int changed=0, covered=0, depthChanged=0;
                double maxDepthDelta=0;
                for(int i=0;i<first.depth().length;i++) {
                    if(first.pixels()[i]!=second.pixels()[i]) changed++;
                    if(Double.isFinite(first.depth()[i])) covered++;
                    if(Double.doubleToRawLongBits(first.depth()[i])!=Double.doubleToRawLongBits(second.depth()[i])){
                        depthChanged++;
                        maxDepthDelta=Math.max(maxDepthDelta,Math.abs(first.depth()[i]-second.depth()[i]));
                    }
                }
                require(depthChanged==0,"Depth pixel parity failed for "+pose.name()+" at "+depthChanged+" pixels, max "+maxDepthDelta);
                require(covered>first.pixels().length/2 && changed>first.pixels().length/100,
                        "Insufficient software material witness "+pose.name()+" "+covered+" "+changed);
                var depth=ByteBuffer.allocate(first.depth().length*Long.BYTES);
                for(double d:first.depth()) depth.putLong(Double.doubleToRawLongBits(d));
                summary.write(pose.name()+"\t"+covered+"\t"+changed+"\t"+sha(depth.array())+"\t"+
                        sha(Files.readAllBytes(baseline))+"\t"+sha(Files.readAllBytes(finish))+"\n");
            }
        }
        System.out.println("PASS "+after.level().revision()+" signed collision "+b.physics().sha256());
        System.out.println("PASS "+b.model().triangles().size()+" world render triangles, six pixel-exact depth pairs, and "+roles);
    }

    private static void verifyBundledSource(Path source) throws Exception {
        for(String name:List.of("railway-site-finishes.glb","railway-site-finishes.hcs2",
                "runtime-input.tsv","door-schedule.tsv","source-hashes.tsv")) {
            var entry=GallowsNativeLevel.class.getResource(RESOURCE+name);
            require(entry!=null&&entry.getProtocol().equals("jar"),"Missing ordinary archive member "+name);
            try(var stream=entry.openStream()){
                require(Arrays.equals(stream.readAllBytes(),Files.readAllBytes(source.resolve(name))),
                        "Ordinary archive resource changed "+name);
            }
        }
    }

    private static HouseMap checkDispatch(String expected, String collision, String... inactive) {
        var map=new HouseMap(SITE);
        require(map.valid() && RitualSites.valid(map) && map.level().revision().equals(expected)
                && map.nativeInvestigation().physics().sha256().equals(collision),"Wrong Gallows dispatch "+map.level().revision());
        require(HouseMap.forNetworkRevision(SITE,expected).nativeInvestigation()==map.nativeInvestigation(),
                "Active Gallows network revision changed");
        for(String revision:inactive) requireIncompatible(revision);
        return map;
    }

    private static void requireIncompatible(String revision) {
        try {
            HouseMap.forNetworkRevision(SITE,revision);
        } catch(IllegalArgumentException blocked) {
            require("incompatible level revision".equals(blocked.getMessage()),"Wrong Gallows rejection "+blocked);
            return;
        }
        throw new AssertionError("Gallows accepts inactive network revision "+revision);
    }

    private static Map<Face,Integer> geometry(GlbProps.Model source) {
        var result=new HashMap<Face,Integer>();
        for(var f:source.triangles()) result.merge(new Face(Corner.of(f.a()),Corner.of(f.b()),Corner.of(f.c())),1,Integer::sum);
        return result;
    }

    private static Frame capture(HouseMap map,Pose pose,Path output) throws Exception {
        var feet=pose.feet(); var focus=pose.focus();
        require(map.roomAt(feet.x(),feet.y(),feet.z())==pose.room() && map.traversable(feet.x(),feet.y(),feet.z())
                && map.traversable(feet.x(),feet.y(),feet.z(),HunterPosture.CROUCH_HEIGHT),
                "Unsupported camera "+pose.name()+" "+feet);
        var renderer=new SceneRenderer();
        renderer.setRenderSize(880,580);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.x=feet.x();
        renderer.z=feet.z();
        renderer.eyeHeight=feet.y()+HunterPosture.STANDING_EYE;
        renderer.yaw=Math.atan2(focus.x()-feet.x(),focus.z()-feet.z());
        renderer.pitch=Math.atan2(focus.y()-renderer.eyeHeight,Math.hypot(focus.x()-feet.x(),focus.z()-feet.z()));
        renderer.lamp=true;
        renderer.setLampHardware(EquipmentTiers.Tier.III,false);
        renderer.environmentLight=1.30;
        renderer.drawNetwork(map,List.of(),-1,0);
        require(ImageIO.write(renderer.image(),"png",output.toFile()),"No native PNG format");
        return new Frame(renderer.pixels().clone(),renderer.depths().clone());
    }

    private static String sha(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static void require(boolean value,String reason) {
        if(!value) throw new AssertionError(reason);
    }
}
