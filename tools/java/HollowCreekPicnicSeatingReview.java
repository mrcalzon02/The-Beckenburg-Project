package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

/** Checks exact-source seating and tabletop access in the packaged scene. */
final class HollowCreekPicnicSeatingReview {
    private static final HouseMap.Site SITE=HouseMap.Site.HOLLOW_CREEK;
    private static final Vec START=new Vec(17.6,-.344,34.4);
    private static final Vec TABLE=new Vec(16.45,.41,32.30);
    private static final List<Chair> CHAIRS=List.of(
        new Chair("level_hc_native_387_0","Camp folding chair 2",15.70,30.40,
            List.of(START,new Vec(15.4,-.270,33.3),new Vec(14.45,-.441,32.16),
                new Vec(15.59,-.384,31.02),new Vec(15.96436,-.369,31.06971))),
        new Chair("level_hc_native_388_0","Camp folding chair 3",18.42,30.94,
            List.of(START,new Vec(18.06,-.333,31.97),new Vec(17.82748,-.284,31.34905))));
    private static final double[] HEIGHTS={HunterPosture.STANDING_HEIGHT,HunterPosture.CROUCH_HEIGHT};

    private record Chair(String model,String label,double x,double z,List<Vec> route) {}
    private record Pose(String name,Vec feet,double eye,Vec target) {}

    private static void require(boolean valid,String reason) {
        if(!valid)throw new AssertionError(reason);
    }

    private static Vec ground(AuthoredSitePhysics physics,Vec at) {
        var support=physics.support(at.x(),at.z(),at.y(),.42);
        return support==null?null:new Vec(at.x(),support.y(),at.z());
    }

    private static boolean fits(AuthoredSitePhysics physics,Vec at) {
        return at!=null&&physics.traversable(at,HEIGHTS[0])&&physics.traversable(at,HEIGHTS[1]);
    }

    private static boolean sweep(AuthoredSitePhysics physics,Vec start,Vec end,double height) {
        if(start==null||end==null)return false;
        int count=(int)Math.ceil(Math.hypot(end.x()-start.x(),end.z()-start.z())/.045);
        var at=start;
        for(int i=1;i<=count;i++) {
            double t=(double)i/count;
            at=physics.resolveMove(at,start.x()+(end.x()-start.x())*t,start.z()+(end.z()-start.z())*t,height);
            if(at==null)return false;
        }
        return true;
    }

    private static boolean bothWays(AuthoredSitePhysics physics,Vec from,Vec to) {
        for(double height:HEIGHTS)if(!sweep(physics,from,to,height)||!sweep(physics,to,from,height))return false;
        return true;
    }

    private static void chairChecks(HouseMap fitted,AuthoredSitePhysics physics,Path packet) throws Exception {
        var instances=HollowCreekScene.instances(fitted.level());
        for(var chair:CHAIRS) {
            var instance=instances.stream().filter(i->i.id().equals(chair.model())).findFirst().orElseThrow();
            require(HollowCreekScene.model(instance).triangles().size()==2648,"Fitted chair lost its source topology");
            double[] frame=instance.matrix();
            double dx=TABLE.x()-chair.x(),dz=TABLE.z()-chair.z();
            require((frame[2]*dx+frame[10]*dz)/Math.hypot(dx,dz)>.9999,"Chair front misses table "+chair.label());
            var route=chair.route().stream().map(at->ground(physics,at)).toList();
            for(int i=1;i<route.size();i++)require(bothWays(physics,route.get(i-1),route.get(i)),"Blocked chair approach "+route);
            var stance=route.get(route.size()-1);
            var front=physics.firstOpticalHit(new Vec(stance.x(),stance.y()+.82,stance.z()),new Vec(chair.x(),frame[7]+.39,chair.z()));
            require(front!=null&&front.component().startsWith(chair.label()+"#"),"Inward chair face is obstructed "+front);
            System.out.println("PASS "+chair.label()+" faces the table with access both ways in both postures "+route);
        }
        var contacts=Files.readAllLines(packet.resolve("foot-probes.tsv"));
        require(contacts.size()==8,"Expected eight measured feet");
        for(String line:contacts) {
            String[] row=line.split("\t");
            double x=Double.parseDouble(row[1]),y=Double.parseDouble(row[2]),z=Double.parseDouble(row[3]);
            var support=physics.support(x,z,y,.013);
            require(support!=null&&Math.abs(support.y()-y)<.00002,"Chair foot lost exact terrain contact "+line);
        }
    }

