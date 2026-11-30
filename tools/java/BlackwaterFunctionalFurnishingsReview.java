package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Dock;
import org.beckenburg.LevelDefinition.Vec;

/** Exercises the signed Blackwater furnishing layer using the standard archive's native loader. */
final class BlackwaterFunctionalFurnishingsReview {
    private static final HouseMap.Site SITE = HouseMap.Site.BLACKWATER;
    private static final String PROPERTY = "beckenburg.review.blackwaterFurnishings";
    private static final String STEM = "blackwater-functional-furnishings";
    private static final Set<Integer> NEARBY_DOORS = Set.of(871,872,875);
    private static final List<Double> POSTURES = List.of(HunterPosture.STANDING_HEIGHT,HunterPosture.CROUCH_HEIGHT);
    private static final double INCREMENT = .025;

    private record CrossSection(String name, Vec middle, double dx, double dz, double reach,
                                double minimum, boolean keepWidth) {}

    public static void main(String[] args) throws Exception {
        boolean packaged = args.length == 3 && args[1].equals("--packaged");
        if (args.length != 1 && !packaged)
            throw new IllegalArgumentException("BlackwaterFunctionalFurnishingsReview <output> [--packaged <source-hashes.tsv>]");
        var output = Files.createDirectories(Path.of(args[0]));
        System.clearProperty(PROPERTY);
        var baseline = new HouseMap(SITE);
        var fitted = packaged ? installed(Path.of(args[2]),baseline) : overlay();
        sameAuthorities(baseline,fitted);
        var observations = new ArrayList<>(List.of("check\tresult"));
        for (var map : List.of(baseline,fitted)) {
            doors(map);
            NativeSchoolInteriorReview.auditHiding(map,observations);
            retainedRoutes(map);
        }
        widths(baseline,fitted,output.resolve("clear-widths.tsv"));
        workingRoutes(fitted);
        furnishingControls(baseline,fitted);
        observations.add("office_and_workshop\tPASS three fitted doors, three refuge pockets, retained route and usable furniture fronts");
        Files.write(output.resolve("rooms.tsv"),observations);
        for (String variant : List.of("original","fitted")) {
            var map = variant.equals("original") ? baseline : fitted;
            capture(map,new Vec(23.68,0,27.10),new Vec(21.0,.90,24.67),output.resolve("office-"+variant+".png"));
            capture(map,new Vec(41.80,-6,58.77),new Vec(37.25,-5.00,58.48),output.resolve("workshop-"+variant+".png"));
        }
        System.out.println("PASS three local fitted doors, all refuge pockets and unchanged critical clear widths");
        System.out.println("PASS standing and crouching work approaches, real front sight and paired protected collision controls");
        System.out.println("BLACKWATER FURNISHINGS " + fitted.level().revision() + " " + fitted.nativeInvestigation().physics().sha256());
    }

    private static HouseMap overlay() {
        var profile = new PackagedInvestigationLevel.Profile("wld-09",BlackwaterNativeLevel.TITLE,
            STEM,new Dock(36,0,82,0),"dam-","metal","concrete","dam-closed-channel","blackwater.water");
        var source = PackagedInvestigationLevel.load(profile,"functional-furnishings/");
        return new HouseMap(SITE,source.level(),null,source.scene());
    }

    private static HouseMap installed(Path sourceHashes, HouseMap baseline) throws Exception {
        String resource = "/org/beckenburg/sites/wld-09/functional-furnishings/";
        for (String file : List.of(STEM+".glb",STEM+".hcs2","source-hashes.tsv")) {
            var entry = BlackwaterNativeLevel.class.getResource(resource+file);
            require(entry!=null && entry.getProtocol().equals("jar"),"Missing packaged Blackwater entry " + file);
        }
        try (var signed = BlackwaterNativeLevel.class.getResourceAsStream(resource+"source-hashes.tsv")) {
            require(signed!=null && Arrays.equals(signed.readAllBytes(),Files.readAllBytes(sourceHashes)),
                "The packaged Blackwater manifest differs from the staged signature");
        }
        var prefix = STEM+".hcs2\t";
        var expected = Files.readAllLines(sourceHashes).stream().filter(line -> line.startsWith(prefix)).toList();
        require(expected.size()==1,"Missing exact Blackwater collision hash");
        System.setProperty(PROPERTY,"true");
        var map = new HouseMap(SITE);
        require(!map.level().revision().equals(baseline.level().revision()) && map.nativeSite()
            && map.nativeInvestigation().physics().sha256().equals(expected.get(0).substring(prefix.length())),
            "Named dispatch did not select the staged furnishing revision");
        require(HouseMap.forNetworkRevision(SITE,map.level().revision()).nativeInvestigation()==map.nativeInvestigation(),
            "Network dispatch did not select the same furnishing scene");
        System.clearProperty(PROPERTY);
        require(HouseMap.forNetworkRevision(SITE,baseline.level().revision()).nativeInvestigation()==baseline.nativeInvestigation(),
            "Default dispatch did not restore the existing native save revision");
        return map;
    }

