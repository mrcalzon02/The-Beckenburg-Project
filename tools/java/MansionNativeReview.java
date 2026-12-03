package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.NativeSchoolInteriorReview.Peer;

/** Runs the ordinary Blackthorn launch path on the exact measured export. */
final class MansionNativeReview {
    private static final HouseMap.Site SITE = HouseMap.Site.MANSION;
    private static final int FOYER = 1606, GREAT_STAIR = 1600;

    public static void main(String[] args) throws Exception {
        boolean finishes = args.length == 2 && args[1].equals("--finishes");
        boolean domestic = finishes || args.length == 2 && args[1].equals("--domestic");
        if (args.length != 1 && !domestic) {
            throw new IllegalArgumentException("MansionNativeReview <output> [--domestic|--finishes]");
        }
        Path output = Path.of(args[0]);
        var report = new ArrayList<>(List.of("check\tresult"));
        legacy(output, report);
        if (domestic) System.setProperty(MansionNativeLevel.DOMESTIC_PROPERTY, "true");
        if (finishes) System.setProperty(MansionNativeLevel.FINISH_PROPERTY, "true");
        var map = new HouseMap(SITE);
        require(map.nativeSite() && map.valid() && RitualSites.valid(map), "Invalid measured Blackthorn mission");
        var scene = map.nativeInvestigation();
        report.add("named_revision\t" + map.level().revision());
        report.add("collision_sha256\t" + scene.physics().sha256());
        require(scene.spaces().size() == 50 && scene.spaces().stream().filter(NativeInvestigationScene.Space::accessible).count() == 39,
            "The measured volume and search-program counts changed");
        for (var room : map.level().rooms()) {
            var p = room.spawn();
            require(owner(map, p) == room.id() && map.traversable(p.x(), p.y(), p.z()),
                "Unsupported or misowned Blackthorn spawn " + room.id() + " at " + p);
        }
        require(scene.doors().size() == 11, "Blackthorn fitted door inventory changed");
        for (var door : scene.doors()) {
            var spec = door.spec();
            require(NativeSchoolInteriorReview.sweep(scene.physics(), spec), "Blocked swing " + spec.frameId());
            NativeSchoolInteriorReview.audit(map, spec, false);
            map.toggleDoor(spec.portal().id(), settled());
            NativeSchoolInteriorReview.audit(map, spec, true);
            map.toggleDoor(spec.portal().id(), settled());
        }
        pass(report, "fixtures", "15 supported owner spawns, three rites and all 11 fitted thresholds passed");
        try (var source = MansionNativeReview.class.getResourceAsStream("/org/beckenburg/sites/mansion/runtime-input.tsv")) {
            var rows = WharfNativeLevel.rows(source);
            context(map, rows, output, report);
            routes(map, rows, report);
        }
        capture(map, output);
        replay(map, output, report, domestic);
        Files.writeString(output.resolve("case.tsv"), String.join("\n", report) + "\n");
    }

    private static void legacy(Path output, List<String> report) throws Exception {
        System.clearProperty(MansionNativeLevel.REVIEW_PROPERTY);
        System.clearProperty(MansionNativeLevel.DOMESTIC_PROPERTY);
        System.clearProperty(MansionNativeLevel.FINISH_PROPERTY);
        var stock = new HouseMap(SITE);
        require(stock.valid() && !stock.nativeSite(), "The ordinary default Manor did not use legacy geometry");
        System.setProperty(MansionNativeLevel.REVIEW_PROPERTY, "true");
        String normal = System.getProperty("user.home");
        try {
            System.setProperty("user.home", Files.createDirectories(output.resolve("saved-mansion-home")).toString());
            new LevelAuthoringSession(SITE).save();
            var oldScene = new HouseMap(SITE);
            require(!oldScene.nativeSite() && oldScene.level().rooms().equals(stock.level().rooms()),
                "A saved legacy Manor changed coordinate systems");
        } finally {
            System.setProperty("user.home", normal);
        }
        pass(report, "legacy_dispatch", "Default and saved legacy Manor keep their coordinate systems");
    }

