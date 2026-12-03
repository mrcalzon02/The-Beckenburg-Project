package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.editor.DefaultPlayerMotion;

final class EightPinesEastVergeReview {
    private static final HouseMap.Site SITE=HouseMap.Site.PINES;
    private static final String BASELINE="6b9b7ac6b6c083b01dad190929170a36e10ebae5914c0cf61e83bcb370d7593b-9397893568f4d284";
    private static final String LAUNDRY="d420030207fa1263ef6184138a5668acd83b4fb4f3cf1a34a45b038ceaca6728-9397893568f4d284";
    private static final String ROADHEAD="dfb323b9608562707cbbfda116292c3da5c1794203c0f741dd3f691c424f7803-9397893568f4d284";
    private static final String EAST="2d8dcfc726ae90a52febf8ac79c7f5b7b190d7f84b98c3555ffe07404a836e17-9397893568f4d284";
    private static final double[] BEARINGS={20.5,22.5,24.5,29.5,34,37,39,43,48.5,51,53.5};
    private record Walk(Vec end, int owner, boolean groundedContact, String optical) {}
    private record Jump(Vec end, double furthest, boolean landed, int owner) {}
    private static int failures;

    public static void main(String[] args) throws Exception {
        if(args.length!=3)throw new IllegalArgumentException("EightPinesEastVergeReview <output> --packaged <packet>");
        var out=Files.createDirectories(Path.of(args[0]));
        HouseMap parent,map;
        Path layout;
        if(args[1].equals("--packaged")) {
            var packet=Path.of(args[2]);
            verifyPackage(packet);
            layout=packet.resolve("runtime-input.tsv");
            System.clearProperty(PinesNativeLevel.EAST_VERGE_PROPERTY);
            System.clearProperty(PinesNativeLevel.ROADHEAD_PROPERTY);
            System.clearProperty(PinesNativeLevel.LAUNDRY_PROPERTY);
            System.clearProperty(PinesNativeLevel.BASELINE_PROPERTY);
            var choices=new ArrayList<>(List.of("selector\trevision\tcollision\tchooser"));
            map=verifyDispatch(EAST,"ordinary",choices);
            System.setProperty(PinesNativeLevel.BASELINE_PROPERTY,"true");
            verifyDispatch(BASELINE,"original motor lodge",choices);
            System.setProperty(PinesNativeLevel.LAUNDRY_PROPERTY,"true");
            verifyDispatch(LAUNDRY,"laundry over baseline",choices);
            System.setProperty(PinesNativeLevel.ROADHEAD_PROPERTY,"true");
            parent=verifyDispatch(ROADHEAD,"south-roadhead over laundry",choices);
            System.setProperty(PinesNativeLevel.EAST_VERGE_PROPERTY,"true");
            verifyDispatch(EAST,"east-verge over all earlier reviews",choices);
            System.clearProperty(PinesNativeLevel.ROADHEAD_PROPERTY);
            System.clearProperty(PinesNativeLevel.LAUNDRY_PROPERTY);
            System.clearProperty(PinesNativeLevel.BASELINE_PROPERTY);
            var named=verifyDispatch(EAST,"east-verge alone",choices);
            check(named.nativeInvestigation()==map.nativeInvestigation(),"Ordinary and explicit east verge did not share the native scene");
            System.clearProperty(PinesNativeLevel.EAST_VERGE_PROPERTY);
            verifyDispatch(EAST,"ordinary after named reviews",choices);
            Files.write(out.resolve("choosers.tsv"),choices);
        } else {
            System.setProperty(PinesNativeLevel.ROADHEAD_PROPERTY,"true");
            parent=new HouseMap(SITE);
            var source=SurveyedNativeLevel.load("wld-16","motor-lodge-east-verge","pines","domestic",args[1]);
            map=new HouseMap(SITE,source.level(),null,source.scene());
            layout=Path.of(args[2]);
        }
        check(parent.valid()&&map.valid()&&RitualSites.valid(parent)&&RitualSites.valid(map),"Invalid native or rite definitions");
        check(parent.level().rooms().equals(map.level().rooms())&&parent.level().portals().equals(map.level().portals())
                &&parent.level().sockets().equals(map.level().sockets())&&parent.level().dock().equals(map.level().dock()),"Changed inherited authority");
        int samples=routeParity(parent,map,layout);
        int controls=retainedBoundaries(parent,map);
        int southJumps=retainedSouthJumps(parent,map);
        var walks=new ArrayList<>(List.of("z\tcrouch\tparent_x\tparent_owner\tparent_sight\tnew_x\tnew_y\tnew_owner\tnative_ground_contact\tnew_sight"));
        for(double z:BEARINGS) for(boolean crouch:new boolean[]{false,true}) {
            var prior=walk(parent,54.05,z,1,0,crouch,12);
            var fitted=walk(map,54.05,z,1,0,crouch,12);
            walks.add(String.format(Locale.ROOT,"%.2f\t%b\t%.4f\t%d\t%s\t%.4f\t%.4f\t%d\t%b\t%s",z,crouch,prior.end.x(),prior.owner,
                    prior.optical,fitted.end.x(),fitted.end.y(),fitted.owner,fitted.groundedContact,fitted.optical));
            check(prior.owner==-1&&prior.optical.equals("NONE")&&fitted.owner==12&&fitted.end.x()<56
                    &&fitted.groundedContact&&fitted.optical.startsWith("terrain-site:surface"),"East walk and sight Z"+z+" crouch="+crouch+" "+prior+" -> "+fitted);
        }
        Files.write(out.resolve("east-walks.tsv"),walks);
        var returns=new ArrayList<>(List.of("return\tstart_x\tstart_z\tcrouch\tend_x\tend_z\towner\tnative_contact\tsight"));
        for(boolean north:new boolean[]{false,true}) for(boolean crouch:new boolean[]{false,true}) {
            double z=north?21.05:53.1;
            double dz=north?-1:1;
            for(double x:new double[]{54.35,54.45}) {
                var fitted=walk(map,x,z,0,dz,crouch,12);
                returns.add(String.format(Locale.ROOT,"%s\t%.2f\t%.2f\t%b\t%.4f\t%.4f\t%d\t%b\t%s",
                        north?"north":"south",x,z,crouch,fitted.end.x(),fitted.end.z(),fitted.owner,
                        fitted.groundedContact,fitted.optical));
                check(fitted.owner==12 && fitted.groundedContact && fitted.optical.startsWith("terrain-site:surface"),
                        "Bank return left open "+x+" "+z+" "+fitted);
            }
        }
        Files.write(out.resolve("east-returns.tsv"),returns);
        var jumps=new ArrayList<>(List.of("start_x\tstart_z\theading\tspeed\traw_only\tmax_x\tend_x\tend_y\tend_z\tlanded\towner"));
        int tested=0;
        for(double z:BEARINGS)for(double x:new double[]{53.75,54.05,54.4,54.65}) {
            var feet=standing(map,x,z,12);
            if(feet==null)continue;
            for(double heading:((z<22||z>52)?new double[]{0}:new double[]{-.48,-.2,0,.2,.48}))for(double speed:new double[]{3.1,4.65}) {
                for(boolean raw:new boolean[]{false,true}) {
                    var jump=jump(map,feet,heading,speed,raw);
                    jumps.add(String.format(Locale.ROOT,"%.2f\t%.2f\t%.2f\t%.2f\t%b\t%.4f\t%.4f\t%.4f\t%.4f\t%b\t%d",x,z,heading,speed,raw,
                            jump.furthest,jump.end.x(),jump.end.y(),jump.end.z(),jump.landed,jump.owner));
                    check(jump.landed&&jump.owner==12&&jump.furthest<56,"Jump "+feet+" heading="+heading+" speed="+speed+" raw="+raw+" "+jump);
                    tested++;
                }
            }
        }
        Files.write(out.resolve("east-jumps.tsv"),jumps);
        int returning=0;
        var hops=new ArrayList<>(List.of("return\tstart_x\tstart_z\theading\tspeed\traw_only\tend_x\tend_y\tend_z\tlanded\towner"));
        for(boolean north:new boolean[]{false,true}) {
            double z=north?21.05:53.1;
            for(double x:new double[]{54.35,54.45}) {
                var feet=standing(map,x,z,12);
                if(feet==null)throw new AssertionError("Unsupported return launch at "+x+", "+z);
                for(double aim:new double[]{1.18,Math.PI/2}) for(double speed:new double[]{3.1,4.65}) {
                    double heading=north?-aim:aim;
                    for(boolean raw:new boolean[]{false,true}) {
                        var hit=jump(map,feet,heading,speed,raw);
                        hops.add(String.format(Locale.ROOT,"%s\t%.2f\t%.2f\t%.3f\t%.2f\t%b\t%.4f\t%.4f\t%.4f\t%b\t%d",
                                north?"north":"south",x,z,heading,speed,raw,hit.end.x(),hit.end.y(),hit.end.z(),hit.landed,hit.owner));
                        check(hit.landed&&hit.owner==12,"Return jump "+feet+" "+heading+" "+speed+" raw="+raw+" "+hit);
                        returning++;
                    }
                }
            }
        }
        Files.write(out.resolve("return-jumps.tsv"),hops);
        var oldJump=jump(parent,standing(parent,54.4,37,12),0,4.65,false);
        var repaired=jump(map,standing(map,54.4,37,12),0,4.65,false);
        System.out.println("RETAINED routes="+samples+" west/south controls="+controls+" south jump checks="+southJumps
                +" east tests="+tested+" return jumps="+returning+" failures="+failures
                +"\nCONTROL normal sprint "+oldJump+" -> "+repaired);
        if(failures!=0)throw new AssertionError("East verge review failures: "+failures);
    }

