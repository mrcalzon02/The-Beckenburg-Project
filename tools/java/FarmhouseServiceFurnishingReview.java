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
import org.beckenburg.LevelDefinition.Socket;
import org.beckenburg.LevelDefinition.Vec;

/** Reviews the four additional Hollowmere rooms using packaged schedules and collision. */
final class FarmhouseServiceFurnishingReview {
    private static final HouseMap.Site SITE = HouseMap.Site.FARMHOUSE;
    private static final String DOMESTIC = "beckenburg.review.farmhouseDomesticFurnishings";
    private static final String SERVICE = "beckenburg.review.farmhouseServiceFurnishings";
    private static final List<Double> POSTURES = List.of(HunterPosture.STANDING_HEIGHT,HunterPosture.CROUCH_HEIGHT);

    private record CrossSection(String name, Vec point, boolean acrossX, double maximum, double minimum, boolean retain) {}

    public static void main(String[] args) throws Exception {
        boolean packaged = args.length == 3 && args[1].equals("--packaged");
        if (args.length != 1 && !packaged)
            throw new IllegalArgumentException("FarmhouseServiceFurnishingReview <output> [--packaged <source-hashes.tsv>]");
        var out = Files.createDirectories(Path.of(args[0]));
        System.clearProperty(DOMESTIC);
        System.clearProperty(SERVICE);
        System.clearProperty("beckenburg.review.farmhouseNative");
        var legacy = new HouseMap(SITE);
        require(!legacy.nativeSite(),"Stock Farm lost its existing legacy mode");
        System.setProperty(DOMESTIC,"true");
        var baseline = new HouseMap(SITE);
        var fitted = packaged ? installed(Path.of(args[2]),baseline,legacy) : mount(baseline);
        retainAuthorities(baseline,fitted);
        for (var map : List.of(baseline,fitted)) {
            scopedDoors(map);
            retainedAccess(map);
        }
        workApproaches(fitted);
        widths(baseline,fitted,out.resolve("clear-widths.tsv"));
        furnitureCollision(baseline,fitted);
        for (String variant : List.of("original","fitted")) {
            var map = variant.equals("original") ? baseline : fitted;
            capture(map,new Vec(18.72,3,17.34),new Vec(14.82,3.70,15.22),out.resolve("children-"+variant+".png"));
            capture(map,new Vec(16.54,0,11.72),new Vec(19.17,.92,11.61),out.resolve("prep-"+variant+".png"));
            capture(map,new Vec(14.60,0,11.55),new Vec(12.65,1.10,11.53),out.resolve("pantry-"+variant+".png"));
            capture(map,new Vec(28.84,0,32.02),new Vec(30.38,1.10,30.08),out.resolve("laundry-"+variant+".png"));
        }
        System.out.println("PASS two fitted exterior doors and four internal floor links, bidirectional in both postures");
        System.out.println("PASS both bed sides, drawer, trunk, prep, pantry, washer and backed shelf working approaches");
        System.out.println("PASS collision, retained door widths and four matched player-camera pairs");
        System.out.println("HOLLOWMERE FIT " + fitted.level().revision() + " " + fitted.nativeInvestigation().physics().sha256());
    }

    private static HouseMap mount(HouseMap baseline) {
        var profile = new PackagedInvestigationLevel.Profile("farmhouse","Hollowmere Farm","measured-architecture",
            new Dock(26,0,44,-Math.PI/2),"hollowmere-","wood","timber",null,null);
        var layer = PackagedInvestigationLevel.load(profile,"service-furnishings/");
        var level = baseline.level();
        var sockets = level.sockets().stream().map(socket -> socket.type().equals("native_scene")
            ? new Socket(socket.id(),socket.type(),socket.room(),socket.x(),socket.y(),socket.z(),socket.yaw(),layer.scene().revision())
            : socket).toList();
        var derivative = new LevelDefinition(level.id(),layer.scene().revision(),level.title(),level.rooms(),level.portals(),level.stairs(),
            level.voids(),level.props(),sockets,level.colliders(),level.dock(),level.ambience(),level.water(),level.sounds());
        return new HouseMap(SITE,derivative,null,layer.scene());
    }

