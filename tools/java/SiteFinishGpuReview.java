package org.beckenburg;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.gpu.GpuDesktop;
import org.beckenburg.gpu.OpenGlWorldRenderer;

/** Verifies mip allocation, reuse, and scene retirement on the physical OpenGL backend. */
final class SiteFinishGpuReview {
    private record Shot(String name,HouseMap.Site site,String baseline,String finish,Vec feet,Vec gaze) {}
    private record View(GpuWorldRenderer.Result buffer,int mips,long mipBytes,long uploadBytes,long drawTime) {}
    private static final List<Shot> SHOTS=List.of(
        new Shot("blackthorn",HouseMap.Site.MANSION,MansionNativeLevel.DOMESTIC_PROPERTY,MansionNativeLevel.FINISH_PROPERTY,
            new Vec(39.20,0,45.08),new Vec(36.55,.99,48.08)),
        new Shot("hollowmere",HouseMap.Site.FARMHOUSE,FarmhouseNativeLevel.SERVICE_PROPERTY,FarmhouseNativeLevel.FINISH_PROPERTY,
            new Vec(17.2,0,24.8),new Vec(14.2,.94,24.15)),
        new Shot("academy",HouseMap.Site.ACADEMY,AcademyNativeLevel.RESIDENTIAL_PROPERTY,AcademyNativeLevel.FINISH_PROPERTY,
            new Vec(47.1,3.6,38.51),new Vec(53.60,4.29,38.61)),
        new Shot("greywater",HouseMap.Site.GREYWATER,GreywaterNativeLevel.PROCESSING_PROPERTY,GreywaterNativeLevel.FINISH_PROPERTY,
            new Vec(38.6,0,48.9),new Vec(42.35,.85,43.3)),
        new Shot("blackwater",HouseMap.Site.BLACKWATER,BlackwaterNativeLevel.FURNISHINGS_PROPERTY,BlackwaterNativeLevel.FINISH_PROPERTY,
            new Vec(23.68,0,27.10),new Vec(21,.90,24.67)),
        new Shot("parish",HouseMap.Site.CHURCH,ParishNativeLevel.SERVICE_FURNISHINGS_PROPERTY,ParishNativeLevel.FINISH_PROPERTY,
            new Vec(13.45,0,28.85),new Vec(12.01,.95,27)));
    private static final List<Shot> GALLOWS=List.of(
        new Shot("gallows-stores",HouseMap.Site.GALLOWS,GallowsNativeLevel.TRACK_STORES_PROPERTY,GallowsNativeLevel.FINISH_PROPERTY,
            new Vec(56.6,0,19.95),new Vec(58,.53,16.7)),
        new Shot("gallows-signal",HouseMap.Site.GALLOWS,GallowsNativeLevel.TRACK_STORES_PROPERTY,GallowsNativeLevel.FINISH_PROPERTY,
            new Vec(19.7,0,67.4),new Vec(17.36,.87,64.21)));

    public static void main(String[] args)throws Exception {
        boolean gallows=args.length>0 && args[args.length-1].equals("--gallows");
        if(gallows)args=Arrays.copyOf(args,args.length-1);
        var shots=gallows?GALLOWS:SHOTS;
        if(args.length==3 && args[0].equals("--relief")){
            verifyRelief(Path.of(args[1]),Path.of(args[2]),shots);
            return;
        }
        if((args.length!=1 || gallows) && (args.length!=2||!List.of("gpu","software").contains(args[1])))
            throw new IllegalArgumentException("SiteFinishGpuReview <output> [gpu|software] or --relief <flat> <mapped>; add --gallows to either relief mode");
        Path output=Files.createDirectories(Path.of(args[0]));
        System.clearProperty(RuntimeTextureMipPolicy.OPT_IN_PROPERTY);
        if(args.length==2&&args[1].equals("software")){
            captureRelief(output,null,shots);
            return;
        }
        var boot=GpuDesktop.class.getDeclaredMethod("startGpu");
        var stop=GpuDesktop.class.getDeclaredMethod("stopReviewGpu");
        boot.setAccessible(true);
        stop.setAccessible(true);
        var rows=new ArrayList<>(List.of("view\trevision\tfirst_mip_chains\tfirst_mip_extra_rgba_bytes\tfirst_total_upload_bytes\tchanged_rgb_pixels\tdepth_differences"));
        View first=null;
        try {
            boot.invoke(null);
            var gpu=(OpenGlWorldRenderer)GpuWorldRenderer.active();
            if(args.length==2){
                captureRelief(output,gpu,shots);
                return;
            }
            for(Shot shot:SHOTS){
                System.clearProperty(shot.finish());
                System.setProperty(shot.baseline(),"true");
                var before=new HouseMap(shot.site());
                var stock=draw(gpu,renderer(shot,before),before);
                require(stock.mips()==0,"Legacy scene unexpectedly built mips for " + shot.name());

                System.setProperty(shot.finish(),"true");
                var after=new HouseMap(shot.site());
                var renderer=renderer(shot,after);
                var fitted=draw(gpu,renderer,after);
                var warm=draw(gpu,renderer,after);
                require(fitted.mips()>0 && fitted.mipBytes()>0 && warm.mips()==0,
                    "Expected a first-view chain and warm reuse for " + shot.name());
                require(Arrays.equals(fitted.buffer().argb(),warm.buffer().argb())
                    && Arrays.equals(fitted.buffer().depth(),warm.buffer().depth()),"Warm view diverged for " + shot.name());
                int changed=0,differentDepth=0;
                for(int pixel=0;pixel<stock.buffer().argb().length;pixel++){
                    if(stock.buffer().argb()[pixel]!=fitted.buffer().argb()[pixel]) changed++;
                    float a=stock.buffer().depth()[pixel],b=fitted.buffer().depth()[pixel];
                    if(Math.abs(a-b)>.00002f || Float.isFinite(a)!=Float.isFinite(b)) differentDepth++;
                }
                require(changed>1000 && differentDepth==0,"Expected material-only view change for " + shot.name());
                write(stock,output.resolve(shot.name()+"-shared.png"));
                write(fitted,output.resolve(shot.name()+"-site.png"));
                rows.add(String.join("\t",shot.name(),after.level().revision(),Integer.toString(fitted.mips()),
                    Long.toString(fitted.mipBytes()),Long.toString(fitted.uploadBytes()),Integer.toString(changed),Integer.toString(differentDepth)));
                if(first==null) first=fitted;
            }
            var shot=SHOTS.get(0);
            var revisit=new HouseMap(shot.site());
            var again=draw(gpu,renderer(shot,revisit),revisit);
            require(again.mips()==first.mips() && again.mipBytes()==first.mipBytes(),"Retired Blackthorn textures were not uploaded again");
            require(Arrays.equals(first.buffer().argb(),again.buffer().argb())
                && Arrays.equals(first.buffer().depth(),again.buffer().depth()),"Blackthorn changed after three scene swaps");
            Files.write(output.resolve("mip-views.tsv"),rows);
            System.out.println("PASS native GPU mips on all authored palettes, warm reuse and exact texture retirement on revisit");
        } finally {
            stop.invoke(null);
        }
    }

