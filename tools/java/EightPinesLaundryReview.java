package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

final class EightPinesLaundryReview {
    private static final HouseMap.Site SITE=HouseMap.Site.PINES;
    private static final String WASHER="Eight Pines laundry washer 01";
    private static final String PROPERTY=PinesNativeLevel.LAUNDRY_PROPERTY;
    private static final String BASELINE_REVISION="6b9b7ac6b6c083b01dad190929170a36e10ebae5914c0cf61e83bcb370d7593b-9397893568f4d284";
    private static final String FIT_REVISION="d420030207fa1263ef6184138a5668acd83b4fb4f3cf1a34a45b038ceaca6728-9397893568f4d284";
    private static final int LAUNDRY=10;
    private static final double[] POSTURES={HunterPosture.STANDING_HEIGHT,HunterPosture.CROUCH_HEIGHT};
    private record View(String name, Vec feet, Vec target) {}

    public static void main(String[] args) throws Exception {
        require(args.length==4 && args[2].equals("--packaged"),
                "EightPinesLaundryReview <output> <default-layout> --packaged <signed-packet>");
        var output=Files.createDirectories(Path.of(args[0]));
        var sourcePacket=Path.of(args[3]);
        verifyBundledPacket(sourcePacket);
        System.getProperties().stringPropertyNames().stream().filter(key -> key.startsWith("beckenburg.review.eightPines"))
            .forEach(System::clearProperty);
        System.setProperty(PinesNativeLevel.BASELINE_PROPERTY,"true");
        var prior=new HouseMap(SITE);
        require(prior.level().revision().equals(BASELINE_REVISION)
                && HouseMap.forNetworkRevision(SITE,BASELINE_REVISION).nativeInvestigation()==prior.nativeInvestigation(),
                "Original Eight Pines review changed");
        rejectInactive(FIT_REVISION);
        System.setProperty(PROPERTY,"true");
        HouseMap fitted;
        try {
            fitted=new HouseMap(SITE);
            require(fitted.level().revision().equals(FIT_REVISION)
                    && HouseMap.forNetworkRevision(SITE,FIT_REVISION).nativeInvestigation()==fitted.nativeInvestigation(),
                    "Named Eight Pines laundry dispatch changed");
            rejectInactive(BASELINE_REVISION);
        } finally {
            System.clearProperty(PROPERTY);
        }
        require(HouseMap.forNetworkRevision(SITE,BASELINE_REVISION).nativeInvestigation()==prior.nativeInvestigation(),
                "Original Eight Pines review changed after laundry selection");
        System.clearProperty(PinesNativeLevel.BASELINE_PROPERTY);
        var old=prior.nativeInvestigation();
        var current=fitted.nativeInvestigation();
        require(prior.valid() && fitted.valid() && RitualSites.valid(prior) && RitualSites.valid(fitted)
                && prior.level().rooms().equals(fitted.level().rooms())
                && prior.level().portals().equals(fitted.level().portals())
                && prior.level().sockets().equals(fitted.level().sockets())
                && prior.level().dock().equals(fitted.level().dock())
                && prior.level().sounds().equals(fitted.level().sounds())
                && prior.level().water().equals(fitted.level().water())
                && old.spaces().equals(current.spaces()) &&
                old.doors().stream().map(NativeInvestigationDoor::spec).toList()
                    .equals(current.doors().stream().map(NativeInvestigationDoor::spec).toList()),
                "Room, door, anchor or service contract changed");
        verifyDevice(prior,fitted);
        verifySupport(fitted);
        verifyFolding(fitted);
        verifyApproaches(prior,fitted,Path.of(args[1]));
        for(var view:List.of(
                new View("washer-working-face",new Vec(43.7,0,42.38),new Vec(43.7,.48,41.284)),
                new View("laundry-west-approach",new Vec(40.3,0,42.97),new Vec(43.95,.65,41.4)),
                new View("washer-side-clearance",new Vec(44.90,0,42.10),new Vec(43.65,.51,41.10)))) {
            capture(prior,view,output.resolve(view.name()+"-before.png"));
            capture(fitted,view,output.resolve(view.name()+"-fitted.png"));
        }
        var table=new View("linen-folding-relationship",new Vec(43.73,0,44.17),new Vec(45.32,.80,44.01));
        capture(prior,table,output.resolve(table.name()+"-before.png"));
        capture(fitted,table,output.resolve(table.name()+"-fitted.png"));
        System.out.println("PINES "+prior.level().revision()+" -> "+fitted.level().revision());
        System.out.println("PHYSICS "+old.physics().sha256()+" -> "+current.physics().sha256());
    }

    private static void verifyBundledPacket(Path source) throws Exception {
        for(var name:List.of("motor-lodge-laundry.glb","motor-lodge-laundry.hcs2","runtime-input.tsv",
                "door-schedule.tsv","source-hashes.tsv")) {
            var url=PinesNativeLevel.class.getResource(PinesNativeLevel.LAUNDRY_DIRECTORY+name);
            require(url!=null && url.getProtocol().equals("jar"),"Missing packaged laundry "+name);
            try(var stream=url.openStream()) {
                require(Arrays.equals(stream.readAllBytes(),Files.readAllBytes(source.resolve(name))),
                        "Packaged laundry member changed "+name);
            }
        }
    }

