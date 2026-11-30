package org.beckenburg;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.gpu.GpuDesktop;
import org.beckenburg.gpu.OpenGlWorldRenderer;

/** Verifies mip allocation, reuse, and scene retirement on the physical OpenGL backend. */
final class SiteFinishGpuReview {
    private record Shot(String name,HouseMap.Site site,String baseline,String finish,Vec feet,Vec gaze) {}
    private record View(GpuWorldRenderer.Result buffer,int mips,long mipBytes,long uploadBytes) {}
    private static final List<Shot> SHOTS=List.of(
        new Shot("blackthorn",HouseMap.Site.MANSION,MansionNativeLevel.DOMESTIC_PROPERTY,MansionNativeLevel.FINISH_PROPERTY,
            new Vec(39.20,0,45.08),new Vec(36.55,.99,48.08)),
        new Shot("hollowmere",HouseMap.Site.FARMHOUSE,FarmhouseNativeLevel.SERVICE_PROPERTY,FarmhouseNativeLevel.FINISH_PROPERTY,
            new Vec(17.2,0,24.8),new Vec(14.2,.94,24.15)),
        new Shot("academy",HouseMap.Site.ACADEMY,AcademyNativeLevel.RESIDENTIAL_PROPERTY,AcademyNativeLevel.FINISH_PROPERTY,
            new Vec(47.1,3.6,38.51),new Vec(53.60,4.29,38.61)));

    public static void main(String[] args)throws Exception {
        if(args.length!=1) throw new IllegalArgumentException("SiteFinishGpuReview <output>");
        Path output=Files.createDirectories(Path.of(args[0]));
        System.clearProperty(RuntimeTextureMipPolicy.OPT_IN_PROPERTY);
        var boot=GpuDesktop.class.getDeclaredMethod("startGpu");
        var stop=GpuDesktop.class.getDeclaredMethod("stopReviewGpu");
        boot.setAccessible(true);
        stop.setAccessible(true);
        var rows=new ArrayList<>(List.of("view\trevision\tfirst_mip_chains\tfirst_mip_extra_rgba_bytes\tfirst_total_upload_bytes\tchanged_rgb_pixels\tdepth_differences"));
        View first=null;
        try {
            boot.invoke(null);
            var gpu=(OpenGlWorldRenderer)GpuWorldRenderer.active();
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
            System.out.println("PASS native GPU mips on all three authored palettes, warm reuse and exact texture retirement on revisit");
        } finally {
            stop.invoke(null);
        }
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
            if(result!=null&&mip!=null&&textures!=null&&result.frameId()==frameId&&mip.frameId()==frameId&&textures.frameId()==frameId)
                return new View(result,mip.builtChains(),mip.extraRgbaBytesEstimate(),textures.uploadedBytes());
            require(System.nanoTime()<deadline,"Missing exact GPU readback from " + map.site());
            Thread.sleep(1);
        }
    }

    private static void write(View view,Path path)throws Exception {
        var buffer=view.buffer();
        var image=new BufferedImage(buffer.width(),buffer.height(),BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0,0,buffer.width(),buffer.height(),buffer.argb(),0,buffer.width());
        require(ImageIO.write(image,"png",path.toFile()),"No GPU image encoder");
    }

    private static void require(boolean condition,String reason){if(!condition)throw new IllegalStateException(reason);}
}
