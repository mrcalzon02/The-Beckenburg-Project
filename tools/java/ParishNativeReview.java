package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.NativeSchoolInteriorReview.Peer;

/** Walks the named St. Brigid Parish review through the real native scene and transport. */
final class ParishNativeReview {
    private static final HouseMap.Site SITE = HouseMap.Site.CHURCH;
    private static final int FRONT_DOOR = 1507;

    public static void main(String[] args) throws Exception {
        if(args.length!=1&&(args.length!=2||!List.of("--devotional","--music-archive","--ordinary").contains(args[1])))
            throw new IllegalArgumentException("ParishNativeReview <output> [--devotional|--music-archive|--ordinary]");
        String mode=args.length==2?args[1]:"";
        Path output = Files.createDirectories(Path.of(args[0]));
        var report = new ArrayList<>(List.of("check\tresult"));
        System.clearProperty(ParishNativeLevel.REVIEW_PROPERTY);
        System.clearProperty(ParishNativeLevel.DEVOTIONAL_PROPERTY);
        System.clearProperty(ParishNativeLevel.MUSIC_ARCHIVE_PROPERTY);
        System.setProperty(ParishNativeLevel.LEGACY_PROPERTY, "true");
        var legacy = new HouseMap(SITE);
        require(legacy.valid() && !legacy.nativeSite(), "Explicit legacy Parish source unavailable");
        System.clearProperty(ParishNativeLevel.LEGACY_PROPERTY);
        String home = System.getProperty("user.home");
        try {
            System.setProperty("user.home", Files.createDirectories(output.resolve("saved-parish-home")).toString());
            new LevelAuthoringSession(SITE).save();
            var saved = new HouseMap(SITE);
            require(!saved.nativeSite() && saved.level().rooms().equals(legacy.level().rooms()),
                "A saved legacy Parish must keep its original coordinate authority");
            System.setProperty(ParishNativeLevel.REVIEW_PROPERTY, "true");
            require(new HouseMap(SITE).level().equals(saved.level()),
                "The named measured Parish must also preserve a saved legacy scene");
        } finally {
            System.clearProperty(ParishNativeLevel.REVIEW_PROPERTY);
            System.setProperty("user.home", home);
        }
        pass(report, "legacy_dispatch", "Ordinary and named play preserve saved legacy Parish scenes. The explicit legacy selector remains usable.");

        if(mode.isEmpty())System.setProperty(ParishNativeLevel.REVIEW_PROPERTY,"true");
        if(mode.equals("--devotional"))System.setProperty(ParishNativeLevel.DEVOTIONAL_PROPERTY,"true");
        if(mode.equals("--music-archive"))System.setProperty(ParishNativeLevel.MUSIC_ARCHIVE_PROPERTY,"true");
        var map = new HouseMap(SITE);
        require(map.nativeSite() && map.valid() && RitualSites.valid(map), "Invalid measured Parish revision");
        if(mode.equals("--music-archive") || mode.equals("--ordinary")) {
            require(map.level().revision().equals("b334b7383204d24e097ab9d12d33153aeecd81c8a197a7cf232463bf5fbc60ac-83e48f50d0b9c1e9"),
                "The normal Parish selector missed the signed music archive");
        }
        report.add("named_revision\t" + map.level().revision());
        report.add("collision_sha256\t" + map.nativeInvestigation().physics().sha256());
        pass(report, "rite_installations", "Banishment, cleansing and absolution have supported, distinct room anchors");
        inspect(map, report, output);
        replay(map, report, output);
        Files.write(output.resolve("case.tsv"), report);
    }

