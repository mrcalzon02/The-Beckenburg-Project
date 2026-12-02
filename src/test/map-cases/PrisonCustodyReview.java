package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.NativeSchoolInteriorReview.Peer;

/** Measured frame fit and a continuous, physical custody walk in the review-enabled Prison.
 * This does not settle an investigation or promote its default dispatch.
 */
final class PrisonCustodyReview {
    private static final HouseMap.Site SITE=HouseMap.Site.PRISON;
    private static final int PUBLIC_ENTRY=450, INTAKE=465, WEST_CELLHOUSE=458;
    private static final String COLLISION="c0b786825f6d999ec7aaacd57777daf3883e9d63e209d61b1d5d61d6cab5840b";
    private static void require(boolean pass,String detail){if(!pass)throw new AssertionError(detail);}

    public static void main(String[] args)throws Exception{
        Path output=Path.of(args[0]);Files.createDirectories(output);
        System.setProperty(PrisonNativeLevel.REVIEW_PROPERTY,"true");
        var map=new HouseMap(SITE);
        var scene=map.nativeInvestigation();
        require(scene!=null,"Native Prison was not selected");
        var report=new ArrayList<String>(List.of("check\tresult","named_revision\t"+map.level().revision(),
            "collision_sha256\t"+scene.physics().sha256()));
        try{
            require(COLLISION.equals(scene.physics().sha256()),"Unexpected base Prison collision");
            require(map.valid()&&RitualSites.valid(map),"Invalid Prison owner graph or ritual mounts");
            require(scene.doors().size()==6&&scene.doors().stream().filter(NativeInvestigationDoor::sliding).count()==2,
                "Existing sally gates or fitted leaves lost");
            var replica=HouseMap.forNetworkRevision(SITE,map.level().revision());
            for(int id:new int[]{INTAKE,WEST_CELLHOUSE}){
                var door=scene.doors().stream().filter(d->d.spec().portal().id()==id).findFirst().orElseThrow();
                var spec=door.spec();var portal=spec.portal();
                require(!door.sliding()&&spec.leaves()==2&&portal.width()==1.8&&spec.clearHeight()==2.3,
                    "Wrong custody frame profile "+id);
                require(NativeSchoolInteriorReview.sweep(scene.physics(),spec),"Obstructed custody hinge sweep "+id);
                NativeSchoolInteriorReview.audit(map,spec,false);
                NativeSchoolInteriorReview.render(map,portal,output.resolve("custody-"+id+"-closed.png"),1);
                map.toggleDoor(id,System.nanoTime()-2_000_000_000L);
                replica.applyDoorSnapshot(map.doorSnapshot());
                NativeSchoolInteriorReview.audit(map,spec,true);
                NativeSchoolInteriorReview.audit(replica,spec,true);
                NativeSchoolInteriorReview.render(map,portal,output.resolve("custody-"+id+"-open.png"),1);
                map.toggleDoor(id,System.nanoTime()-2_000_000_000L);
                replica.applyDoorSnapshot(map.doorSnapshot());
                NativeSchoolInteriorReview.audit(replica,spec,false);
                pass(report,"frame_"+id,"Measured sweep, bidirectional standing/crouch crossing, aim, sight, object and acoustic checks agree on replicated closed/open/closed states");
            }
            require(!map.doorOpen(452)&&!map.doorOpen(457),"Custody tests changed independent sliding gates");
            live(map,report);
        }finally{Files.write(output.resolve("custody.tsv"),report);}
    }

    private static void live(HouseMap named,List<String> report)throws Exception{
        var replica=HouseMap.forNetworkRevision(SITE,named.level().revision());
        var contract=CustomContract.standard(2);
        try(var host=new LanHost("127.0.0.1",0,GhostIdentity.Type.SPIRIT,contract,false,false,SITE);
            var scout=new Peer(host,false,"Custody inspector");
            var witness=new Peer(host,false,"Custody witness");
            var ghost=new Peer(host,true,"Prison ghost")){
            var map=(HouseMap)NativeSchoolInteriorReview.field(host,"map");
            require(map.nativeInvestigation()==named.nativeInvestigation(),"Host changed surveyed source");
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
            at=open(map,replica,scout,witness,at,INTAKE);
            at=walk(scout,at,new Vec(14,0,60));
            require("intake".equals(map.architecturalRoomAt(at.x(),at.y(),at.z())),"First leaf missed intake");
            at=open(map,replica,scout,witness,at,WEST_CELLHOUSE);
            at=walk(scout,at,new Vec(13,0,55),new Vec(15,0,55),new Vec(15,0,46),new Vec(15,0,38));
            require(room(map,at)==0,"Second leaf missed the west gallery");
            require(map.doorOpen(INTAKE)&&map.doorOpen(WEST_CELLHOUSE)
                &&replica.doorOpen(INTAKE)&&replica.doorOpen(WEST_CELLHOUSE),
                "Witness did not retain both custody doors");
            require(!map.doorOpen(452)&&!map.doorOpen(457),"Opening custody leaves affected sally gates");
            at=walk(scout,at,new Vec(15,0,46),new Vec(15,0,55),new Vec(13,0,55),
                new Vec(14,0,58),new Vec(14,0,60),new Vec(14,0,62),new Vec(14,0,65),
                new Vec(14,0,68),new Vec(14,0,73));
            require(room(map,at)==13,"Physical custody return missed the forecourt");
            pass(report,"live_custody_roundtrip","Actual TCP STEP from van through public entry, reception, intake and west gallery, witnessed door states and return to forecourt; sally gates unchanged");
        }
    }

    private static Vec open(HouseMap map,HouseMap replica,Peer scout,Peer witness,Vec at,int id)throws Exception{
        return NorthwatchDoorRuntime.open(map,replica,map.nativeInvestigation(),scout,witness,at,id);
    }
    private static Vec walk(Peer scout,Vec at,Vec... points)throws Exception{
        for(var target:points){
            try{at=CemeteryRefugeReview.walk(scout,0,at,target);}
            catch(AssertionError blocked){throw new AssertionError("Custody route from "+at+" to "+target,blocked);}
        }
        return at;
    }
    private static int room(HouseMap map,Vec p){return map.roomAt(p.x(),p.y(),p.z());}
    private static void pass(List<String> report,String key,String value){
        var line=key+"\tPASS "+value;report.add(line);System.out.println(line);
    }
}