    private static void sameAuthorities(HouseMap before, HouseMap fitted) {
        var a = before.level(); var b = fitted.level();
        require(before.nativeSite() && fitted.nativeSite() && before.valid() && fitted.valid()
            && RitualSites.valid(before) && RitualSites.valid(fitted),"Furnishing changed the native site's playable contract");
        require(a.rooms().equals(b.rooms()) && a.portals().equals(b.portals()) && a.sockets().equals(b.sockets())
            && a.dock().equals(b.dock()) && a.water().equals(b.water()) && a.stairs().equals(b.stairs())
            && before.nativeInvestigation().spaces().equals(fitted.nativeInvestigation().spaces()),
            "Furnishing changed the signed room, stair, water, fixture or portal authorities");
        require(a.socket("generator",10)!=null && a.socket("breaker",10)!=null
            && a.water().placements().size()==2 && HidingBudget.candidates(b).size()==3
            && fitted.nativeInvestigation().doors().size()==14,"Dam lost its authored services or fitted doors");
    }

    private static void doors(HouseMap map) {
        for (var door : map.nativeInvestigation().doors()) {
            var frame = door.spec();
            int id = frame.portal().id();
            if (!NEARBY_DOORS.contains(id)) continue;
            require(NativeSchoolInteriorReview.sweep(map.nativeInvestigation().physics(),frame),"Furniture obstructs fitted leaf " + id);
            NativeSchoolInteriorReview.audit(map,frame,false);
            map.toggleDoor(id,System.nanoTime()-2_000_000_000L);
            NativeSchoolInteriorReview.audit(map,frame,true);
        }
    }

    private static void retainedRoutes(HouseMap map) {
        both(map,"control to Absolution and west stair",
            new Vec(17,0,35.15),new Vec(17,0,28),new Vec(25.10,0,28),new Vec(26.56,0,28));
        both(map,"turbine to Banishment",
            new Vec(45,-6,46.8),new Vec(45,-6,48.85),new Vec(45,-6,55));
        both(map,"Banishment to refuge approach",
            new Vec(45,-6,55),new Vec(49.80,-6,56.75),new Vec(49.80,-6,59.50));
    }

    private static void workingRoutes(HouseMap map) {
        both(map,"writing chair west side",
            new Vec(17,0,28),new Vec(19.96,0,26.12),new Vec(20.53,0,25.16));
        both(map,"writing chair east side",
            new Vec(24.25,0,28),new Vec(22.46,0,26.18),new Vec(22.10,0,25.17));
        both(map,"workshop to inward shelf and toolbox faces",
            new Vec(45,-6,55),new Vec(42.10,-6,56.60),new Vec(38.32,-6,56.60),
            new Vec(38.32,-6,57.60),new Vec(38.32,-6,59.50),new Vec(38.32,-6,60.35));
    }

    private static void widths(HouseMap before, HouseMap fitted, Path output) throws Exception {
        var sections = List.of(
            new CrossSection("control-office door 871",new Vec(17,0,33.89),1,0,1.2,.55,true),
            new CrossSection("office-west stair door 872",new Vec(25.756,0,28),0,1,1.2,.55,true),
            new CrossSection("turbine-workshop door 875",new Vec(45,-6,48.124),1,0,1.25,.55,true),
            new CrossSection("Absolution main east crossing",new Vec(21.3,0,28),0,1,1.25,2.45,true),
            new CrossSection("Banishment main north crossing",new Vec(45,-6,53.0),1,0,1.25,2.45,true),
            new CrossSection("behind records chair",new Vec(21.30,0,26.1),0,1,1.3,1.65,false),
            new CrossSection("east side of records chair",new Vec(22.15,0,25.17),1,0,.95,1.25,false),
            new CrossSection("inward shelf approach",new Vec(38.34,-6,57.60),1,0,1.0,1.55,false),
            new CrossSection("inward toolbox approach",new Vec(38.34,-6,59.50),1,0,1.0,1.50,false));
        var table = new ArrayList<>(List.of("cross_section\tbaseline_body_centre_width_m\tfitted_body_centre_width_m\tmeasured_cap_m"));
        for (var section : sections) {
            double original = width(before,section);
            double current = width(fitted,section);
            require(current>=section.minimum() && (!section.keepWidth() || current==original),
                "Narrowed required route "+section.name()+" from "+original+" to "+current);
            table.add(String.format(Locale.ROOT,"%s\t%.3f\t%.3f\t%.3f",section.name(),original,current,section.reach()*2));
        }
        Files.write(output,table);
    }

