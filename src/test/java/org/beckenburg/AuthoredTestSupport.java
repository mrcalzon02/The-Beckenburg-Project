package org.beckenburg;

/** Physical test fixtures use authored metre coordinates and explicit elevation. */
final class AuthoredTestSupport {
    /** Persist a real USER project in an isolated profile, retain every map in
     * all-map tests, and restore the developer profile before assertions run. */
    record UserFixture(java.nio.file.Path folder,HouseMap authored) implements AutoCloseable {
        HouseMap map(HouseMap.Site site){return site==HouseMap.Site.USER?authored:new HouseMap(site);}
        public void close()throws java.io.IOException{
            try(var files=java.nio.file.Files.walk(folder)){
                for(var file:files.sorted(java.util.Comparator.reverseOrder()).toList())java.nio.file.Files.deleteIfExists(file);
            }
        }
    }
    static UserFixture userFixture()throws java.io.IOException{
        var folder=java.nio.file.Files.createTempDirectory("beckenburg-authored-fixture-");
        String home=System.getProperty("user.home"),selected=UserLevelLibrary.activeId();
        try{
            var fixture=new UserFixture(folder,ReviewMapFixtures.userLevel(folder));
            check(home.equals(System.getProperty("user.home"))&&java.util.Objects.equals(selected,UserLevelLibrary.activeId()),
                "Persisted USER fixture must leave developer profile and selection unchanged");
            return fixture;
        }catch(java.io.IOException|RuntimeException|Error failure){
            try(var files=java.nio.file.Files.walk(folder)){
                for(var file:files.sorted(java.util.Comparator.reverseOrder()).toList())java.nio.file.Files.deleteIfExists(file);
            }
            throw failure;
        }
    }
    static void checkSoloLauncher(SiteCatalog.Location location, HouseMap expected) throws Exception {
        var directory=java.nio.file.Files.createTempDirectory("beckenburg-solo-review");
        var profile=directory.resolve("career.properties");
        try(var local=new LocalInvestigation(new ProfileStore(profile),location,CharacterVisuals.Hunter.OBSERVER,
                MissionWeather.Mode.FIXED,EvidenceSignals.Weather.CLEAR,1,null,0)){
            var host=(LanHost)LanSafeAreaBarrierTest.field(local,"host");
            var map=(HouseMap)LanSafeAreaBarrierTest.field(host,"map");
            var world=(LanWorld)LanSafeAreaBarrierTest.field(host,"world");
            var player=world.body(0);
            check(local.running()&&map.site()==expected.site()&&map.level().revision().equals(expected.level().revision())
                &&map.roomAt(player.x(),player.y(),player.z())==HouseMap.EXTRACTION_ROOM,
                "Normal solo launcher rejected the site revision or cargo spawn "+location);
        }finally{
            java.nio.file.Files.deleteIfExists(profile);
            java.nio.file.Files.deleteIfExists(directory);
        }
    }

    static final HouseMap.Site[] SITES={HouseMap.Site.HOUSE,HouseMap.Site.FARMHOUSE,HouseMap.Site.SCHOOL};
    /** Cardinal hearing fixtures must share actual room AND floor support;
     * an X offset across the House stairs can otherwise enter another storey. */
    record AcousticFixture(int room,LevelDefinition.Vec at){}
    static AcousticFixture flatCross(HouseMap map,double radius){
      for(int room=0;room<map.interiorRoomCount();room++){
        var bounds=map.level().room(room);
        for(double x=bounds.x0()+radius;x<=bounds.x1()-radius;x+=.25)
            for(double z=bounds.z0()+radius;z<=bounds.z1()-radius;z+=.25){
                double y=map.groundHeight(x,z,room);boolean valid=true;
                for(double[] delta:new double[][]{{0,0},{radius,0},{-radius,0},{0,radius},{0,-radius}}){
                    double px=x+delta[0],pz=z+delta[1];
                    if(map.roomAt(px,y,pz)!=room||Math.abs(map.groundHeight(px,pz,room)-y)>.01
                        ||!map.traversable(px,y,pz)){valid=false;break;}
                }
                if(valid)return new AcousticFixture(room,new LevelDefinition.Vec(x,y,z));
            }
      }
        throw new AssertionError("No authored flat cardinal hearing fixture in the house");
    }
    static LevelDefinition.Portal door(HouseMap map,int a,int b){return map.level().portals().stream()
        .filter(p->p.door()&&p.joins(a,b)).findFirst().orElseThrow();}
    static LevelDefinition.Vec side(HouseMap map,LevelDefinition.Portal p,int room,double distance){
        var r=map.level().room(room);
        // Exterior support rectangles may underlie the house. Their rectangle
        // centre cannot determine which side of an exterior doorway is outdoors.
        var inside=r.outside()?map.level().room(p.a()==room?p.b():p.a()):r;
        double sign=(p.alongX()?Math.signum((inside.z0()+inside.z1())/2-p.z()):Math.signum((inside.x0()+inside.x1())/2-p.x()))*(r.outside()?-1:1);
        return new LevelDefinition.Vec(p.x()+(p.alongX()?0:sign*distance),p.y(),p.z()+(p.alongX()?sign*distance:0));
    }
    static boolean eyeLineOfSight(HouseMap map,LevelDefinition.Vec from,LevelDefinition.Vec to){
        return map.clearLineOfSight(from.x(),from.y()+1.3,from.z(),to.x(),to.y()+1.3,to.z());
    }
    /** Deliberate unit-test fixture placement; movement under test still uses host authority. */
    static void place(HouseMap map,LanWorld world,int seat,LevelDefinition.Vec p){
        if(!map.traversable(p.x(),p.y(),p.z()))throw new AssertionError("Blocked fixture "+p);
        try{
            for(String name:new String[]{"xs","ys","zs"}){
                var f=LanWorld.class.getDeclaredField(name);f.setAccessible(true);
                ((double[])f.get(world))[seat]=name.equals("xs")?p.x():name.equals("ys")?p.y():p.z();
            }
        }catch(ReflectiveOperationException bad){throw new AssertionError(bad);}
    }
    static LanWorld.Body body(HouseMap map,int room){var p=map.spawn(room);return new LanWorld.Body(p.x(),p.y(),p.z(),0,room);}
    static LanGhostSpatial.Pose pose(HouseMap map,int room){var p=map.spawn(room);return new LanGhostSpatial.Pose(room,p.x(),p.y(),p.z(),0);}
    static void check(boolean value,String why){if(!value)throw new AssertionError(why);}
}
