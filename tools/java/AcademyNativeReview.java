package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.NativeSchoolInteriorReview.Peer;

/** Exercises the named Academy with runtime bodies, fitted leaves and real peers. */
final class AcademyNativeReview {
    private static final HouseMap.Site SITE = HouseMap.Site.ACADEMY;
    private static final int RECEPTION = 1700, STUDY = 1702, ARCHIVE = 1703;
    private static final List<Vec> APPROACH = List.of(new Vec(28.372, 0, 74), new Vec(27, 0, 60), new Vec(27, 0, 54));
    private static final List<Vec> WEST_TO_CELLAR = List.of(new Vec(27, 0, 49), new Vec(27, 0, 43.5),
        new Vec(20.5, 0, 43.5), new Vec(18.05, 0, 43.5), new Vec(18.05, 0, 43.08), new Vec(13, 0, 43.08),
        new Vec(13, 0, 49.55), new Vec(10, 0, 49.55), new Vec(10, -3, 43.65),
        new Vec(13, -3, 43.65), new Vec(16, -3, 42), new Vec(13, -3, 40), new Vec(10, -3, 39));
    private static final List<Vec> RECEPTION_TO_EAST_TOP = List.of(new Vec(27, 0, 49), new Vec(27, 0, 43.5),
        new Vec(43.5, 0, 43.5), new Vec(43.5, 0, 54), new Vec(51, 0, 54), new Vec(51, 0, 47),
        new Vec(51, 0, 46.6), new Vec(54, 0, 46.6), new Vec(54, 3.6, 54), new Vec(43.5, 3.6, 54),
        new Vec(43.5, 3.6, 38), new Vec(44, 3.6, 38));

    public static void main(String[] args) throws Exception {
        Path output = Files.createDirectories(Path.of(args[0]));
        var report = new ArrayList<>(List.of("check\tresult"));
        System.clearProperty(AcademyNativeLevel.REVIEW_PROPERTY);
        var legacy = new HouseMap(SITE);
        require(legacy.valid() && !legacy.nativeSite(), "Ordinary Academy must retain the legacy source");
        System.setProperty(AcademyNativeLevel.REVIEW_PROPERTY, "true");
        String home = System.getProperty("user.home");
        try {
            System.setProperty("user.home", Files.createDirectories(output.resolve("legacy-academy-home")).toString());
            new LevelAuthoringSession(SITE).save();
            var saved = new HouseMap(SITE);
            require(!saved.nativeSite() && saved.level().rooms().equals(legacy.level().rooms()),
                "A saved Academy must keep its original editable coordinates");
        } finally {
            System.setProperty("user.home", home);
        }
        pass(report, "legacy_dispatch", "Default and saved Academy retain the legacy source");

        var map = new HouseMap(SITE);
        require(map.nativeSite() && map.valid() && RitualSites.valid(map), "Invalid named Academy revision");
        report.add("named_revision\t" + map.level().revision());
        report.add("collision_sha256\t" + map.nativeInvestigation().physics().sha256());
        inspect(map, report, output);
        replay(map, report, output);
        Files.write(output.resolve("case.tsv"), report);
    }

    private static void inspect(HouseMap map, List<String> report, Path output) throws Exception {
        var scene = map.nativeInvestigation();
        var sealed = scene.spaces().stream().filter(space -> !space.accessible()).toList();
        require(scene.spaces().size() == 61 && sealed.size() == 23, "Academy must retain 38 searchable spaces and 23 seals");
        for (var space : sealed) {
            var centre = new Vec((space.x0() + space.x1()) / 2, space.floor(), (space.z0() + space.z1()) / 2);
            require(scene.ownerAt(centre.x(), centre.y(), centre.z()) == -1,
                "Sealed Academy volume owns an investigation point " + space.id());
        }
        for (var room : map.level().rooms()) {
            var p = room.spawn();
            require(owner(map, p) == room.id() && map.traversable(p.x(), p.y(), p.z()),
                "Unsupported or misowned Academy spawn " + room.name());
        }
        pass(report, "measured_scope", "38 searchable volumes, 23 sealed owners excluded, 15 supported spawns and three rites");

        require(scene.doors().size() == 4, "Academy measured frames missing");
        for (var door : scene.doors()) {
            var frame = door.spec();
            require(NativeSchoolInteriorReview.sweep(scene.physics(), frame), "Blocked leaf sweep " + frame.frameId());
            NativeSchoolInteriorReview.audit(map, frame, false);
            map.toggleDoor(frame.portal().id(), System.nanoTime() - 2_000_000_000L);
            NativeSchoolInteriorReview.audit(map, frame, true);
            if (frame.portal().id() == STUDY || frame.portal().id() == ARCHIVE) {
                String capture = frame.portal().id() == STUDY ? "academy-upper-study.png" : "academy-lower-archive.png";
                NativeSchoolInteriorReview.render(map, frame.portal(), output.resolve(capture), -1);
            }
        }
        pass(report, "fitted_doors", "Four fitted assemblies pass native body, sight, item, acoustics and handle checks");

        var cargo = map.van().world(0, VanStaging.FRONT + .45);
        var arrival = new ArrayList<>(List.of(new Vec(cargo.x(), map.van().floorY(), cargo.z())));
        arrival.addAll(APPROACH);
        arrival.add(map.spawn(1));
        bothWays(map, arrival, "van to reception");
        var archive = new ArrayList<>(WEST_TO_CELLAR);
        archive.add(new Vec(10, -3, 37));
        archive.add(map.spawn(11));
        bothWays(map, archive, "reception to lower archive");
        var study = new ArrayList<>(RECEPTION_TO_EAST_TOP);
        study.add(new Vec(46, 3.6, 38));
        study.add(map.spawn(10));
        bothWays(map, study, "reception to upper study");
        pass(report, "continuous_routes", "Rotated van, lower archive and upper study pass in both directions and postures");
    }