    private static void verifyPackage(Path path) throws Exception {
        for(String name:List.of("motor-lodge-east-verge.glb","motor-lodge-east-verge.hcs2","runtime-input.tsv",
                "door-schedule.tsv","source-hashes.tsv")) {
            var member=PinesNativeLevel.class.getResource(PinesNativeLevel.EAST_VERGE_DIRECTORY+name);
            if(member==null||!member.getProtocol().equals("jar"))throw new AssertionError("Missing packaged resource "+name);
            try(var stream=member.openStream()) {
                if(!Arrays.equals(stream.readAllBytes(),Files.readAllBytes(path.resolve(name))))
                    throw new AssertionError("Mismatched packaged resource "+name);
            }
        }
    }

    private static HouseMap verifyDispatch(String revision,String label,List<String> rows) {
        var mission=MissionSites.byId("WLD-16");
        check(mission.location()==SiteCatalog.Location.PINES && SiteCatalog.mapFor(mission.location())==SITE
                && Arrays.asList(SiteCatalog.soloLocations()).contains(mission.location())
                && Arrays.asList(SiteCatalog.freePlayLocations()).contains(mission.location())
                && Arrays.asList(SiteCatalog.lanLocations()).contains(SITE),"WLD-16 site chooser changed");
        var map=new HouseMap(SITE);
        check(map.valid() && map.level().revision().equals(revision)
                && HouseMap.forNetworkRevision(SITE,revision).nativeInvestigation()==map.nativeInvestigation(),
                "Incorrect active revision for "+label+" "+map.level().revision());
        for(String known:List.of(BASELINE,LAUNDRY,ROADHEAD,EAST)) {
            if(known.equals(revision))continue;
            try {
                HouseMap.forNetworkRevision(SITE,known);
                check(false,"Accepted inactive revision "+known+" for "+label);
            } catch(IllegalArgumentException expected) {
                check("incompatible level revision".equals(expected.getMessage()),"Unexpected network error "+expected.getMessage());
            }
        }
        rows.add(label+"\t"+revision+"\t"+map.nativeInvestigation().physics().sha256()+"\t"+mission.title());
        return map;
    }

