package org.beckenburg;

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
import org.beckenburg.LevelDefinition.Portal;
import org.beckenburg.LevelDefinition.Vec;

/** Verifies the measured parish aperture, seating, preserved routes and exterior. */
final class ParishNaveFitReview {
    private static final HouseMap.Site SITE = HouseMap.Site.CHURCH;
    private static final String CHAPEL = "beckenburg.review.parishChapelFit";
    private static final String NAVE = "beckenburg.review.parishNaveFurnishings";
    private static final String STEM = "parish-nave-fit";
    private static final int OPENING = 1632, FRONT_DOOR = 1507;
    private static final Set<Integer> DOORS = Set.of(1503, 1507, 1508, 1509);

    public static void main(String[] args) throws Exception {
        if (args.length < 2 || args.length > 3 || args.length == 3 && !args[2].equals("--packaged"))
            throw new IllegalArgumentException("ParishNaveFitReview <packet> <output> [--packaged]");
        Path packet = Path.of(args[0]);
        Path out = Files.createDirectories(Path.of(args[1]));
        boolean packaged = args.length == 3;
        System.clearProperty(ParishNativeLevel.REVIEW_PROPERTY);
        System.clearProperty("beckenburg.review.parishVestryFit");
        System.clearProperty(NAVE);
        System.setProperty(CHAPEL, "true");
        var old = new HouseMap(SITE);
        require(old.nativeSite() && old.valid(), "Missing measured chapel predecessor");
        var hashes = identities(packet);
        var runtime = checkedLayout(packet, hashes.get("runtime-input.tsv"));
        var fitted = packaged ? select(old, hashes) : mount(old, packet, hashes, runtime);
        var original = old.nativeInvestigation();
        var scene = fitted.nativeInvestigation();
        require(fitted.valid() && RitualSites.valid(fitted), "Measured nave invalidated a ritual anchor");
        require(scene.spaces().equals(original.spaces()) && scene.doors().stream().map(NativeInvestigationDoor::spec).toList()
            .equals(original.doors().stream().map(NativeInvestigationDoor::spec).toList()), "Public rooms, sealed vaults or door schedule changed");
        require(fitted.level().portals().equals(portals(old.level())), "An aperture besides L32 changed");
        var result = new ArrayList<>(List.of("check\tresult", "original_revision\t" + old.level().revision(),
            "trial_level_revision\t" + fitted.level().revision(), "trial_scene_revision\t" + scene.revision(),
            "collision_sha256\t" + scene.physics().sha256()));

        aperture(original.physics(), scene.physics());
        pass(result, "portal_profile", "684 wall rays isolate two intended 1 m jamb trims and all 228 floor bearings match");
        checkDoors(old);
        checkDoors(fitted);
        pass(result, "doors", "Four unchanged garden, crypt, vestibule and vestry leaves pass both end states and full sweeps");
        checkRoutes(packet, old, fitted, runtime, result);
        checkSeats(packet, scene.physics(), out);
        pass(result, "forty_seats", "14 pew meshes face the altar; 40 separated seats retain support and clear rays at two seated heights and standing height");
        views(old, fitted, out);
        pass(result, "captures", "Matched nave and altar interior views and identical exterior gate views");
        if (packaged) pass(result, "packaged_dispatch", "The named nave revision loads from the archive and respects legacy dispatch and the previous chapel revision");
        Files.write(out.resolve("review.tsv"), result);
    }

    private static Map<String, String> identities(Path packet) throws Exception {
        var hashes = new HashMap<String, String>();
        for (var line : Files.readAllLines(packet.resolve("source-hashes.tsv"))) {
            var fields = line.split("\t");
            require(fields.length == 2 && hashes.putIfAbsent(fields[0], fields[1]) == null, "Invalid nave resource identity");
        }
        return hashes;
    }

