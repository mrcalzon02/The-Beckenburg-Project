package org.beckenburg;

import java.util.List;

import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.NativeSchoolInteriorReview.Peer;

/** Reaches the fitted reading position and verifies authoritative reads in both postures. */
final class WharfSorterLive {
    private static final HouseMap.Site SITE = HouseMap.Site.WHARF;
    private static final Vec STANCE = new Vec(37.64,0,14.13);
    private static final Vec SHEET = new Vec(38.514999,.85205,14.147);

    public static void main(String[] args) throws Exception {
        var map = new HouseMap(SITE);
        var revision = map.level().revision();
        if (!revision.equals(args[0]) || !HouseMap.forNetworkRevision(SITE,revision).level().equals(map.level()))
            throw new AssertionError("Fitted resources were not selected by ordinary Wharf dispatch "+revision);
        try (var host = new LanHost("127.0.0.1",0,GhostIdentity.Type.SPIRIT,CustomContract.standard(3),false,false,SITE);
             var operator = new Peer(host,false,"Sorter");
             var witness = new Peer(host,false,"Wharf witness");
             var shore = new Peer(host,false,"Dock crew");
             var ghost = new Peer(host,true,"Spirit")) {
            for (var peer : List.of(operator,witness,shore,ghost)) {
                peer.awaitExact("SITE|WHARF|"+revision);
                peer.client.ready();
            }
            operator.awaitExact("LOBBY|3|HUMAN|4|WAITING");
            operator.client.start();
            operator.await("INFO|mission started");
            for (int owner : NativeSchoolInteriorReview.missionRoute(map,4)) {
                operator.client.move(owner);
                operator.awaitExact("ACCEPT|MOVE|"+owner);
            }
            operator.client.view3D();
            operator.awaitExact("ACCEPT|VIEW3D");
            var feet = NativeSchoolInteriorReview.body(operator.await("BODY|0|"));
            if (map.roomAt(feet.x(),feet.y(),feet.z()) != 4) throw new AssertionError("Fish house not dispatched");
            for (int i=0;i<80 && Math.hypot(feet.x()-STANCE.x(),feet.z()-STANCE.z())>.16;i++) {
                double dx = STANCE.x()-feet.x(), dz = STANCE.z()-feet.z();
                double gain = Math.min(100/Math.hypot(dx,dz),300);
                feet = NativeSchoolInteriorReview.step(operator,0,(int)Math.round(dx*gain),(int)Math.round(dz*gain));
            }
            if (Math.hypot(feet.x()-STANCE.x(),feet.z()-STANCE.z())>.16)
                throw new AssertionError("Fish house working stance not reached "+feet);
            for (boolean crouched : new boolean[]{true,false}) {
                if (!crouched) Thread.sleep(550);
                operator.client.crouch(crouched);
                operator.awaitExact("HIDING|0");
                double eye = HunterPosture.eye(crouched);
                double yaw = Math.atan2(SHEET.x()-feet.x(),SHEET.z()-feet.z());
                double pitch = Math.atan2(SHEET.y()-feet.y()-eye,Math.hypot(SHEET.x()-feet.x(),SHEET.z()-feet.z()));
                var target = InteractionFocus.pick(map, new LooseClutter.Observer(0,feet.x(),feet.y(),feet.z(),yaw,pitch,true,eye),List.of());
                if (target==null || !target.id().equals("STORY_CROSSING_SHEET"))
                    throw new AssertionError("Focus missing during real "+(crouched?"crouched":"standing")+" case at "+feet);
                operator.client.turn(Math.floorMod((int)Math.round(Math.toDegrees(yaw)),360));
                operator.client.interact(target,yaw,pitch);
                operator.awaitExact("INTERACTED|INTERFACE|STORY_CROSSING_SHEET");
                System.out.println("PASS authoritative "+(crouched?"crouched":"standing")+" Wharf Crossing Sheet at "+feet);
            }
            System.out.println("PASS four TCP peers on "+revision);
        }
    }
}
