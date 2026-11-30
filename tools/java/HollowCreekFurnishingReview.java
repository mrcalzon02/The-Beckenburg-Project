package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

/** Measures the playable Hollow Creek fittings against exact native terrain. */
final class HollowCreekFurnishingReview {
    private static final String BASE="0f961b9d63f826381e860837f37f21448f74d2728015c3578b6ca9b048b4c4e4";
    private static final String FITTED_SCENE="4b0fd8361cb0d921d337eed8832d62008613a5543968f582ba6b5f8fe485d3de";
    private record Pose(String name, double x, double z, double floor, Vec target) {}

    private static final List<Pose> POSES = List.of(
        new Pose("pavilion-approach",32.0,40.8,0,new Vec(36.45,.89,46.6)),
        new Pose("pavilion-washstand",34.40,46.85,0,new Vec(36.45,.76,46.6)),
        new Pose("shed-exterior",26.65,-4.85,-1.30,new Vec(26.68,-.28,-7.33)),
        new Pose("shed-service",26.47,-6.90,-1.21,new Vec(27.43,-.20,-7.32)),
        new Pose("west-table-seating",17.60,34.40,-.36,new Vec(16.45,.15,31.80))
    );

    private static void ensure(boolean value,String message) {
        if (!value) throw new AssertionError(message);
    }

    private static Vec standing(AuthoredSitePhysics physics,double x,double z,double floor) {
        var support=physics.support(x,z,floor,.35);
        ensure(support!=null,"Missing native support at "+x+" / "+z);
        return new Vec(x,support.y(),z);
    }

