package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Room;
import org.beckenburg.LevelDefinition.Vec;

/** Checks the closed chancel vault and retained apertures using the actual native renderer and queries. */
final class ParishChancelVaultReview {
    private static final HouseMap.Site SITE = HouseMap.Site.CHURCH;
    private static final String ARCHITECTURE = "beckenburg.review.parishArchitecture";
    private static final String DETAIL = "beckenburg.review.parishDetail";
    private static final String ALTAR = "Parish nave fit centered altar 01";
    private static final Path ARCHITECTURE_SOURCE = Path.of("development/levels/rebuild/parish-architecture-pass");
    private static final Path NAVE_SOURCE = Path.of("development/levels/rebuild/parish-nave-fit-pass");

    public static void main(String[] args) throws Exception {
        boolean packaged = args.length == 3 && args[2].equals("--packaged");
        if (args.length != 2 && !packaged)
            throw new IllegalArgumentException("ParishChancelVaultReview <packet> <output> [--packaged]");
        var packet = Path.of(args[0]);
        var out = Files.createDirectories(Path.of(args[1]));
        System.setProperty(ARCHITECTURE,"true");
        System.clearProperty(DETAIL);
        var original = new HouseMap(SITE);
        var hashes = signedFiles(packet);
        String model = hashes.keySet().stream().filter(name -> name.endsWith(".glb")).findFirst().orElseThrow();
        String collision = model.substring(0,model.length()-4)+".hcs2";
        var fitted = packaged ? packaged(hashes.get(collision)) : mount(original,packet,hashes,model,collision);
        require(fitted.valid() && RitualSites.valid(fitted) && fitted.level().portals().equals(original.level().portals()),
            "The chancel vault changed map validity, doors or ritual ownership");
        var previous = original.nativeInvestigation().physics();
        var current = fitted.nativeInvestigation().physics();
        require(original.level().room(4).height() == 5 && fitted.level().room(4).height() == 6.84
            && original.nativeInvestigation().spaces().stream().filter(space -> !space.accessible()).count()
                == fitted.nativeInvestigation().spaces().stream().filter(space -> !space.accessible()).count(),
            "Unexpected room ownership or changed sealed area count");
        volume(previous,current);
        apertures(previous,current,fitted);
        for (String variant : List.of("original","fitted")) {
            var map = variant.equals("original") ? original : fitted;
            capture(map,new Vec(22,0,10.55),new Vec(22,4.10,6),out.resolve("chancel-north-"+variant+".png"));
            capture(map,new Vec(22,0,14.18),new Vec(22,3.65,8.60),out.resolve("chancel-arch-"+variant+".png"));
            capture(map,new Vec(19.05,0,10.48),new Vec(23.5,5.10,8.41),out.resolve("chancel-ribs-"+variant+".png"));
        }
        System.out.println("PASS three matched supported player camera pairs");
        System.out.println("CHANCEL VAULT "+fitted.level().revision()+" "+current.sha256());
    }