    private static List<String[]> checkedLayout(Path packet, String identity) throws Exception {
        String oldOpening = "OPEN\t1632\t0\t4\t22\t0\t12\t2\tz\ttrail\n";
        try (var original = ParishNaveFitReview.class.getResourceAsStream("/org/beckenburg/sites/church/runtime-input.tsv")) {
            require(original != null, "Missing shared Parish schedule");
            var before = new String(original.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            byte[] current = Files.readAllBytes(packet.resolve("runtime-input.tsv"));
            var expected = before.replace(oldOpening, oldOpening.replace("\t2\tz", "\t4\tz"));
            require(!before.equals(expected) && expected.equals(new String(current, java.nio.charset.StandardCharsets.UTF_8))
                    && HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(current)).equals(identity),
                "Nave runtime input changes more than its signed aperture");
            return WharfNativeLevel.rows(new java.io.ByteArrayInputStream(current));
        }
    }

    private static HouseMap select(HouseMap old, Map<String, String> hashes) {
        System.clearProperty(CHAPEL);
        var legacy = new HouseMap(SITE);
        require(legacy.valid() && !legacy.nativeSite(), "Nave revision replaced default legacy dispatch");
        System.setProperty(NAVE, "true");
        var result = new HouseMap(SITE);
        require(result.nativeSite() && result.nativeInvestigation().physics().sha256().equals(hashes.get(STEM+".hcs2"))
                && !result.level().revision().equals(old.level().revision()), "Wrong signed nave archive selection");
        require(HouseMap.forNetworkRevision(SITE, result.level().revision()).nativeInvestigation() == result.nativeInvestigation(),
            "Nave network revision selected a different scene");
        boolean rejected = false;
        try {
            HouseMap.forNetworkRevision(SITE, old.level().revision());
        } catch (IllegalArgumentException incompatible) {
            rejected = true;
        }
        require(rejected, "Fitted network revision accepted the prior chapel source");
        return result;
    }

    private static HouseMap mount(HouseMap old, Path packet, Map<String, String> hashes, List<String[]> rows) throws Exception {
        var steps = new HashSet<String>();
        for (var row : rows) if (row[0].equals("STEP")) steps.add(row[1]);
        var original = old.nativeInvestigation();
        try (var model = Files.newInputStream(packet.resolve(STEM+".glb")); var collision = Files.newInputStream(packet.resolve(STEM+".hcs2"))) {
            var scene = NativeInvestigationScene.read(model, hashes.get(STEM+".glb"), collision, hashes.get(STEM+".hcs2"), steps,
                original.spaces(), original.doors().stream().map(NativeInvestigationDoor::spec).toList());
            var first = old.level();
            var definition = new LevelDefinition(first.id(), scene.revision(), first.title(), first.rooms(), portals(first),
                first.stairs(), first.voids(), first.props(), first.sockets(), first.colliders(), first.dock(), first.ambience(), first.water(), first.sounds());
            return new HouseMap(SITE, definition, null, scene);
        }
    }

    private static List<Portal> portals(LevelDefinition before) {
        return before.portals().stream().map(p -> p.id() == OPENING
            ? new Portal(p.id(), p.a(), p.b(), p.x(), p.y(), p.z(), 4, p.alongX(), p.kind(), p.loss()) : p).toList();
    }

    private static void aperture(AuthoredSitePhysics old, AuthoredSitePhysics fitted) {
        int cuts = 0;
        for (int i = 0; i < 76; i++) {
            double x = 18.23 + .10*i;
            for (double y : new double[]{.12,.35,1.25,2.40,2.50,3.10,4.99,5.01,5.80}) {
                var a = new Vec(x, y, 11.78);
                var b = new Vec(x, y, 12.22);
                boolean original = old.clearSight(a, b);
                boolean widened = fitted.clearSight(a, b);
                require(original == (x > 21 && x < 23 && y < 2.45)
                        && widened == (x > 20 && x < 24 && y < 2.45), "Unexpected aperture shape at " + a);
                if (original != widened) cuts++;
            }
            for (double z : new double[]{11.77, 12, 12.23}) {
                var previous = old.support(x, z, 0, .008);
                var current = fitted.support(x, z, 0, .008);
                require(previous != null && current != null && current.y() == previous.y(), "Aperture floor bearing changed");
            }
        }
        require(cuts == 80, "Expected only the two surveyed widening strips");
    }