    private static void routes(HouseMap map, List<String[]> rows, List<String> report) {
        var cargo = map.van().world(0, VanStaging.FRONT + .45);
        var approach = new ArrayList<>(List.of(new Vec(cargo.x(), map.van().floorY(), cargo.z())));
        approach.addAll(route(rows, "arrival"));
        approach.add(map.spawn(0));
        map.toggleDoor(FOYER, settled());
        bothWays(map, approach, "rotated van to foyer");
        map.toggleDoor(FOYER, settled());
        for (String name : List.of("L58", "L59", "L60", "L61")) {
            var measured = route(rows, name).stream().map(point -> {
                var support = map.nativeInvestigation().physics().support(point.x(), point.z(), point.y(), .24);
                require(support != null, "No actual tread or landing for " + name + " at " + point);
                return new Vec(point.x(), support.y(), point.z());
            }).toList();
            bothWays(map, measured, name);
        }
        pass(report, "routes", "Cargo to foyer, great stair and three service flights pass in both directions and postures");
    }

    private static void context(HouseMap map, List<String[]> input, Path output, List<String> report) throws Exception {
        var rows = new ArrayList<>(List.of("link\tcenter\tminus_room\tplus_room\tbody_pass\tsight_pass\tobject_pass"));
        int incomplete = 0;
        for (var row : input) {
            if (!row[0].equals("POINT") || !row[4].equals("context")) continue;
            var p = point(row);
            double dx = row[6].equals("z") ? 0 : .65;
            double dz = row[6].equals("z") ? .65 : 0;
            var a = new Vec(p.x() - dx, p.y(), p.z() - dz);
            var b = new Vec(p.x() + dx, p.y(), p.z() + dz);
            boolean body = crosses(map, a, b) || crosses(map, b, a);
            boolean sight = map.clearLineOfSight(a.x(), a.y() + 1.3, a.z(), b.x(), b.y() + 1.3, b.z());
            boolean object = map.clearObjectPath(a.x(), a.y() + 1.3, a.z(), b.x(), b.y() + 1.3, b.z(), .035, .035);
            if (body || sight || object) incomplete++;
            rows.add(row[5] + "\t" + p.x() + "," + p.y() + "," + p.z() + "\t"
                + owner(map, a) + "\t" + owner(map, b) + "\t" + body + "\t" + sight + "\t" + object);
        }
        require(rows.size() == 11, "Measured Blackthorn context boundary inventory changed");
        Files.writeString(output.resolve("context-routes.tsv"), String.join("\n", rows) + "\n");
        report.add("context_physical_seals\t" + (incomplete == 0 ? "PASS" : "OPEN") + " " + incomplete
            + " of 10 planned thresholds permit body, sight or object transit in the exact measured export");
    }

    private static boolean crosses(HouseMap map, Vec a, Vec b) {
        if (!map.traversable(a.x(), a.y(), a.z())) return false;
        var at = a;
        for (int i = 1; i <= 16; i++) {
            double f = i / 16.0;
            at = map.resolveMove(at, a.x() + (b.x() - a.x()) * f, a.z() + (b.z() - a.z()) * f);
            if (at == null) return false;
        }
        return Math.abs(at.x() - b.x()) < .02 && Math.abs(at.y() - b.y()) < .05 && Math.abs(at.z() - b.z()) < .02;
    }

    private static void capture(HouseMap map, Path output) throws Exception {
        var renderer = new SceneRenderer();
        renderer.setRenderSize(640, 400);
        renderer.setLampHardware(EquipmentTiers.Tier.III, false);
        renderer.x = 22;
        renderer.z = 54;
        renderer.eyeHeight = HunterPosture.STANDING_EYE;
        renderer.yaw = Math.PI;
        require(map.traversable(renderer.x, 0, renderer.z), "Camera is outside the measured forecourt");
        renderer.drawNetwork(map, List.of(), -1, 0);
        require(ImageIO.write(renderer.image(), "png", output.resolve("blackthorn-native-arrival.png").toFile()),
            "Cannot write actual Blackthorn forecourt render");
    }