    private static void rejectInactive(String revision) {
        try {
            HouseMap.forNetworkRevision(SITE,revision);
        } catch (IllegalArgumentException rejected) {
            require("incompatible level revision".equals(rejected.getMessage()),"Wrong revision rejection");
            return;
        }
        throw new AssertionError("Accepted inactive Eight Pines revision " + revision);
    }

    private static void verifyDevice(HouseMap prior,HouseMap fitted) {
        var oldId=prior.fixtures().nativeDevice(WASHER);
        var fixture=fitted.fixtures().nativeDevice(WASHER);
        require(fixture!=null&&fixture.equals(oldId)&&fixture.room()==LAUNDRY
                && fixture.kind()==HauntedFixtures.Kind.WASHING_MACHINE,
                "Actual native washer identity differs " + fixture);
        var approach=new Vec(43.700001,0,42.38);
        var drum=new Vec(43.700001,.49,41.277);
        for(boolean crouched:new boolean[]{false,true}) {
            require(HunterPosture.fits(fitted,approach,crouched)&&fitted.roomAt(approach.x(),0,approach.z())==LAUNDRY,
                    "No supported washer stance");
            double eye=crouched ? HunterPosture.CROUCH_EYE : HunterPosture.STANDING_EYE;
            var observer=new LooseClutter.Observer(0,approach.x(),0,approach.z(),Math.PI,
                Math.atan2(drum.y()-eye,approach.z()-drum.z()),true,eye);
            var pick=InteractionFocus.pick(fitted,observer,List.of());
            require(pick!=null&&pick.kind()==InteractionFocus.Kind.FIXTURE
                    && pick.id().equals(String.valueOf(fixture.id())),"Washer working face is not focusable "+pick);
            fitted.fixtures().power(false);
            try {
                fitted.fixtures().toggleFocused(fixture.id(),observer,0);
                throw new AssertionError("Washer ran without mains");
            } catch(IllegalArgumentException rejected) {
                require(rejected.getMessage().equals("Washing machine has no mains power"),rejected.getMessage());
            }
            fitted.fixtures().power(true);
            fitted.fixtures().toggleFocused(fixture.id(),observer,6);
            require(fitted.fixtures().state(fixture.id()).active()
                    && fitted.fixtures().advance(6).stream().anyMatch(s->s.cue()==LanSound.Cue.ELECTRIC_HUM),
                    "Focused washer did not start and emit its native sound");
            fitted.fixtures().toggleFocused(fixture.id(),observer,12);
            require(!fitted.fixtures().state(fixture.id()).active(),"Focused washer did not stop");
        }
        var rayStart=new Vec(43.700001,.48,42.38);
        var rayEnd=new Vec(43.700001,.48,40.92);
        var hit=fitted.nativeInvestigation().physics().firstOpticalHit(rayStart,rayEnd);
        require(hit!=null&&hit.component().equals(WASHER),"Expected native washer drum over exact aisle ray "+hit);
        double z=rayStart.z()+hit.fraction()*(rayEnd.z()-rayStart.z());
        require(z>41.233&&z<41.312,"Unexpected washer working face depth "+z);
        System.out.println("PASS standing/crouching native focus, powered start/stop, no-mains rejection and electric-hum cue at +Z front, hit Z="+z);
    }

    private static void verifySupport(HouseMap fitted) {
        var physics=fitted.nativeInvestigation().physics();
        for(double x:new double[]{43.48096,43.93896})for(double z:new double[]{40.71212,41.17011}){
            var slab=physics.support(x,z,0,.002);
            require(slab!=null&&Math.abs(slab.y())<.001&&slab.grade()<.001,"Unsupported exact washer foot bearing");
        }
        System.out.println("PASS four authored washer bottom faces rest on the signed level floor");
    }

    private static void verifyFolding(HouseMap fitted) {
        var physics=fitted.nativeInvestigation().physics();
        for(double x:new double[]{45.12484,45.56778})for(double z:new double[]{43.39037,44.58037}){
            var slab=physics.support(x,z,0,.002);
            require(slab!=null&&Math.abs(slab.y())<.001&&slab.grade()<.001,"Unsupported exact folding table foot");
        }
        var upper=new Vec(45.32,1.20,44.15);var kiss=new Vec(45.32,.90,44.15);
        var hit=physics.firstOpticalHit(upper,kiss);
        require(hit!=null&&hit.component().equals("Eight Pines stacked folding towels 01"),
                "The held towel stack misses the supported table");
        var bare=physics.firstOpticalHit(new Vec(45.32,1.20,43.65),new Vec(45.32,.90,43.65));
        require(bare!=null&&bare.component().equals("Eight Pines linen folding table 01")
                && Math.abs(1.20-.30*bare.fraction()-.906667)<.001,"Unusable tabletop");
        int postures=0;
        for(double x=43.6;x<=44.5;x+=.10)for(double z=43.60;z<=44.38;z+=.10)for(double height:POSTURES){
            require(fitted.roomAt(x,0,z)==LAUNDRY&&fitted.traversable(x,0,z,height),
                    "Folding approach blocked at "+x+" "+z);
            postures++;
        }
        System.out.println("PASS folding table four floor bearings, table and towel optical probes, and "+postures+" working approach posture controls");
    }

