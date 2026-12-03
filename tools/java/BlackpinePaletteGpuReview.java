package org.beckenburg;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.beckenburg.gpu.GpuDesktop;
import org.beckenburg.gpu.OpenGlWorldRenderer;

/** A paired OpenGL texture and flashlight test at the verified Blackpine mess aisle. */
final class BlackpinePaletteGpuReview {
    private static final String PALETTE_SHA="c8bac4109b41966df02583a5e34cbef465b589fe7aac13739dbfac4c0d35eb4b";
    private record View(GpuWorldRenderer.Result image,int mipChains,long extraMipBytes,int uploads,long uploadBytes,long workerNs) {}

    public static void main(String[] args) throws Exception {
        if(args.length==2 && args[0].equals("capture")) {
            capture(Files.createDirectories(Path.of(args[1])));
        } else if(args.length==4 && args[0].equals("compare")) {
            compare(Path.of(args[1]),Path.of(args[2]),Files.createDirectories(Path.of(args[3])));
        } else throw new IllegalArgumentException("BlackpinePaletteGpuReview capture <output> | compare <flat> <mapped> <output>");
    }

    private static void capture(Path output) throws Exception {
        System.clearProperty(RuntimeTextureMipPolicy.OPT_IN_PROPERTY);
        System.clearProperty(BlackpineCampFurnishings.REVIEW_PROPERTY);
        System.setProperty(BlackpineRoomFinishes.REVIEW_PROPERTY,"true");
        var mode=SiteNormalMap.enabled()?"mapped":"flat";
        var map=new HouseMap(HouseMap.Site.BLACKPINE);
        String revision=map.level().revision();
        require(revision.equals("blackpine-room-finishes-v1-"+PALETTE_SHA+"-305b1ad2437e78f0"),"GPU did not load the signed furnished palette");

        // Same boot and GL-thread cleanup as SiteFinishGpuReview.
        var boot=GpuDesktop.class.getDeclaredMethod("startGpu");
        var stop=GpuDesktop.class.getDeclaredMethod("stopReviewGpu");
        boot.setAccessible(true);
        stop.setAccessible(true);
        try {
            boot.invoke(null);
            require(GpuWorldRenderer.active() instanceof OpenGlWorldRenderer,"No actual OpenGL renderer");
            var gpu=(OpenGlWorldRenderer)GpuWorldRenderer.active();
            var renderer=messAisle(map);
            var dark=draw(gpu,renderer,map);
            require(dark.mipChains()>0 && dark.extraMipBytes()>0 && dark.uploadBytes()>0,"No first-use diffuse mip chains");
            renderer.lamp=true;
            var lit=draw(gpu,renderer,map);
            require(sameDepth(dark.image().depth(),lit.image().depth()),"Flashlight changed GL depth");
            require(mode.equals("mapped") ? lit.mipChains()>0 && lit.uploadBytes()>0 : lit.mipChains()==0 && lit.uploadBytes()==0,
                "Unexpected first lit frame normal texture uploads in "+mode);

            var samples=new long[30];
            for(int i=0;i<samples.length;i++) {
                var warm=draw(gpu,renderer,map);
                require(warm.mipChains()==0 && warm.uploads()==0 && warm.uploadBytes()==0,"Warm frame rebuilt textures");
                require(sameDepth(lit.image().depth(),warm.image().depth()),"Warm frame changed depth");
                samples[i]=warm.workerNs();
            }
            Arrays.sort(samples);
            String driver=gpu.initialization().getNow("unknown").replace('\t',' ');
            Files.write(output.resolve("readback.tsv"),List.of(
                "mode\t"+mode,"driver\t"+driver,"revision\t"+revision,"depth_sha256\t"+depthHash(lit.image().depth()),
                "dark_mips\t"+dark.mipChains(),"dark_extra_mip_bytes\t"+dark.extraMipBytes(),"dark_uploads\t"+dark.uploads(),
                "dark_upload_bytes\t"+dark.uploadBytes(),"lit_mips\t"+lit.mipChains(),"lit_extra_mip_bytes\t"+lit.extraMipBytes(),
                "lit_uploads\t"+lit.uploads(),"lit_upload_bytes\t"+lit.uploadBytes(),"warm_p50_worker_ns\t"+samples[14],
                "warm_p95_worker_ns\t"+samples[28]));
            write(dark.image(),output.resolve("mess-aisle-dark.png"));
            write(lit.image(),output.resolve("mess-aisle-lit.png"));
            System.out.println("PASS Blackpine "+mode+" OpenGL pose and 30 warm frames on "+driver);
        } finally {
            stop.invoke(null);
        }
    }

    private static SceneRenderer messAisle(HouseMap map) {
        double y=map.floorY(2),x=17.25,z=41.94;
        require(map.traversable(x,y,z),"Unsupported actual Blackpine camera");
        var r=new SceneRenderer();
        r.setRenderSize(640,400);
        r.setPsxPreset(PsxPipeline.Preset.OFF);
        r.x=x;r.z=z;r.eyeHeight=y+HunterPosture.STANDING_EYE;
        r.yaw=Math.atan2(20.22-x,44.1-z);
        r.pitch=Math.atan2(y+.61-r.eyeHeight,Math.hypot(20.22-x,44.1-z));
        r.environmentLight=1.3;
        r.lamp=false;
        r.setLampHardware(EquipmentTiers.Tier.III,false);
        return r;
    }

