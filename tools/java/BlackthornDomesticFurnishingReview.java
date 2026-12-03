package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

/** Replays Blackthorn's original traffic and fitted room approaches through native movement. */
final class BlackthornDomesticFurnishingReview {
    private static final HouseMap.Site SITE = HouseMap.Site.MANSION;
    private static final String DRAWING = "beckenburg.review.mansionDrawingFurnishings";
    private static final String STEM = "blackthorn-domestic-furnishings";
    private static final String RESOURCE = "/org/beckenburg/sites/mansion/domestic/";
    private static final int GARDEN = 1610;

    private record View(String name, Vec feet, Vec target) {}

    public static void main(String[] args) throws Exception {
        if (args.length != 2 && (args.length != 3 || !args[2].equals("--packaged"))) {
            throw new IllegalArgumentException("Expected packet directory and evidence directory [--packaged]");
        }
        Path packet = Path.of(args[0]);
        Path output = Files.createDirectories(Path.of(args[1]));
        System.clearProperty(MansionNativeLevel.DOMESTIC_PROPERTY);
        System.setProperty(DRAWING, "true");
        var before = new HouseMap(SITE);
        verifyResources(packet, args.length == 3);
        System.setProperty(MansionNativeLevel.DOMESTIC_PROPERTY,"true");
        var after = new HouseMap(SITE);
        var scene = after.nativeInvestigation();
        require(before.nativeSite() && after.nativeSite() && before.valid() && after.valid() && RitualSites.valid(after),
            "Expected both exact playable Blackthorn scenes");
        require(!before.level().revision().equals(after.level().revision())
            && HouseMap.forNetworkRevision(SITE, after.level().revision()).nativeInvestigation() == scene,
            "Network selection did not follow the furnished scene");
        require(scene.physics().sha256().equals(sha(Files.readAllBytes(packet.resolve(STEM+".hcs2")))),
            "Wrong signed native collision");
        require(before.nativeInvestigation().spaces().equals(scene.spaces()) && before.level().portals().equals(after.level().portals())
            && before.level().rooms().equals(after.level().rooms()) && before.level().water().equals(after.level().water()),
            "Measured rooms, sealed context, portals or site water changed");

        var results = new ArrayList<>(List.of("check\tresult",
            "original_revision\t" + before.level().revision(), "fitted_revision\t" + after.level().revision(),
            "collision_sha256\t" + scene.physics().sha256()));
        for (HouseMap map : List.of(before,after)) {
            var spec = map.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec)
                .filter(door -> door.portal().id() == GARDEN).findFirst().orElseThrow();
            require(NativeSchoolInteriorReview.sweep(map.nativeInvestigation().physics(),spec), "Ballroom garden leaf sweep");
            NativeSchoolInteriorReview.audit(map,spec,false);
            map.toggleDoor(GARDEN,System.nanoTime()-2_000_000_000L);
            NativeSchoolInteriorReview.audit(map,spec,true);
        }
        pass(results,"garden-door","Closed/open body, equipment, optical and acoustic states, plus leaf sweep");

        for (String line : Files.readAllLines(packet.resolve("routes.tsv"))) {
            String[] row = line.split("\t");
            var route = new ArrayList<Vec>();
            for (int i=1; i<row.length; i+=3) {
                route.add(new Vec(Double.parseDouble(row[i]),Double.parseDouble(row[i+1]),Double.parseDouble(row[i+2])));
            }
            var reverse = new ArrayList<>(route);
            Collections.reverse(reverse);
            for (HouseMap map : List.of(before,after)) {
                for (double height : List.of(HunterPosture.STANDING_HEIGHT,HunterPosture.CROUCH_HEIGHT)) {
                    walk(map,route,height,row[0]);
                    walk(map,reverse,height,row[0]+" return");
                }
            }
            pass(results,row[0],"Bidirectional standing and crouched in both revisions");
        }
        workingFaces(before,after);
        pass(results,"real-working-faces","Archive pulls, bedside drawer, wardrobe and table-side reach use actual collision");
        danceFloor(before,after);
        pass(results,"dance-floor","Clear centre floor, sight from both sofa banks, and overhead mount in real collision");

