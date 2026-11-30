package org.beckenburg;

import java.util.List;

/** Real in-engine render projection: only visible hunter bodies receive a label anchor. */
public final class LanHunterNameplateTest {
    private static void ok(boolean yes,String why){if(!yes)throw new AssertionError(why);}
    public static void main(String[] args){
        HouseMap map=new HouseMap();SceneRenderer r=new SceneRenderer();
        var door=AuthoredTestSupport.door(map,0,1);
        var viewer=AuthoredTestSupport.side(map,door,0,.9);
        var teammate=AuthoredTestSupport.side(map,door,1,.9);
        ok(map.traversable(viewer.x(),viewer.y(),viewer.z())&&map.traversable(teammate.x(),teammate.y(),teammate.z()),
            "viewer and teammate stand on opposite sides of the authored portal");
        r.x=viewer.x();r.z=viewer.z();r.eyeHeight=viewer.y()+HunterPosture.STANDING_EYE;
        r.yaw=Math.atan2(teammate.x()-viewer.x(),teammate.z()-viewer.z());r.pitch=0;
        var hunter=new SceneRenderer.RemoteBody(teammate.x(),teammate.y(),teammate.z(),1,0);
        r.drawNetwork(map,List.of(hunter),(SceneRenderer.Apparition)null,1);
        ok(r.teammateNameplate(map,hunter)==null,"closed physical door occludes name");

        map.toggleDoor(door.id(),System.nanoTime()-2_000_000_000L);
        r.drawNetwork(map,List.of(hunter),(SceneRenderer.Apparition)null,1);
        ok(r.teammateNameplate(map,hunter)!=null,"the same teammate has a projected head anchor through the open door");
        var distant=new SceneRenderer.RemoteBody(r.x+19*Math.sin(r.yaw),teammate.y(),
            r.z+19*Math.cos(r.yaw),1,0);
        ok(r.teammateNameplate(map,distant)==null,"distant player name suppressed");
        r.yaw+=Math.PI; r.drawNetwork(map,List.of(hunter),(SceneRenderer.Apparition)null,1);
        ok(r.teammateNameplate(map,hunter)==null,"off-screen teammate name suppressed");
        // No ghost type, apparition state, or ghost input is accepted by the nameplate function.
        System.out.println("PASS: teammate name anchors obey camera frustum, depth and doors");
    }
}