    private static HouseMap installed(Path sourceHashes, HouseMap baseline, HouseMap legacy) throws Exception {
        String root = "/org/beckenburg/sites/farmhouse/service-furnishings/";
        for (String name : List.of("measured-architecture.glb","measured-architecture.hcs2","source-hashes.tsv")) {
            var entry = FarmhouseNativeLevel.class.getResource(root+name);
            require(entry!=null && entry.getProtocol().equals("jar"),"Missing exact packaged room resource "+name);
        }
        try(var manifest = FarmhouseNativeLevel.class.getResourceAsStream(root+"source-hashes.tsv")) {
            require(manifest!=null && Arrays.equals(manifest.readAllBytes(),Files.readAllBytes(sourceHashes)),
                "Packaged room manifest differs from the staged packet");
        }
        String prefix = "measured-architecture.hcs2\t";
        var hash = Files.readAllLines(sourceHashes).stream().filter(line -> line.startsWith(prefix)).findFirst().orElseThrow().substring(prefix.length());
        System.setProperty(SERVICE,"true");
        var fitted = new HouseMap(SITE);
        require(fitted.nativeSite() && fitted.nativeInvestigation().physics().sha256().equals(hash)
            && HouseMap.forNetworkRevision(SITE,fitted.level().revision()).nativeInvestigation()==fitted.nativeInvestigation(),
            "Named network dispatch selected a different Hollowmere revision");
        System.clearProperty(SERVICE);
        require(HouseMap.forNetworkRevision(SITE,baseline.level().revision()).nativeInvestigation()==baseline.nativeInvestigation(),
            "Prior domestic save revision changed");
        System.clearProperty(DOMESTIC);
        require(HouseMap.forNetworkRevision(SITE,legacy.level().revision()).level().equals(legacy.level()),"Prior legacy save revision changed");
        return fitted;
    }

    private static void retainAuthorities(HouseMap a, HouseMap b) {
        require(a.valid() && b.valid() && RitualSites.valid(a) && RitualSites.valid(b),"Furnishing changed the playable level or ritual anchors");
        require(a.level().rooms().equals(b.level().rooms()) && a.level().portals().equals(b.level().portals())
            && a.level().dock().equals(b.level().dock()) && a.level().stairs().equals(b.level().stairs())
            && a.nativeInvestigation().spaces().equals(b.nativeInvestigation().spaces())
            && !a.level().revision().equals(b.level().revision()),"Furnishing changed signed room and navigation authority");
    }

    private static void scopedDoors(HouseMap map) {
        for (var door : map.nativeInvestigation().doors()) {
            var spec = door.spec();
            int id = spec.portal().id();
            if (!Set.of(1209,1213).contains(id)) continue;
            require(NativeSchoolInteriorReview.sweep(map.nativeInvestigation().physics(),spec),"Source furnishing blocks the fitted leaf " + id);
            NativeSchoolInteriorReview.audit(map,spec,false);
            map.toggleDoor(id,System.nanoTime()-2_000_000_000L);
            NativeSchoolInteriorReview.audit(map,spec,true);
        }
    }

    private static void retainedAccess(HouseMap map) {
        both(map,"upper landing to children's room",new Vec(21.5,3,19),new Vec(20,3,17),new Vec(16,3,17));
        both(map,"dining to kitchen and prep",new Vec(16,0,18),new Vec(16,0,14.5),new Vec(17,0,13),new Vec(17.5,0,11.5));
        both(map,"prep to pantry",new Vec(17.5,0,11.5),new Vec(15,0,11.5),new Vec(13.5,0,11.5));
        both(map,"garden entry to prep",new Vec(17,0,8.95),new Vec(17,0,10),new Vec(17,0,11.5));
        both(map,"yard entry to laundry",new Vec(29,0,34.18),new Vec(29,0,33),new Vec(29,0,30.85));
        space(map,"children",new Vec(16,3,17));
        space(map,"prep",new Vec(17.5,0,11.5));
        space(map,"pantry",new Vec(13.5,0,11.5));
        space(map,"laundry",new Vec(29,0,30.85));
    }

    private static void workApproaches(HouseMap map) {
        both(map,"shared bed aisle and bedside drawer",new Vec(16,3,17.02),new Vec(14.85,3,17.0),new Vec(14.85,3,15.32));
        both(map,"east bed's outer side",new Vec(19,3,17.0),new Vec(17.46,3,17.0),new Vec(17.46,3,15.36));
        both(map,"trunk latch",new Vec(16,3,17),new Vec(17.4,3,17.9),new Vec(16.85,3,18.64));
        both(map,"toy basket",new Vec(16,3,17.0),new Vec(14.42,3,18.1),new Vec(13.94,3,18.75));
        both(map,"prep table work edge",new Vec(17.5,0,11.5),new Vec(18.10,0,11.62));
        both(map,"pantry shelf labels",new Vec(15,0,11.5),new Vec(13.52,0,11.57));
        both(map,"washer and wall shelf work fronts",new Vec(29,0,31.8),new Vec(29.35,0,30.92),new Vec(29.25,0,29.64));
    }

    private static void furnitureCollision(HouseMap before, HouseMap fitted) {
        for (var at : List.of(new Vec(13.42,3,15.30),new Vec(16.30,3,15.30),new Vec(14.85,3,14.62),
            new Vec(16.85,3,19.51),new Vec(19.31,0,11.62),new Vec(12.43,0,11.55),new Vec(30.47,0,30.92))) {
            require(grounded(before,at) && !grounded(fitted,at),"Fitted furniture does not physically occupy " + at);
        }
        var physics = fitted.nativeInvestigation().physics();
        face(physics,"shared bedside drawer",new Vec(14.85,3.53,15.32),new Vec(14.85,3.53,14.71));
        face(physics,"clothing trunk",new Vec(16.85,3.49,18.64),new Vec(16.85,3.49,19.37));
        face(physics,"garden preparation table",new Vec(18.10,.93,11.62),new Vec(19.12,.93,11.62));
        face(physics,"dry provisions shelf",new Vec(13.52,1.16,11.57),new Vec(12.48,1.16,11.57));
        face(physics,"washer",new Vec(29.35,.405,30.92),new Vec(30.55,.405,30.92));
        face(physics,"wall backed laundry shelf",new Vec(29.25,1.245,29.64),new Vec(30.90,1.245,29.64));
    }