    private static void replay(HouseMap named, Path output, List<String> report, boolean domestic) throws Exception {
        try (var solo = new LocalInvestigation(new ProfileStore(output.resolve("solo-profile.properties")),
                SiteCatalog.Location.MANSION, CharacterVisuals.Hunter.OBSERVER, MissionWeather.Mode.FIXED,
                EvidenceSignals.Weather.CLEAR, 1, null, 0)) {
            var host = (LanHost) NativeSchoolInteriorReview.field(solo, "host");
            var map = (HouseMap) NativeSchoolInteriorReview.field(host, "map");
            require(solo.running() && map.level().revision().equals(named.level().revision()),
                "Ordinary Solo did not open the measured Manor revision");
        }
        pass(report, "solo_dispatch", "Ordinary Solo selection starts on the measured Manor");
        var replica = HouseMap.forNetworkRevision(SITE, named.level().revision());
        var type = domestic ? GhostIdentity.Type.WRAITH : GhostIdentity.Type.SPIRIT;
        var contract = domestic
            ? new CustomContract(2,100,150,100,100,100,100,100,CustomContract.Sprint.LIMITED,100,true,true)
            : CustomContract.standard(2);
        try (var host = new LanHost("127.0.0.1", 0, type, contract, false, false, SITE);
             var scout = new Peer(host, false, "Blackthorn investigator");
             var witness = new Peer(host, false, "Blackthorn witness");
             var ghost = new Peer(host, true, "Blackthorn Spirit")) {
            var map = (HouseMap) NativeSchoolInteriorReview.field(host, "map");
            require(map.nativeInvestigation() == named.nativeInvestigation(), "LAN selected different geometry");
            for (var peer : List.of(scout, witness, ghost)) {
                peer.awaitExact("SITE|" + SITE + "|" + named.level().revision());
                peer.client.ready();
            }
            scout.awaitExact("LOBBY|2|HUMAN|3|WAITING");
            scout.client.start();
            scout.await("INFO|mission started");
            scout.client.view3D();
            scout.awaitExact("ACCEPT|VIEW3D");
            var at = NativeSchoolInteriorReview.body(scout.await("BODY|0|"));
            require(owner(map, at) == 14, "The live case did not start inside the rotated van");
            for (int i = 0; i < 9; i++) at = NativeSchoolInteriorReview.step(scout, 0, -100, 0);
            require(owner(map, at) == 13, "The rotated van ramp did not reach the authored apron at " + at);
            at = NorthwatchDoorRuntime.walk(scout, at, new Vec(24.372, 0, 71), new Vec(23.8, 0, 66),
                new Vec(24, 0, 58.6), new Vec(22, 0, 54));
            at = NorthwatchDoorRuntime.open(map, replica, map.nativeInvestigation(), scout, witness, at, FOYER);
            at = NorthwatchDoorRuntime.walk(scout, at, map.spawn(0), new Vec(22, 0, 42.9), new Vec(24, 0, 40));
            if (domestic) {
                settleDomestic(host, scout, witness, ghost, map, at, type, report);
                return;
            }
            at = NorthwatchDoorRuntime.open(map, replica, map.nativeInvestigation(), scout, witness, at, GREAT_STAIR);
            at = NorthwatchDoorRuntime.walk(scout, at, new Vec(23.5, 0, 32.5));
            require("grand-stair".equals(map.architecturalRoomAt(at.x(), at.y(), at.z())), "Live grand stair missed " + at);
            scout.client.scan(LanCase.Tool.EMF);
            scout.await("ACCEPT|SCAN|READING EMF in 0");
            var observed = witness.awaitMatching(frame -> frame.startsWith("CASEFILE|") && frame.contains("|EMF|"),
                "witnessed Blackthorn EMF observation", 5000);
            require(LanEvidenceJournal.Entry.decode(observed).finding() == LanEvidenceJournal.Finding.OBSERVED,
                "The witness did not receive a real Blackthorn reading");
        }
        pass(report, "lan_arrival", "Three TCP peers shared the revision, crossed the rotated ramp and two doors, and observed EMF");
    }