    private static Map<String,String> signedFiles(Path packet) throws Exception {
        var hashes = new HashMap<String,String>();
        for (var line : Files.readAllLines(packet.resolve("source-hashes.tsv"))) {
            var row = line.split("\t");
            require(row.length == 2 && hashes.putIfAbsent(row[0],row[1]) == null,"Invalid chancel source hashes");
        }
        byte[] runtime = Files.readAllBytes(packet.resolve("runtime-input.tsv"));
        String signature = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(runtime));
        require(signature.equals(hashes.get("runtime-input.tsv")),"The signed chancel layout changed");
        return hashes;
    }

    private static HouseMap packaged(String hash) {
        System.setProperty(DETAIL,"true");
        var map = new HouseMap(SITE);
        require(map.nativeSite() && map.nativeInvestigation().physics().sha256().equals(hash),"The packaged chancel source changed");
        require(HouseMap.forNetworkRevision(SITE,map.level().revision()).nativeInvestigation() == map.nativeInvestigation(),
            "The network revision selected a different chancel packet");
        return map;
    }

    private static HouseMap mount(HouseMap before, Path packet, Map<String,String> hashes, String mesh, String collision) throws Exception {
        var source = before.nativeInvestigation();
        var steps = new HashSet<String>();
        double height = 0;
        try (var layout = Files.newInputStream(packet.resolve("runtime-input.tsv"))) {
            for (var row : WharfNativeLevel.rows(layout)) {
                if (row[0].equals("STEP")) steps.add(row[1]);
                if (row[0].equals("ROOM") && row[1].equals("chancel")) height = Double.parseDouble(row[8]);
            }
        }
        final double chancelHeight = height;
        require(chancelHeight == 6.84,"Missing measured chancel height");
        var spaces = source.spaces().stream().map(s -> s.id().equals("chancel")
            ? new NativeInvestigationScene.Space(s.id(),s.owner(),s.x0(),s.z0(),s.x1(),s.z1(),s.floor(),
                chancelHeight,s.outside(),s.accessible()) : s).toList();
        try (var model = Files.newInputStream(packet.resolve(mesh)); var hcs = Files.newInputStream(packet.resolve(collision))) {
            var scene = NativeInvestigationScene.read(model,hashes.get(mesh),hcs,hashes.get(collision),steps,spaces,
                source.doors().stream().map(NativeInvestigationDoor::spec).toList());
            var base = before.level();
            var rooms = new ArrayList<>(base.rooms());
            var prior = rooms.get(4);
            rooms.set(4,new Room(4,prior.name(),prior.x0(),prior.z0(),prior.x1(),prior.z1(),prior.y(),chancelHeight,
                prior.finish(),prior.acoustic(),prior.spawn()));
            var level = new LevelDefinition(base.id(),scene.revision(),base.title(),rooms,base.portals(),base.stairs(),base.voids(),
                base.props(),base.sockets(),base.colliders(),base.dock(),base.ambience(),base.water(),base.sounds());
            return new HouseMap(SITE,level,null,scene);
        }
    }

    private static void volume(AuthoredSitePhysics previous, AuthoredSitePhysics current) {
        int web = 0;
        for (double x : new double[]{18.4,19.10,20.2,22,23.4,24.90,25.60}) {
            for (double z : new double[]{6.35,6.80,7.40,8.20,9,9.80,10.60,11.20,11.65}) {
                var from = new Vec(x,4.40,z);
                var to = new Vec(x,7.40,z);
                var prior = previous.firstOpticalHit(from,to);
                var fitted = current.firstOpticalHit(from,to);
                require(prior!=null && prior.component().endsWith("Ceiling cap chancel"),"Expected the original flat cap");
                require(fitted!=null && (fitted.component().contains("vault web") || fitted.component().contains("transverse rib")),
                    "The new web did not close the upward ray "+from+" "+fitted);
                require(!current.clearSight(from,to),"Vertical shadow leaked through the chancel web");
                web++;
            }
        }
        var below = new Vec(22,4.28,9);
        var above = new Vec(22,6.50,9);
        require(!previous.clearSight(below,above) && current.clearSight(below,above),"The former cap still clips the raised volume");
        int seams = 0;
        for (double x : new double[]{18.8,20.7,22.35,24.2,25.25}) {
            for (double y : new double[]{4.78,4.92,5.12,5.32}) {
                require(!current.clearSight(new Vec(x,y,7.15),new Vec(x,y,5.72)),"North wall or eave seam leaks "+x+" "+y);
                require(!current.clearSight(new Vec(x,y,10.85),new Vec(x,y,12.72)),"South wall or eave seam leaks "+x+" "+y);
                seams += 2;
            }
        }
        for (double z : new double[]{7.30,8.0,8.82,9.7,10.7}) {
            for (double y : new double[]{4.82,4.93,5.33,5.60}) {
                require(!current.clearSight(new Vec(19,y,z),new Vec(17.78,y,z)),"West gable seam leaks "+z+" "+y);
                require(!current.clearSight(new Vec(25,y,z),new Vec(26.25,y,z)),"East gable seam leaks "+z+" "+y);
                seams += 2;
            }
        }
        System.out.printf("PASS %d overhead closures, gained crown volume, %d eave, wall and gable seam rays%n",web,seams);
    }

    private static void apertures(AuthoredSitePhysics previous, AuthoredSitePhysics current, HouseMap fitted) throws Exception {
        int panes = 0;
        int diagonals = 0;
        for (var line : Files.readAllLines(ARCHITECTURE_SOURCE.resolve("pane-probes.tsv"))) {
            var row = line.split("\t");
            double x = Double.parseDouble(row[1]), y = Double.parseDouble(row[2]);
            var north = new Vec(x,y,5.78);
            var south = new Vec(x,y,6.22);
            require(previous.clearSight(north,south) && current.clearSight(north,south),"A retained pane lost its optical opening "+north);
            require(current.bodyBlocked(new Vec(x,y-.04,6),.08,.025)
                && !fitted.clearObjectPath(x,y,5.78,x,y,6.22,.035,.035),"A retained pane passes bodies or equipment "+north);
            var receiver = new Vec(22,1.75,10.22);
            boolean prior = previous.clearSight(north,receiver);
            require(current.clearSight(north,receiver)==prior,"A new vault part changed the pane-to-chancel light path "+north);
            if (prior) diagonals++;
            panes++;
        }
        require(panes == 58 && diagonals > 20,"Missing real pane probe coverage");
        require(current.clearSight(new Vec(22,4.48,12.35),new Vec(22,4.48,11.65))
            && !current.clearSight(new Vec(22,4.63,12.35),new Vec(22,4.63,11.65)),"The pointed south arch profile changed");
        int altars = 0;
        for (var line : Files.readAllLines(NAVE_SOURCE.resolve("seats.tsv"))) {
            var row = line.split("\t");
            for (double eye : new double[]{1.21,1.25,1.62}) {
                var ray = current.firstOpticalHit(new Vec(Double.parseDouble(row[1]),eye,Double.parseDouble(row[2])),
                    new Vec(22,1.52,7.25));
                require(ray!=null && ray.component().equals(ALTAR),"A seat lost its retained altar sightline");
                altars++;
            }
        }
        System.out.printf("PASS %d panes, %d clear diagonal daylight paths, pointed arch bounds and %d altar sightlines%n",panes,diagonals,altars);
    }

    private static void capture(HouseMap map, Vec camera, Vec target, Path out) throws Exception {
        var support = map.nativeInvestigation().physics().support(camera.x(),camera.z(),camera.y(),1);
        require(support!=null && map.traversable(camera.x(),support.y(),camera.z()),"Unsupported chancel camera "+camera);
        var renderer = new SceneRenderer();
        renderer.setRenderSize(880,580);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.x = camera.x();
        renderer.z = camera.z();
        renderer.eyeHeight = support.y()+HunterPosture.STANDING_EYE;
        renderer.yaw = Math.atan2(target.x()-renderer.x,target.z()-renderer.z);
        renderer.pitch = Math.atan2(target.y()-renderer.eyeHeight,Math.hypot(target.x()-renderer.x,target.z()-renderer.z));
        renderer.lamp = true;
        renderer.setLampHardware(EquipmentTiers.Tier.III,false);
        renderer.environmentLight = 1.35;
        renderer.drawNetwork(map,List.of(),-1,0);
        require(ImageIO.write(renderer.image(),"png",out.toFile()),"PNG codec unavailable");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
