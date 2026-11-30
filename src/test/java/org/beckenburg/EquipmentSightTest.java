package org.beckenburg;

/** Camera line-of-sight is governed by actual map doors, not a UI-only sight flag. */
public final class EquipmentSightTest {
    private static void ok(boolean b,String reason){if(!b)throw new AssertionError(reason);}
    public static void main(String[] args){
        HouseMap map=new HouseMap();
        // Use the real shared portal and legal physical approaches, not a
        // stale coordinate from the former grid-built house.
        var door=AuthoredTestSupport.door(map,0,1);
        var from=AuthoredTestSupport.side(map,door,0,.75);
        var to=AuthoredTestSupport.side(map,door,1,.75);
        ok(map.traversable(from.x(),from.y(),from.z())
                &&map.traversable(to.x(),to.y(),to.z()),"both door approaches are reachable");
        ok(map.roomAt(from.x(),from.y(),from.z())==0&&map.roomAt(to.x(),to.y(),to.z())==1,
            "camera and subject occupy opposite sides of the measured ground-floor portal");
        double eyeY=from.y()+HunterPosture.STANDING_EYE, subjectY=to.y()+1.35;
        ok(!map.clearLineOfSight(from.x(),eyeY,from.z(),to.x(),subjectY,to.z()),
            "closed door blocks photo");
        ok(map.toggleNearestDoor(from.x(),from.y(),from.z())&&map.doorOpen(door.id()),
            "real door is operable from a physical hunter approach");
        ok(map.clearLineOfSight(from.x(),eyeY,from.z(),to.x(),subjectY,to.z()),
            "open door permits photo");
        ok(!map.clearLineOfSight(Double.NaN,eyeY,from.z(),to.x(),subjectY,to.z()),
            "nonfinite camera path rejected");
        System.out.println("PASS: playable house geometry occludes camera evidence");
    }
}