    private static String aisleCheck(AuthoredSitePhysics before,AuthoredSitePhysics after) {
        var receipt=new StringBuilder("perpendicular_offset_m\tretained_body_points\tretained_bidirectional_sweeps\n");
        int points=0,sweeps=0;
        double norm=Math.hypot(8,9);
        for(double offset:new double[]{-.78,-.65,-.50,-.40,-.30,0,.30,.40,.50,.65,.78}) {
            int rowPoints=0,rowSweeps=0;
            Vec previous=null,previousFit=null;
            for(double z=30.25;z<=33.96;z+=.06) {
                double x=23-(z-29)*9/8.0;
                var sample=new Vec(x+offset*8/norm,-.34,z+offset*9/norm);
                var old=ground(before,sample);
                var current=ground(after,sample);
                if(fits(before,old)) {
                    require(fits(after,current)&&Math.abs(old.y()-current.y())<.00001,"L09 lost standing or crouched access at "+sample);
                    rowPoints++;
                }
                if(previous!=null&&bothWays(before,previous,old)) {
                    require(bothWays(after,previousFit,current),"L09 sweep now blocked at "+sample);
                    rowSweeps++;
                }
                previous=old;
                previousFit=current;
            }
            points+=rowPoints;
            sweeps+=rowSweeps;
            receipt.append(offset).append('\t').append(rowPoints).append('\t').append(rowSweeps).append('\n');
        }
        require(points==656&&sweeps==641,"Unexpected L09 baseline count "+points+" / "+sweeps);
        return receipt.toString();
    }

    private static void trayCheck(AuthoredSitePhysics before,AuthoredSitePhysics after) {
        for(double dx:new double[]{-.170,.170})for(double dz:new double[]{-.103,.103}) {
            var top=new Vec(16.92+dx,.70,32.30+dz);
            var bottom=new Vec(top.x(),.39,top.z());
            var bearing=before.firstOpticalHit(top,bottom);
            var placed=after.firstOpticalHit(top,bottom);
            require(bearing!=null&&bearing.component().startsWith("west-table#")
                &&Math.abs(.70-.31*bearing.fraction()-.41)<.00003,"Tray rail lost its original tabletop plank");
            require(placed!=null&&placed.component().equals("West picnic chipped enamel tray"),"Missing tray over plank");
        }
        var tin=after.firstOpticalHit(new Vec(17.003,.70,32.281),new Vec(17.003,.412,32.281));
        require(tin!=null&&tin.component().equals("Picnic discarded original worn tin"),"Original tin missing from tray pan");
        require(after.support(16.92,32.30,.45,.04)==null,"Tabletop clutter became walking support");
    }