    private static Vec standing(HouseMap map,double x,double z,int expectedOwner) {
        var shape=map.nativeInvestigation().physics();
        var support=shape.support(x,z,0,.4);
        if(support==null||map.roomAt(x,support.y(),z)!=expectedOwner)return null;
        var at=new Vec(x,support.y(),z);
        return HunterPosture.fits(map,at,false)&&map.airborneClear(x,at.y()+DefaultPlayerMotion.TUCK,z,HunterPosture.CROUCH_HEIGHT)?at:null;
    }

    private static Walk walk(HouseMap map,double x,double z,double dx,double dz,boolean crouch,int owner) {
        var shape=map.nativeInvestigation().physics();
        var support=shape.support(x,z,0,.45);
        if(support==null)throw new AssertionError("Lost walk start "+x+" "+z);
        var at=new Vec(x,support.y(),z);
        double height=HunterPosture.height(crouch);
        check(HunterPosture.fits(map,at,crouch),"Invalid walking start "+at+" crouch="+crouch);
        boolean contact=false;
        for(double d=.07;d<=15;d+=.07) {
            var next=map.resolveMove(at,x+dx*d,z+dz*d,height);
            if(next!=null) {at=next;continue;}
            for(double offset=0;offset<=.31;offset+=.05)
                contact|=shape.diagnosticBodyBlockers(new Vec(x+dx*(d+offset),at.y(),z+dz*(d+offset)),height,.22)
                        .contains("terrain-site:surface");
            break;
        }
        double eye=HunterPosture.eye(crouch)+support.y();
        var hit=shape.firstOpticalHit(new Vec(x,eye,z),new Vec(x+dx*20,eye,z+dz*20));
        String optical=hit==null?"NONE":hit.component()+"@"+String.format(Locale.ROOT,"%.4f",hit.fraction()*20);
        return new Walk(at,map.roomAt(at.x(),at.y(),at.z()),contact,optical);
    }

