package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Dock;
import org.beckenburg.LevelDefinition.Vec;

final class BlackwaterPropPolishReview {
    private static final String BASE = "beckenburg.review.blackwaterSiteFinishes";
    private static final String POLISH = "beckenburg.review.blackwaterPropPolish";
    private static final String RESOURCE = "/org/beckenburg/sites/wld-09/prop-polish/";
    private static final String NAME = "blackwater-prop-polish";

    private record View(String name,Vec feet,Vec target,boolean crouched) {
        View(String name,Vec feet,Vec target) { this(name,feet,target,false); }
    }

    public static void main(String[] args) throws Exception {
        boolean packaged=args.length==3 && args[1].equals("--packaged");
        require(args.length==1 || packaged,"BlackwaterPropPolishReview <output> [--packaged <source-hashes.tsv>]");
        var output=Files.createDirectories(Path.of(args[0]));
        System.clearProperty(POLISH);
        System.clearProperty(BASE);
        var stock=new HouseMap(HouseMap.Site.BLACKWATER);
        System.setProperty(BASE,"true");
        var prior=new HouseMap(HouseMap.Site.BLACKWATER);
        var fitted=packaged ? packaged(stock,prior,Path.of(args[2])) : overlay();
        require(prior.level().water().equals(fitted.level().water()) && prior.level().sockets().equals(fitted.level().sockets())
            && prior.level().portals().equals(fitted.level().portals()) && prior.level().rooms().equals(fitted.level().rooms())
            && fitted.valid() && RitualSites.valid(fitted)
            && prior.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec).toList()
                    .equals(fitted.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec).toList()),
            "Blackwater polish changed an authored installation, fitted door or room");
        interfaces(prior.nativeInvestigation().physics(),fitted.nativeInvestigation().physics());
        int stanceControl=0;
        for(var line: List.of(new Vec(38.35,-6,55.65),new Vec(38.35,-6,57.60),new Vec(38.35,-6,59.50),
                new Vec(38.93,-10,33.68),new Vec(39.65,-10,33.68),new Vec(40.37,-10,33.68),new Vec(43,-10,32.85))) {
            for(double left=-.3;left<=.30;left+=.075) for(double depth=-.26;depth<=.26;depth+=.065) {
                for(double height: new double[]{HunterPosture.STANDING_HEIGHT,HunterPosture.CROUCH_HEIGHT}) {
                    double x=line.x()+left,z=line.z()+depth;
                    boolean before=prior.traversable(x,line.y(),z,height);
                    if(!before || !fitted.traversable(x,line.y(),z,height))
                        throw new AssertionError("Measured work approach upset at "+x+","+line.y()+","+z+"/"+height);
                    stanceControl++;
                }
            }
        }
        for(var view:List.of(
            new View("workshop",new Vec(41.8,-6,58.77),new Vec(37.25,-5,58.48)),
            new View("rack-side",new Vec(39.1,-6,57.3),new Vec(37.15,-5.16,57.16)),
            new View("chest-latch",new Vec(38.98,-6,60.25),new Vec(37.25,-5.46,59.50)),
            new View("valve-deck",new Vec(43,-10,40),new Vec(39.65,-8.70,32.7)),
            new View("valve-controls",new Vec(39.95,-10,34.65),new Vec(39.56,-8.92,32.65)),
            new View("valve-oblique",new Vec(41.60,-10,32.64),new Vec(40.57,-9.35,32.30),true))) {
            capture(prior,view,output.resolve(view.name()+"-source.png"));
            capture(fitted,view,output.resolve(view.name()+"-fitted.png"));
        }
        System.out.println("PASS "+stanceControl+" standing and crouched workshop/valve approach control samples and six before/after native views");
        System.out.println("BLACKWATER PROP POLISH "+fitted.level().revision()+" "+fitted.nativeInvestigation().physics().sha256());
    }

    private static HouseMap overlay() {
        var source=PackagedInvestigationLevel.load(new PackagedInvestigationLevel.Profile("wld-09",BlackwaterNativeLevel.TITLE,
            NAME,new Dock(36,0,82,0),"dam-","metal","concrete","dam-closed-channel","blackwater.water"),"prop-polish/");
        return new HouseMap(HouseMap.Site.BLACKWATER,source.level(),null,source.scene());
    }

    private static HouseMap packaged(HouseMap stock,HouseMap prior,Path manifest) throws Exception {
        for(String entry:List.of(NAME+".glb",NAME+".hcs2","source-hashes.tsv")) {
            var url=BlackwaterNativeLevel.class.getResource(RESOURCE+entry);
            require(url!=null && url.getProtocol().equals("jar"),"Missing packaged Blackwater finish "+entry);
        }
        try(var input=BlackwaterNativeLevel.class.getResourceAsStream(RESOURCE+"source-hashes.tsv")) {
            require(input!=null && Arrays.equals(input.readAllBytes(),Files.readAllBytes(manifest)),"Different packaged manifest");
        }
        System.setProperty(POLISH,"true");
        var fitted=new HouseMap(HouseMap.Site.BLACKWATER);
        require(resolves(fitted) && !fitted.level().revision().equals(prior.level().revision()),"Named polish was not selected");
        System.clearProperty(POLISH);
        require(resolves(prior),"Previous Blackwater finish revision changed");
        System.clearProperty(BASE);
        require(resolves(stock),"Default Blackwater revision changed");
        return fitted;
    }

    private static boolean resolves(HouseMap map) {
        return HouseMap.forNetworkRevision(HouseMap.Site.BLACKWATER,map.level().revision()).nativeInvestigation()==map.nativeInvestigation();
    }

    private static void interfaces(AuthoredSitePhysics prior,AuthoredSitePhysics fitted) {
        for(double x:new double[]{38.66,40.67}) {
            var start=new Vec(x+.13,-9.38,32.154);
            var end=new Vec(x+.13,-9.38,32.04);
            contact(prior,start,end,"wall",32.080);
            contact(fitted,start,end,"manifold",32.144);
            contact(fitted,new Vec(x+.19,-9.38,32.154),new Vec(x+.19,-9.38,32.04),"wall",32.080);
        }
        var rackAccess=new Vec(37.90,-4.39,57.10);
        var tool=fitted.firstOpticalHit(rackAccess,new Vec(37.121,-4.536,57.11));
        require(tool!=null && tool.component().contains("service rack"),"Upper service tray not accessible from the working front: "+tool);
        for(var sample:List.of(new Vec(37.02,-5.2085,57.42),new Vec(37.171,-5.2085,58.06),new Vec(37.121,-4.5405,57.10))) {
            var support=fitted.support(sample.x(),sample.z(),sample.y(),.002);
            require(support!=null && Math.abs(support.y()-sample.y())<.001,"Unsupported workshop stock at "+sample);
        }
        System.out.println("PASS both flange seats touch measured north concrete; flanked wall and reachable supported rack stock verified");
    }

    private static void contact(AuthoredSitePhysics physics,Vec start,Vec end,String component,double depth) {
        var hit=physics.firstOpticalHit(start,end);
        require(hit!=null && hit.component().toLowerCase(java.util.Locale.ROOT).contains(component)
            && Math.abs(start.z()+hit.fraction()*(end.z()-start.z())-depth)<.002,
            "Unexpected valve contact at "+start+" expected "+component+" Z="+depth+", actual "+hit);
    }

    private static void require(boolean result,String message) {
        if(!result) throw new AssertionError(message);
    }

    private static void capture(HouseMap map,View view,Path output) throws Exception {
        var p=view.feet(); var target=view.target();
        var floor=map.nativeInvestigation().physics().support(p.x(),p.z(),p.y(),.5);
        double height=view.crouched()?HunterPosture.CROUCH_HEIGHT:HunterPosture.STANDING_HEIGHT;
        if(floor==null || !map.traversable(p.x(),floor.y(),p.z(),height)) throw new AssertionError("Unsupported view "+view);
        var renderer=new SceneRenderer();
        renderer.setRenderSize(880,580);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.x=p.x(); renderer.z=p.z(); renderer.eyeHeight=floor.y()+HunterPosture.eye(view.crouched());
        renderer.yaw=Math.atan2(target.x()-p.x(),target.z()-p.z());
        renderer.pitch=Math.atan2(target.y()-renderer.eyeHeight,Math.hypot(target.x()-p.x(),target.z()-p.z()));
        renderer.lamp=true;
        renderer.setLampHardware(EquipmentTiers.Tier.III,false);
        renderer.environmentLight=1.30;
        renderer.drawNetwork(map,List.of(),-1,0);
        if(!ImageIO.write(renderer.image(),"png",output.toFile())) throw new AssertionError("No native PNG writer");
    }
}
