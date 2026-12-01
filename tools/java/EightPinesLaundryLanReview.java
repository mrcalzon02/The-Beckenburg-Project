package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.NativeSchoolInteriorReview.Peer;

/** Exercises the named Eight Pines laundry through normal TCP hunter interaction. */
final class EightPinesLaundryLanReview {
    private static final HouseMap.Site SITE=HouseMap.Site.PINES;
    private static final String WASHER="Eight Pines laundry washer 01";
    private static final String REVISION="d420030207fa1263ef6184138a5668acd83b4fb4f3cf1a34a45b038ceaca6728-9397893568f4d284";

    public static void main(String[] args) throws Exception {
        if(args.length<1 || args.length>2)
            throw new IllegalArgumentException("EightPinesLaundryLanReview <receipt.tsv> [roadhead-revision]");
        boolean roadhead=args.length==2;
        String selector=roadhead?PinesNativeLevel.ROADHEAD_PROPERTY:PinesNativeLevel.LAUNDRY_PROPERTY;
        String expected=roadhead?args[1]:REVISION;
        require(Boolean.getBoolean(selector),"Select the named Eight Pines scene in the Java launch");
        var named=new HouseMap(SITE);
        require(named.level().revision().equals(expected),"Unexpected Eight Pines signed revision");
        var replica=HouseMap.forNetworkRevision(SITE,named.level().revision());
        var report=new ArrayList<>(List.of("check\tresult","named_revision\t"+named.level().revision(),
            "collision_sha256\t"+named.nativeInvestigation().physics().sha256()));
        var contract=new CustomContract(2,100,150,100,100,100,100,100,CustomContract.Sprint.LIMITED,100,true,true);
        try(var host=new LanHost("127.0.0.1",0,GhostIdentity.Type.SPIRIT,contract,false,false,SITE);
            var hunter=new Peer(host,false,"Laundry investigator");
            var witness=new Peer(host,false,"Laundry witness");
            var ghost=new Peer(host,true,"Lodge spirit")) {
            var live=(HouseMap)NativeSchoolInteriorReview.field(host,"map");
            require(live.nativeInvestigation()==named.nativeInvestigation(),"Host loaded another Eight Pines scene");
            for(var peer:List.of(hunter,witness,ghost)){
                peer.awaitExact("SITE|"+SITE+"|"+expected);
                peer.client.ready();
            }
            hunter.awaitExact("LOBBY|2|HUMAN|3|WAITING");
            hunter.client.start();
            hunter.await("INFO|mission started");
            hunter.client.view3D();
            hunter.awaitExact("ACCEPT|VIEW3D");
            witness.client.view3D();
            witness.awaitExact("ACCEPT|VIEW3D");
            var at=NativeSchoolInteriorReview.body(hunter.await("BODY|0|"));
            require(live.roomAt(at.x(),at.y(),at.z())==14,"Case did not start on the ordinary van cargo floor");
            for(int i=0;i<15;i++)at=NativeSchoolInteriorReview.step(hunter,0,0,-100);
            at=walk(hunter,at,new Vec(26,0,64.372),new Vec(26,0,57),new Vec(26,0,43),new Vec(26,0,31),
                    new Vec(37.5,0,34),new Vec(37.5,0,43));
            at=NorthwatchDoorRuntime.open(live,replica,live.nativeInvestigation(),hunter,witness,at,1404);
            at=walk(hunter,at,new Vec(42.5,0,43),new Vec(43.7,0,42.38));
            require(live.roomAt(at.x(),at.y(),at.z())==10,"Authentic laundry route missed room 10");
            add(report,"served_laundry_route","Named map replicated to all three peers. Van, court, east walk and fitted laundry door passed.");
            var device=live.fixtures().nativeDevice(WASHER);
            require(device!=null&&device.equals(replica.fixtures().nativeDevice(WASHER)),"Washer fixture identity changed");
            for(boolean crouched:new boolean[]{false,true}){
                if(crouched){
                    hunter.client.crouch(true);
                    hunter.await("POSTURE|0|1|");
                }
                use(hunter,replica,at,crouched,device.id());
                observerState(witness,device.id(),true);
                require(live.fixtures().state(device.id()).active(),"Physical use left washer stopped");
                Thread.sleep(420);
                use(hunter,replica,at,crouched,device.id());
                observerState(witness,device.id(),false);
                require(!live.fixtures().state(device.id()).active(),"Physical use did not stop washer");
                Thread.sleep(420);
            }
            add(report,"washer_standing_and_crouched","Aimed at the new visible working face. Powered start and stop accepted in both postures and replicated to the witness.");
            hunter.client.crouch(false);
            hunter.await("POSTURE|0|0|");
            at=walk(hunter,at,new Vec(43.7,0,43.6),new Vec(44.31,0,43.99));
            require(live.roomAt(at.x(),at.y(),at.z())==10,"Folding approach missed the laundry");
            add(report,"folding_approach","Traversed from washer to open side of the supported folding table.");
        }
        Files.write(Path.of(args[0]),report);
    }

    private static Vec walk(Peer mover,Vec at,Vec... waypoints) throws Exception {
        for(var end:waypoints) {
            try {
                at=CemeteryRefugeReview.walk(mover,0,at,end);
            } catch(AssertionError failed) {
                throw new AssertionError("Eight Pines route "+at+" -> "+end,failed);
            }
        }
        return at;
    }

    private static void use(Peer hunter,HouseMap model,Vec feet,boolean crouched,int id) throws Exception {
        double dx=43.700001-feet.x(), dz=41.27-feet.z();
        double yaw=Math.atan2(dx,dz),eye=HunterPosture.eye(crouched);
        double pitch=Math.atan2(.49-feet.y()-eye,Math.hypot(dx,dz));
        var observer=new LooseClutter.Observer(0,feet.x(),feet.y(),feet.z(),yaw,pitch,true,eye);
        var choice=InteractionFocus.pick(model,observer,List.of());
        require(choice!=null&&choice.kind()==InteractionFocus.Kind.FIXTURE&&choice.id().equals(Integer.toString(id)),
                "Client cannot focus actual working face "+observer+" got "+choice);
        hunter.client.interact(choice,yaw,pitch);
        hunter.awaitExact("ACCEPT|INTERACT|Washing machine");
    }

    private static void observerState(Peer peer,int id,boolean active) throws Exception {
        peer.await("FIXTURE|"+id+"|"+(active?1:0)+"|");
    }

    private static void add(List<String> report,String key,String description) {
        String row=key+"\tPASS "+description;
        report.add(row);
        System.out.println(row);
    }

    private static void require(boolean value,String message) {
        if(!value)throw new AssertionError(message);
    }
}