    private static double width(HouseMap map, CrossSection section) {
        var middle = section.middle();
        require(isGrounded(map,middle),"Invalid route section " + section.name());
        int steps = 0;
        int limit = (int)Math.round(section.reach()/INCREMENT);
        for (int sign : new int[]{-1,1}) {
            var previous = middle;
            for (int n=1;n<=limit;n++) {
                double offset = sign*n*INCREMENT;
                var next = new Vec(middle.x()+section.dx()*offset,middle.y(),middle.z()+section.dz()*offset);
                if (!isGrounded(map,next) || map.resolveMove(previous,next.x(),next.z(),HunterPosture.STANDING_HEIGHT)==null
                    || map.resolveMove(previous,next.x(),next.z(),HunterPosture.CROUCH_HEIGHT)==null) break;
                previous = next;
                steps++;
            }
        }
        return steps*INCREMENT;
    }

    private static boolean isGrounded(HouseMap map, Vec at) {
        return POSTURES.stream().allMatch(height -> map.traversable(at.x(),at.y(),at.z(),height));
    }

    private static void furnishingControls(HouseMap before, HouseMap fitted) {
        for (var position : List.of(new Vec(21.3,0,24.4),new Vec(21.3,0,25.12),
            new Vec(37,-6,57.60),new Vec(37.2,-6,59.50))) {
            require(isGrounded(before,position) && !isGrounded(fitted,position),"Fitted piece lacks native collision at " + position);
        }
        var desk = new Vec(21.43,.93,24.49);
        var chairApproach = new Vec(22.10,1.61,25.17);
        require(fitted.clearLineOfSight(chairApproach.x(),chairApproach.y(),chairApproach.z(),desk.x(),desk.y(),desk.z()),
            "The records worker approach cannot see the working surface");
        require(fitted.clearLineOfSight(38.32,-4.41,57.6,37.43,-5.28,57.6)
            && fitted.clearLineOfSight(38.32,-4.41,59.5,37.54,-5.53,59.5),"The inward shelf or toolbox face is obstructed");
        var latch = fitted.nativeInvestigation().physics().firstOpticalHit(new Vec(38.32,-5.53,59.5),new Vec(37.10,-5.53,59.5));
        require(latch!=null && latch.component().contains("workshop repair toolbox"),"The modeled toolbox latch is missing from native collision");
        var physics = fitted.nativeInvestigation().physics();
        var stock = physics.firstOpticalHit(new Vec(38.32,-5.72,57.21),new Vec(37.10,-5.72,57.21));
        require(stock!=null && stock.component().contains("workshop spare stock crate")
            && physics.clearSight(new Vec(38.32,-5.62,57.21),new Vec(37.10,-5.62,57.21)),
            "The crate lost an installed slat or its measured opening");
    }

    private static void both(HouseMap map, String route, Vec... positions) {
        var forward = List.of(positions);
        var reverse = new ArrayList<>(forward);
        Collections.reverse(reverse);
        for (double posture : POSTURES) {
            NativeSchoolInteriorReview.walk(map,forward,posture,route);
            NativeSchoolInteriorReview.walk(map,reverse,posture,route+" reverse");
        }
    }

    private static void capture(HouseMap map, Vec camera, Vec target, Path output) throws Exception {
        require(isGrounded(map,camera),"Unsupported Blackwater review camera " + camera);
        var renderer = new SceneRenderer();
        renderer.setRenderSize(880,580);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.x=camera.x(); renderer.z=camera.z(); renderer.eyeHeight=camera.y()+HunterPosture.STANDING_EYE;
        renderer.yaw=Math.atan2(target.x()-camera.x(),target.z()-camera.z());
        renderer.pitch=Math.atan2(target.y()-renderer.eyeHeight,Math.hypot(target.x()-camera.x(),target.z()-camera.z()));
        renderer.lamp=true;
        renderer.setLampHardware(EquipmentTiers.Tier.III,false);
        renderer.environmentLight=1.35;
        renderer.drawNetwork(map,List.of(),-1,0);
        require(ImageIO.write(renderer.image(),"png",output.toFile()),"No Blackwater PNG codec");
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