    private static void capture(HouseMap map,AuthoredSitePhysics physics,Path out) throws Exception {
        var renderer=new SceneRenderer();
        renderer.setRenderSize(880,620);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.setLampHardware(EquipmentTiers.Tier.III,false);
        renderer.roomLights=new RoomLighting();
        renderer.environmentLight=1.35;
        renderer.lamp=true;
        var receipt=new StringBuilder("pose\tfeet_x\tfeet_y\tfeet_z\timage_sha256\n");
        for (var pose:POSES) {
            Vec feet=standing(physics,pose.x(),pose.z(),pose.floor());
            ensure(physics.traversable(feet,HunterPosture.STANDING_HEIGHT),"Camera inside solid "+pose.name()+" "+feet);
            renderer.x=feet.x();
            renderer.z=feet.z();
            renderer.eyeHeight=feet.y()+HunterPosture.STANDING_EYE;
            renderer.pitch=Math.atan2(pose.target().y()-renderer.eyeHeight,
                Math.hypot(pose.target().x()-feet.x(),pose.target().z()-feet.z()));
            renderer.yaw=Math.atan2(pose.target().x()-feet.x(),pose.target().z()-feet.z());
            renderer.drawNetwork(map,List.of(),-1,2.5);
            Path png=out.resolve(pose.name()+".png");
            ensure(ImageIO.write(renderer.image(),"png",png.toFile()),"PNG encoder missing");
            String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(png)));
            receipt.append(pose.name()).append('\t').append(feet.x()).append('\t').append(feet.y()).append('\t')
                .append(feet.z()).append('\t').append(hash).append('\n');
        }
        Files.writeString(out.resolve("captures.tsv"),receipt);
    }

    private static boolean route(AuthoredSitePhysics physics,List<Vec> points,double height) {
        Vec at=points.get(0);
        for(int i=1;i<points.size();i++) {
            Vec from=points.get(i-1),to=points.get(i);
            int count=(int)Math.ceil(Math.hypot(to.x()-from.x(),to.z()-from.z())/.035);
            for(int j=1;j<=count;j++) {
                double f=(double)j/count;
                at=physics.resolveMove(at,from.x()+(to.x()-from.x())*f,from.z()+(to.z()-from.z())*f,height);
                if(at==null) {
                    double x=from.x()+(to.x()-from.x())*f,z=from.z()+(to.z()-from.z())*f;
                    Vec feet=standing(physics,x,z,(from.y()+to.y())/2);
                    System.out.println("First blocked route step at "+feet+" "+physics.diagnosticBodyBlockers(feet,height,.22));
                    return false;
                }
            }
        }
        return true;
    }

    private static void bothWays(AuthoredSitePhysics physics,List<Vec> points,double height) {
        var reverse=new ArrayList<>(points);
        Collections.reverse(reverse);
        ensure(route(physics,points,height) && route(physics,reverse,height),"Failed native crossing "+points+" at "+height);
    }

    private static void physical(HouseMap map,AuthoredSitePhysics physics,boolean fitted) {
        List<Vec> dock=List.of(standing(physics,28.0,-3.0,-1.30),standing(physics,26.68,-5.30,-1.30),
            standing(physics,26.68,-7.36,-1.21));
        List<Vec> washstand=List.of(new Vec(32,0,42),new Vec(34.55,0,46.60),new Vec(35.78,0,46.60));
        List<Vec> retained=List.of(new Vec(32,0,42),new Vec(35,0,42.75),new Vec(38.45,0,43.61));
        for(double height:new double[]{HunterPosture.STANDING_HEIGHT,HunterPosture.CROUCH_HEIGHT}) {
            if(fitted) bothWays(physics,dock,height);
            else ensure(!route(physics,dock,height),"Rough threshold no longer reproduces baseline access defect");
            bothWays(physics,washstand,height);
            bothWays(physics,retained,height);
        }
        var wall=physics.firstOpticalHit(new Vec(26.88,-.60,-7.12),new Vec(27.70,-.60,-7.12));
        ensure(wall!=null && wall.component().equals("Dock boat-service shed#6"),"Unexpected interior wall bearing "+wall);
        if(fitted) {
            var wash=physics.firstOpticalHit(new Vec(35.70,.786,46.60),new Vec(36.68,.786,46.60));
            ensure(wash!=null && wash.component().equals("Hollow Creek pavilion library washstand"),"Inward workface missed "+wash);
            var cupboard=physics.firstOpticalHit(new Vec(26.68,-.13,-7.12),new Vec(27.63,-.13,-7.12));
            ensure(cupboard!=null && cupboard.component().equals("Hollow Creek dock wall first-aid case"),"Cabinet working face missed "+cupboard);
            var starter=map.level().socket("generator",9);
            ensure(starter!=null && map.clearLineOfSight(26.68,-.24,-7.20,starter.x(),starter.y(),starter.z()+.035),
                "The fitted cabinet obstructed the physical starter approach");
            requireSupportedClutter(physics);
            System.out.println("PASS both directions/stances at the shed, generator starter sight, fitted service fronts, and original pavilion lane");
        }
    }

    private static void requireSupportedClutter(AuthoredSitePhysics physics) {
        for(int n=1;n<8;n++) {
            double t=n/8.0;
            double z=-6.50+t*.76,y=-1.21-t*.09;
            var slope=physics.support(26.84,z,y,.03);
            ensure(slope!=null && Math.abs(slope.y()-y)<.00002 && Math.abs(slope.grade()-.09/.76)<.00002,
                "Incorrect fitted rise or gradient at "+z+" "+slope);
        }
        var tray=physics.firstOpticalHit(new Vec(27.36,-.43,-6.99),new Vec(27.36,-.60,-6.99));
        var wrench=physics.firstOpticalHit(new Vec(27.414,-.52,-7.237),new Vec(27.414,-.59,-7.237));
        ensure(tray!=null && tray.component().equals("Dock latched spare parts tray"),"Missing supported spare tray "+tray);
        ensure(wrench!=null && wrench.component().equals("Dock stubby spanner on service shelf"),"Missing supported service wrench "+wrench);
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("HollowCreekFurnishingReview PHYSICS_SHA OUTPUT");
        var map=new HouseMap(HouseMap.Site.HOLLOW_CREEK);
        var physics=HollowCreekLevel.physics(map.level());
        boolean fitted=!args[0].equals(BASE);
        ensure(map.valid() && map.nativeSite() && physics.sha256().equals(args[0]),"Unexpected Hollow Creek authority");
        verifyBinding(map,physics,fitted);
        physical(map,physics,fitted);
        if(!args[1].equals("--physics-only")) capture(map,physics,Files.createDirectories(Path.of(args[1])));
    }

    private static void verifyBinding(HouseMap map, AuthoredSitePhysics physics, boolean fitted) {
        var definition=map.level();
        var variants=HollowCreekScene.instances(definition);
        ensure(variants.size()==(fitted?601:598),"Incorrect scene manifest selected");
        var expectedBinding=(fitted?FITTED_SCENE:HollowCreekScene.revision())+"|"+physics.sha256();
        ensure(definition.socket("native_scene",13).style().equals(expectedBinding),"Render and collision declaration differs");
        var network=HouseMap.forNetworkRevision(HouseMap.Site.HOLLOW_CREEK,definition.revision()).level();
        ensure(HollowCreekLevel.physics(network)==physics && HollowCreekScene.instances(network)==variants,
            "Network lookup lost the selected variant");
        if(fitted) {
            var ids=Set.of("level_hc_native_384_0","level_hc_native_385_0","level_hc_native_386_0");
            var local=variants.stream().filter(i->ids.contains(i.id())).toList();
            ensure(local.size()==3 && local.stream().noneMatch(HollowCreekScene.Instance::billboard),"Missing fitted props");
            for(var instance:local) ensure(!HollowCreekScene.model(instance).triangles().isEmpty(),"Missing fitted model "+instance.id());
            String property=HollowCreekLevel.FURNISHING_PROPERTY;
            String value=System.getProperty(property);
            System.clearProperty(property);
            try {
                var legacy=new HouseMap(HouseMap.Site.HOLLOW_CREEK).level();
                ensure(!legacy.revision().equals(definition.revision()) && HollowCreekLevel.physics(legacy).sha256().equals(BASE)
                    && HollowCreekScene.instances(legacy).size()==598,"Legacy Hollow Creek lost signed default");
                ensure(HollowCreekLevel.physics(definition)==physics && HollowCreekScene.instances(definition)==variants,
                    "Existing fitted definition changed after configuring the next map");
                ensure(legacy.rooms().equals(definition.rooms()) && legacy.portals().equals(definition.portals())
                    && legacy.socket("generator",9).equals(definition.socket("generator",9))
                    && legacy.socket("breaker",9).equals(definition.socket("breaker",9)),"Hollow Creek gameplay anchors changed");
            } finally {
                if(value!=null) System.setProperty(property,value);
            }
        }
        System.out.println("PASS named binding and normal network identity "+definition.revision()+" "+expectedBinding);
    }
}