    private static void checkDoors(HouseMap map) {
        int audited = 0;
        for (var door : map.nativeInvestigation().doors()) {
            var frame = door.spec();
            int id = frame.portal().id();
            if (!DOORS.contains(id)) continue;
            require(NativeSchoolInteriorReview.sweep(map.nativeInvestigation().physics(), frame), "Blocked leaf sweep " + id);
            NativeSchoolInteriorReview.audit(map, frame, false);
            map.toggleDoor(id, System.nanoTime()-2_000_000_000L);
            NativeSchoolInteriorReview.audit(map, frame, true);
            audited++;
        }
        require(audited == DOORS.size(), "Incomplete door checks");
    }

    private static void checkRoutes(Path packet, HouseMap old, HouseMap fitted, List<String[]> runtime, List<String> result) throws Exception {
        var counts = new HashMap<String, Integer>();
        for (var line : Files.readAllLines(packet.resolve("routes.tsv"))) {
            var row = line.split("\t");
            var track = new ArrayList<Vec>();
            for (int i = 2; i < row.length; i += 3) track.add(point(row, i));
            boolean added = row[0].equals("access");
            for (var map : added ? List.of(fitted) : List.of(old, fitted)) bothWays(map, track, row[1]);
            counts.merge(row[0], 1, Integer::sum);
        }
        require(counts.equals(Map.of("exterior", 3, "continuity", 13, "access", 20)), "Nave route coverage incomplete " + counts);
        pass(result, "continuity", "13 original interior approaches and 20 measured nave access lanes pass both directions and postures");
        for (var map : List.of(old, fitted)) {
            var cargo = map.van().world(0, VanStaging.FRONT+.45);
            var arrival = new ArrayList<>(List.of(new Vec(cargo.x(), map.van().floorY(), cargo.z())));
            for (var row : runtime) if (row[0].equals("POINT") && row[4].equals("arrival")) arrival.add(point(row, 1));
            arrival.add(map.spawn(1));
            bothWays(map, arrival, "van to vestibule");
        }
        pass(result, "exterior", "Three original exterior routes and the continuous van-to-vestibule trip retained");
    }

    private static void bothWays(HouseMap map, List<Vec> route, String label) {
        var reverse = new ArrayList<>(route);
        Collections.reverse(reverse);
        for (double height : new double[]{HunterPosture.STANDING_HEIGHT, HunterPosture.CROUCH_HEIGHT}) {
            NativeSchoolInteriorReview.walk(map, route, height, label);
            NativeSchoolInteriorReview.walk(map, reverse, height, label + " return");
        }
    }

    private record Seat(String mesh, double x, double z) {}

    private static void checkSeats(Path packet, AuthoredSitePhysics physics, Path out) throws Exception {
        var altar = Files.readString(packet.resolve("altar-target.tsv")).strip().split("\t");
        var seats = new ArrayList<Seat>();
        for (var line : Files.readAllLines(packet.resolve("seats.tsv"))) {
            var row = line.split("\t");
            seats.add(new Seat(row[0], Double.parseDouble(row[1]), Double.parseDouble(row[2])));
        }
        require(seats.size() == 40 && seats.stream().map(Seat::mesh).distinct().count() == 14, "Wrong measured capacity");
        verifyFronts(physics, new HashSet<>(seats.stream().map(Seat::mesh).toList()), altar[0]);
        var results = new ArrayList<>(List.of("pew\tx\tz\tbearing_points\tclear_rays"));
        for (var seat : seats) {
            for (var other : seats) if (other != seat) require(Math.hypot(seat.x()-other.x(), seat.z()-other.z()) >= .44,
                "Two seat positions overlap");
            for (double dx : new double[]{-.22, 0, .22}) for (double dz : new double[]{-.17, 0, .17}) {
                var top = physics.support(seat.x()+dx, seat.z()+dz, .565, .012);
                require(top != null && physics.componentName(physics.triangle(top.triangle()).component()).equals(seat.mesh()),
                    "No exact seat top at " + seat);
            }
            int rays = 0;
            for (double y : new double[]{1.21, 1.25, HunterPosture.STANDING_EYE}) {
                for (double dx : new double[]{-.08, 0, .08}) for (double dz : new double[]{-.05, 0, .05}) {
                    var hit = physics.firstOpticalHit(new Vec(seat.x()+dx, y, seat.z()+dz), point(altar, 1));
                    require(hit != null && hit.component().equals(altar[0]), "Altar ray lost at " + seat + " to " + hit);
                    rays++;
                }
            }
            results.add(seat.mesh() + "\t" + seat.x() + "\t" + seat.z() + "\t9\t" + rays);
        }
        Files.write(out.resolve("seats-review.tsv"), results);
    }

