package org.beckenburg;

import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import org.beckenburg.LevelDefinition.Vec;

/** Replays the ordinary signed reception encounter through real TCP peers. */
final class EightPinesRegisterLanReview {
    private static final String ID="STORY_PINES_GUEST_REGISTER";
    private static final String CUE="SOUND|PINES_REGISTER_RUSTLE|";
    private static final String TOWN_ROAD="c313cf0ddfbe4e359d3396af7a7aaf9311b5df2af8daddc292bb7b70f3bf1c34-9397893568f4d284";
    private static final String MANAGER_STORY="e7a24ac90d4c57cbd60e93369801ebc22ba081b8e58e103b1e94efb6d1955f42-e6224c03b31e96e7";
    private static final Vec READ=new Vec(20.38,0,46.10), AWAY=new Vec(19.43,0,46.10);

    private static final class Peer implements AutoCloseable {
        final LinkedBlockingQueue<String> inbox=new LinkedBlockingQueue<>();
        final List<String> individualCues=new java.util.concurrent.CopyOnWriteArrayList<>();
        final LanClient client;
        Peer(LanHost host,boolean ghost,String name)throws Exception{
            client=new LanClient("127.0.0.1",host.port(),ghost,name,this::record);
        }
        Peer(LanHost host,LanClient.ResumeTicket ticket)throws Exception{
            client=new LanClient("127.0.0.1",host.port(),ticket,this::record);
        }
        void record(String frame){
            if(frame.startsWith(CUE))individualCues.add(frame);
            inbox.add(frame);
        }
        void await(String prefix)throws Exception{
            awaitFrame(f->f.startsWith(prefix),prefix);
        }
        String awaitFrame(Predicate<String> test,String label)throws Exception{
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
            while(System.nanoTime()<deadline){
                String row=inbox.poll(50,TimeUnit.MILLISECONDS);
                if(row!=null&&test.test(row))return row;
                if(row!=null&&row.startsWith("REJECT|"))throw new AssertionError("Unexpected reject while awaiting "+label+": "+row);
            }
            throw new AssertionError("Missing public packet "+label);
        }
        @Override public void close(){client.close();}
    }

    private static void require(boolean condition,String reason){if(!condition)throw new AssertionError(reason);}

    private static Object inspect(Object object,String name)throws Exception{
        var field=object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(object);
    }

    private static int tick(LanHost host)throws Exception{
        synchronized(inspect(host,"mutex")){return (int)inspect(host,"tick");}
    }

    private static PinesRegisterEncounter.Phase phase(LanHost host)throws Exception{
        synchronized(inspect(host,"mutex")){
            return ((PinesRegisterEncounter)inspect(host,"pinesRegister")).phase();
        }
    }

    private static void awaitTick(LanHost host,int next)throws Exception{
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(20);
        while(tick(host)<next&&System.nanoTime()<deadline)Thread.sleep(25);
        require(tick(host)>=next,"Live host did not reach tick "+next);
    }

    private static Vec position(LanHost host,int seat)throws Exception{
        synchronized(inspect(host,"mutex")){
            var body=((LanWorld)inspect(host,"world")).body(seat);
            return new Vec(body.x(),body.y(),body.z());
        }
    }

    private static List<Integer> regionRoute(HouseMap map){
        var queue=new ArrayDeque<Integer>();
        var previous=new HashMap<Integer,Integer>();
        int start=HouseMap.EXTRACTION_ROOM;
        queue.add(start);
        previous.put(start,start);
        while(!queue.isEmpty()){
            int room=queue.remove();
            if(room==4)break;
            for(int next:map.adjacentRooms(room))if(!previous.containsKey(next)){
                previous.put(next,room);
                queue.add(next);
            }
        }
        require(previous.containsKey(4),"Ordinary reception region has no authorized route");
        var path=new ArrayList<Integer>();
        for(int cursor=4;cursor!=start;cursor=previous.get(cursor))path.add(cursor);
        Collections.reverse(path);
        return path;
    }

    private static void enterReception(Peer peer,HouseMap map)throws Exception{
        for(int owner:regionRoute(map)){
            peer.client.move(owner);
            peer.await("ACCEPT|MOVE|"+owner);
        }
        peer.client.view3D();
        peer.await("ACCEPT|VIEW3D");
    }

