package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.NativeSchoolInteriorReview.Peer;

/** Reviews the actual play paths into the measured, opt-in Hollowmere source. */
final class FarmhouseNativeReview {
    private static final HouseMap.Site SITE = HouseMap.Site.FARMHOUSE;
    private static final GhostIdentity.Type TYPE = GhostIdentity.Type.SPIRIT;

    public static void main(String[] args) throws Exception {
        Path output = Path.of(args[0]);
        Files.createDirectories(output);
        var report = new ArrayList<>(List.of("check\tresult"));
        System.clearProperty(FarmhouseNativeLevel.REVIEW_PROPERTY);
        var legacy = new HouseMap(SITE);
        require(!legacy.nativeSite() && legacy.valid(), "Ordinary Farmhouse must retain its legacy map");
        System.setProperty(FarmhouseNativeLevel.REVIEW_PROPERTY, "true");

        String priorHome = System.getProperty("user.home");
        Path savedHome = Files.createDirectories(output.resolve("saved-farm-home"));
        try {
            System.setProperty("user.home", savedHome.toString());
            var editor = new LevelAuthoringSession(SITE);
            editor.save();
            var saved = new HouseMap(SITE);
            require(!saved.nativeSite() && saved.valid(), "A pre-existing editor save must use legacy geometry");
            require(saved.level().rooms().equals(legacy.level().rooms()), "Saved legacy room coordinates moved");
        } finally {
            System.setProperty("user.home", priorHome);
        }
        pass(report, "legacy_dispatch", "Default and saved editor dispatch use supported legacy geometry");

        var map = new HouseMap(SITE);
        require(map.nativeSite() && map.valid() && RitualSites.valid(map), "Invalid measured native Farmhouse");
        report.add("named_revision\t" + map.level().revision());
        report.add("collision_sha256\t" + map.nativeInvestigation().physics().sha256());
        inspect(map, report, output);
        replay(map, report);
        Files.write(output.resolve("case.tsv"), report);
    }

    private static void inspect(HouseMap map, List<String> report, Path output) throws Exception {
        var scene = map.nativeInvestigation();
        require(scene.spaces().size() == 34 && scene.doors().size() == 14, "Missing measured spaces or frames");
        for (var room : map.level().rooms()) {
            var feet = room.spawn();
            require(owner(map, feet) == room.id() && map.traversable(feet.x(), feet.y(), feet.z()),
                "Unsupported or misowned spawn " + room.id() + " " + feet);
        }
        for (var door : scene.doors()) {
            var spec = door.spec();
            int id = spec.portal().id();
            require(NativeSchoolInteriorReview.sweep(scene.physics(), spec), "Blocked leaf sweep " + spec.frameId());
            NativeSchoolInteriorReview.audit(map, spec, false);
            map.toggleDoor(id, System.nanoTime() - 2_000_000_000L);
            NativeSchoolInteriorReview.audit(map, spec, true);
            map.toggleDoor(id, System.nanoTime() - 2_000_000_000L);
        }
        pass(report, "fitted_thresholds", "14 fitted leaves and 15 supported spawns. Both postures, directions, sight, acoustic state and object sweep");

        var dock = map.van().placement();
        require(dock.x() == 26 && dock.z() == 44 && dock.yaw() == -Math.PI / 2, "Incorrect authored van");
        var ramp = map.van().world(0, VanStaging.FRONT - VanStaging.RAMP_LENGTH);
        require(owner(map, new Vec(ramp.x(), dock.y(), ramp.z())) == 13, "Ramp toe lost arrival ownership");
        var view = new SceneRenderer();
        view.x = 22.4;
        view.z = 41;
        view.eyeHeight = HunterPosture.STANDING_EYE;
        view.yaw = Math.PI - .06;
        view.pitch = -.07;
        view.drawNetwork(map, List.of(), -1, 0);
        require(java.util.Arrays.stream(view.pixels()).distinct().count() > 20, "Empty Farmhouse view");
        require(ImageIO.write(view.image(), "png", output.resolve("farmhouse-native-arrival.png").toFile()),
            "Cannot encode measured arrival");
        pass(report, "arrival_capture", "Headless software render from the exact supported lane approach");

        try (var solo = new LocalInvestigation(new ProfileStore(output.resolve("solo-profile.properties")),
            SiteCatalog.Location.FARMHOUSE, CharacterVisuals.Hunter.OBSERVER, MissionWeather.Mode.FIXED,
            EvidenceSignals.Weather.CLEAR, 1, null, 0)) {
            var host = (LanHost) NativeSchoolInteriorReview.field(solo, "host");
            var started = (HouseMap) NativeSchoolInteriorReview.field(host, "map");
            require(solo.running() && started.level().revision().equals(map.level().revision()),
                "Ordinary Solo picker did not mount the native revision");
            pass(report, "solo_dispatch", "Normal Solo investigation starts on the packaged measured revision");
        }
    }