    private static Jump jump(HouseMap map,Vec fresh,double heading,double speed,boolean raw) {
        var shape=map.nativeInvestigation().physics();
        var collision=new DefaultPlayerMotion.Collision() {
            public boolean clear(double x,double y,double z,double body) {
                return raw?!shape.bodyBlocked(new Vec(x,y,z),body,.22):map.airborneClear(x,y,z,body);
            }
            public double landing(double x,double z,double from,double to) {return map.jumpLanding(x,z,from,to);}
        };
        var motion=new DefaultPlayerMotion();
        motion.jump(fresh.x(),fresh.y(),fresh.z(),Math.cos(heading)*speed,Math.sin(heading)*speed,HunterPosture.CROUCH_HEIGHT,collision);
        double furthest=fresh.x();
        for(int t=0;t<20&&motion.active();t++) {
            motion.advance(.1,HunterPosture.CROUCH_HEIGHT,collision);
            furthest=Math.max(motion.x(),furthest);
        }
        var end=new Vec(motion.x(),motion.y(),motion.z());
        return new Jump(end,furthest,!motion.airborne(),map.roomAt(end.x(),end.y(),end.z()));
    }

    private static int routeParity(HouseMap parent,HouseMap map,Path layout) throws Exception {
        var lines=new LinkedHashMap<String,List<Vec>>();
        for(String raw:Files.readAllLines(layout)) {
            var row=raw.split("\t");
            if(row[0].equals("POINT"))lines.computeIfAbsent(row[1],key->new ArrayList<>()).add(
                    new Vec(Double.parseDouble(row[2]),Double.parseDouble(row[3]),Double.parseDouble(row[4])));
        }
        check(lines.size()==22,"Route definitions missing");
        int samples=0;
        for(var line:lines.entrySet()) for(int i=1;i<line.getValue().size();i++) {
            var a=line.getValue().get(i-1);
            var b=line.getValue().get(i);
            int steps=(int)Math.ceil(Math.hypot(a.x()-b.x(),a.z()-b.z())/.125);
            for(int step=0;step<=steps;step++)for(boolean crouch:new boolean[]{false,true}) {
                double t=step/(double)steps, x=a.x()+(b.x()-a.x())*t, z=a.z()+(b.z()-a.z())*t;
                check(parent.traversable(x,a.y(),z,HunterPosture.height(crouch))==map.traversable(x,a.y(),z,HunterPosture.height(crouch)),
                        "Changed route "+line.getKey()+" at "+x+" "+z);
                samples++;
            }
        }
        return samples;
    }

    private static int retainedBoundaries(HouseMap old,HouseMap map) {
        int tests=0;
        for(double x:new double[]{21.6,24,26,28,30.8})for(double y:new double[]{.22,HunterPosture.CROUCH_EYE,HunterPosture.STANDING_EYE,2.15}) {
            var a=new Vec(x,y,69);
            var b=new Vec(x,y,90);
            var expected=old.nativeInvestigation().physics().firstOpticalHit(a,b);
            var retained=map.nativeInvestigation().physics().firstOpticalHit(a,b);
            check(expected!=null&&expected.equals(retained),"Changed south terrain sight at "+a);
            tests++;
        }
        for(boolean crouch:new boolean[]{false,true}) {
            check(walk(old,29,70.8,0,1,crouch,13).equals(walk(map,29,70.8,0,1,crouch,13)),"Changed south roadhead movement");
            check(walk(old,4.5,35,-1,0,crouch,-1).equals(walk(map,4.5,35,-1,0,crouch,-1)),"Changed west site movement");
            tests+=2;
        }
        return tests;
    }

    private static int retainedSouthJumps(HouseMap parent,HouseMap candidate) {
        int count=0;
        for(double x:new double[]{20.8,21.6,22.7,24,26,28,29,30,30.8,32.4,33.1})
            for(double z:new double[]{70.8,71.5,72.15,72.45}) {
                var start=standing(parent,x,z,13);
                var fitted=standing(candidate,x,z,13);
                check(java.util.Objects.equals(start,fitted),"Changed south jump launch "+x+" "+z);
                if(start==null||fitted==null)continue;
                for(double heading:new double[]{Math.PI/2-.2,Math.PI/2,Math.PI/2+.2})
                    for(double speed:new double[]{3.1,4.65})for(boolean raw:new boolean[]{false,true}) {
                        var expected=jump(parent,start,heading,speed,raw);
                        var retained=jump(candidate,fitted,heading,speed,raw);
                        check(expected.equals(retained)&&retained.landed&&retained.owner==13,"Changed south jump "+start);
                        count++;
                    }
            }
        check(count==444,"Missing previous south launch coverage "+count);
        return count;
    }

    private static void check(boolean ok,String message) {
        if(!ok && ++failures<=30)System.out.println("FAIL "+message);
    }
}