    private record ReliefFrame(BufferedImage image,String depth,int mips,long bytes) {}

    private static void captureRelief(Path output,OpenGlWorldRenderer gpu,List<Shot> shots)throws Exception{
        var rows=new ArrayList<>(List.of("view\tdark_depth_sha\tlit_depth_sha\tdark_mips\tlit_mips\tlit_upload_bytes\twarm_p50_ns\twarm_p95_ns"));
        for(var shot:shots){
            System.setProperty(shot.finish(),"true");
            var map=new HouseMap(shot.site());
            var renderer=renderer(shot,map);
            renderer.environmentLight=.82;
            renderer.lamp=false;
            var dark=reliefFrame(gpu,renderer,map);
            renderer.lamp=true;
            var lit=reliefFrame(gpu,renderer,map);
            require(lit.depth().equals(dark.depth()),"Flashlight changed depth for "+shot.name());
            var samples=new long[30];
            for(int i=0;i<samples.length;i++){
                if(gpu!=null){
                    var warm=draw(gpu,renderer,map);
                    require(warm.mips()==0&&warm.uploadBytes()==0,"Warm material upload for "+shot.name());
                    samples[i]=warm.drawTime();
                }else{
                    long start=System.nanoTime();
                    renderer.drawNetwork(map,List.of(),-1,2.5);
                    samples[i]=System.nanoTime()-start;
                }
            }
            Arrays.sort(samples);
            require(ImageIO.write(dark.image(),"png",output.resolve(shot.name()+"-dark.png").toFile()),"No PNG encoder");
            require(ImageIO.write(lit.image(),"png",output.resolve(shot.name()+"-lit.png").toFile()),"No PNG encoder");
            rows.add(String.join("\t",shot.name(),dark.depth(),lit.depth(),Integer.toString(dark.mips()),
                Integer.toString(lit.mips()),Long.toString(lit.bytes()),
                Long.toString(samples[14]),Long.toString(samples[28])));
        }
        Files.write(output.resolve("relief.tsv"),rows);
    }

    private static ReliefFrame reliefFrame(OpenGlWorldRenderer gpu,SceneRenderer renderer,HouseMap map)throws Exception{
        if(gpu!=null){
            var view=draw(gpu,renderer,map);
            var buffer=view.buffer();
            var depth=ByteBuffer.allocate(buffer.depth().length*Float.BYTES);
            for(float z:buffer.depth())depth.putInt(Float.floatToRawIntBits(z));
            return new ReliefFrame(image(buffer),hash(depth.array()),view.mips(),view.uploadBytes());
        }
        renderer.drawNetwork(map,List.of(),-1,2.5);
        var depth=ByteBuffer.allocate(renderer.depths().length*Double.BYTES);
        for(double z:renderer.depths())depth.putLong(Double.doubleToRawLongBits(z));
        var copy=new BufferedImage(renderer.width(),renderer.height(),BufferedImage.TYPE_INT_RGB);
        copy.setRGB(0,0,renderer.width(),renderer.height(),renderer.pixels(),0,renderer.width());
        return new ReliefFrame(copy,hash(depth.array()),0,0);
    }