    private static void verifyApproaches(HouseMap prior,HouseMap fitted,Path layout) throws Exception {
        var lines=new LinkedHashMap<String,List<Vec>>();
        for(String raw:Files.readAllLines(layout)) {
            var row=raw.split("\t");
            if(row[0].equals("POINT")) lines.computeIfAbsent(row[1],key->new ArrayList<>()).add(
                new Vec(Double.parseDouble(row[2]),Double.parseDouble(row[3]),Double.parseDouble(row[4])));
        }
        require(lines.size()==22,"Missing inherited lodge routes");
        int samples=0,positive=0;
        for(var line:lines.entrySet()){
            var points=line.getValue();
            for(int i=1;i<points.size();i++){
                var a=points.get(i-1);
                var b=points.get(i);
                int steps=(int)Math.ceil(Math.hypot(a.x()-b.x(),a.z()-b.z())/.125);
                for(int step=0;step<=steps;step++){
                    double t=step/(double)steps;
                    for(double h:POSTURES) {
                        double x=a.x()+(b.x()-a.x())*t, z=a.z()+(b.z()-a.z())*t;
                        boolean retained=prior.traversable(x,a.y(),z,h);
                        require(retained==fitted.traversable(x,a.y(),z,h),"Lost inherited "+line.getKey()+" "+x+" "+z);
                        samples++;
                        if(retained)positive++;
                    }
                }
            }
        }
        int thresholds=0;
        for(var door:prior.level().portals().stream().filter(LevelDefinition.Portal::door).toList()) {
            for(int pose=0;pose<2;pose++) {
                require(prior.doorOpen(door.id())==(pose==1)&&fitted.doorOpen(door.id())==(pose==1),"Door pose failed");
                for(double t:new double[]{-.35,0,.35})for(double across:new double[]{-.36,0,.36}){
                    double x=door.x()+(door.alongX()?across:t),z=door.z()+(door.alongX()?t:across);
                    for(double height:POSTURES){
                        require(prior.traversable(x,door.y(),z,height)==fitted.traversable(x,door.y(),z,height),
                                "Changed fitted door "+door.id());
                        thresholds++;
                    }
                }
                long elapsed=System.nanoTime()-2_000_000_000L;
                prior.toggleDoor(door.id(),elapsed);
                fitted.toggleDoor(door.id(),elapsed);
            }
        }
        require(thresholds==504,"Missing 14 fitted door posture controls");
        var rite=RitualSites.site(fitted,GhostIdentity.Rite.CLEANSING);
        int ritePoses=0,gains=0;
        for(double dx=-2;dx<=2.001;dx+=.10)for(double dz=-2;dz<=2.001;dz+=.10){
            if(Math.hypot(dx,dz)>2)continue;
            for(double h:POSTURES){
                boolean old=prior.traversable(rite.x()+dx,rite.y(),rite.z()+dz,h);
                boolean now=fitted.traversable(rite.x()+dx,rite.y(),rite.z()+dz,h);
                require(!old||now,"Lost cleansable stance "+(rite.x()+dx)+", "+(rite.z()+dz));
                if(now&&!old)gains++;
                ritePoses++;
            }
        }
        System.out.println("PASS 22 inherited routes, "+samples+" paired posture controls ("+positive+" positive), "+thresholds+
            " door posture controls and "+ritePoses+" cleanse envelope controls ("+gains+" gained)");
    }

    private static void capture(HouseMap map,View view,Path output) throws Exception {
        var p=view.feet();var t=view.target();
        require(map.roomAt(p.x(),p.y(),p.z())==LAUNDRY&&map.traversable(p.x(),p.y(),p.z()),"Unsupported camera "+view);
        var renderer=new SceneRenderer();
        renderer.setRenderSize(880,580);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.x=p.x();renderer.z=p.z();renderer.eyeHeight=HunterPosture.STANDING_EYE;
        renderer.yaw=Math.atan2(t.x()-p.x(),t.z()-p.z());
        renderer.pitch=Math.atan2(t.y()-renderer.eyeHeight,Math.hypot(t.x()-p.x(),t.z()-p.z()));
        renderer.lamp=true;renderer.setLampHardware(EquipmentTiers.Tier.III,false);renderer.environmentLight=1.30;
        renderer.drawNetwork(map,List.of(),-1,0);
        require(ImageIO.write(renderer.image(),"png",output.toFile()),"Missing PNG writer");
    }

    private static void require(boolean value,String message) {
        if(!value) throw new AssertionError(message);
    }
}
