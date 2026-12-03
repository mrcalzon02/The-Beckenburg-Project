package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.NativeSchoolInteriorReview.Peer;
import org.beckenburg.gpu.GpuDesktop;
import org.beckenburg.gpu.OpenGlWorldRenderer;

/** Captures the washhouse trail and camp wash point from live host-accepted walking positions. */
final class HollowCreekGpuWashReview {
    private static final HouseMap.Site SITE=HouseMap.Site.HOLLOW_CREEK;
    private static final Vec WASH_POINT=new Vec(50.45,.98,53.35);
    private static final Vec CLEARING=new Vec(49,.30,54);

    public static void main(String[] args)throws Exception{
        if(args.length!=2||!List.of("picnic","wash").contains(args[1]))
            throw new IllegalArgumentException("HollowCreekGpuWashReview <output> picnic|wash");
        var output=Files.createDirectories(Path.of(args[0]));
        System.setProperty(HollowCreekLevel.PICNIC_PROPERTY,"true");
        System.setProperty(HollowCreekLevel.WASH_POINT_PROPERTY,Boolean.toString(args[1].equals("wash")));
        var boot=GpuDesktop.class.getDeclaredMethod("startGpu");
        var stop=GpuDesktop.class.getDeclaredMethod("stopReviewGpu");
        boot.setAccessible(true);
        stop.setAccessible(true);
        try{
            boot.invoke(null);
            var gpu=(OpenGlWorldRenderer)GpuWorldRenderer.active();
            Files.writeString(output.resolve("renderer.txt"),gpu.rendererDescription()+"\n");
            visit(output,gpu);
        }finally{
            stop.invoke(null);
        }
    }

    private static void visit(Path output,OpenGlWorldRenderer gpu)throws Exception{
        var contract=CustomContract.standard(2);
        try(var host=new LanHost("127.0.0.1",0,GhostIdentity.Type.SHADE,contract,false,false,SITE);
            var scout=new Peer(host,false,"Camp investigator");
            var observer=new Peer(host,false,"Camp witness");
            var ghost=new Peer(host,true,"Camp Shade")){
            var map=(HouseMap)NativeSchoolInteriorReview.field(host,"map");
            var revision=map.level().revision();
            for(var peer:List.of(scout,observer,ghost)){
                peer.awaitExact("SITE|"+SITE+"|"+revision);
                HouseMap.forNetworkRevision(SITE,revision);
                peer.client.ready();
            }
            scout.awaitExact("LOBBY|2|HUMAN|3|WAITING");
            scout.client.start();
            scout.await("INFO|mission started");
            scout.client.view3D();
            scout.awaitExact("ACCEPT|VIEW3D");
            observer.client.view3D();
            observer.awaitExact("ACCEPT|VIEW3D");
            var feet=NativeSchoolInteriorReview.body(scout.await("BODY|0|"));
            require(map.roomAt(feet.x(),feet.y(),feet.z())==14,"Expected the real van cargo floor");
            for(int i=0;i<9;i++)feet=NativeSchoolInteriorReview.step(scout,0,0,-100);
            feet=NorthwatchDoorRuntime.walk(scout,feet,new Vec(32,1.5,72),new Vec(32,1,66),
                new Vec(42,.30,58.941176),CLEARING,new Vec(49.12,.31,54.0));
            require(map.roomAt(feet.x(),feet.y(),feet.z())==2,"The supported L03 trail missed the washhouse clearing "+feet);
            var lighting=(RoomLighting)NativeSchoolInteriorReview.field(host,"lights");
            var start=feet;
            traverse(output,gpu,map,scout,lighting,start);
            observer.awaitMatching(frame->frame.startsWith("BODY|0|")&&NativeSchoolInteriorReview.body(frame).equals(start),
                "replicated washhouse stance",5000);
            String passed="wash_trail\tPASS Three peers selected the map and witnessed the actual ramp, L03 trail and wash stance";
            Files.write(output.resolve("route.tsv"),List.of("check\tresult","named_revision\t"+revision,passed,
                "collision_sha256\t"+HollowCreekLevel.physics(map.level()).sha256()));
            System.out.println(passed);
        }
    }

    private static void traverse(Path output,OpenGlWorldRenderer gpu,HouseMap map,Peer scout,
                                 RoomLighting received,Vec start)throws Exception{
        var renderer=new SceneRenderer();
        renderer.setRenderSize(880,552);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.setLampHardware(EquipmentTiers.Tier.III,false);
        renderer.lamp=true;
        renderer.environmentLight=1.12;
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
        rows.add(GreywaterGpuTraversalReview.capture(gpu,map,renderer,feet,WASH_POINT,0,null));
        for(int sample=1;sample<=32;sample++){
            int direction=(sample-1)%4<2?-100:100;
            var next=NativeSchoolInteriorReview.step(scout,0,0,direction);
            require(Math.abs(next.z()-feet.z())>.20&&map.roomAt(next.x(),next.y(),next.z())==2
                &&HunterPosture.fits(map,next,false),"Host did not advance on the wash path from "+feet+" to "+next);
            Path png=sample==2?output.resolve("wash-trail.png"):null;
            rows.add(GreywaterGpuTraversalReview.capture(gpu,map,renderer,next,WASH_POINT,sample,png));
            feet=next;
        }
        require(Math.hypot(start.x()-feet.x(),start.z()-feet.z())<.01,"Wash path did not return to its start");
        Files.write(output.resolve("frames.tsv"),rows);
    }

    private static void require(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
    }
}