    private static void inspect(HouseMap map, List<String> report, Path output) throws Exception {
        var scene = map.nativeInvestigation();
        require(scene.spaces().size() == 33 && scene.doors().size() == 10, "Measured Parish spaces or doors missing");
        for (var room : map.level().rooms()) {
            var p = room.spawn();
            require(owner(map, p) == room.id() && map.traversable(p.x(), p.y(), p.z()),
                "Unsupported or misowned Parish spawn " + room.id() + " at " + p);
        }
        for (var door : scene.doors()) {
            var frame = door.spec();
            require(NativeSchoolInteriorReview.sweep(scene.physics(), frame), "Blocked leaf sweep " + frame.frameId());
            NativeSchoolInteriorReview.audit(map, frame, false);
            map.toggleDoor(frame.portal().id(), System.nanoTime() - 2_000_000_000L);
            NativeSchoolInteriorReview.audit(map, frame, true);
            map.toggleDoor(frame.portal().id(), System.nanoTime() - 2_000_000_000L);
        }
        pass(report, "fitted_thresholds", "All ten door assemblies and 15 spawns passed physical, optical and acoustic tests");

        var walls = List.of(
            new VaultFace(new Vec(13, -3, 26.6), new Vec(13, -3, 25.4)),
            new VaultFace(new Vec(22.6, -3, 20), new Vec(21.4, -3, 20)),
            new VaultFace(new Vec(25.4, -3, 20), new Vec(26.6, -3, 20)),
            new VaultFace(new Vec(24, -3, 12.6), new Vec(24, -3, 11.4)));
        for (var face : walls) {
            var from = face.aisle();
            var sealed = face.vault();
            require(owner(map, from) == 11 && owner(map, sealed) == -1
                    && map.traversable(from.x(), from.y(), from.z())
                    && map.resolveMove(from, sealed.x(), sealed.z()) == null,
                "Vault barrier lost body containment or sealed ownership at " + sealed);
            var a = new Vec(from.x(), from.y() + 1.3, from.z());
            var b = new Vec(sealed.x(), sealed.y() + 1.3, sealed.z());
            require(!scene.physics().clearSight(a, b)
                    && !map.clearObjectPath(a.x(), a.y(), a.z(), b.x(), b.y(), b.z(), .035, .035),
                "Vault barrier lost native optical or object containment at " + sealed);
        }
        pass(report, "vaults", "Four retained burial vaults are physically sealed and excluded from investigation ownership");

        try (var manifest = ParishNativeReview.class.getResourceAsStream("/org/beckenburg/sites/church/runtime-input.tsv")) {
            require(manifest != null, "Parish route guides missing from package");
            var rows = WharfNativeLevel.rows(manifest);
            var cargo = map.van().world(0, VanStaging.FRONT + .45);
            var arrival = new ArrayList<>(List.of(new Vec(cargo.x(), map.van().floorY(), cargo.z())));
            arrival.addAll(route(rows, "arrival"));
            arrival.add(map.spawn(1));
            map.toggleDoor(FRONT_DOOR, System.nanoTime() - 2_000_000_000L);
            bothWays(map, arrival, "arrival");
            map.toggleDoor(FRONT_DOOR, System.nanoTime() - 2_000_000_000L);
            for (var stair : List.of("L33", "L34", "L35")) {
                // Dimensional guide points at stair mouths use the storey datum.
                // Check the actual signed tread beneath each point before walking it.
                var measured = new ArrayList<Vec>();
                for (var p : route(rows, stair)) {
                    var support = scene.physics().support(p.x(), p.z(), p.y(), .24);
                    require(support != null, "No signed tread or landing at " + stair + " " + p);
                    measured.add(new Vec(p.x(), support.y(), p.z()));
                }
                bothWays(map, measured, stair);
            }
        }
        pass(report, "native_routes", "Rotated van approach, choir, tower and crypt routes passed both directions and postures");

        var renderer = new SceneRenderer();
        renderer.x = 22;
        renderer.z = 47;
        renderer.eyeHeight = HunterPosture.STANDING_EYE;
        renderer.yaw = Math.PI;
        renderer.pitch = .04;
        renderer.environmentLight = 1;
        renderer.lamp = true;
        require(map.traversable(renderer.x, map.groundHeight(renderer.x, renderer.z, 13), renderer.z),
            "Unsupported software arrival camera");
        renderer.drawNetwork(map, List.of(), -1, 0);
        require(java.util.Arrays.stream(renderer.pixels()).distinct().count() > 20, "Empty Parish arrival render");
        require(ImageIO.write(renderer.image(), "png", output.resolve("parish-native-arrival.png").toFile()),
            "Could not preserve the native Parish image");
        pass(report, "arrival_capture", "Software viewport rendered the measured arrival with inspection lighting");
    }

