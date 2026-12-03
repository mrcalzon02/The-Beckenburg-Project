package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.NativeSchoolInteriorReview.Peer;

/** Runs the ordinary measured Parish from arrival to the side chapel rite. */
final class ParishDefaultRiteReview {
    private static final HouseMap.Site SITE=HouseMap.Site.CHURCH;
    private static final GhostIdentity.Type GHOST=GhostIdentity.Type.WRAITH;
    private static final String EXPECTED="b334b7383204d24e097ab9d12d33153aeecd81c8a197a7cf232463bf5fbc60ac-83e48f50d0b9c1e9";
    private static final String HCS="4131a2619b4b7ee0d3df1676f1aa3df7df587de4ab85a6475e7db6e42c3e684c";
    private static final Vec[] NAVE_CHANCEL={
        new Vec(22,0,19),new Vec(22,0,13.15),new Vec(22,0,9)};
    private static final Vec[] CHANCEL_CHAPEL={
        new Vec(26,0,9),new Vec(27.05,0,9),new Vec(28.50,0,10),
        new Vec(28.50,0,14),new Vec(30,0,20)};

    public static void main(String[] args) throws Exception {
        require(args.length==1 || args.length==2&&args[1].equals("--route-only"),
                "ParishDefaultRiteReview <case.tsv> [--route-only]");
        require(System.getProperties().stringPropertyNames().stream().noneMatch(p->p.startsWith("beckenburg.review.parish")),
                "Ordinary Parish rite requires a clean no-flag launch");
        var choice=MissionSites.byId("CHURCH");
        require(choice.playable()&&SiteCatalog.mapFor(choice.location())==SITE,"Ordinary Church picker unavailable");
        var selected=new HouseMap(SITE);
        require(selected.nativeSite()&&selected.level().revision().equals(EXPECTED)&&selected.nativeInvestigation().physics().sha256().equals(HCS),
                "Ordinary Parish did not choose the exact signed music archive");
        var chapel=RitualSites.site(selected,GhostIdentity.Rite.BANISHMENT);
        require(chapel.room()==5&&chapel.x()==30&&chapel.y()==0&&chapel.z()==20,"Signed chapel installation changed");
        verifyRoute(selected,chapel);
        if(args.length==2)return;
        var report=new ArrayList<>(List.of("check\tresult","named_revision\t"+EXPECTED,"collision_sha256\t"+HCS));
        var contract=new CustomContract(2,100,150,100,100,100,100,100,CustomContract.Sprint.LIMITED,100,true,true);
        try(var host=new LanHost("127.0.0.1",0,GHOST,contract,false,false,SITE);
            var scout=new Peer(host,false,"Parish investigator");
            var witness=new Peer(host,false,"Parish witness");
            var ghost=new Peer(host,true,"Parish Wraith")) {
            var authority=(HouseMap)NativeSchoolInteriorReview.field(host,"map");
            var replica=HouseMap.forNetworkRevision(SITE,EXPECTED);
            require(authority.nativeInvestigation()==selected.nativeInvestigation(),"Host used a different physical site");
            for(var peer:List.of(scout,witness,ghost)){
                peer.awaitExact("SITE|"+SITE+"|"+EXPECTED);
                peer.client.ready();
            }
            scout.awaitExact("LOBBY|2|HUMAN|3|WAITING");
            scout.client.start();
            scout.await("INFO|mission started");
            scout.client.view3D();
            scout.awaitExact("ACCEPT|VIEW3D");
            witness.client.view3D();
            witness.awaitExact("ACCEPT|VIEW3D");
            var at=NativeSchoolInteriorReview.body(scout.await("BODY|0|"));
            require(authority.roomAt(at.x(),at.y(),at.z())==14,"Arrival did not begin aboard the rotated van");
            for(int i=0;i<9;i++)at=NativeSchoolInteriorReview.step(scout,0,-100,0);
            require(authority.roomAt(at.x(),at.y(),at.z())==13,"Van ramp did not reach arrival yard");
            at=NorthwatchDoorRuntime.walk(scout,at,new Vec(18.372,0,51),new Vec(19.5,0,47),new Vec(22,0,45));
            at=NorthwatchDoorRuntime.open(authority,replica,authority.nativeInvestigation(),scout,witness,at,1507);
            at=NorthwatchDoorRuntime.walk(scout,at,authority.spawn(1),authority.spawn(0));
            require(authority.roomAt(at.x(),at.y(),at.z())==0,"Nave receiving floor lost");
            pass(report,"arrival","All three peers matched the no-flag revision, walked the rotated van ramp and operated the vestibule leaf.");

            at=NorthwatchDoorRuntime.walk(scout,at,NAVE_CHANCEL);
            require(authority.roomAt(at.x(),at.y(),at.z())==4,"Chancel anchor route lost");
            ghost.client.viewGhost3D();
            ghost.awaitExact("ACCEPT|GVIEW3D");
            ghost.await("GPOSE|");
            ghost.client.ghost(GhostDomain.Action.WHISPER,4);
            ghost.await("ACCEPT|GHOST|WHISPER|");
            scout.client.scan(LanCase.Tool.EMF);
            scout.await("ACCEPT|SCAN|READING EMF in 4");
            var reading=witness.awaitMatching(row->row.startsWith("CASEFILE|")&&row.contains("|EMF|"),"host's actual chancel EMF",5000);
            require(LanEvidenceJournal.Entry.decode(reading).finding()==LanEvidenceJournal.Finding.OBSERVED,
                "Chancel reading was not independently observed");
            scout.client.identify(GHOST);
            scout.await("ACCEPT|IDENTIFY|ENTITY HYPOTHESIS RECORDED "+GHOST);
            witness.awaitExact("IDENTIFIED|WRAITH|BANISHMENT");
            scout.client.ward();
            scout.await("ACCEPT|WARD|ANCHOR WARD PREPARED");
            scout.client.banish();
            scout.awaitExact("REJECT|BANISH|go to the correct ritual installation");
            pass(report,"chancel_anchor","Environmental reading shared, Wraith identification witnessed, ward accepted, and banishment refused at the wrong installation.");

            at=NorthwatchDoorRuntime.walk(scout,at,CHANCEL_CHAPEL);
            require(chapel.near(new LanWorld.Body(at.x(),at.y(),at.z(),0,authority.roomAt(at.x(),at.y(),at.z()))),
                    "Live hunter missed side chapel installation "+at);
            scout.client.banish();
            scout.await("ACCEPT|BANISH|RITUAL STARTED");
            witness.awaitExact("RITUAL|STARTED|BANISHMENT");
            require(host.running(),"Case settled before the rite ran");
            int ticks=NativeSchoolInteriorReview.awaitRiteResult(host,scout,LanCase.Outcome.BANISHED);
            witness.awaitExact("RESULT|BANISHED");
            ghost.awaitExact("RESULT|BANISHED");
            var leaderPayout=payout(scout);
            var witnessPayout=payout(witness);
            pass(report,"chapel_banishment","Both hunters and ghost received BANISHED after "+ticks+" configured ticks. "
                    +"Hunter "+leaderPayout.credits()+" credits / "+leaderPayout.xp()+" XP; witness "+
                    witnessPayout.credits()+" credits / "+witnessPayout.xp()+" XP.");
            scout.client.scan(LanCase.Tool.EMF);
            scout.await("REJECT|");
            pass(report,"case_closed","Further scanning was rejected after settlement.");
        }
        Files.write(Path.of(args[0]),report);
    }

