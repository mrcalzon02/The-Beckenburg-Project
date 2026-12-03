package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.editor.DefaultPlayerMotion;

/** Exercises grounded approaches and stock jump trajectories against the visible south cut. */
public final class EightPinesRoadheadJumpReview {
    private static final HouseMap.Site SITE=HouseMap.Site.PINES;
    private static final String EAST_VERGE="2d8dcfc726ae90a52febf8ac79c7f5b7b190d7f84b98c3555ffe07404a836e17-9397893568f4d284";
    private static final String LAUNDRY="d420030207fa1263ef6184138a5668acd83b4fb4f3cf1a34a45b038ceaca6728-9397893568f4d284";
    private static final String ROADHEAD="dfb323b9608562707cbbfda116292c3da5c1794203c0f741dd3f691c424f7803-9397893568f4d284";
    private record Result(double far, double x, double y, double z, boolean landed, int room) {}
    private record Walk(double distance,int owner,boolean terrainContact) {}

    public static void main(String[] args) throws Exception {
        require(args.length==3 && args[1].equals("--packaged"),
                "EightPinesRoadheadJumpReview <report> --packaged <signed-packet>");
        verifyMembers(Path.of(args[2]));
        System.getProperties().stringPropertyNames().stream().filter(key -> key.startsWith("beckenburg.review.eightPines"))
            .forEach(System::clearProperty);
        System.setProperty(PinesNativeLevel.EAST_VERGE_PROPERTY,"true");
        var eastVerge=accepted(EAST_VERGE);
        rejected(LAUNDRY);
        rejected(ROADHEAD);
        System.clearProperty(PinesNativeLevel.EAST_VERGE_PROPERTY);
        System.setProperty(PinesNativeLevel.LAUNDRY_PROPERTY,"true");
        var baseline=accepted(LAUNDRY);
        rejected(EAST_VERGE);
        rejected(ROADHEAD);
        System.setProperty(PinesNativeLevel.ROADHEAD_PROPERTY,"true");
        var map=accepted(ROADHEAD);
        rejected(LAUNDRY);
        rejected(EAST_VERGE);
        System.clearProperty(PinesNativeLevel.LAUNDRY_PROPERTY);
        accepted(ROADHEAD);
        System.clearProperty(PinesNativeLevel.ROADHEAD_PROPERTY);
        System.setProperty(PinesNativeLevel.EAST_VERGE_PROPERTY,"true");
        require(accepted(EAST_VERGE).nativeInvestigation()==eastVerge.nativeInvestigation(),
                "East Verge selected a different scene after the Roadhead review");
        System.clearProperty(PinesNativeLevel.EAST_VERGE_PROPERTY);
        verifyLandAndAuthority(baseline,map);
        verifyWalks(baseline,map);
        verifyJumps(baseline,map,Path.of(args[0]));
    }

    private static void verifyMembers(Path packet) throws Exception {
        for(String name:List.of("motor-lodge-south-bank.glb","motor-lodge-south-bank.hcs2","runtime-input.tsv",
                "door-schedule.tsv","source-hashes.tsv")) {
            var resource=PinesNativeLevel.class.getResource(PinesNativeLevel.ROADHEAD_DIRECTORY+name);
            require(resource!=null && resource.getProtocol().equals("jar"),"Missing packaged roadhead member "+name);
            try(var input=resource.openStream()) {
                require(Arrays.equals(input.readAllBytes(),Files.readAllBytes(packet.resolve(name))),
                        "Packaged roadhead member changed "+name);
            }
        }
    }

    private static HouseMap accepted(String revision) {
        var map=new HouseMap(SITE);
        require(map.valid() && map.level().revision().equals(revision)
                && HouseMap.forNetworkRevision(SITE,revision).nativeInvestigation()==map.nativeInvestigation(),
                "Unexpected Eight Pines dispatch "+map.level().revision()+"; expected "+revision);
        return map;
    }