    private static void replay(HouseMap named, List<String> report, Path output) throws Exception {
        try (var solo = new LocalInvestigation(new ProfileStore(output.resolve("solo-profile.properties")),
                SiteCatalog.Location.CHURCH, CharacterVisuals.Hunter.OBSERVER, MissionWeather.Mode.FIXED,
                EvidenceSignals.Weather.CLEAR, 1, null, 0)) {
            var host = (LanHost) NativeSchoolInteriorReview.field(solo, "host");
            var started = (HouseMap) NativeSchoolInteriorReview.field(host, "map");
            require(solo.running() && started.level().revision().equals(named.level().revision()),
                "Normal Solo picker missed the named Parish revision");
        }
        pass(report, "solo_dispatch", "Normal Solo starts on the measured Parish revision");

        var replica = HouseMap.forNetworkRevision(SITE, named.level().revision());
        try (var host = new LanHost("127.0.0.1", 0, GhostIdentity.Type.SPIRIT,
                CustomContract.standard(2), false, false, SITE);
             var scout = new Peer(host, false, "Parish investigator");
             var witness = new Peer(host, false, "Parish witness");
             var ghost = new Peer(host, true, "Parish Spirit")) {
            var map = (HouseMap) NativeSchoolInteriorReview.field(host, "map");
            require(map.nativeInvestigation() == named.nativeInvestigation(), "LAN host mounted a different scene");
            for (var peer : List.of(scout, witness, ghost)) {
                peer.awaitExact("SITE|" + SITE + "|" + named.level().revision());
                peer.client.ready();
            }
            scout.awaitExact("LOBBY|2|HUMAN|3|WAITING");
            scout.client.start();
            scout.await("INFO|mission started");
            scout.client.view3D();
            scout.awaitExact("ACCEPT|VIEW3D");
            var feet = NativeSchoolInteriorReview.body(scout.await("BODY|0|"));
            require(owner(map, feet) == 14, "Parish investigator did not begin inside the rotated van");
            for (int i = 0; i < 9; i++) feet = NativeSchoolInteriorReview.step(scout, 0, -100, 0);
            require(owner(map, feet) == 13, "Parish investigator did not reach the arrival ramp " + feet);
            feet = NorthwatchDoorRuntime.walk(scout, feet, new Vec(18.372, 0, 51),
                new Vec(19.5, 0, 47), new Vec(22, 0, 45));
            feet = NorthwatchDoorRuntime.open(map, replica, map.nativeInvestigation(), scout, witness, feet, FRONT_DOOR);
            feet = NorthwatchDoorRuntime.walk(scout, feet, map.spawn(1), map.spawn(0));
            require(owner(map, feet) == 0, "Live Parish route missed the nave " + feet);
            scout.client.scan(LanCase.Tool.EMF);
            scout.await("ACCEPT|SCAN|READING EMF in 0");
            var reading = witness.awaitMatching(frame -> frame.startsWith("CASEFILE|") && frame.contains("|EMF|"),
                "Parish witness's actual EMF observation", 5000);
            require(LanEvidenceJournal.Entry.decode(reading).finding() == LanEvidenceJournal.Finding.OBSERVED,
                "Witness missed the host's nave observation");
            var cover=map.level().socket("hide",3);
            if(LevelClosets.confessional(cover)){
                var walker=new LiveWalker(scout);
                feet=walker.walk(feet,List.of(new Vec(22,0,19),new Vec(19.2,0,22),new Vec(18,0,22)));
                var approach=ParishDevotionalReview.APPROACH;
                feet=walker.walk(feet,approach.subList(0,approach.size()-1));
                scout.client.hide();
                scout.awaitExact("REJECT|no hiding place within reach");
                var entrance=approach.get(approach.size()-1);
                var tucked=LevelClosets.world(cover,0,0,0);
                for(boolean crouched:List.of(false,true)){
                    if(crouched){
                        scout.client.crouch(true);
                        scout.await("POSTURE|0|1|");
                    }
                    feet=walker.walk(feet,List.of(entrance,tucked));
                    require(LanGhostSpatial.hidingPocketAt(map,3,feet.x(),feet.y(),feet.z()),
                        "TCP hunter missed the concealed pocket "+feet);
                    scout.client.hide();
                    scout.awaitExact("HIDING|1");
                    scout.client.hide();
                    scout.awaitExact("HIDING|0");
                    feet=walker.walk(feet,List.of(entrance,approach.get(approach.size()-2)));
                }
                pass(report,"lan_confessional","Host rejected cover in the aisle and accepted hiding and emergence in the booth in both postures");
            }
        }
        pass(report, "lan_arrival", "Three TCP peers shared the revision, operated the vestibule door and observed nave EMF");
    }

    private static final class LiveWalker {
        private final Peer scout;
        private int heading=180;
        private LiveWalker(Peer scout){this.scout=scout;}

        private Vec walk(Vec at,List<Vec> points)throws Exception{
            for(var target:points){
                for(int i=0;i<100;i++){
                    double dx=target.x()-at.x(),dz=target.z()-at.z(),distance=Math.hypot(dx,dz);
                    if(distance<.05)break;
                    double gain=100/distance;
                    Thread.sleep(21);
                    scout.client.moveInput((int)Math.round(dx*gain),(int)Math.round(dz*gain),false);
                    // The new heading identifies the body broadcast after this input was consumed.
                    int marker=heading=(heading+1)%360;
                    scout.client.turn(marker);
                    var response=scout.awaitMatching(row->row.startsWith("BODY|0|")
                        &&Integer.parseInt(LanProtocol.parts(row).get(5))==marker,"body after input",1000);
                    at=NativeSchoolInteriorReview.body(response);
                }
                require(Math.hypot(target.x()-at.x(),target.z()-at.z())<.05,
                    "TCP confessional approach stopped at "+at+" toward "+target);
            }
            scout.client.moveInput(0,0,false);
            return at;
        }
    }

    private record VaultFace(Vec aisle, Vec vault) {}

    private static List<Vec> route(List<String[]> rows, String name) {
        return rows.stream().filter(row -> row[0].equals("POINT") && row[4].equals(name))
            .map(row -> new Vec(Double.parseDouble(row[1]), Double.parseDouble(row[2]), Double.parseDouble(row[3]))).toList();
    }

    private static void bothWays(HouseMap map, List<Vec> route, String name) {
        require(route.size() > 1, "Missing native Parish route " + name);
        var reverse = new ArrayList<>(route);
        Collections.reverse(reverse);
        for (double height : new double[]{HunterPosture.STANDING_HEIGHT, HunterPosture.CROUCH_HEIGHT}) {
            NativeSchoolInteriorReview.walk(map, route, height, name);
            NativeSchoolInteriorReview.walk(map, reverse, height, name + " return");
        }
    }

    private static int owner(HouseMap map, Vec p) { return map.roomAt(p.x(), p.y(), p.z()); }

    private static void pass(List<String> report, String key, String detail) {
        String line = key + "\tPASS " + detail;
        report.add(line);
        System.out.println(line);
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