    private static void face(AuthoredSitePhysics physics, String part, Vec start, Vec end) {
        var hit = physics.firstOpticalHit(start,end);
        require(hit!=null && hit.component().contains(part),"Missing or obstructed working face: "+part+" hit "+hit);
    }

    private static void widths(HouseMap baseline, HouseMap fitted, Path path) throws Exception {
        var checks = List.of(
            new CrossSection("bedroom threshold",new Vec(20,3,17),false,1.1,.70,true),
            new CrossSection("between beds",new Vec(14.85,3,15.76),true,1.4,1.15,false),
            new CrossSection("prep outside threshold",new Vec(17,0,10),true,.9,.75,true),
            new CrossSection("prep-kitchen jamb",new Vec(17,0,13),true,1.05,.70,true),
            new CrossSection("pantry jamb",new Vec(15,0,11.5),false,1.07,.70,true),
            new CrossSection("laundry outside threshold",new Vec(29,0,33),true,.9,.75,true),
            new CrossSection("washer aisle",new Vec(29.05,0,30.92),true,1.18,1.85,false));
        var rows = new ArrayList<>(List.of("section\toriginal_body_centre_span_m\tfitted_body_centre_span_m\tsample_limit_m"));
        for (var section : checks) {
            double a = width(baseline,section), b = width(fitted,section);
            require(b>=section.minimum() && (!section.retain() || b==a),"Narrowed "+section.name()+" from "+a+" to "+b);
            rows.add(String.format(Locale.ROOT,"%s\t%.3f\t%.3f\t%.3f",section.name(),a,b,section.maximum()*2));
        }
        Files.write(path,rows);
    }

    private static double width(HouseMap map, CrossSection section) {
        var p = section.point();
        require(grounded(map,p),"Unsupported width sample "+section.name());
        int viable = 0;
        for (int side : new int[]{-1,1}) {
            var cursor = p;
            for (int step=1; step*.025<=section.maximum(); step++) {
                double offset = side*step*.025;
                var next = new Vec(p.x()+(section.acrossX()?offset:0),p.y(),p.z()+(section.acrossX()?0:offset));
                if (!grounded(map,next) || map.resolveMove(cursor,next.x(),next.z(),HunterPosture.STANDING_HEIGHT)==null
                    || map.resolveMove(cursor,next.x(),next.z(),HunterPosture.CROUCH_HEIGHT)==null) break;
                viable++;
                cursor = next;
            }
        }
        return viable*.025;
    }

    private static void both(HouseMap map, String label, Vec... positions) {
        var forward = List.of(positions);
        var reverse = new ArrayList<>(forward);
        Collections.reverse(reverse);
        for (double posture : POSTURES) {
            NativeSchoolInteriorReview.walk(map,forward,posture,label);
            NativeSchoolInteriorReview.walk(map,reverse,posture,label+" reverse");
        }
    }

    private static boolean grounded(HouseMap map, Vec at) {
        return POSTURES.stream().allMatch(height -> map.traversable(at.x(),at.y(),at.z(),height));
    }

    private static void space(HouseMap map, String id, Vec at) {
        var space = map.nativeInvestigation().spaceAt(at.x(),at.y()+.7,at.z());
        require(space!=null && space.id().equals(id),"Wrong physical room at "+at);
    }

    private static void capture(HouseMap map, Vec camera, Vec target, Path path) throws Exception {
        require(grounded(map,camera),"Unsupported Farm camera "+camera);
        var r = new SceneRenderer();
        r.setRenderSize(880,580);
        r.setPsxPreset(PsxPipeline.Preset.OFF);
        r.x=camera.x(); r.z=camera.z(); r.eyeHeight=camera.y()+HunterPosture.STANDING_EYE;
        r.yaw=Math.atan2(target.x()-camera.x(),target.z()-camera.z());
        r.pitch=Math.atan2(target.y()-r.eyeHeight,Math.hypot(target.x()-camera.x(),target.z()-camera.z()));
        r.lamp=true;
        r.setLampHardware(EquipmentTiers.Tier.III,false);
        r.environmentLight=1.35;
        r.drawNetwork(map,List.of(),-1,0);
        require(ImageIO.write(r.image(),"png",path.toFile()),"No PNG encoder");
    }

    private static void require(boolean success, String message) {
        if (!success) throw new AssertionError(message);
    }
}
