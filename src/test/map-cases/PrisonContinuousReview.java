package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.NativeSchoolInteriorReview.Peer;

/** One continuous native Prison case with real TCP movement and actual rite time.
 * Ordinary fresh Prison dispatch, with no development override.
 * No mutation of ghost energy, collision, positions or mission settlement.
 */
final class PrisonContinuousReview {
    private static final HouseMap.Site SITE=HouseMap.Site.PRISON;
    private static final GhostIdentity.Type TYPE=GhostIdentity.Type.SPIRIT;
    private static final int PUBLIC_ENTRY=450,INTAKE=465,WEST_CELLHOUSE=458;
    public static void main(String[] args)throws Exception{
        require(System.getProperty(PrisonNativeLevel.REVIEW_PROPERTY)==null,
            "Run with ordinary default Prison dispatch, without a review override");
        var map=new HouseMap(SITE);
        require(map.nativeInvestigation()!=null&&map.valid()&&RitualSites.valid(map),"Native Prison source unavailable");
        var report=new ArrayList<String>(List.of("check\tresult","named_revision\t"+map.level().revision(),
            "collision_sha256\t"+map.nativeInvestigation().physics().sha256()));
        try{live(map,report);}
        finally{Files.write(Path.of(args[0]),report);}
    }

    private static void live(HouseMap named,List<String> report)throws Exception{
        var replica=HouseMap.forNetworkRevision(SITE,named.level().revision());
        var contract=new CustomContract(2,100,150,100,100,100,100,100,CustomContract.Sprint.LIMITED,100,true,true);
        try(var host=new LanHost("127.0.0.1",0,TYPE,contract,false,false,SITE);
            var scout=new Peer(host,false,"Prison investigator");
            var witness=new Peer(host,false,"Prison case witness");
            var ghost=new Peer(host,true,"Prison Spirit")){
            var map=(HouseMap)NativeSchoolInteriorReview.field(host,"map");
            require(map.nativeInvestigation()==named.nativeInvestigation()&&map.level().revision().equals(named.level().revision()),
                "Host selected another Prison source");
            for(var peer:List.of(scout,witness,ghost)){
                peer.awaitExact("SITE|PRISON|"+named.level().revision());peer.client.ready();
            }
            scout.awaitExact("LOBBY|2|HUMAN|3|WAITING");scout.client.start();
            scout.await("INFO|mission started");scout.client.view3D();scout.awaitExact("ACCEPT|VIEW3D");
            Vec at=NativeSchoolInteriorReview.body(scout.await("BODY|0|"));
            require(room(map,at)==14,"Live custody walk did not begin in the van");
            var van=map.van();
            var deck=map.spawn(14);
            var lip=van.world(0,VanStaging.FRONT);
            var grade=van.world(0,VanStaging.FRONT-VanStaging.RAMP_LENGTH-.6);
            at=walk(scout,at,deck,new Vec(lip.x(),deck.y(),lip.z()),
                new Vec(grade.x(),van.placement().y(),grade.z()),
                new Vec(grade.x(),0,81),new Vec(34,0,81),new Vec(34,0,73),new Vec(14,0,73));
            at=open(map,replica,scout,witness,at,PUBLIC_ENTRY);
            at=walk(scout,at,new Vec(14,0,65));
            require(room(map,at)==1,"Public arrival missed reception");
            at=open(map,replica,scout,witness,at,451);
            at=walk(scout,at,new Vec(20,0,65));
            at=refuge(map,scout,at,9,report);
            at=walk(scout,at,new Vec(20,0,65),new Vec(18,0,65),new Vec(14,0,65));
            at=open(map,replica,scout,witness,at,INTAKE);
            at=walk(scout,at,new Vec(14,0,60));
            require("intake".equals(map.architecturalRoomAt(at.x(),at.y(),at.z())),"First leaf missed intake");
            at=open(map,replica,scout,witness,at,WEST_CELLHOUSE);
            at=walk(scout,at,new Vec(13,0,55),new Vec(15,0,55),new Vec(15,0,46),new Vec(15,0,38));
            require(room(map,at)==0,"Custody route missed west gallery");
            require(!map.doorOpen(452)&&!map.doorOpen(457),"Custody path altered manual sally gates");
            pass(report,"custody_and_records","Van, public entry, records refuge, intake and west gallery via accepted physical interactions");

            // L042 and L058 are the measured cross-passage links in the
            // custody packet, not an owner-graph teleport.
            at=walk(scout,at,new Vec(15,0,24),new Vec(15,0,23),new Vec(15,0,22),new Vec(15,0,19),
                new Vec(34,0,19),new Vec(53,0,19),new Vec(53,0,22),new Vec(53,0,23),new Vec(53,0,38));
            require(room(map,at)==4,"Cross-passage did not reach east gallery");
            ghost.client.viewGhost3D();ghost.awaitExact("ACCEPT|GVIEW3D");ghost.await("GPOSE|");
            var pose=((LanGhostSpatial)NativeSchoolInteriorReview.field(host,"ghostPose")).pose();
            require(pose.room()==4&&map.traversable(pose.x(),pose.y(),pose.z()),"Ghost lacked a supported east-gallery anchor");
            whisperWhenReady(ghost,4);
            scout.client.scan(LanCase.Tool.EMF);
            scout.await("ACCEPT|SCAN|READING EMF in 4");
            var observation=witness.awaitMatching(f->f.startsWith("CASEFILE|")&&f.contains("|EMF|"),
                "replicated east-gallery EMF",5000);
            require(LanEvidenceJournal.Entry.decode(observation).finding()==LanEvidenceJournal.Finding.OBSERVED,
                "No genuine EMF evidence reached the witness");
            scout.client.identify(TYPE);
            scout.await("ACCEPT|IDENTIFY|ENTITY HYPOTHESIS RECORDED SPIRIT");
            witness.awaitExact("IDENTIFIED|SPIRIT|ABSOLUTION");
            scout.client.ward();scout.awaitExact("ACCEPT|WARD|ANCHOR WARD PREPARED");
            scout.client.absolve();scout.await("REJECT|ABSOLVE|go to the correct ritual installation");
            pass(report,"cross_passage_and_anchor","Both cellhouses traversed, witnessed EMF, identified Spirit, accepted ward and refused remote rite");

            // Retain the authored L085/L112 stair route and L105 receiving
            // threshold. The previously verified stair itself is not replaced.
            at=walk(scout,at,new Vec(53,0,23),new Vec(53,0,19),new Vec(34,0,19),
                new Vec(30,0,19),new Vec(30,0,23),new Vec(31.2,0,23),new Vec(31.2,0,31),
                new Vec(31,0,31),new Vec(29.4,0,31),new Vec(29.4,0,28.8),new Vec(29.4,-3,23));
            require(room(map,at)==11&&Math.abs(at.y()+3)<.05,"Plant stair descent failed "+at);
            // Determine the lower landing continuation with measured support.
            // Only this local under-flight connection uses a bounded collision
            // search; every resulting segment is physically walked over TCP.
            var receiving=new Vec(31,-3,31);
            var path=lowerLandingPath(map,at,receiving);
            at=walk(scout,at,path.toArray(Vec[]::new));
            at=walk(scout,at,new Vec(32,-3,31),new Vec(37.5,-3,30),new Vec(36,-3,30));
            require(room(map,at)==11&&Math.abs(at.y()+3)<.05,"Plant receiving floor failed");
            var breaker=RoomLighting.breaker(map);
            at=walk(scout,at,new Vec(38,-3,30),new Vec(38,-3,23.69));
            NativeSchoolInteriorReview.verifyBreakerCycle(map,host,scout,witness,at,breaker);
            at=walk(scout,at,new Vec(38,-3,26),new Vec(43.7,-3,26));
            at=refuge(map,scout,at,11,report);
            pass(report,"plant_services","Real cellar descent, plant receiving floor, breaker off/on witnessed, plant refuge");

            at=walk(scout,at,new Vec(43.7,-3,26),new Vec(38,-3,26),new Vec(38,-3,30),
                new Vec(37.5,-3,30),new Vec(32,-3,31),receiving);
            var back=new ArrayList<Vec>(path);java.util.Collections.reverse(back);
            at=walk(scout,at,back.toArray(Vec[]::new));
            at=walk(scout,at,new Vec(29.4,-3,23),new Vec(29.4,0,28.8),new Vec(29.4,0,31),
                new Vec(31,0,31),new Vec(31.2,0,31),new Vec(31.2,0,23),new Vec(30,0,23),
                new Vec(30,0,19),new Vec(34,0,19));
            require(room(map,at)==2&&Math.abs(at.y())<.05,"Plant staircase did not return to ground");

            // L089/L088 lead from the cross-passage to the isolation link and chapel.
            at=walk(scout,at,new Vec(53,0,19),new Vec(58,0,19),new Vec(59.5,0,19),
                new Vec(59.5,0,25),new Vec(59.5,0,34),new Vec(64,0,43));
            require(room(map,at)==6,"Chapel receiving room failed "+at);
            at=walk(scout,at,new Vec(66.1,0,39));
            at=refuge(map,scout,at,6,report);
            at=walk(scout,at,new Vec(66.1,0,39),new Vec(64,0,43));
            require(RitualSites.site(map,TYPE.rite()).near(new LanWorld.Body(at.x(),at.y(),at.z(),0,room(map,at))),
                "The actual chapel memorial lectern is unreachable");
            scout.client.absolve();scout.await("ACCEPT|ABSOLVE|RITUAL STARTED");
            witness.awaitExact("RITUAL|STARTED|ABSOLUTION");
            NativeSchoolInteriorReview.awaitCaseSettlement(host,scout,witness,ghost,"ABSOLVED");
            var result=ContractRewards.Settlement.decode(scout.await("PAYOUT|"));
            var other=ContractRewards.Settlement.decode(witness.await("PAYOUT|"));
            require(result.equals(other)&&result.outcome()==LanCase.Outcome.ABSOLVED&&result.identified()
                &&result.victory()&&result.credits()>0&&result.xp()>0,"Invalid replicated settlement");
            pass(report,"chapel_rite","ABSOLVED reported to all three peers; "+result.credits()+" credits / "+result.xp()+" XP");
        }
    }
    /** Search only the measured lower stair bay, using the real body sweep.
     * Exact start/end links are retained, no invented ground or teleports.
     */
    private static List<Vec> lowerLandingPath(HouseMap map,Vec from,Vec to){
        record Cell(int x,int z){}
        var queue=new java.util.ArrayDeque<Cell>();
        var parent=new java.util.HashMap<Cell,Cell>();
        var points=new java.util.HashMap<Cell,Vec>();
        Cell start=new Cell(0,0);
        queue.add(start);points.put(start,from);parent.put(start,null);
        double grid=.25;
        while(!queue.isEmpty()&&points.size()<1800){
            Cell current=queue.remove();Vec feet=points.get(current);
            if(Math.hypot(feet.x()-to.x(),feet.z()-to.z())<.40){
                var next=map.resolveMove(feet,to.x(),to.z(),HunterPosture.STANDING_HEIGHT);
                if(next!=null&&Math.abs(next.y()-to.y())<.05){
                    var route=new ArrayList<Vec>();route.add(to);
                    for(Cell c=current;c!=null;c=parent.get(c))route.add(points.get(c));
                    java.util.Collections.reverse(route);
                    var corners=new ArrayList<Vec>();
                    for(int n=0;n<route.size();n++){
                        var point=route.get(n);
                        if(n>0&&n+1<route.size()){
                            var a=route.get(n-1);var b=route.get(n+1);
                            double cross=(point.x()-a.x())*(b.z()-point.z())-(point.z()-a.z())*(b.x()-point.x());
                            if(Math.abs(cross)<1e-8)continue;
                        }
                        corners.add(point);
                    }
                    System.out.println("Measured lower landing route "+corners);
                    return List.copyOf(corners);
                }
            }
            for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){
                Cell c=new Cell(current.x()+d[0],current.z()+d[1]);
                if(points.containsKey(c))continue;
                double x=from.x()+c.x()*grid,z=from.z()+c.z()*grid;
                if(x<28.25||x>32.4||z<22.15||z>33.75)continue;
                var next=map.resolveMove(feet,x,z,HunterPosture.STANDING_HEIGHT);
                if(next==null||Math.abs(next.y()+3)>.12||room(map,next)!=11)continue;
                points.put(c,next);parent.put(c,current);queue.add(c);
            }
        }
        throw new AssertionError("No physical lower stair to plant receiving path from "+from+" to "+to);
    }
    private static void whisperWhenReady(Peer ghost,int owner)throws Exception{
        long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(45);
        int lastTick=-1;
        for(int attempt=0;attempt<8&&System.nanoTime()<deadline;attempt++){
            final int afterTick=lastTick;
            long remaining=Math.max(1,java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(deadline-System.nanoTime()));
            String prompt=ghost.awaitMatching(frame->{
                if(!frame.startsWith("GPROMPT|"))return false;
                var fields=LanProtocol.parts(frame);
                return fields.size()>4&&Integer.parseInt(fields.get(1))>afterTick
                    &&Integer.parseInt(fields.get(3))==owner
                    &&fields.subList(4,fields.size()).contains("WHISPER");
            },"fresh legal WHISPER prompt in owner "+owner,remaining);
            lastTick=Integer.parseInt(LanProtocol.parts(prompt).get(1));
            ghost.client.ghost(GhostDomain.Action.WHISPER,owner);
            String result=ghost.awaitMatching(frame->frame.startsWith("ACCEPT|GHOST|WHISPER|")
                    ||frame.equals("REJECT|insufficient energy cooldown or invalid targetstate")
                    ||frame.equals("REJECT|use frenzy abilities while the major state is active"),
                "accepted whisper or transient host action-state rejection",5000);
            if(result.startsWith("ACCEPT|GHOST|WHISPER|")){
                System.out.println("Actual legal whisper accepted after prompt tick "+lastTick+" in owner "+owner);
                return;
            }
            // A deadline action can race the prompt. Consume that rejection and
            // wait for a newer prompt; never mutate the ghost, clock or evidence.
            System.out.println("Ghost action state changed after prompt tick "+lastTick+": "+result);
        }
        throw new AssertionError("No accepted legal whisper in owner "+owner+" within bounded live review");
    }


    private static Vec refuge(HouseMap map,Peer scout,Vec at,int owner,List<String> report)throws Exception{
        var socket=map.level().socket("hide",owner);
        require(socket!=null,"Missing refuge owner "+owner);
        var outside=LevelClosets.world(socket,0,0,1.24);
        var front=LevelClosets.world(socket,0,0,.22);
        var back=LevelClosets.world(socket,0,0,-.20);
        at=walk(scout,at,outside);
        for(boolean low:new boolean[]{false,true}){
            require(!protectedAt(map,at),"Refuge leaked beyond its entrance "+socket.id());
            if(low){scout.client.crouch(true);scout.await("POSTURE|0|1|");}
            at=walk(scout,at,front,back);
            require(protectedAt(map,at)&&SafeAreaBarrier.blocks(map,outside,at),"Missed refuge "+socket.id());
            scout.client.hide();scout.awaitExact("HIDING|1");scout.client.hide();scout.awaitExact("HIDING|0");
            at=walk(scout,at,front,outside);
            require(!protectedAt(map,at),"Refuge protection remained outside");
        }
        scout.client.crouch(false);scout.await("POSTURE|0|0|");
        pass(report,socket.id(),"Standing and crouched entry, hide, reveal and withdrawal");
        return at;
    }
    private static boolean protectedAt(HouseMap map,Vec at){return SafeAreaBarrier.protectedAt(map,at.x(),at.y(),at.z());}
    private static Vec open(HouseMap map,HouseMap replica,Peer scout,Peer witness,Vec at,int id)throws Exception{
        return NorthwatchDoorRuntime.open(map,replica,map.nativeInvestigation(),scout,witness,at,id);
    }
    private static Vec walk(Peer scout,Vec at,Vec... points)throws Exception{
        for(var target:points){
            try{
                // Keep long links within the legacy TCP walk helper's bounded
                // 72-step budget without skipping the intervening geometry.
                Vec start=at;
                int count=Math.max(1,(int)Math.ceil(Math.hypot(target.x()-start.x(),target.z()-start.z())/9));
                for(int i=1;i<=count;i++){
                    double t=i/(double)count;
                    var part=new Vec(start.x()+(target.x()-start.x())*t,start.y()+(target.y()-start.y())*t,
                        start.z()+(target.z()-start.z())*t);
                    at=CemeteryRefugeReview.walk(scout,0,at,part);
                }
                require(Math.abs(at.y()-target.y())<.12,"Wrong receiving elevation at "+target+" got "+at);
            }catch(AssertionError blocked){throw new AssertionError("Prison route from "+at+" to "+target,blocked);}
        }
        return at;
    }
    private static int room(HouseMap map,Vec p){return map.roomAt(p.x(),p.y(),p.z());}
    private static void pass(List<String> report,String key,String value){
        var line=key+"\tPASS "+value;report.add(line);System.out.println(line);
    }
    private static void require(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
}