    private static Vec walk(LanHost host,Peer mover,int seat,Vec target)throws Exception{
        for(int i=0;i<28;i++){
            var actual=position(host,seat);
            double dx=target.x()-actual.x(),dz=target.z()-actual.z(),distance=Math.hypot(dx,dz);
            if(distance<.165)return actual;
            double gain=Math.min(100/distance,310);
            for(int attempt=0;attempt<3;attempt++){
                Thread.sleep(attempt==0?125:200);
                mover.client.step((int)Math.round(dx*gain),(int)Math.round(dz*gain));
                if(mover.awaitFrame(f->f.equals("ACCEPT|STEP")||f.equals("REJECT|movement rate exceeded"),"3D step").equals("ACCEPT|STEP"))break;
                require(attempt<2,"Real 3D step repeatedly throttled");
            }
        }
        throw new AssertionError("Live body did not reach "+target+": "+position(host,seat));
    }

    private static void read(Peer reader,Vec feet,boolean proper)throws Exception{
        double x=21.35-feet.x(),z=46.10-feet.z();
        double yaw=proper?Math.atan2(x,z):-Math.PI/2;
        double pitch=proper?Math.atan2(.934677-feet.y()-1.62,Math.hypot(x,z)):0;
        var target=new InteractionFocus.Target(InteractionFocus.Kind.INTERFACE,ID,"Eight Pines guest register",1.2);
        reader.client.interact(target,yaw,pitch);
        if(proper){
            reader.await("INTERACTED|INTERFACE|"+ID);
            reader.await("ACCEPT|INTERACT|Eight Pines guest register");
        }else reader.await("REJECT|look directly at the visible object within reach");
    }

