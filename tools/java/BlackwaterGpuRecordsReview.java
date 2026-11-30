package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.NativeSchoolInteriorReview.Peer;
import org.beckenburg.gpu.GpuDesktop;
import org.beckenburg.gpu.OpenGlWorldRenderer;

/** Measures matching frames while a live hunter walks along Blackwater's records table. */
final class BlackwaterGpuRecordsReview {
    private static final Vec REGISTER=new Vec(13.19,.98,25.59);

    public static void main(String[] args)throws Exception{
        if(args.length!=2||!List.of("workshop","records").contains(args[1]))
            throw new IllegalArgumentException("BlackwaterGpuRecordsReview <output> workshop|records");
        var output=Files.createDirectories(Path.of(args[0]));
        System.setProperty(BlackwaterNativeLevel.PROP_POLISH_PROPERTY,"true");
        System.setProperty(BlackwaterNativeLevel.SHIFT_REGISTER_PROPERTY,Boolean.toString(args[1].equals("records")));
        var boot=GpuDesktop.class.getDeclaredMethod("startGpu");
        var stop=GpuDesktop.class.getDeclaredMethod("stopReviewGpu");
        boot.setAccessible(true);
        stop.setAccessible(true);
        try{
            boot.invoke(null);
            var gpu=(OpenGlWorldRenderer)GpuWorldRenderer.active();
            Files.writeString(output.resolve("renderer.txt"),gpu.rendererDescription()+"\n");
            BlackwaterInvestigationReview.run(output.resolve("route.tsv"),
                (map,scout,lighting,feet)->traverse(output,gpu,map,scout,lighting,feet));
        }finally{
            stop.invoke(null);
        }
    }

    private static void traverse(Path output,OpenGlWorldRenderer gpu,HouseMap map,Peer scout,
                                 RoomLighting received,Vec start)throws Exception{
        var renderer=new SceneRenderer();
        renderer.setRenderSize(880,552);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.setLampHardware(EquipmentTiers.Tier.III,false);
        renderer.lamp=true;
        renderer.environmentLight=1.18;
        var lighting=new RoomLighting();
        lighting.acceptSnapshot(received.snapshot());
        lighting.setBreaker(received.breaker());
        lighting.setSourceRunning(received.sourceRunning());
        renderer.roomLights=lighting;
        renderer.environmentPowerOn=lighting.supplied();
        Files.writeString(output.resolve("lights.txt"),lighting.snapshot()+" "+lighting.breaker()+" "+lighting.sourceRunning()+"\n");
        var rows=new ArrayList<String>();
        rows.add(GreywaterGpuTraversalReview.FRAME_HEADER);
        Vec feet=start;
        rows.add(GreywaterGpuTraversalReview.capture(gpu,map,renderer,feet,REGISTER,0,null));
        for(int sample=1;sample<=32;sample++){
            int direction=(sample-1)%4<2?100:-100;
            var next=NativeSchoolInteriorReview.step(scout,0,direction,0);
            if(Math.abs(next.x()-feet.x())<.20||map.roomAt(next.x(),next.y(),next.z())!=1
                ||!HunterPosture.fits(map,next,false)){
                throw new AssertionError("Host did not advance in the work aisle from "+feet+" to "+next);
            }
            Path png=sample==2?output.resolve("records-aisle.png"):null;
            rows.add(GreywaterGpuTraversalReview.capture(gpu,map,renderer,next,REGISTER,sample,png));
            feet=next;
        }
        if(Math.hypot(start.x()-feet.x(),start.z()-feet.z())>.01)
            throw new AssertionError("Work aisle walk did not return to its start");
        Files.write(output.resolve("frames.tsv"),rows);
    }
}
