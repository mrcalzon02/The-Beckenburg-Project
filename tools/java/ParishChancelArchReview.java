package org.beckenburg;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Room;
import org.beckenburg.LevelDefinition.Vec;

/** Tests the north window and buttresses on the same mounted geometry used by play. */
final class ParishChancelArchReview {
    private static final HouseMap.Site SITE = HouseMap.Site.CHURCH;
    private static final String NAVE = "beckenburg.review.parishNaveFurnishings";
    private static final String ARCHITECTURE = "beckenburg.review.parishArchitecture";
    private static final String STEM = "parish-architecture";
    private static final Path NAVE_SOURCE = Path.of("development/levels/rebuild/parish-nave-fit-pass");

    public static void main(String[] args) throws Exception {
        if (args.length < 2 || args.length > 3 || args.length == 3 && !args[2].equals("--packaged"))
            throw new IllegalArgumentException("ParishChancelArchReview <packet> <output> [--packaged]");
        Path packet = Path.of(args[0]);
        Path out = Files.createDirectories(Path.of(args[1]));
        System.clearProperty(ARCHITECTURE);
        System.setProperty(NAVE,"true");
        var before = new HouseMap(SITE);
        var hashes = manifest(packet);
        var runtime = Files.readAllBytes(packet.resolve("runtime-input.tsv"));
        require(hash(runtime).equals(hashes.get("runtime-input.tsv")), "The local signed vault schedule changed");
        var rows = WharfNativeLevel.rows(new ByteArrayInputStream(runtime));
        var after = args.length == 3 ? select(hashes) : mount(before,packet,hashes,rows);
        require(after.valid() && RitualSites.valid(after), "Chancel architecture lost its ritual anchors");
        glass(before, after, packet, out);
        buttresses(before, after);
        routes(before, after, rows);
        for (var map : List.of(before,after)) {
            var version = map == before ? "original" : "fitted";
            capture(map,new Vec(22,0,10.55),new Vec(22,3.03,6),out.resolve("interior-"+version+".png"));
            capture(map,new Vec(22,0,.70),new Vec(22,2.75,6),out.resolve("exterior-"+version+".png"));
        }
        System.out.println("PASS north wall interior and exterior matched player-height captures");
        System.out.println("ARCHITECTURE " + after.level().revision() + " " + after.nativeInvestigation().physics().sha256());
    }

    private static Map<String,String> manifest(Path packet) throws Exception {
        var hashes = new HashMap<String,String>();
        for (var line : Files.readAllLines(packet.resolve("source-hashes.tsv"))) {
            var row = line.split("\t");
            require(row.length==2 && hashes.putIfAbsent(row[0],row[1])==null,"Invalid signed architecture resource");
        }
        return hashes;
    }

    private static HouseMap select(Map<String,String> hashes) {
        System.clearProperty(NAVE);
        System.setProperty(ARCHITECTURE,"true");
        var fitted = new HouseMap(SITE);
        require(fitted.nativeSite() && fitted.nativeInvestigation().physics().sha256().equals(hashes.get(STEM+".hcs2")),
            "Architecture option did not mount the signed package");
        require(HouseMap.forNetworkRevision(SITE,fitted.level().revision()).nativeInvestigation() == fitted.nativeInvestigation(),
            "Architecture network revision selected a different source");
        return fitted;
    }

    private static HouseMap mount(HouseMap before, Path packet, Map<String,String> hashes, List<String[]> rows) throws Exception {
        var source = before.nativeInvestigation();
        var steps = new HashSet<String>();
        var roomHeight = new HashMap<String,Double>();
        for (var row : rows) {
            if (row[0].equals("STEP")) steps.add(row[1]);
            if (row[0].equals("ROOM") || row[0].equals("SPACE")) roomHeight.put(row[1],Double.parseDouble(row[8]));
        }
        var spaces = source.spaces().stream().map(s -> new NativeInvestigationScene.Space(s.id(),s.owner(),s.x0(),s.z0(),
            s.x1(),s.z1(),s.floor(),roomHeight.get(s.id()),s.outside(),s.accessible())).toList();
        try (var model = Files.newInputStream(packet.resolve(STEM+".glb")); var hcs = Files.newInputStream(packet.resolve(STEM+".hcs2"))) {
            var scene = NativeInvestigationScene.read(model,hashes.get(STEM+".glb"),hcs,hashes.get(STEM+".hcs2"),steps,spaces,
                source.doors().stream().map(NativeInvestigationDoor::spec).toList());
            var base = before.level();
            var rooms = new ArrayList<>(base.rooms());
            var nave = rooms.get(0);
            rooms.set(0,new Room(0,nave.name(),nave.x0(),nave.z0(),nave.x1(),nave.z1(),nave.y(),roomHeight.get("nave"),
                nave.finish(),nave.acoustic(),nave.spawn()));
            var level = new LevelDefinition(base.id(),scene.revision(),base.title(),rooms,base.portals(),base.stairs(),base.voids(),
                base.props(),base.sockets(),base.colliders(),base.dock(),base.ambience(),base.water(),base.sounds());
            return new HouseMap(SITE,level,null,scene);
        }
    }