    private static void rejected(String revision) {
        try {
            HouseMap.forNetworkRevision(SITE,revision);
        } catch(IllegalArgumentException rejection) {
            require(rejection.getMessage().equals("incompatible level revision"),"Unexpected revision rejection");
            return;
        }
        throw new AssertionError("Allowed inactive Eight Pines revision "+revision);
    }

    private static void verifyLandAndAuthority(HouseMap parent,HouseMap map) {
        var before=parent.level();
        var fitted=map.level();
        var old=parent.nativeInvestigation();
        var current=map.nativeInvestigation();
        require(RitualSites.valid(parent) && RitualSites.valid(map)
                && before.rooms().equals(fitted.rooms()) && before.portals().equals(fitted.portals())
                && before.sockets().equals(fitted.sockets()) && before.dock().equals(fitted.dock())
                && before.sounds().equals(fitted.sounds()) && before.water().equals(fitted.water())
                && old.spaces().equals(current.spaces())
                && old.doors().stream().map(NativeInvestigationDoor::spec).toList()
                    .equals(current.doors().stream().map(NativeInvestigationDoor::spec).toList()),
                "Unrelated room, door, route, rite, water or van authority changed");
        for(int seat=0;seat<6;seat++) {
            var spawn=map.van().spawn(seat);
            var feet=new Vec(spawn.x(),map.groundHeight(spawn.x(),spawn.z(),HouseMap.EXTRACTION_ROOM),spawn.z());
            require(spawn.equals(parent.van().spawn(seat))
                    && HunterPosture.fits(map,feet,false) && HunterPosture.fits(map,feet,true),
                    "Van spawn posture changed for seat "+seat);
        }
        var washer="Eight Pines laundry washer 01";
        var oldWasher=parent.fixtures().nativeDevice(washer);
        require(oldWasher!=null && oldWasher.equals(map.fixtures().nativeDevice(washer)),"Named laundry washer changed");
        int optical=0;
        for(double x:new double[]{21.6,24,26,28,30.8}) {
            for(double y:new double[]{.22,HunterPosture.CROUCH_EYE,HunterPosture.STANDING_EYE,2.15}) {
                var a=new Vec(x,y,69);
                var b=new Vec(x,y,90);
                var hit=current.physics().firstOpticalHit(a,b);
                require(old.physics().clearSight(a,b) && hit!=null && hit.component().equals("terrain-site:surface"),
                        "Expected the signed ground face to close clear parent eye bearing at "+a);
                optical++;
            }
        }
        System.out.println("NATIVE retained dispatch, van, laundry, and rite; optical closures="+optical);
    }

    private static void verifyWalks(HouseMap baseline,HouseMap map) {
        for(boolean crouched:new boolean[]{false,true}) {
            var before=walk(baseline,crouched);
            var fitted=walk(map,crouched);
            double fittedDistance=crouched?2.4:2.3;
            require(Math.abs(before.distance-8.9)<.001 && before.owner==-1 && !before.terrainContact
                    && Math.abs(fitted.distance-fittedDistance)<.001 && fitted.owner==13 && fitted.terrainContact,
                    "Roadhead walk control failed "+before+" -> "+fitted);
            System.out.println((crouched?"CROUCHED":"STANDING")+" "+before+" -> "+fitted);
        }
    }

    private static Walk walk(HouseMap map,boolean crouched) {
        double x=29,z=70.8;
        double height=HunterPosture.height(crouched);
        var at=new Vec(x,map.groundHeight(x,z,13),z);
        require(HunterPosture.fits(map,at,crouched),"Roadhead approach became unsupported");
        var physics=map.nativeInvestigation().physics();
        boolean contact=false;
        for(double offset=.1;offset<=9;offset+=.1) {
            var next=map.resolveMove(at,x,z+offset,height);
            if(next!=null) {
                at=next;
                continue;
            }
            for(double beyond=0;beyond<=.35;beyond+=.05)
                contact|=physics.diagnosticBodyBlockers(new Vec(x,at.y(),z+offset+beyond),height,.22)
                        .contains("terrain-site:surface");
            break;
        }
        return new Walk(at.z()-z,map.roomAt(at.x(),at.y(),at.z()),contact);
    }