    private static View draw(OpenGlWorldRenderer gpu,SceneRenderer renderer,HouseMap map) throws Exception {
        renderer.drawNetwork(map,List.of(),-1,0);
        long id=renderer.submittedGpuFrameId();
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(20);
        while(System.nanoTime()<deadline) {
            var result=gpu.latest();
            var mip=gpu.mipStats();
            var textures=gpu.textureStats();
            var timing=gpu.frameTiming();
            if(result!=null && mip!=null && textures!=null && timing!=null && result.frameId()==id
                && mip.frameId()==id && textures.frameId()==id && timing.frameId()==id)
                return new View(result,mip.builtChains(),mip.extraRgbaBytesEstimate(),textures.uploads(),textures.uploadedBytes(),timing.totalNs());
            Thread.sleep(1);
        }
        throw new IllegalStateException("Missing exact GPU result and counters for frame "+id);
    }

    private static void write(GpuWorldRenderer.Result frame,Path output) throws Exception {
        var image=new BufferedImage(frame.width(),frame.height(),BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0,0,frame.width(),frame.height(),frame.argb(),0,frame.width());
        require(ImageIO.write(image,"png",output.toFile()),"GPU PNG writer unavailable");
    }

    private static String depthHash(float[] depth) throws Exception {
        var bytes=ByteBuffer.allocate(depth.length*Float.BYTES);
        for(float value:depth) bytes.putInt(Float.floatToRawIntBits(value));
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes.array()));
    }

    private static boolean sameDepth(float[] a,float[] b) {
        if(a.length!=b.length)return false;
        for(int i=0;i<a.length;i++)if(Float.floatToRawIntBits(a[i])!=Float.floatToRawIntBits(b[i]))return false;
        return true;
    }

    private static HashMap<String,String> receipt(Path path) throws Exception {
        var values=new HashMap<String,String>();
        for(String line:Files.readAllLines(path.resolve("readback.tsv"))) {
            var columns=line.split("\t",2);
            values.put(columns[0],columns[1]);
        }
        return values;
    }

    private static int[] pixels(Path path,String name) throws Exception {
        var image=ImageIO.read(path.resolve("mess-aisle-"+name+".png").toFile());
        require(image!=null && image.getWidth()==640 && image.getHeight()==400,"Missing fixed Blackpine GL capture");
        return image.getRGB(0,0,640,400,null,0,640);
    }

    private static int luma(int pixel) {return 3*((pixel>>16)&255)+6*((pixel>>8)&255)+(pixel&255);}

    private static void compare(Path flat,Path mapped,Path output) throws Exception {
        var a=receipt(flat);var b=receipt(mapped);
        require(a.get("mode").equals("flat") && b.get("mode").equals("mapped"),"Wrong normal control arms");
        for(String field:List.of("driver","revision","depth_sha256","dark_mips","dark_extra_mip_bytes","dark_uploads","dark_upload_bytes"))
            require(a.get(field).equals(b.get(field)),"OpenGL normal arms differ at "+field);
        require(Arrays.equals(pixels(flat,"dark"),pixels(mapped,"dark")),"Lamp-off RGB changed between normal arms");
        var base=pixels(flat,"lit");var lit=pixels(mapped,"lit");
        int changed=0,brighter=0,darker=0;
        for(int i=0;i<base.length;i++) {
            if(base[i]!=lit[i])changed++;
            if(luma(lit[i])>luma(base[i]))brighter++;
            if(luma(lit[i])<luma(base[i]))darker++;
        }
        require(changed>300 && brighter>20 && darker>20,"Missing two-sided Blackpine relief: "+changed+"/"+brighter+"/"+darker);
        Files.write(output.resolve("blackpine-opengl-refinement.tsv"),List.of(
            "driver\t"+b.get("driver"),"revision\t"+b.get("revision"),"depth_sha256\t"+b.get("depth_sha256"),
            "lit_rgb_changed\t"+changed,"lit_brighter\t"+brighter,"lit_darker\t"+darker,
            "diffuse_mips\t"+b.get("dark_mips"),"diffuse_extra_mip_bytes\t"+b.get("dark_extra_mip_bytes"),
            "dark_total_upload_bytes\t"+b.get("dark_upload_bytes"),"first_lit_normal_mips\t"+b.get("lit_mips"),
            "first_lit_normal_extra_mip_bytes\t"+b.get("lit_extra_mip_bytes"),"first_lit_normal_upload_bytes\t"+b.get("lit_upload_bytes"),
            "flat_p50_worker_ns\t"+a.get("warm_p50_worker_ns"),"mapped_p50_worker_ns\t"+b.get("warm_p50_worker_ns"),
            "flat_p95_worker_ns\t"+a.get("warm_p95_worker_ns"),"mapped_p95_worker_ns\t"+b.get("warm_p95_worker_ns")));
        System.out.println("PASS Blackpine exact GL depth and dark color; mapped flashlight changes "+changed+" lit pixels");
    }

    private static void require(boolean condition,String reason) {
        if(!condition)throw new IllegalStateException(reason);
    }
}
