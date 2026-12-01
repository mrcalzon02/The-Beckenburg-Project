package org.beckenburg;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.NativeSchoolInteriorReview.Peer;
import org.beckenburg.gpu.GpuDesktop;
import org.beckenburg.gpu.OpenGlWorldRenderer;

/** Measures completed physical GPU frames from host-acknowledged cannery positions. */
final class GreywaterGpuTraversalReview {
    static final String FRAME_HEADER="sample\tx\ty\tz\tclient_submit_ns\tscene_build_ns\tgeometry_ns\tgl_worker_ns\treadback_copy_ns"
        +"\ttriangles\tvbo_uploaded_bytes\tvbo_reused_bytes\ttexture_uploaded_bytes\tmips";
    private record Leg(int count,int dx,int dz){}
    private static final List<Leg> LOOP=List.of(new Leg(11,100,0),new Leg(5,0,100),
        new Leg(5,0,-100),new Leg(11,-100,0));
    private static final Vec WORKSTATION=new Vec(42.2,.99,43.9);

    public static void main(String[] args)throws Exception{
        if(args.length!=2||!List.of("default","finishes","equipment","refuse").contains(args[1]))
            throw new IllegalArgumentException("GreywaterGpuTraversalReview <output> default|finishes|equipment|refuse");
        Path output=Files.createDirectories(Path.of(args[0]));
        boolean ordinary=args[1].equals("default");
        boolean refuse=ordinary||args[1].equals("refuse");
        if(ordinary){
            require(System.getProperties().stringPropertyNames().stream().noneMatch(key->key.startsWith("beckenburg.review.greywater")),
                "The default arm requires an ordinary launch");
        }else{
            System.setProperty(GreywaterNativeLevel.FINISH_PROPERTY,"true");
            System.setProperty(GreywaterNativeLevel.EQUIPMENT_PROPERTY,Boolean.toString(!args[1].equals("finishes")));
            System.setProperty(GreywaterNativeLevel.REFUSE_PROPERTY,Boolean.toString(refuse));
        }
        var boot=GpuDesktop.class.getDeclaredMethod("startGpu");
        var stop=GpuDesktop.class.getDeclaredMethod("stopReviewGpu");
        boot.setAccessible(true);
        stop.setAccessible(true);
        try{
            boot.invoke(null);
            var gpu=(OpenGlWorldRenderer)GpuWorldRenderer.active();
            Files.writeString(output.resolve("renderer.txt"),gpu.rendererDescription()+"\n");
            GreywaterInvestigationReview.run(output.resolve("route.tsv"),(host,map,scout,lighting,feet)->{
                long tins=map.clutter().states().stream().filter(item->item.kind()==LooseClutter.Kind.FISH_TIN).count();
                require(tins==(refuse?2:0),"Unexpected visible fish tin count for "+args[1]+": "+tins);
                Files.writeString(output.resolve("map.txt"),map.level().revision()+"\nfish tins\t"+tins+"\n");
                traverse(output,gpu,map,scout,lighting,feet);
            });
        }finally{
            stop.invoke(null);
        }
    }

    private static void traverse(Path output,OpenGlWorldRenderer gpu,HouseMap map,Peer scout,
                                 RoomLighting hostLighting,Vec start)throws Exception{
        var renderer=new SceneRenderer();
        renderer.setRenderSize(880,552);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.setLampHardware(EquipmentTiers.Tier.III,false);
        renderer.lamp=true;
        renderer.environmentLight=1.12;
        var lighting=new RoomLighting();
        lighting.acceptSnapshot(hostLighting.snapshot());
        lighting.setBreaker(hostLighting.breaker());
        lighting.setSourceRunning(hostLighting.sourceRunning());
        renderer.roomLights=lighting;
        renderer.environmentPowerOn=lighting.supplied();
        Files.writeString(output.resolve("lights.txt"),lighting.snapshot()+" "+lighting.breaker()+" "+lighting.sourceRunning()+"\n");
        var rows=new ArrayList<String>();
        rows.add(FRAME_HEADER);
        Vec feet=start;
        rows.add(capture(gpu,map,renderer,feet,WORKSTATION,0,null));
        for(int loop=0,sample=1;loop<2;loop++)for(var leg:LOOP)for(int step=0;step<leg.count();step++){
            Vec next=NativeSchoolInteriorReview.step(scout,0,leg.dx(),leg.dz());
            require(Math.hypot(next.x()-feet.x(),next.z()-feet.z())>.20
                &&map.roomAt(next.x(),next.y(),next.z())==4&&HunterPosture.fits(map,next,false),
                "Host-accepted work aisle step did not advance "+feet+" to "+next);
            Path png=sample==16||sample==48?output.resolve("work-aisle-"+sample+".png"):null;
            rows.add(capture(gpu,map,renderer,next,WORKSTATION,sample++,png));
            feet=next;
        }
        require(Math.hypot(start.x()-feet.x(),start.z()-feet.z())<.01,"Work aisle loop did not return to the initial stance");
        Files.write(output.resolve("frames.tsv"),rows);
    }

    static String capture(OpenGlWorldRenderer gpu,HouseMap map,SceneRenderer renderer,Vec feet,Vec target,
                          int sample,Path png)throws Exception{
        renderer.x=feet.x();
        renderer.z=feet.z();
        renderer.eyeHeight=feet.y()+HunterPosture.STANDING_EYE;
        renderer.yaw=Math.atan2(target.x()-feet.x(),target.z()-feet.z());
        renderer.pitch=Math.atan2(target.y()-renderer.eyeHeight,
            Math.hypot(target.x()-feet.x(),target.z()-feet.z()));
        renderer.drawNetwork(map,List.of(),-1,2.5);
        var cpu=renderer.frameDiagnostics();
        long id=renderer.submittedGpuFrameId(),deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(12);
        while(System.nanoTime()<deadline){
            var frame=gpu.latest();
            var timing=gpu.frameTiming();
            var upload=gpu.uploadStats();
            var textures=gpu.textureStats();
            var mips=gpu.mipStats();
            if(frame!=null&&timing!=null&&upload!=null&&textures!=null&&mips!=null&&frame.frameId()==id
                    &&timing.frameId()==id&&upload.frameId()==id&&textures.frameId()==id&&mips.frameId()==id){
                if(png!=null){
                    var image=new BufferedImage(frame.width(),frame.height(),BufferedImage.TYPE_INT_ARGB);
                    image.setRGB(0,0,frame.width(),frame.height(),frame.argb(),0,frame.width());
                    require(ImageIO.write(image,"png",png.toFile()),"Missing PNG encoder");
                }
                return String.join("\t",Integer.toString(sample),Double.toString(feet.x()),Double.toString(feet.y()),
                    Double.toString(feet.z()),Long.toString(cpu.totalNs()),Long.toString(cpu.sceneBuildNs()),
                    Long.toString(cpu.geometryNs()),Long.toString(timing.totalNs()),Long.toString(timing.readbackAndCopyNs()),
                    Long.toString(cpu.submittedTriangles()),Long.toString(upload.uploadedBytes()),Long.toString(upload.reusedBytes()),
                    Long.toString(textures.uploadedBytes()),Integer.toString(mips.builtChains()));
            }
            Thread.sleep(1);
        }
        throw new AssertionError("No matching OpenGL readback for frame "+id);
    }

    private static void require(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
    }
}
