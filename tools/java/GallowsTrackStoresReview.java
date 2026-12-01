package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

/** Mount the signed track-stores candidate through the ordinary native decoder. */
final class GallowsTrackStoresReview {
    private static final HouseMap.Site SITE=HouseMap.Site.GALLOWS;
    private static final String PACKAGE="/org/beckenburg/sites/wld-12/";
    private static final String SELECTOR="beckenburg.review.gallowsTrackStores";
    private static final String ORIGINAL_REVISION="a23b9550e9da1f9d9e60e9d97178e509849848fe1c185c8fbc2a20d5a779b832-38616998adde8fae";
    private static final String TRACK_STORES_REVISION="a79733566b131b71553e9ad93c96c31910ad26e9a892cbf8cc490367152e20e7-38616998adde8fae";
    private record Shot(String name,Vec feet,Vec target) {}

    public static void main(String[] args) throws Exception {
        require(args.length==2 || args.length==4&&args[2].equals("--packaged"),
            "GallowsTrackStoresReview <output> <baseline-directory> [--packaged <signed-packet>]");
        var views=Files.createDirectories(Path.of(args[0]));
        var baseline=Path.of(args[1]);
        for(var file:List.of("railway.glb","railway.hcs2","runtime-input.tsv","door-schedule.tsv")) {
            var bundled=GallowsNativeLevel.class.getResource(PACKAGE+file);
            require(bundled!=null && bundled.getProtocol().equals("jar"),"No exact ordinary Gallows source for "+file);
            try(var input=bundled.openStream()) {
                require(Arrays.equals(input.readAllBytes(),Files.readAllBytes(baseline.resolve(file))),"Baseline differs "+file);
            }
        }
        System.clearProperty(SELECTOR);
        System.clearProperty(GallowsNativeLevel.FINISH_PROPERTY);
        System.setProperty(GallowsNativeLevel.BASELINE_PROPERTY,"true");
        var base=new HouseMap(SITE);
        require(base.level().revision().equals(ORIGINAL_REVISION)&&resolves(base),"Original Gallows revision changed");
        HouseMap map;
        if(args.length==4) {
            var packet=Path.of(args[3]);
            for(var file:List.of("railway-stores.glb","railway-stores.hcs2","runtime-input.tsv","door-schedule.tsv","source-hashes.tsv")) {
                var signed=GallowsNativeLevel.class.getResource(PACKAGE+"track-stores/"+file);
                require(signed!=null&&signed.getProtocol().equals("jar"),"Named archive missing "+file);
                try(var input=signed.openStream()) {
                    require(Arrays.equals(input.readAllBytes(),Files.readAllBytes(packet.resolve(file))),"Named archive differs at "+file);
                }
            }
            requireIncompatible(TRACK_STORES_REVISION);
            System.setProperty(SELECTOR,"true");
            try {
                map=new HouseMap(SITE);
                require(map.level().revision().equals(TRACK_STORES_REVISION)&&resolves(map),"Ordinary Gallows named dispatch failed");
                requireIncompatible(ORIGINAL_REVISION);
            } finally {
                System.clearProperty(SELECTOR);
            }
            require(resolves(base),"Ordinary Gallows default changed after named review");
        } else {
            var source=SurveyedNativeLevel.load("wld-12","railway-stores","gallows","industrial",PACKAGE+"track-stores-review/");
            map=new HouseMap(SITE,source.level(),null,source.scene());
        }
        require(map.valid() && RitualSites.valid(map) && base.level().rooms().equals(map.level().rooms())
            && base.level().portals().equals(map.level().portals()) && base.level().sockets().equals(map.level().sockets())
            && base.level().dock().equals(map.level().dock()) && base.level().water().equals(map.level().water())
            && base.level().sounds().equals(map.level().sounds())
            && base.nativeInvestigation().spaces().equals(map.nativeInvestigation().spaces())
            && base.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec).toList()
                .equals(map.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec).toList()),
            "Gallows fitting changed an existing route, support owner, door or service");
        checkReach(base,map);
        checkMovement(base,map);
        checkAllRoutes(base,map,baseline.resolve("runtime-input.tsv"));
        for(var shot:List.of(
            new Shot("stores-work-bay",new Vec(57.8,0,22.35),new Vec(57.72,.75,17.1)),
            new Shot("repair-card",new Vec(58.09,0,18.46),new Vec(57.7,.96,17.447)),
            new Shot("rail-tool-chest",new Vec(55.25,0,18.50),new Vec(54.9,.52,16.70)),
            new Shot("spare-points-relay",new Vec(60.26,0,18.63),new Vec(60.39,.87,17.12)))) {
            capture(base,shot,views.resolve(shot.name()+"-source.png"));
            capture(map,shot,views.resolve(shot.name()+"-fitted.png"));
        }
        System.out.println("GALLOWS TRACK STORES "+base.level().revision()+" -> "+map.level().revision()+
            ", physics="+map.nativeInvestigation().physics().sha256());
    }

    private static boolean resolves(HouseMap map) {
        return HouseMap.forNetworkRevision(SITE,map.level().revision()).nativeInvestigation()==map.nativeInvestigation();
    }

    private static void requireIncompatible(String revision) {
        try {
            HouseMap.forNetworkRevision(SITE,revision);
        } catch(IllegalArgumentException expected) {
            require("incompatible level revision".equals(expected.getMessage()),"Unexpected Gallows routing failure: "+expected);
            return;
        }
        throw new AssertionError("Gallows accepted the inactive network revision "+revision);
    }

    private static void checkReach(HouseMap base,HouseMap map) {
        var nativePhysics=map.nativeInvestigation().physics();
        expect(nativePhysics,new Vec(54.895,.455,17.88),new Vec(54.895,.455,16.55),"rail-tool chest",17.02);
        expect(nativePhysics,new Vec(60.03,.84,18.31),new Vec(60.03,.84,16.72),"relay spare",17.38);
        var repair=new Vec(57.64,1.17,17.455);
        var under=new Vec(57.64,.917,17.455);
        var prior=base.nativeInvestigation().physics().firstOpticalHit(repair,under);
        var now=nativePhysics.firstOpticalHit(repair,under);
        require(prior!=null && prior.component().contains("Track repair bench")
            && now!=null && now.component().contains("points card")
            && Math.abs(repair.y()+now.fraction()*(under.y()-repair.y())-.931)<.0015,
            "Inspection card missing its measured planar bench contact: "+prior+" / "+now);
        for(var station:List.of(new Vec(54.895,0,17.75),new Vec(60.46,0,18.21),new Vec(57.64,0,18.28))) {
            checkStance(map,station.x(),station.z());
        }
        System.out.println("PASS true south-facing chest pull and relay handle, supported card, and standing/crouched working stances");
    }

    private static void expect(AuthoredSitePhysics physics,Vec start,Vec end,String name,double expectedZ) {
        var hit=physics.firstOpticalHit(start,end);
        require(hit!=null && hit.component().contains(name) &&
            Math.abs(start.z()+(end.z()-start.z())*hit.fraction()-expectedZ)<.022,
            "No exact working front "+name+": "+hit);
    }

    private static void checkMovement(HouseMap base,HouseMap map) {
        int controls=0;
        var rite=RitualSites.site(map,GhostIdentity.Rite.BANISHMENT);
        for(double dx=-1.95;dx<1.96;dx+=.13) for(double dz=-1.95;dz<1.96;dz+=.13) {
            if(Math.hypot(dx,dz)>1.95)continue;
            for(double h:new double[]{HunterPosture.STANDING_HEIGHT,HunterPosture.CROUCH_HEIGHT}) {
                require(base.traversable(rite.x()+dx,rite.y(),rite.z()+dz,h)==map.traversable(rite.x()+dx,rite.y(),rite.z()+dz,h),
                    "Blocked Gallows ritual approach");
                controls++;
            }
        }
        for(double z=18.16;z<29.42;z+=.14) for(double x:new double[]{57.66,58,58.34}) {
            checkStance(map,x,z);
            controls+=2;
        }
        for(double x=53.65;x<62.41;x+=.105)for(double z:new double[]{19,19.30,19.60}) {
            checkStance(map,x,z);
            controls+=2;
        }
        for(double x=60.06;x<=60.37;x+=.10) for(double z=22.32;z<23.38;z+=.10) {
            checkStance(map,x,z);
            controls+=2;
        }
        System.out.println("PASS "+controls+" paired rite and verified aisle/threshold/refuge posture samples");
    }

    private static void checkStance(HouseMap map,double x,double z) {
        require(map.roomAt(x,0,z)==3 && map.traversable(x,0,z) && map.traversable(x,0,z,HunterPosture.CROUCH_HEIGHT),
            "Unsupported Gallows work or circulation stance at "+x+", "+z);
    }

    private static void checkAllRoutes(HouseMap first,HouseMap second,Path source) throws Exception {
        var routes=new LinkedHashMap<String,List<Vec>>();
        for(String raw:Files.readAllLines(source)) {
            String[] row=raw.split("\t");
            if(row[0].equals("POINT")) routes.computeIfAbsent(row[1],key->new ArrayList<>()).add(new Vec(
                Double.parseDouble(row[2]),Double.parseDouble(row[3]),Double.parseDouble(row[4])));
        }
        require(routes.size()==18,"Missing inherited Gallows route authority");
        int checks=0,walkable=0;
        for(var route:routes.entrySet()) {
            var points=route.getValue();
            for(int i=1;i<points.size();i++) {
                var a=points.get(i-1);var b=points.get(i);
                int steps=Math.max(1,(int)Math.ceil(Math.hypot(a.x()-b.x(),a.z()-b.z())/.15));
                for(int j=0;j<=steps;j++) {
                    double t=j/(double)steps;
                    double x=a.x()+(b.x()-a.x())*t,y=a.y()+(b.y()-a.y())*t,z=a.z()+(b.z()-a.z())*t;
                    var before=first.nativeInvestigation().physics().support(x,z,y,.52);
                    var after=second.nativeInvestigation().physics().support(x,z,y,.52);
                    require(before==null?after==null:after!=null&&Math.abs(before.y()-after.y())<1e-8
                        && Math.abs(before.grade()-after.grade())<1e-8,"Inherited support changed on "+route.getKey()+" at "+x+", "+z);
                    if(before==null)continue;
                    for(double h:new double[]{HunterPosture.STANDING_HEIGHT,HunterPosture.CROUCH_HEIGHT}) {
                        boolean open=first.traversable(x,before.y(),z,h);
                        require(open==second.traversable(x,before.y(),z,h),"Inherited route changed on "+route.getKey()+" at "+x+", "+z);
                        checks++;
                        if(open)walkable++;
                    }
                }
            }
        }
        int openingChecks=0;
        var doors=first.level().portals().stream().filter(LevelDefinition.Portal::door).toList();
        require(doors.size()==11,"Missing inherited Gallows doors");
        for(var door:doors) {
            for(int pose=0;pose<2;pose++) {
                require(first.doorOpen(door.id())==(pose==1)&&second.doorOpen(door.id())==(pose==1),
                    "Gallows door failed to assume paired pose "+door.id());
                for(double t:new double[]{-.35,0,.35}) for(double across:new double[]{-.36,0,.36}) {
                    double x=door.x()+(door.alongX()?across:t),z=door.z()+(door.alongX()?t:across);
                    for(double h:new double[]{HunterPosture.STANDING_HEIGHT,HunterPosture.CROUCH_HEIGHT}) {
                        require(first.traversable(x,door.y(),z,h)==second.traversable(x,door.y(),z,h),"Door posture parity failed "+door.id());
                        openingChecks++;
                    }
                }
                long past=System.nanoTime()-1_000_000_000L;
                first.toggleDoor(door.id(),past);
                second.toggleDoor(door.id(),past);
            }
        }
        System.out.println("PASS "+routes.size()+" inherited routes across "+checks+" supported posture controls ("+walkable+
            " accepted), and "+openingChecks+" open/closed door posture controls");
    }

    private static void capture(HouseMap map,Shot shot,Path image) throws Exception {
        var p=shot.feet();var gaze=shot.target();
        checkStance(map,p.x(),p.z());
        var renderer=new SceneRenderer();
        renderer.setRenderSize(880,580);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.x=p.x();renderer.z=p.z();renderer.eyeHeight=HunterPosture.STANDING_EYE;
        renderer.yaw=Math.atan2(gaze.x()-p.x(),gaze.z()-p.z());
        renderer.pitch=Math.atan2(gaze.y()-renderer.eyeHeight,Math.hypot(gaze.x()-p.x(),gaze.z()-p.z()));
        renderer.lamp=true;renderer.setLampHardware(EquipmentTiers.Tier.III,false);renderer.environmentLight=1.30;
        renderer.drawNetwork(map,List.of(),-1,0);
        require(ImageIO.write(renderer.image(),"png",image.toFile()),"Missing Gallows PNG writer");
    }

    private static void require(boolean value,String message) {
        if(!value)throw new AssertionError(message);
    }
}