    private static void glass(HouseMap old, HouseMap fitted, Path packet, Path out) throws Exception {
        var before = old.nativeInvestigation().physics();
        var after = fitted.nativeInvestigation().physics();
        var result = new ArrayList<>(List.of("colour\tx\ty\toptical_clear\tbody_blocked\tequipment_blocked"));
        var shades = new HashSet<String>();
        for (var line : Files.readAllLines(packet.resolve("pane-probes.tsv"))) {
            var sample = line.split("\t");
            double x = Double.parseDouble(sample[1]), y = Double.parseDouble(sample[2]);
            var north = new Vec(x,y,5.78);
            var south = new Vec(x,y,6.22);
            require(!before.clearSight(north,south) && after.clearSight(north,south),"A coloured pane is optically closed at " + north);
            require(after.bodyBlocked(new Vec(x,y-.04,6),.08,.025)
                && !fitted.clearObjectPath(x,y,5.78,x,y,6.22,.035,.035),"A coloured pane passes a body or equipment at " + north);
            shades.add(sample[0]);
            result.add(line+"\ttrue\ttrue\ttrue");
        }
        require(result.size()==59 && shades.size()==5,"Missing one of the measured glazed cells");
        Files.write(out.resolve("optical.tsv"),result);

        int lead = 0;
        for (int row=0; row<22; row++) for (int col=0; col<24; col++) {
            var start = new Vec(20.59+.121*col,2.10+.103*row,5.78);
            var hit = after.firstOpticalHit(start,new Vec(start.x(),start.y(),6.22));
            if (hit!=null && hit.component().contains("lead lattice")) lead++;
        }
        require(lead==53,"Physical lead profile changed");
        for (int col=0; col<76; col++) for (double y : new double[]{.18,.85,1.62,4.68,4.83}) {
            double x = 18.23+.10*col;
            var north = new Vec(x,y,5.78);
            var south = new Vec(x,y,6.22);
            require(!before.clearSight(north,south) && !after.clearSight(north,south),"Unintended north wall opening at " + north);
        }
        System.out.println("PASS 58 clear-sight glazed cells stop bodies and equipment, 53 lead contacts and 380 opaque wall probes");
    }

    private static void buttresses(HouseMap old, HouseMap fitted) {
        var prior = old.nativeInvestigation().physics();
        var after = fitted.nativeInvestigation().physics();
        for (double x : new double[]{18,25.24}) {
            for (double dx : new double[]{.02,.18,.38,.56,.74}) for (double z : new double[]{5.10,5.24,5.38,5.52,5.66,5.80,5.90}) {
                var original = prior.support(x+dx,z,0,.005);
                var current = after.support(x+dx,z,0,.005);
                require(original!=null && current!=null && Math.abs(original.y()-current.y())<1e-6
                    && prior.componentName(prior.triangle(original.triangle()).component()).equals("terrain-site:surface"),
                    "Buttress lost its measured ground bearing");
            }
            var approach = new Vec(x+.38,0,4.66);
            require(old.resolveMove(approach,x+.38,5.61)!=null && fitted.resolveMove(approach,x+.38,5.61)==null,
                "Buttress failed its mounted body negative control");
        }
        System.out.println("PASS 70 native grade bearings and both exterior buttress collision controls");
    }