    private static void verifyRoute(HouseMap map,RitualSites.Site chapel){
        for(double height:new double[]{HunterPosture.STANDING_HEIGHT,HunterPosture.CROUCH_HEIGHT}){
            var a=new ArrayList<Vec>();
            a.add(map.spawn(0));
            a.addAll(Arrays.asList(NAVE_CHANCEL));
            a.addAll(Arrays.asList(CHANCEL_CHAPEL));
            var stance=NativeSchoolInteriorReview.walk(map,a,height,"Parish chancel, vestry and side chapel rite");
            require(chapel.near(new LanWorld.Body(stance.x(),stance.y(),stance.z(),0,map.roomAt(stance.x(),stance.y(),stance.z()))),
                    "Physical chapel preflight missed authored stance");
        }
        System.out.println("PASS physical chancel-to-vestry-to-chapel rite preflight, both postures");
    }

    private static ContractRewards.Settlement payout(Peer peer) throws Exception {
        var reward=ContractRewards.Settlement.decode(peer.await("PAYOUT|"));
        require(reward.outcome()==LanCase.Outcome.BANISHED&&reward.victory()&&reward.identified()
                &&reward.credits()>0&&reward.xp()>0,"Missing actual successful settlement "+reward);
        return reward;
    }

    private static void pass(List<String> report,String key,String detail){
        var row=key+"\tPASS "+detail;
        System.out.println(row);
        report.add(row);
    }

    private static void require(boolean pass,String reason){if(!pass)throw new AssertionError(reason);}
}
