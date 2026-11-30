package org.beckenburg;
/** Physical hiding pockets must be reachable and must defeat host direct strikes. */
public final class VanHidingTest {
    private static void ok(boolean x,String why){if(!x)throw new AssertionError(why);}
    public static void main(String[] args){
        HouseMap map=new HouseMap();
        CustomContract all=new CustomContract(6,100,150,100,100,100,100,100,
            CustomContract.Sprint.LIMITED,100,true,true);
        LanWorld world=new LanWorld(map);world.configure(all);
        var pocket=map.level().sockets().stream().filter(s->s.id().equals("parents-refuge")).findFirst().orElseThrow();
        ok(map.hidingSpot(pocket.room(),100)!=null,"authoritative hiding pocket");
        var approach=LevelClosets.world(pocket,0,0,LevelClosets.ENTRY_Z+.18);
        var ghostFoot=LevelClosets.world(pocket,0,0,1.35);
        ok(map.traversable(ghostFoot.x(),ghostFoot.y(),ghostFoot.z())
            &&map.roomAt(ghostFoot.x(),ghostFoot.y(),ghostFoot.z())==pocket.room()
            &&!SafeAreaBarrier.protectedAt(map,ghostFoot.x(),ghostFoot.y(),ghostFoot.z()),
            "the ghost stands outside the refuge on the same floor");
        var ghost=new LanGhostSpatial.Pose(pocket.room(),ghostFoot.x(),ghostFoot.y(),ghostFoot.z(),0);
        AuthoredTestSupport.place(map,world,0,approach);
        ok(LanSpatialCombat.canStrike(map,world,ghost,0),"an exposed hunter on the approach can be struck");

        int exitX=(int)Math.round(-100*Math.sin(pocket.yaw()));
        int exitZ=(int)Math.round(100*Math.cos(pocket.yaw()));
        ok(world.move(0,-exitX,-exitZ,1),"hunter can walk through the authored cupboard entrance");
        var inside=world.body(0);
        ok(LevelClosets.inside(pocket,inside.x(),inside.y(),inside.z()),"hunter reached the physical hiding pocket");
        ok(world.toggleHide(0)&&world.hidden(0),"hunter successfully concealed");
        ok(!LanSpatialCombat.canStrike(map,world,ghost,0),"hidden hunter cannot be struck");
        ok(world.move(0,exitX,exitZ,2),"hunter can leave the pocket");
        ok(!world.hidden(0),"moving removes concealment");
        ok(LanSpatialCombat.canStrike(map,world,ghost,0),"leaving the cupboard exposes the hunter to the same ghost");

        LanWorld absent=new LanWorld(map);
        absent.configure(new CustomContract(1,100,150,100,100,100,100,100,
            CustomContract.Sprint.LIMITED,0,true,true));
        AuthoredTestSupport.place(map,absent,0,new LevelDefinition.Vec(inside.x(),inside.y(),inside.z()));
        ok(map.hidingSpot(pocket.room(),0)==null,"zero-cover difficulty disables the same pocket");
        try{absent.toggleHide(0);throw new AssertionError("missing hide spot");}
        catch(IllegalArgumentException expected){}
        System.out.println("PASS: 0%-100% hiding spots, concealed ghost avoidance and movement exposure");
    }
}