    private static void capture(HouseMap map,Path output) throws Exception {
        Files.createDirectories(output);
        var p=HollowCreekLevel.physics(map.level());
        var renderer=new SceneRenderer();
        renderer.setRenderSize(880,620);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.setLampHardware(EquipmentTiers.Tier.III,false);
        renderer.roomLights=new RoomLighting();
        renderer.environmentLight=1.35;
        renderer.lamp=true;
        var receipt=new StringBuilder("pose\tsha256\n");
        for(var pose:List.of(new Pose("picnic-overview",START,1.62,new Vec(16.87,.14,31.54)),
            new Pose("inward-east-chair",new Vec(18.35,-.35,32.70),1.62,new Vec(18.35,.10,30.99)),
            new Pose("table-tray",new Vec(17.95,-.35,32.39),1.62,new Vec(16.93,.46,32.30)),
            new Pose("west-foot-contact",new Vec(15.96436,-.369,31.06971),.92,new Vec(15.70,-.235,30.40)))) {
            Vec feet=ground(p,pose.feet());
            require(feet!=null&&p.traversable(feet,pose.eye()>.93?HEIGHTS[0]:HEIGHTS[1]),"Unsupported camera "+pose.name());
            var target=pose.target();
            renderer.x=feet.x();
            renderer.z=feet.z();
            renderer.eyeHeight=feet.y()+pose.eye();
            renderer.pitch=Math.atan2(target.y()-renderer.eyeHeight,Math.hypot(target.x()-feet.x(),target.z()-feet.z()));
            renderer.yaw=Math.atan2(target.x()-feet.x(),target.z()-feet.z());
            renderer.drawNetwork(map,List.of(),-1,2.5);
            var image=output.resolve(pose.name()+".png");
            require(ImageIO.write(renderer.image(),"png",image.toFile()),"PNG writer unavailable");
            receipt.append(pose.name()).append('\t').append(HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(image)))).append('\n');
        }
        Files.writeString(output.resolve("captures.tsv"),receipt);
    }

    private static void exactResources(Path packet) throws Exception {
        for(String name:List.of("hollow-creek-scene.tsv","hollow-creek-physics.bin","source-hashes.tsv")) {
            try(var stream=HollowCreekPicnicSeatingReview.class.getResourceAsStream("/org/beckenburg/sites/hollow-creek/picnic-seating/"+name)) {
                require(stream!=null&&Arrays.equals(stream.readAllBytes(),Files.readAllBytes(packet.resolve(name))),
                    "Packaged picnic geometry or authority differs "+name);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        if(args.length!=2)throw new IllegalArgumentException("HollowCreekPicnicSeatingReview PACKET OUTPUT");
        var packet=Path.of(args[0]);
        var out=Files.createDirectories(Path.of(args[1]));
        exactResources(packet);
        System.clearProperty(HollowCreekLevel.PICNIC_PROPERTY);
        System.clearProperty(HollowCreekLevel.FURNISHING_PROPERTY);
        var legacy=new HouseMap(SITE);
        System.setProperty(HollowCreekLevel.FURNISHING_PROPERTY,"true");
        var parent=new HouseMap(SITE);
        System.setProperty(HollowCreekLevel.PICNIC_PROPERTY,"true");
        var fitted=new HouseMap(SITE);
        var before=HollowCreekLevel.physics(parent.level());
        var after=HollowCreekLevel.physics(fitted.level());
        require(legacy.level().revision().equals("native-site-v1-91bcce0d098df35d")
            &&parent.level().revision().equals("native-site-v1-e982a6e5e9ec43ae")
            &&!fitted.level().revision().equals(parent.level().revision()),"Previous selectors did not retain their identities");
        var replica=HouseMap.forNetworkRevision(SITE,fitted.level().revision());
        require(HollowCreekLevel.physics(replica.level())==after
            &&HollowCreekScene.instances(replica.level())==HollowCreekScene.instances(fitted.level()),"Network revision lost paired scene and collision");
        require(HollowCreekScene.instances(legacy.level()).size()==598
            &&HollowCreekScene.instances(parent.level()).size()==601
            &&HollowCreekScene.instances(fitted.level()).size()==602,"Incorrect cumulative scene");
        require(parent.level().rooms().equals(fitted.level().rooms())&&parent.level().portals().equals(fitted.level().portals())
            &&parent.level().socket("generator",9).equals(fitted.level().socket("generator",9))
            &&parent.level().socket("breaker",9).equals(fitted.level().socket("breaker",9)),"Room or control authority changed");
        chairChecks(fitted,after,packet);
        trayCheck(before,after);
        Files.writeString(out.resolve("l09-widths.tsv"),aisleCheck(before,after));
        capture(parent,out.resolve("before"));
        capture(fitted,out.resolve("fitted"));
        System.out.println("PASS eight foot contacts, four tray rail bearings, 641 trail sweeps, and matched archived camera poses "+fitted.level().revision());
    }
}