    private static void verifyFronts(AuthoredSitePhysics physics, Set<String> pews, String altar) {
        var meshes = new HashMap<String, List<Vec>>();
        for (int i = 0; i < physics.triangleCount(); i++) {
            var face = physics.triangle(i);
            var name = physics.componentName(face.component());
            if (pews.contains(name) || name.equals(altar))
                meshes.computeIfAbsent(name, ignored -> new ArrayList<>()).addAll(List.of(face.a(),face.b(),face.c()));
        }
        for (var name : pews) {
            var mesh = meshes.get(name);
            var depth = mesh.stream().mapToDouble(Vec::z).summaryStatistics();
            double firstBack = mesh.stream().filter(p -> p.y() > 1.11).mapToDouble(Vec::z).min().orElseThrow();
            require(firstBack > (depth.getMin()+depth.getMax())/2+.15, "Pew backrest is on the altar side " + name);
        }
        require(meshes.get(altar).stream().filter(p -> p.y() > 1.6).mapToDouble(Vec::z).min().orElseThrow() > 7.25,
            "Altar accents face the wall instead of the pews");
    }

    private static void views(HouseMap old, HouseMap fitted, Path out) throws Exception {
        for (var map : List.of(old, fitted)) {
            String name = map == old ? "original" : "fitted";
            capture(map, new Vec(22,0,25.70), new Vec(22,1.35,7.25), out.resolve("nave-"+name+".png"));
            capture(map, new Vec(22,0,12.57), new Vec(22,1.35,7.25), out.resolve("portal-"+name+".png"));
            map.toggleDoor(FRONT_DOOR, System.nanoTime()-2_000_000_000L);
            capture(map, new Vec(22,0,44), new Vec(22,1.35,39), out.resolve("exterior-"+name+".png"));
        }
        require(Files.mismatch(out.resolve("exterior-original.png"),out.resolve("exterior-fitted.png")) == -1,
            "Matched closed-door exterior changed");
    }

    private static void capture(HouseMap map, Vec from, Vec target, Path path) throws Exception {
        require(map.traversable(from.x(), from.y(), from.z()), "Unsupported camera stance " + from);
        var r = new SceneRenderer();
        r.setRenderSize(880,580);
        r.setPsxPreset(PsxPipeline.Preset.OFF);
        r.x = from.x(); r.z = from.z(); r.eyeHeight = from.y()+HunterPosture.STANDING_EYE;
        r.yaw = Math.atan2(target.x()-from.x(),target.z()-from.z());
        r.pitch = Math.atan2(target.y()-r.eyeHeight,Math.hypot(target.x()-from.x(),target.z()-from.z()));
        r.environmentLight = 1.35;
        r.lamp = true;
        r.setLampHardware(EquipmentTiers.Tier.III,false);
        r.drawNetwork(map,List.of(),-1,0);
        require(ImageIO.write(r.image(), "png", path.toFile()), "No PNG encoder");
    }

    private static Vec point(String[] row, int index) {
        return new Vec(Double.parseDouble(row[index]), Double.parseDouble(row[index+1]), Double.parseDouble(row[index+2]));
    }

    private static void pass(List<String> rows, String id, String result) {
        String row = id + "\tPASS " + result;
        rows.add(row);
        System.out.println(row);
    }

    private static void require(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }
}