    private static void turn(LanHost host,Peer peer,int seat,int heading)throws Exception{
        peer.client.turn(heading);
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(System.nanoTime()<deadline){
            synchronized(inspect(host,"mutex")){
                if(((LanWorld)inspect(host,"world")).body(seat).heading()==heading)return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("Actual hunter heading did not synchronize");
    }

    private static void disconnect(Peer peer,LanHost host,int remaining)throws Exception{
        ((Socket)inspect(peer.client,"socket")).close();
        long finish=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(host.connected()!=remaining&&System.nanoTime()<finish)Thread.sleep(20);
        require(host.connected()==remaining,"Actual disconnect not observed by the live host");
    }

    private static void resume(Peer peer)throws Exception{
        peer.client.acknowledgeStoredResume();
        peer.await("ACCEPT|RESUMEACK");
        peer.client.view3D();
        peer.await("ACCEPT|VIEW3D");
    }

    private static void captureCaption(Peer witness,HouseMap map,Vec feet,LanSound.CueEvent sound,Path path)throws Exception{
        SwingUtilities.invokeAndWait(()->{
            var view=new LanWorldPanel(witness.client);
            try{
                view.setSize(1000,650);
                view.onEvent("SITE|PINES|"+map.level().revision());
                view.keyPressed(new KeyEvent(view,KeyEvent.KEY_PRESSED,0,0,KeyEvent.VK_W,'w'));
                view.keyReleased(new KeyEvent(view,KeyEvent.KEY_RELEASED,0,0,KeyEvent.VK_W,'w'));
                var renderer=(SceneRenderer)inspect(view,"renderer");
                renderer.setRenderSize(1000,650);
                renderer.setPsxPreset(PsxPipeline.Preset.OFF);
                renderer.x=feet.x();
                renderer.z=feet.z();
                renderer.eyeHeight=feet.y()+HunterPosture.STANDING_EYE;
                renderer.yaw=Math.toRadians(105);
                renderer.pitch=-.16;
                renderer.environmentLight=1.45;
                renderer.weatherModule().setTimeOfDay(.52);
                renderer.drawNetwork(map,List.of(),-1,sound.tick());
                view.onEvent(sound.frame());
                require(view.activeSoundCaption().startsWith("PAPER RUSTLES AT THE RECEPTION DESK / "),
                        "The live witness frame did not display the accessible caption");
                var image=new BufferedImage(1000,650,BufferedImage.TYPE_INT_RGB);
                var graphics=image.createGraphics();
                try{view.paint(graphics);}finally{graphics.dispose();}
                require(ImageIO.write(image,"png",path.toFile()),"Could not write the client caption capture");
            }catch(Exception error){throw new IllegalStateException(error);}
            finally{view.close();}
        });
    }

    private static void scenario(boolean ownerDisconnect,String revision,String collision,Path output,List<String> report)throws Exception{
        try(var host=new LanHost("127.0.0.1",0,GhostIdentity.Type.SPIRIT,CustomContract.standard(2),false,false,HouseMap.Site.PINES);
                var reader=new Peer(host,false,"Register reader");var witness=new Peer(host,false,"Register witness");
                var ghost=new Peer(host,true,"Quiet spirit")){
            var map=(HouseMap)inspect(host,"map");
            require(map.level().revision().equals(revision)&&map.nativeInvestigation().physics().sha256().equals(collision),
                    "Wrong ordinary signed revision loaded by live host");
            for(var peer:List.of(reader,witness,ghost)){
                peer.await("SITE|PINES|"+map.level().revision());
                peer.client.ready();
            }
            reader.await("LOBBY|2|HUMAN|3|WAITING");
            reader.client.start();
            reader.await("INFO|mission started");
            enterReception(reader,map);
            var reading=walk(host,reader,0,READ);
            enterReception(witness,map);
            var witnessFeet=walk(host,witness,1,new Vec(19.45,0,45.57));
            turn(host,witness,1,105);
            ghost.client.viewGhost3D();
            ghost.await("ACCEPT|GVIEW3D");
            var casefile=(LanEvidenceJournal)inspect(host,"casefile");
            var evidence=casefile.snapshot();
            var belongings=map.clutter().states();
            var powered=((RoomLighting)inspect(host,"lights")).snapshot();
            awaitTick(host,PinesRegisterEncounter.EARLIEST_TICK);
            read(reader,reading,false);
            require(phase(host)==PinesRegisterEncounter.Phase.UNREAD,"Invalid live interaction armed encounter");
            read(reader,reading,true);
            require(phase(host)==PinesRegisterEncounter.Phase.ARMED,"Actual accepted document frame failed to arm encounter");
            var reconnect=(ownerDisconnect?reader:witness).client.resumeTicket();
            require(reconnect!=null,"Live host omitted reconnect capability");
            if(ownerDisconnect){
                disconnect(reader,host,2);
                require(phase(host)==PinesRegisterEncounter.Phase.CANCELLED,"Owner disconnect did not cancel armed encounter");
                try(var returned=new Peer(host,reconnect)){
                    resume(returned);
                    walk(host,returned,0,AWAY);
                    turn(host,returned,0,270);
                    awaitTick(host,tick(host)+20);
                    returned.client.view3D();
                    returned.await("ACCEPT|VIEW3D");
                    witness.client.view3D();
                    witness.await("ACCEPT|VIEW3D");
                    require(returned.individualCues.isEmpty()&&witness.individualCues.isEmpty(),"Resumed owner fired an aborted encounter");
                }
                report.add("actual owner reconnect\tPASS cancelled pending cue; no replay to reader or witness");
            }else{
                walk(host,reader,0,AWAY);
                turn(host,reader,0,270);
                var readSound=LanSound.decode(reader.awaitFrame(f->f.startsWith(CUE),"reader encounter cue"));
                var witnessSound=LanSound.decode(witness.awaitFrame(f->f.startsWith(CUE),"in-office witness encounter cue"));
                require(readSound.tick()==witnessSound.tick()&&readSound.pan()!=witnessSound.pan()
                        &&readSound.cue().tier()==LanSound.Tier.AMBIENT
                        &&readSound.cue().caption().equals("PAPER RUSTLES AT THE RECEPTION DESK"),"Same world event was not projected as ambient");
                require(phase(host)==PinesRegisterEncounter.Phase.PLAYED&&ghost.individualCues.isEmpty(),"Encounter leaked to ghost or did not settle");
                var original=RecordedSfx.render(new LanSound.CueEvent(LanSound.Cue.BOOK,readSound.pan(),readSound.volume(),readSound.tick()),100);
                var reuse=RecordedSfx.render(readSound,100);
                require(original!=null&&Arrays.equals(reuse,original),"Dedicated cue did not preserve the exact owner recording");
                report.add("actual accepted document and projected rustle\tPASS "+readSound.frame()+" plus "+witnessSound.frame());
                reading=walk(host,reader,0,READ);
                read(reader,reading,true);
                walk(host,reader,0,AWAY);
                turn(host,reader,0,270);
                awaitTick(host,tick(host)+20);
                reader.client.view3D();
                reader.await("ACCEPT|VIEW3D");
                witness.client.view3D();
                witness.await("ACCEPT|VIEW3D");
                require(reader.individualCues.size()==1&&witness.individualCues.size()==1,"Repeated accepted document replayed one-shot cue");
                captureCaption(witness,map,witnessFeet,witnessSound,output.resolve("reception-register-witness-caption.png"));
                report.add("witness HUD\tPASS actual projected frame displays the reception caption");
                disconnect(witness,host,2);
                try(var returned=new Peer(host,reconnect)){
                    resume(returned);
                    awaitTick(host,tick(host)+20);
                    returned.client.view3D();
                    returned.await("ACCEPT|VIEW3D");
                    require(returned.individualCues.isEmpty(),"Reconnect replayed spent sound");
                }
                report.add("actual witness reconnect and repeat read\tPASS unchanged one-shot per connected witness");
            }
            require(casefile.snapshot().equals(evidence)&&map.clutter().states().equals(belongings)
                    &&((RoomLighting)inspect(host,"lights")).snapshot().equals(powered),"Encounter modified evidence, loose objects, or power");
            report.add("case and authored worlds\tPASS evidence, loose body state and lights retained");
        }
    }

    private static void verifyDispatch(String revision,List<String> rows){
        var site=HouseMap.Site.PINES;
        var ordinary=new HouseMap(site);
        require(ordinary.level().revision().equals(revision)
                &&HouseMap.forNetworkRevision(site,revision).nativeInvestigation()==ordinary.nativeInvestigation(),
                "Ordinary dispatch and network replicas must agree on the active scene");
        if(!revision.equals(TOWN_ROAD)){
            try{
                HouseMap.forNetworkRevision(site,TOWN_ROAD);
                throw new AssertionError("Ordinary multiplayer accepted an inactive historical revision");
            }catch(IllegalArgumentException error){
                require("incompatible level revision".equals(error.getMessage()),"Unrelated revision error");
            }
        }
        var selections=java.util.Map.of(PinesNativeLevel.TOWN_ROAD_PROPERTY,TOWN_ROAD,
                PinesNativeLevel.MANAGER_STORY_BASELINE_PROPERTY,MANAGER_STORY,
                PinesNativeLevel.MANAGER_STORY_PROPERTY,revision);
        for(var selection:selections.entrySet()){
            System.setProperty(selection.getKey(),"true");
            try{
                require(new HouseMap(site).level().revision().equals(selection.getValue()),
                        "Wrong named selection: "+selection.getKey());
                require(HouseMap.forNetworkRevision(site,selection.getValue()).level().revision().equals(selection.getValue()),
                        "Named network selection did not resolve: "+selection.getKey());
            }finally{System.clearProperty(selection.getKey());}
        }
        require(new HouseMap(site).nativeInvestigation()==ordinary.nativeInvestigation(),
                "Clearing an explicit review selector did not restore ordinary dispatch");
        rows.add("signed selectors\tPASS ordinary and network agree, explicit Town Road and Manager Story revisions reproduced");
    }

    public static void main(String[] args)throws Exception{
        if(args.length!=3)throw new IllegalArgumentException("EightPinesRegisterLanReview <output> <revision> <collision-sha256>");
        require(System.getProperties().stringPropertyNames().stream().noneMatch(name->name.startsWith("beckenburg.review.")),
                "Use ordinary Eight Pines without review properties");
        Path output=Files.createDirectories(Path.of(args[0]));
        var rows=new ArrayList<>(List.of("check\tresult","ordinary revision\t"+args[1],"collision sha256\t"+args[2]));
        verifyDispatch(args[1],rows);
        scenario(false,args[1],args[2],output,rows);
        scenario(true,args[1],args[2],output,rows);
        Files.write(output.resolve("register-lan.tsv"),rows);
        for(var row:rows)System.out.println(row);
    }
}