    private static void verifyRelief(Path flat,Path mapped,List<Shot> shots)throws Exception{
        var baseline=Files.readAllLines(flat.resolve("relief.tsv"));
        var fitted=Files.readAllLines(mapped.resolve("relief.tsv"));
        require(baseline.size()==shots.size()+1&&fitted.size()==baseline.size(),"Missing relief results");
        var rows=new ArrayList<>(List.of("view\tlit_changed_pixels\tlit_brighter_pixels\tlit_darker_pixels\tdepth_sha\tlit_normal_mips\tlit_normal_upload_bytes\tflat_p50_ns\tmapped_p50_ns\tflat_p95_ns\tmapped_p95_ns"));
        for(int i=0;i<shots.size();i++){
            String shot=shots.get(i).name();
            var stock=baseline.get(i+1).split("\t");
            var update=fitted.get(i+1).split("\t");
            require(shot.equals(stock[0])&&shot.equals(update[0])&&stock[1].equals(update[1])&&stock[2].equals(update[2]),
                "Mapped depth differs for "+shot);
            require(stock[3].equals(update[3])&&stock[4].equals("0"),"Normal textures uploaded with flashlight off for "+shot);
            if(Integer.parseInt(stock[3])>0)require(Integer.parseInt(update[4])>0,"No normal mip uploads for "+shot);
            var leftDark=ImageIO.read(flat.resolve(shot+"-dark.png").toFile());
            var rightDark=ImageIO.read(mapped.resolve(shot+"-dark.png").toFile());
            var left=ImageIO.read(flat.resolve(shot+"-lit.png").toFile());
            var right=ImageIO.read(mapped.resolve(shot+"-lit.png").toFile());
            int changed=0,brighter=0,darker=0;
            for(int y=0;y<left.getHeight();y++)for(int x=0;x<left.getWidth();x++){
                require(leftDark.getRGB(x,y)==rightDark.getRGB(x,y),"Lamp-off frame changed for "+shot);
                int a=left.getRGB(x,y),b=right.getRGB(x,y);
                if(a!=b){
                    changed++;
                    if((a&0xffffff)<(b&0xffffff))brighter++;
                    else darker++;
                }
            }
            require(changed>300&&brighter>20&&darker>20,"No two-sided flashlight relief for "+shot+" "+changed+" "+brighter+" "+darker);
            rows.add(String.join("\t",shot,Integer.toString(changed),Integer.toString(brighter),Integer.toString(darker),
                update[2],update[4],update[5],stock[6],update[6],stock[7],update[7]));
        }
        Files.write(mapped.resolve("relief-comparison.tsv"),rows);
        System.out.println("PASS player flashlight relief, exact lamp-off pixels and raw depth for "+shots.size()+" furnished views");
    }

    private static String hash(byte[] bytes)throws Exception{
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static SceneRenderer renderer(Shot shot,HouseMap map) {
        Vec feet=shot.feet(),look=shot.gaze();
        require(HunterPosture.fits(map,feet,false),"Unsupported actual GPU position for " + shot.name());
        var renderer=new SceneRenderer();
        renderer.setRenderSize(640,400);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.x=feet.x();renderer.z=feet.z();renderer.eyeHeight=feet.y()+HunterPosture.STANDING_EYE;
        renderer.yaw=Math.atan2(look.x()-feet.x(),look.z()-feet.z());
        renderer.pitch=Math.atan2(look.y()-renderer.eyeHeight,Math.hypot(look.x()-feet.x(),look.z()-feet.z()));
        renderer.environmentLight=1.35;
        renderer.lamp=true;
        renderer.setLampHardware(EquipmentTiers.Tier.III,false);
        return renderer;
    }

    private static View draw(OpenGlWorldRenderer gpu,SceneRenderer renderer,HouseMap map) throws InterruptedException {
        renderer.drawNetwork(map,List.of(),-1,2.5);
        long frameId=renderer.submittedGpuFrameId();
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(20);
        for(;;){
            var result=gpu.latest();
            var mip=gpu.mipStats();
            var textures=gpu.textureStats();
            var timing=gpu.frameTiming();
            if(result!=null&&mip!=null&&textures!=null&&timing!=null&&result.frameId()==frameId&&mip.frameId()==frameId
                &&textures.frameId()==frameId&&timing.frameId()==frameId)
                return new View(result,mip.builtChains(),mip.extraRgbaBytesEstimate(),textures.uploadedBytes(),timing.totalNs());
            require(System.nanoTime()<deadline,"Missing exact GPU readback from " + map.site());
            Thread.sleep(1);
        }
    }

    private static void write(View view,Path path)throws Exception {
        require(ImageIO.write(image(view.buffer()),"png",path.toFile()),"No GPU image encoder");
    }

    private static BufferedImage image(GpuWorldRenderer.Result buffer){
        var image=new BufferedImage(buffer.width(),buffer.height(),BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0,0,buffer.width(),buffer.height(),buffer.argb(),0,buffer.width());
        return image;
    }

    private static void require(boolean condition,String reason){if(!condition)throw new IllegalStateException(reason);}
}