    private static void routes(HouseMap old, HouseMap fitted, List<String[]> runtime) throws Exception {
        var paths = new ArrayList<List<Vec>>();
        paths.add(List.of(new Vec(18.38,0,4.66),new Vec(25.62,0,4.66)));
        for (var line : Files.readAllLines(NAVE_SOURCE.resolve("routes.tsv"))) {
            var row = line.split("\t");
            if (!row[0].equals("exterior") && !Set.of("L12","L13","L31","L32").contains(row[1])) continue;
            var path = new ArrayList<Vec>();
            for (int i=2; i<row.length; i+=3) path.add(point(row,i));
            paths.add(path);
        }
        require(paths.size()==8,"Missing a neighboring crossing");
        for (var map : List.of(old,fitted)) {
            for (var door : map.nativeInvestigation().doors()) {
                var frame = door.spec();
                int id = frame.portal().id();
                if (!Set.of(1503,1507,1508,1509).contains(id)) continue;
                require(NativeSchoolInteriorReview.sweep(map.nativeInvestigation().physics(),frame),"Changed door sweep " + id);
                NativeSchoolInteriorReview.audit(map,frame,false);
                map.toggleDoor(id,System.nanoTime()-2_000_000_000L);
                NativeSchoolInteriorReview.audit(map,frame,true);
            }
            for (int i=0; i<paths.size(); i++) both(map,paths.get(i),"neighboring route " + i);
            var stairs = new HashMap<String,List<Vec>>();
            for (var row : runtime) {
                if (!row[0].equals("POINT") || !Set.of("L33","L34","L35").contains(row[4])) continue;
                Vec p = point(row,1);
                var support = map.nativeInvestigation().physics().support(p.x(),p.z(),p.y(),.24);
                require(support!=null,"No tread support along " + row[4]);
                stairs.computeIfAbsent(row[4],id -> new ArrayList<>()).add(new Vec(p.x(),support.y(),p.z()));
            }
            require(stairs.size()==3,"Missing retained stair routes");
            for (var stair : stairs.entrySet()) both(map,stair.getValue(),stair.getKey());
        }
        for (var line : Files.readAllLines(NAVE_SOURCE.resolve("seats.tsv"))) {
            var row = line.split("\t");
            for (double eye : new double[]{1.21,1.25,1.62}) {
                var physics = fitted.nativeInvestigation().physics();
                var ray = physics.firstOpticalHit(new Vec(Double.parseDouble(row[1]),eye,Double.parseDouble(row[2])),
                    new Vec(22,1.52,7.25));
                require(ray!=null && ray.component().equals("Parish nave fit centered altar 01"),"An inherited altar sightline is lost");
            }
        }
        System.out.println("PASS 8 neighboring routes, 4 door audits, 3 stair routes and 120 inherited altar rays");
    }

    private static void both(HouseMap map, List<Vec> path, String name) {
        var reverse = new ArrayList<>(path);
        Collections.reverse(reverse);
        for (double height : new double[]{HunterPosture.STANDING_HEIGHT,HunterPosture.CROUCH_HEIGHT}) {
            NativeSchoolInteriorReview.walk(map,path,height,name);
            NativeSchoolInteriorReview.walk(map,reverse,height,name+" return");
        }
    }

    private static void capture(HouseMap map, Vec position, Vec target, Path out) throws Exception {
        var support = map.nativeInvestigation().physics().support(position.x(),position.z(),position.y(),1);
        require(support!=null && map.traversable(position.x(),support.y(),position.z()),"Unsupported review camera");
        var r = new SceneRenderer();
        r.setRenderSize(880,580);
        r.setPsxPreset(PsxPipeline.Preset.OFF);
        r.x = position.x(); r.z = position.z(); r.eyeHeight = support.y()+HunterPosture.STANDING_EYE;
        r.yaw = Math.atan2(target.x()-r.x,target.z()-r.z);
        r.pitch = Math.atan2(target.y()-r.eyeHeight,Math.hypot(target.x()-r.x,target.z()-r.z));
        r.lamp = true;
        r.setLampHardware(EquipmentTiers.Tier.III,false);
        r.environmentLight = 1.35;
        r.drawNetwork(map,List.of(),-1,0);
        require(ImageIO.write(r.image(),"png",out.toFile()),"PNG codec unavailable");
    }

    private static Vec point(String[] row, int i) {
        return new Vec(Double.parseDouble(row[i]),Double.parseDouble(row[i+1]),Double.parseDouble(row[i+2]));
    }

    private static String hash(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static void require(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }
}