    private static void replay(HouseMap named, List<String> report, Path output) throws Exception {
        try (var solo = new LocalInvestigation(new ProfileStore(output.resolve("solo-profile.properties")),
                SiteCatalog.Location.ACADEMY, CharacterVisuals.Hunter.OBSERVER, MissionWeather.Mode.FIXED,
                EvidenceSignals.Weather.CLEAR, 1, null, 0)) {
            var host = (LanHost) NativeSchoolInteriorReview.field(solo, "host");
            var started = (HouseMap) NativeSchoolInteriorReview.field(host, "map");
            require(solo.running() && started.level().revision().equals(named.level().revision()),
                "Normal Solo picker missed the named Academy revision");
        }
        pass(report, "solo_dispatch", "Normal Solo starts on the named Academy revision");

        var replica = HouseMap.forNetworkRevision(SITE, named.level().revision());
        try (var host = new LanHost("127.0.0.1", 0, GhostIdentity.Type.SPIRIT,
                CustomContract.standard(2), false, false, SITE);
             var scout = new Peer(host, false, "Academy investigator");
             var witness = new Peer(host, false, "Academy witness");
             var ghost = new Peer(host, true, "Academy Spirit")) {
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
            require(owner(map, feet) == 14, "Academy investigator did not begin inside the rotated van");
            for (int i = 0; i < 9; i++) feet = NativeSchoolInteriorReview.step(scout, 0, -100, 0);
            feet = walk(scout, feet, APPROACH);
            feet = NorthwatchDoorRuntime.open(map, replica, map.nativeInvestigation(), scout, witness, feet, RECEPTION);
            feet = walk(scout, feet, WEST_TO_CELLAR);
            feet = NorthwatchDoorRuntime.open(map, replica, map.nativeInvestigation(), scout, witness, feet, ARCHIVE);
            feet = NorthwatchDoorRuntime.walk(scout, feet, map.spawn(11));
            evidence(map, scout, witness, feet, "archive", 11);

            feet = NorthwatchDoorRuntime.walk(scout, feet, new Vec(10, -3, 39));
            var returnRoute = new ArrayList<>(WEST_TO_CELLAR);
            Collections.reverse(returnRoute);
            feet = walk(scout, feet, returnRoute);
            feet = walk(scout, feet, RECEPTION_TO_EAST_TOP);
            feet = NorthwatchDoorRuntime.open(map, replica, map.nativeInvestigation(), scout, witness, feet, STUDY);
            feet = NorthwatchDoorRuntime.walk(scout, feet, map.spawn(10));
            evidence(map, scout, witness, feet, "study", 10);
        }
        pass(report, "lan_archive_and_study", "Three TCP peers shared the revision, crossed fitted leaves and observed lower and upper evidence");
    }

    private static void evidence(HouseMap map, Peer scout, Peer witness, Vec feet, String room, int owner) throws Exception {
        require(owner(map, feet) == owner && room.equals(map.architecturalRoomAt(feet.x(), feet.y(), feet.z())),
            "Live Academy route missed the " + room + " at " + feet);
        scout.client.scan(LanCase.Tool.EMF);
        scout.await("ACCEPT|SCAN|READING EMF in " + owner);
        var reading = witness.awaitMatching(frame -> frame.startsWith("CASEFILE|") && frame.contains("|EMF|")
                && LanEvidenceJournal.Entry.decode(frame).room() == owner,
            "Academy witness's " + room + " observation", 5000);
        var entry = LanEvidenceJournal.Entry.decode(reading);
        require(entry.seat() == 0 && entry.finding() == LanEvidenceJournal.Finding.OBSERVED
                && entry.reading().startsWith("READING EMF"),
            "Witness missed the host's observation in " + room);
    }

    private static Vec walk(Peer peer, Vec start, List<Vec> route) throws Exception {
        return NorthwatchDoorRuntime.walk(peer, start, route.toArray(Vec[]::new));
    }

    private static void bothWays(HouseMap map, List<Vec> route, String name) {
        var reverse = new ArrayList<>(route);
        Collections.reverse(reverse);
        for (double height : new double[]{HunterPosture.STANDING_HEIGHT, HunterPosture.CROUCH_HEIGHT}) {
            NativeSchoolInteriorReview.walk(map, route, height, name);
            NativeSchoolInteriorReview.walk(map, reverse, height, name + " return");
        }
    }

    private static int owner(HouseMap map, Vec p) {
        return map.roomAt(p.x(), p.y(), p.z());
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