    private static void replay(HouseMap named, List<String> report) throws Exception {
        var guest = HouseMap.forNetworkRevision(SITE, named.level().revision());
        var contract = CustomContract.standard(2);
        try (var host = new LanHost("127.0.0.1", 0, TYPE, contract, false, false, SITE);
             var scout = new Peer(host, false, "Hollowmere investigator");
             var witness = new Peer(host, false, "Hollowmere witness");
             var ghost = new Peer(host, true, "Hollowmere Spirit")) {
            var map = (HouseMap) NativeSchoolInteriorReview.field(host, "map");
            require(map.nativeInvestigation() == named.nativeInvestigation(), "LAN host mounted different geometry");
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
            require(owner(map, at) == 14, "Investigator did not begin inside the rotated van");
            for (int i = 0; i < 9; i++) at = NativeSchoolInteriorReview.step(scout, 0, -100, 0);
            require(owner(map, at) == 13, "The rotated ramp did not reach arrival ground " + at);
            at = NorthwatchDoorRuntime.walk(scout, at, new Vec(22.4, 0, 41), new Vec(23, 0, 38),
                new Vec(24.1, 0, 32.1), new Vec(23, 0, 29.65));
            at = NorthwatchDoorRuntime.open(map, guest, map.nativeInvestigation(), scout, witness, at, 1208);
            at = NorthwatchDoorRuntime.walk(scout, at, new Vec(23, 0, 24));
            at = NorthwatchDoorRuntime.open(map, guest, map.nativeInvestigation(), scout, witness, at, 1202);
            at = NorthwatchDoorRuntime.walk(scout, at, map.spawn(4));
            require(owner(map, at) == 4, "The two working doors did not lead to the scene anchor");
            pass(report, "lan_arrival", "Live cargo exit follows negative X, then the surveyed lane and two operating farmhouse doors");

            ghost.client.ghost(GhostDomain.Action.WHISPER, 4);
            ghost.await("ACCEPT|GHOST|WHISPER|");
            scout.client.scan(LanCase.Tool.EMF);
            scout.await("ACCEPT|SCAN|READING EMF in 4");
            var observation = witness.awaitMatching(frame -> frame.startsWith("CASEFILE|") && frame.contains("|EMF|"),
                "witnessed Hollowmere EMF observation", 5000);
            require(LanEvidenceJournal.Entry.decode(observation).finding() == LanEvidenceJournal.Finding.OBSERVED,
                "The witness did not receive an actual observation");
            scout.client.identify(TYPE);
            scout.await("ACCEPT|IDENTIFY|ENTITY HYPOTHESIS RECORDED SPIRIT");
            witness.awaitExact("IDENTIFIED|SPIRIT|ABSOLUTION");
            scout.client.ward();
            scout.awaitExact("ACCEPT|WARD|ANCHOR WARD PREPARED");
            scout.client.absolve();
            scout.await("REJECT|ABSOLVE|go to the correct ritual installation");
            pass(report, "evidence_and_ward", "Witness saw measured EMF, host accepted the ward and rejected remote absolution");

            at = NorthwatchDoorRuntime.walk(scout, at, new Vec(23, 0, 21.14), new Vec(23, 0, 24),
                new Vec(23, 0, 29.65), new Vec(24.1, 0, 32.1), new Vec(25, 0, 32.1));
            require(owner(map, at) == 12, "Supported workyard ritual approached the wrong owner");
            scout.client.absolve();
            scout.await("ACCEPT|ABSOLVE|RITUAL STARTED");
            witness.awaitExact("RITUAL|STARTED|ABSOLUTION");
            int ticks = NativeSchoolInteriorReview.awaitRiteResult(host, scout, LanCase.Outcome.ABSOLVED);
            witness.awaitExact("RESULT|ABSOLVED");
            ghost.awaitExact("RESULT|ABSOLVED");
            var payout = ContractRewards.Settlement.decode(scout.await("PAYOUT|"));
            require(payout.outcome() == LanCase.Outcome.ABSOLVED && payout.credits() > 0 && payout.xp() > 0,
                "The host did not settle the workyard rite");
            pass(report, "absolution", "ABSOLVED reported to all three peers after " + ticks + " configured ticks. "
                + payout.credits() + " credits and " + payout.xp() + " XP");
        }
    }

    private static int owner(HouseMap map, Vec at) {
        return map.roomAt(at.x(), at.y(), at.z());
    }

    private static void pass(List<String> report, String key, String detail) {
        String line = key + "\tPASS " + detail;
        report.add(line);
        System.out.println(line);
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