        var views = List.of(
            new View("breakfast",new Vec(39.20,0,45.08),new Vec(36.55,1.0,48.08)),
            new View("ballroom-north",new Vec(47,0,35.60),new Vec(47,1.12,31.10)),
            new View("ballroom-south",new Vec(49,0,46.05),new Vec(47.22,1.10,48.60)),
            new View("ballroom-ceiling",new Vec(49,0,45.70),new Vec(47,5.8,40)),
            new View("guest-bedroom",new Vec(12.82,3.6,28.17),new Vec(9.88,4.48,26.01)),
            new View("staff-bedroom",new Vec(37,3.6,18.55),new Vec(37,4.34,15.56)),
            new View("archive",new Vec(33.5,7.2,16.88),new Vec(30.76,8.13,14.63)),
            new View("archive-desk",new Vec(33.17,7.2,18.44),new Vec(31.1,8.00,19.08)));
        for (HouseMap map : List.of(before,after)) {
            String suffix = map == before ? "before" : "fitted";
            for (View view : views) capture(map,view,output.resolve(view.name()+"-"+suffix+".png"));
        }
        pass(results,"matched-views","Eight room viewpoints use identical exact viewer coordinates and settings");
        Files.write(output.resolve("blackthorn-domestic-checks.tsv"),results);
        System.out.println("BLACKTHORN DOMESTIC " + after.level().revision() + " " + scene.physics().sha256());
    }

    private static void verifyResources(Path packet, boolean packaged) throws Exception {
        for (String name : List.of(STEM+".glb",STEM+".hcs2","source-hashes.tsv")) {
            var url = BlackthornDomesticFurnishingReview.class.getResource(RESOURCE+name);
            require(url != null && (!packaged || url.getProtocol().equals("jar")), "Missing packaged asset " + name);
            try (var input = url.openStream()) {
                require(Arrays.equals(input.readAllBytes(),Files.readAllBytes(packet.resolve(name))), "Changed packet asset " + name);
            }
        }
    }

    private static String sha(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static void walk(HouseMap map,List<Vec> route,double height,String label) {
        Vec start = route.get(0);
        Double support = map.supportNear(start.x(),start.z(),start.y());
        require(support != null,"Missing initial support for " + label + " at " + start);
        Vec feet = new Vec(start.x(),support,start.z());
        for (Vec to : route.subList(1,route.size())) {
            Vec from = feet;
            int steps = Math.max(1,(int)Math.ceil(Math.hypot(to.x()-from.x(),to.z()-from.z())/.045));
            for (int step=1;step<=steps;step++) {
                double t=(double)step/steps;
                double x=from.x()+(to.x()-from.x())*t;
                double z=from.z()+(to.z()-from.z())*t;
                feet=map.resolveMove(feet,x,z,height);
                require(feet!=null && Math.hypot(feet.x()-x,feet.z()-z)<.012 && map.roomAt(feet.x(),feet.y(),feet.z())>=0,
                    "Blocked " + label + " at " + x + ", " + z + " with height " + height);
            }
        }
    }

    private static void workingFaces(HouseMap before, HouseMap after) {
        face(before,after,"breakfast sideboard",new Vec(30.25,.60,48.46),new Vec(30.25,.60,49.45));
        face(before,after,"guest nightstand",new Vec(9.72,4.13,27.82),new Vec(8.85,4.13,27.82));
        face(before,after,"guest wardrobe",new Vec(14.68,4.51,25.56),new Vec(14.68,4.51,24.43));
        for (double x : new double[]{29.35,30.85,32.35}) {
            face(before,after,"estate archive cabinet",new Vec(x,8.30,15.50),new Vec(x,8.30,14.48));
        }
        var hit = after.nativeInvestigation().physics().firstOpticalHit(new Vec(36.16,1.27,47.92),new Vec(36.16,.74,47.92));
        require(hit != null && hit.component().contains("breakfast table"),"Expected supported breakfast worktop");
    }

    private static void face(HouseMap before,HouseMap after,String name,Vec start,Vec target) {
        var a = before.nativeInvestigation().physics().firstOpticalHit(start,target);
        var b = after.nativeInvestigation().physics().firstOpticalHit(start,target);
        require(a==null && b!=null && b.component().contains(name),"Expected actual usable " + name + " face");
    }

    private static void danceFloor(HouseMap before, HouseMap after) {
        for (int x=43;x<=51;x++) for (int z=35;z<=45;z++) {
            require(before.traversable(x,0,z) && after.traversable(x,0,z),"Blocked open dance field at " + x + ", " + z);
        }
        for (Vec seat : List.of(new Vec(44.8,1.20,31.69),new Vec(49.25,1.20,31.69),
                                new Vec(45,1.20,48.38),new Vec(49.55,1.20,48.38))) {
            require(after.clearLineOfSight(seat.x(),seat.y(),seat.z(),47,1.20,40),"Obscured sofa view into the ballroom");
        }
        var ray = after.nativeInvestigation().physics().firstOpticalHit(new Vec(47,5.35,40),new Vec(47,7.05,40));
        require(ray != null && ray.component().contains("ballroom chandelier"),"Missing mounted overhead fixture collision");
    }

    private static void capture(HouseMap map,View view,Path path) throws Exception {
        var feet=view.feet();
        var look=view.target();
        require(map.traversable(feet.x(),feet.y(),feet.z()),"Unsupported camera " + view.name());
        var renderer=new SceneRenderer();
        renderer.setRenderSize(880,580);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.x=feet.x();
        renderer.z=feet.z();
        renderer.eyeHeight=feet.y()+HunterPosture.STANDING_EYE;
        renderer.yaw=Math.atan2(look.x()-feet.x(),look.z()-feet.z());
        renderer.pitch=Math.atan2(look.y()-renderer.eyeHeight,Math.hypot(look.x()-feet.x(),look.z()-feet.z()));
        renderer.environmentLight=1.35;
        renderer.lamp=true;
        renderer.setLampHardware(EquipmentTiers.Tier.III,false);
        renderer.drawNetwork(map,List.of(),-1,0);
        require(Arrays.stream(renderer.pixels()).distinct().count()>100,"Empty camera " + view.name());
        require(ImageIO.write(renderer.image(),"png",path.toFile()),"Missing image encoder");
    }

    private static void pass(List<String> rows,String name,String result) {
        String line=name+"\tPASS "+result;
        rows.add(line);
        System.out.println(line);
    }

    private static void require(boolean condition,String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