    private static void verifyJumps(HouseMap baseline,HouseMap map,Path report) throws Exception {
        var lines=new ArrayList<>(List.of("authority\tx\tz\tbearing\tspeed\tmax_z\tfinal_x\tfinal_y\tfinal_z\tlanded\towner"));
        int available=0, errors=0;
        for(double x:new double[]{20.8, 21.6, 22.7, 24, 26, 28, 29, 30, 30.8, 32.4, 33.1}) {
            for(double z:new double[]{70.8, 71.5, 72.15, 72.45}) {
                var surface=map.nativeInvestigation().physics().support(x,z,0,.25);
                if(surface==null)continue;
                var start=new Vec(x,surface.y(),z);
                if(map.roomAt(x,start.y(),z)!=13 || !HunterPosture.fits(map,start,false)
                        || !map.airborneClear(x,start.y()+DefaultPlayerMotion.TUCK,z,HunterPosture.CROUCH_HEIGHT))continue;
                available++;
                for(double heading:new double[]{-.2,0,.2}) for(double speed:new double[]{3.1,4.65}) {
                    var fixed=jump(map,start,heading,speed,false);
                    var geometry=jump(map,start,heading,speed,true);
                    write(lines,"runtime",start,heading,speed,fixed);
                    write(lines,"raw",start,heading,speed,geometry);
                    if(fixed.landed && fixed.room==13 && fixed.far<74 && geometry.landed && geometry.room==13 && geometry.far<74)continue;
                    errors++;
                    if(errors<=28) System.out.println("FAIL "+start+" heading="+heading+" speed="+speed+" "+fixed+" geometry="+geometry);
                }
            }
        }
        var fixed=jump(map,new Vec(29,0,72.15),0,3.1,false);
        var old=jump(baseline,new Vec(29,0,72.15),0,3.1,false);
        System.out.println("CONTROL released "+old+" candidate "+fixed);
        Files.write(report,lines);
        System.out.println("JUMP SUPPORT stations="+available+" angles and speeds="+available*6+" failures="+errors);
        require(errors==0 && available==37 && old.landed && old.room==-1 && old.far>74
                && fixed.landed && fixed.room==13 && fixed.far<74,"Roadhead movement controls failed; see "+report);
    }

    private static Result jump(HouseMap map,Vec start,double heading,double speed,boolean geometry) {
        var physics=map.nativeInvestigation().physics();
        var collision=new DefaultPlayerMotion.Collision() {
            @Override public boolean clear(double x,double y,double z,double height) {
                return geometry ? !physics.bodyBlocked(new Vec(x,y,z),height,.22) : map.airborneClear(x,y,z,height);
            }
            @Override public double landing(double x,double z,double from,double to) {
                return map.jumpLanding(x,z,from,to);
            }
        };
        var motion=new DefaultPlayerMotion();
        motion.jump(start.x(),start.y(),start.z(),Math.sin(heading)*speed,Math.cos(heading)*speed,
                HunterPosture.CROUCH_HEIGHT,collision);
        double far=start.z();
        for(int t=0;t<20 && motion.active();t++) {
            motion.advance(.1,HunterPosture.CROUCH_HEIGHT,collision);
            far=Math.max(far,motion.z());
        }
        return new Result(far,motion.x(),motion.y(),motion.z(),!motion.airborne(),map.roomAt(motion.x(),motion.y(),motion.z()));
    }

    private static void write(List<String> lines,String authority,Vec start,double bearing,double speed,Result result) {
        lines.add(String.format(Locale.ROOT,"%s\t%.2f\t%.2f\t%.2f\t%.2f\t%.4f\t%.4f\t%.4f\t%.4f\t%b\t%d", authority,
                start.x(),start.z(),bearing,speed,result.far,result.x,result.y,result.z,result.landed,result.room));
    }

    private static void require(boolean condition,String message) {
        if(!condition) throw new AssertionError(message);
    }
}