    private static void settleDomestic(LanHost host, Peer scout, Peer witness, Peer ghost, HouseMap map, Vec at,
                                       GhostIdentity.Type type, List<String> report) throws Exception {
        at = NorthwatchDoorRuntime.walk(scout,at,new Vec(26.6,0,43),new Vec(28,0,43),new Vec(29.4,0,43),
            new Vec(34,0,46),new Vec(35.53,0,47.02),new Vec(35.53,0,48.10));
        require(owner(map,at)==6,"The live case could not reach the breakfast table " + at);
        pass(report,"lan_morning","All three peers selected the fitted source, and the hunter walked from the rotated cargo ramp to the breakfast aisle");
        at = NorthwatchDoorRuntime.walk(scout,at,new Vec(35.53,0,47.02),new Vec(34,0,46),
            new Vec(40,0,46),new Vec(47,0,40));
        require(owner(map,at)==4 && RitualSites.site(map,type.rite()).near(new LanWorld.Body(at.x(),at.y(),at.z(),0,4)),
            "The live case missed the ballroom ritual installation " + at);
        scout.client.scan(LanCase.Tool.EMF);
        scout.await("ACCEPT|SCAN|READING EMF in 4");
        String finding = witness.awaitMatching(frame -> frame.startsWith("CASEFILE|") && frame.contains("|EMF|"),
            "witnessed ballroom EMF",5000);
        require(LanEvidenceJournal.Entry.decode(finding).finding()==LanEvidenceJournal.Finding.OBSERVED,
            "The witness did not receive ballroom evidence");
        scout.client.identify(type);
        scout.await("ACCEPT|IDENTIFY|ENTITY HYPOTHESIS RECORDED " + type);
        witness.awaitExact("IDENTIFIED|" + type + "|BANISHMENT");
        scout.client.ward();
        scout.await("ACCEPT|WARD|ANCHOR WARD PREPARED");
        scout.client.banish();
        scout.await("ACCEPT|BANISH|RITUAL STARTED");
        witness.awaitExact("RITUAL|STARTED|BANISHMENT");
        NativeSchoolInteriorReview.awaitRiteResult(host,scout,LanCase.Outcome.BANISHED);
        witness.awaitExact("RESULT|BANISHED");
        ghost.awaitExact("RESULT|BANISHED");
        var payout=ContractRewards.Settlement.decode(scout.await("PAYOUT|"));
        require(payout.outcome()==LanCase.Outcome.BANISHED && payout.credits()>0 && payout.xp()>0,
            "No verified Blackthorn payout");
        pass(report,"lan_ballroom","Shared ballroom EMF, ward and BANISHED settlement for " + payout.credits()
            + " credits and " + payout.xp() + " XP");
    }

    private static List<Vec> route(List<String[]> rows, String name) {
        return rows.stream().filter(row -> row[0].equals("POINT") && row[4].equals(name))
            .map(MansionNativeReview::point).toList();
    }

    private static Vec point(String[] row) {
        return new Vec(Double.parseDouble(row[1]), Double.parseDouble(row[2]), Double.parseDouble(row[3]));
    }

    private static void bothWays(HouseMap map, List<Vec> route, String label) {
        var reversed = new ArrayList<>(route);
        Collections.reverse(reversed);
        for (double height : new double[]{HunterPosture.STANDING_HEIGHT, HunterPosture.CROUCH_HEIGHT}) {
            NativeSchoolInteriorReview.walk(map, route, height, label);
            NativeSchoolInteriorReview.walk(map, reversed, height, label + " return");
        }
    }

    private static long settled() { return System.nanoTime() - 2_000_000_000L; }
    private static int owner(HouseMap map, Vec at) { return map.roomAt(at.x(), at.y(), at.z()); }

    private static void pass(List<String> report, String label, String detail) {
        String line = label + "\tPASS " + detail;
        report.add(line);
        System.out.println(line);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
