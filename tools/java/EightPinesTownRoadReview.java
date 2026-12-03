package org.beckenburg;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.editor.DefaultPlayerMotion;

/** Verifies the view down the town road and the physical end of the playable Eight Pines drive. */
final class EightPinesTownRoadReview {
    private static final HouseMap.Site SITE = HouseMap.Site.PINES;
    private static final String PROPERTY = PinesNativeLevel.TOWN_ROAD_PROPERTY;
    private static final String WEST_PROPERTY = PinesNativeLevel.WEST_ARRIVAL_PROPERTY;
    private static final String RESOURCE = "/org/beckenburg/sites/wld-16/town-road/";
    private static final String WEST_RESOURCE = "/org/beckenburg/sites/wld-16/west-arrival/";
    private static final String STEM = "motor-lodge-town-road";
    private static final String EAST_REVISION = "2d8dcfc726ae90a52febf8ac79c7f5b7b190d7f84b98c3555ffe07404a836e17-9397893568f4d284";
    private static final String WEST_REVISION = "7c0128ed6c26c270cd368d7162ee179f2193014d0f7b89a4300e7c5761939829-9397893568f4d284";
    private static final String WEST_COLLISION = "4d22b87dd2d65f0dd226bf84a075c9a468d8ffe4f179a5f70ad0de768247f1ca";
    private static final String TOWN_REVISION = "c313cf0ddfbe4e359d3396af7a7aaf9311b5df2af8daddc292bb7b70f3bf1c34-9397893568f4d284";
    private static final String TOWN_COLLISION = "9c4d25697726ff83993f03371caa10c37fa3fc712ab86c03d3a572b455c3893a";
    private static final String GATE = "Eight Pines town gate ";
    private static final String TERRAIN = "terrain-site:surface";
    private static final int STAGING = 13;
    private static final double GATE_Z = 73.48, RESERVE_Z = 83.9593, RADIUS = .22;
    private static final boolean[] POSTURES = {false, true};

    private record View(String name, double x, double z) {}
    private record RoadSight(int parentNearTerrain, int groundedRoad, int interactiveRoad, Map<String, Integer> firstHits) {}
    private record Jump(Vec end, double furthestZ, boolean landed, boolean leftStaging, boolean gateContact) {}
    private record Selection(String property, String revision, String collision) {}

    private static final Selection TOWN = new Selection(PROPERTY, TOWN_REVISION, TOWN_COLLISION);
    private static final List<Selection> SELECTORS = List.of(
            new Selection(PinesNativeLevel.BASELINE_PROPERTY,
                    "6b9b7ac6b6c083b01dad190929170a36e10ebae5914c0cf61e83bcb370d7593b-9397893568f4d284",
                    "50f94be7ba2df82006958f429181526842a79bc629e2581bf04b0282b29a543d"),
            new Selection(PinesNativeLevel.LAUNDRY_PROPERTY,
                    "d420030207fa1263ef6184138a5668acd83b4fb4f3cf1a34a45b038ceaca6728-9397893568f4d284",
                    "2badc642c6113fc986a929f4a4ce8411f59f22ef2ce3627fce18f863c9b3befc"),
            new Selection(PinesNativeLevel.ROADHEAD_PROPERTY,
                    "dfb323b9608562707cbbfda116292c3da5c1794203c0f741dd3f691c424f7803-9397893568f4d284",
                    "35bbc67dd8bea8bfb498d3df35192e308933006de46b6c164f7ec934e7706687"),
            new Selection(PinesNativeLevel.EAST_VERGE_PROPERTY, EAST_REVISION,
                    "133272714c9449d343298f56dc4abd43b9a32db81750585e2c9b15c385bd0e1b"),
            new Selection(PinesNativeLevel.NORTH_RIDGE_PROPERTY,
                    "dc8403bbf16ee3bbab3808cb69a1daafea450b45d410ca39c51f151202d60623-9397893568f4d284",
                    "b3fecbfdc3d312ae9d8878e379edabe8913929502b8edfdbeb5202b98023d6f3"),
            new Selection(PinesNativeLevel.CORNER_RETURNS_PROPERTY,
                    "c93f483712de4212b39be7df0ef0cadf243476508966fd8530d28c9e4157e296-9397893568f4d284",
                    "1b9d3334e75be2f697547db83f59b2de1c09265df744a1f050b172b5166bc372"),
            new Selection(WEST_PROPERTY, WEST_REVISION, WEST_COLLISION),
            TOWN);

    private static final List<View> VIEWS = List.of(new View("right-flank", 31, 65.5), new View("inside-gate", 29, 70.8));
    private static final double[] GATE_WALK_X = {22.85, 23.5, 24.5, 25.5, 26.5, 27.5, 28.5, 29.15};

    public static void main(String[] args) throws Exception {
        if (args.length != 3 || !List.of("--isolated", "--packaged", "--ordinary").contains(args[1])) {
            throw new IllegalArgumentException("EightPinesTownRoadReview <output> --isolated|--packaged|--ordinary <signed-packet>");
        }
        Path out = Files.createDirectories(Path.of(args[0]));
        Path packet = Path.of(args[2]);
        boolean packaged = !args[1].equals("--isolated");
        boolean ordinaryMode = args[1].equals("--ordinary");
        clearSelectors();
        var ordinary = ordinaryMode ? verifySelectors(out) : null;
        System.setProperty(WEST_PROPERTY, "true");
        var parent = new HouseMap(SITE);
        check(parent.level().revision().equals(WEST_REVISION) && physics(parent).sha256().equals(WEST_COLLISION),
                "The reference must be exact signed West Arrival");
        System.clearProperty(WEST_PROPERTY);
        var fitted = loadFitted(packet, packaged, ordinary);
        verifyAuthority(parent, fitted);

        var failures = new ArrayList<String>();
        var inherited = EightPinesWestArrivalReview.verifyInheritedApproaches(parent, fitted,
                packet.resolve("runtime-input.tsv"), out, failures);
        for (var view : VIEWS) for (boolean crouch : POSTURES) {
            String name = "town-road-" + view.name() + (crouch ? "-crouched" : "-standing");
            capture(parent, out.resolve(name + "-before.png"), view, crouch);
            capture(fitted, out.resolve(name + "-fitted.png"), view, crouch);
        }
        if (ordinaryMode) {
            capture(ordinary, out.resolve("town-road-ordinary-approach.png"), new View("east van approach", 29.35, 70.2), false);
        }
        int optical = verifyRoadSight(parent, fitted, out, failures);
        int closure = verifyClosure(fitted, out, failures);
        System.out.println("PINES " + parent.level().revision() + " -> " + fitted.level().revision());
        System.out.println("COLLISION " + physics(parent).sha256() + " -> " + physics(fitted).sha256());
        System.out.println("TOWN ROAD " + inherited + " optical controls=" + optical + " closure controls=" + closure
                + " failures=" + failures.size());
        for (String failure : failures) System.err.println(failure);
        check(failures.isEmpty(), "Eight Pines town road failed a runtime control");
    }

    private static HouseMap verifySelectors(Path out) throws Exception {
        var rows = new ArrayList<>(List.of("selection\tproperty\trevision\tcollision_sha256"));
        var ordinary = verifySelection(TOWN, "ordinary", rows);
        for (var selection : SELECTORS) {
            if (!selection.equals(TOWN)) rejectInactive(selection.revision());
        }
        for (var selection : SELECTORS) {
            System.setProperty(selection.property(), "true");
            var named = verifySelection(selection, "only this override", rows);
            if (selection.equals(TOWN)) {
                check(named.nativeInvestigation() == ordinary.nativeInvestigation(), "Named and ordinary Town Road use different scenes");
            } else {
                rejectInactive(TOWN_REVISION);
            }
            System.clearProperty(selection.property());
        }
        for (var selection : SELECTORS) {
            System.setProperty(selection.property(), "true");
            verifySelection(selection, "including preceding overrides", rows);
        }
        clearSelectors();
        var restored = verifySelection(TOWN, "ordinary after clearing overrides", rows);
        check(restored.nativeInvestigation() == ordinary.nativeInvestigation(), "Clearing the review overrides did not restore ordinary Town Road");
        Files.write(out.resolve("town-road-selectors.tsv"), rows);
        return restored;
    }

    private static HouseMap verifySelection(Selection expected, String selection, List<String> rows) {
        var map = new HouseMap(SITE);
        check(map.valid() && map.level().revision().equals(expected.revision()) && physics(map).sha256().equals(expected.collision()),
                "Wrong Eight Pines selection " + selection + " " + expected.property() + " " + map.level().revision());
        check(HouseMap.forNetworkRevision(SITE, expected.revision()).nativeInvestigation() == map.nativeInvestigation(),
                "The active Eight Pines revision did not resolve to the selected scene " + expected.property());
        String property = selection.startsWith("ordinary") ? "" : expected.property();
        rows.add(String.join("\t", selection, property, expected.revision(), expected.collision()));
        return map;
    }

    private static void clearSelectors() {
        System.getProperties().stringPropertyNames().stream().filter(key -> key.startsWith("beckenburg.review.eightPines"))
                .forEach(System::clearProperty);
    }

    private static void rejectInactive(String revision) {
        try {
            HouseMap.forNetworkRevision(SITE, revision);
            throw new AssertionError("Accepted inactive Eight Pines revision " + revision);
        } catch (IllegalArgumentException rejected) {
            check("incompatible level revision".equals(rejected.getMessage()), "Unexpected revision error " + rejected);
        }
    }

    private static HouseMap loadFitted(Path packet, boolean packaged, HouseMap ordinary) throws Exception {
        String folder = packaged ? RESOURCE : "/";
        for (String name : List.of(STEM + ".glb", STEM + ".hcs2", "runtime-input.tsv", "door-schedule.tsv", "source-hashes.tsv")) {
            var resource = PinesNativeLevel.class.getResource(folder + name);
            check(resource != null && (!packaged || resource.getProtocol().equals("jar")), "Missing loaded town road member " + name);
            try (var stream = resource.openStream()) {
                check(Arrays.equals(stream.readAllBytes(), Files.readAllBytes(packet.resolve(name))), "Wrong loaded town road member " + name);
            }
        }
        String inherited = resourceText(WEST_RESOURCE + "runtime-input.tsv");
        String layout = Files.readString(packet.resolve("runtime-input.tsv"));
        check(inherited.substring(inherited.indexOf('\n')).equals(layout.substring(layout.indexOf('\n'))),
                "Changed a signed runtime declaration");
        check(resourceText(WEST_RESOURCE + "door-schedule.tsv").equals(Files.readString(packet.resolve("door-schedule.tsv"))),
                "Changed inherited door schedule");
        HouseMap fitted;
        if (ordinary != null) {
            fitted = ordinary;
        } else if (packaged) {
            System.setProperty(PROPERTY, "true");
            fitted = new HouseMap(SITE);
            check(HouseMap.forNetworkRevision(SITE, fitted.level().revision()).nativeInvestigation() == fitted.nativeInvestigation(),
                    "Active network revision did not serve the town road");
            rejectInactive(EAST_REVISION);
            rejectInactive(WEST_REVISION);
        } else {
            var source = SurveyedNativeLevel.load("wld-16", STEM, "pines", "domestic", folder);
            fitted = new HouseMap(SITE, source.level(), null, source.scene());
        }
        var hash = Files.readAllLines(packet.resolve("source-hashes.tsv")).stream()
                .filter(line -> line.startsWith(STEM + ".hcs2\t")).findFirst().orElseThrow().split("\t")[1];
        check(hash.equals(TOWN_COLLISION) && physics(fitted).sha256().equals(hash), "Wrong town road collision authority");
        check(fitted.level().revision().equals(TOWN_REVISION), "Wrong signed town road revision");
        return fitted;
    }

    private static String resourceText(String name) throws Exception {
        try (var stream = PinesNativeLevel.class.getResourceAsStream(name)) {
            check(stream != null, "Cannot read inherited member " + name);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void verifyAuthority(HouseMap parent, HouseMap fitted) {
        var before = parent.level();
        var after = fitted.level();
        check(parent.valid() && fitted.valid() && RitualSites.valid(parent) && RitualSites.valid(fitted)
                        && before.rooms().equals(after.rooms()) && before.portals().equals(after.portals())
                        && before.sockets().equals(after.sockets()) && before.dock().equals(after.dock())
                        && before.sounds().equals(after.sounds()) && before.water().equals(after.water())
                        && parent.van().placement().equals(fitted.van().placement()) && fitted.van().placement().x() == 26
                        && parent.nativeInvestigation().spaces().equals(fitted.nativeInvestigation().spaces())
                        && parent.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec).toList()
                        .equals(fitted.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec).toList()),
                "Inherited rooms, services, doors, rites or canonical van changed");
    }

    private static int verifyRoadSight(HouseMap parent, HouseMap fitted, Path out, List<String> failures) throws Exception {
        var rows = new ArrayList<>(List.of("view\tcrouch\ttarget_z\tparent_near_terrain\tgrounded_road\tinteractive_road\tearly_first_hits"));
        for (double z : new double[]{76, 80, RESERVE_Z, 87}) {
            for (double x : new double[]{24.9, 26, 27.1}) {
                var support = physics(fitted).support(x, z, 0, 2);
                if (support == null || support.grade() > .25 || fitted.roomAt(x, support.y(), z) >= 0)
                    failures.add("Continuation is missing stable unowned road support at " + x + ", " + z + " " + support);
            }
        }
        for (var view : VIEWS) for (boolean crouch : POSTURES) {
            Vec a = eye(parent, view, crouch), b = eye(fitted, view, crouch);
            if (!a.equals(b)) failures.add("Supported town-road viewpoint moved " + view + " crouch=" + crouch);
            for (double z : new double[]{80, RESERVE_Z}) {
                var sightings = roadSight(parent, fitted, a, b, z);
                rows.add(String.format(Locale.ROOT, "%s\t%b\t%.4f\t%d\t%d\t%d\t%s",
                        view.name(), crouch, z, sightings.parentNearTerrain(), sightings.groundedRoad(), sightings.interactiveRoad(),
                        sightings.firstHits()));
                if (sightings.parentNearTerrain() < 6 || sightings.groundedRoad() < 6 || sightings.interactiveRoad() < 6)
                    failures.add("No sustained change from near terrain to actual road at " + view + " crouch=" + crouch + " z=" + z + " " + sightings);
            }
        }
        Files.write(out.resolve("town-road-optical.tsv"), rows);
        return rows.size() - 1;
    }

    private static RoadSight roadSight(HouseMap parent, HouseMap fitted, Vec a, Vec b, double z) {
        int priorBank = 0, grounded = 0, interactive = 0;
        var firstHits = new TreeMap<String, Integer>();
        for (int i = 0; i <= 140; i++) {
            double x = 23.2 + .04 * i;
            var support = physics(fitted).support(x, z, 0, 2);
            if (support == null || support.grade() > .25) continue;
            Vec below = new Vec(x, support.y() - .06, z);
            Vec above = new Vec(x, support.y() + .09, z);
            var parentHit = physics(parent).firstOpticalHit(a, below);
            var fittedHit = physics(fitted).firstOpticalHit(b, below);
            double previouslyHitZ = hitZ(a, below, parentHit);
            double nowHitZ = hitZ(b, below, fittedHit);
            boolean parentBank = parentHit != null && parentHit.component().equals(TERRAIN) && previouslyHitZ < z - 2;
            if (parentBank) priorBank++;
            if (parentBank && fittedHit != null && fittedHit.component().equals(TERRAIN)
                    && nowHitZ >= Math.max(GATE_Z + 3, z - 3.25)
                    && roadSurfaceAtHit(fitted, b, below, fittedHit, nowHitZ)) {
                grounded++;
                if (fitted.clearLineOfSight(b.x(), b.y(), b.z(), above.x(), above.y(), above.z())) interactive++;
            } else if (fittedHit != null) {
                double hitY = b.y() + (below.y() - b.y()) * fittedHit.fraction();
                String contact = String.format(Locale.ROOT, "%s y=%.1f z=%.1f", fittedHit.component(), hitY, nowHitZ);
                firstHits.merge(contact, 1, Integer::sum);
            }
        }
        return new RoadSight(priorBank, grounded, interactive, firstHits);
    }

    private static double hitZ(Vec start, Vec end, AuthoredSitePhysics.OpticalHit hit) {
        return hit == null ? Double.NaN : start.z() + (end.z() - start.z()) * hit.fraction();
    }

    private static boolean roadSurfaceAtHit(HouseMap fitted, Vec start, Vec end,
                                            AuthoredSitePhysics.OpticalHit hit, double z) {
        double x = start.x() + (end.x() - start.x()) * hit.fraction();
        double y = start.y() + (end.y() - start.y()) * hit.fraction();
        var ground = physics(fitted).support(x, z, y, .04);
        return ground != null && ground.grade() <= .25 && fitted.roomAt(x, ground.y(), z) < 0;
    }

    private static int verifyClosure(HouseMap fitted, Path out, List<String> failures) throws Exception {
        var rows = new ArrayList<>(List.of("probe\tx\tposture_or_mode\tend_z\tcontact"));
        for (double[] pair : new double[][]{{23.2423529412, 23.3421176471}, {27.9595294118, 28.0592941176}}) {
            for (double y : new double[]{.75, 1.54}) {
                for (int direction : new int[]{-1, 1}) {
                    double from = GATE_Z - direction * .4, to = GATE_Z + direction * .4;
                    var bar = physics(fitted).firstOpticalHit(new Vec(pair[0], y, from), new Vec(pair[0], y, to));
                    var slit = physics(fitted).firstOpticalHit(new Vec(pair[1], y, from), new Vec(pair[1], y, to));
                    if (bar == null || !bar.component().startsWith(GATE) || !bar.component().contains(" bar ") || slit != null)
                        failures.add("Grille did not alternate real optical bar and slit at " + pair[0] + " height=" + y + " direction=" + direction);
                    rows.add("bar-and-slit\t" + pair[0] + "\t" + y + "/" + direction + "\t" + to + "\t" + bar + "/" + slit);
                }
            }
            var slit = new Vec(pair[1], .62, GATE_Z);
            var blockers = physics(fitted).diagnosticBodyBlockers(slit, HunterPosture.CROUCH_HEIGHT, RADIUS);
            if (!physics(fitted).bodyBlocked(slit, HunterPosture.CROUCH_HEIGHT, RADIUS)
                    || blockers.stream().noneMatch(name -> name.startsWith(GATE) && name.contains(" bar ")))
                failures.add("Open optical slit admits a tucked capsule at " + slit + " " + blockers);
            rows.add("slit-body\t" + slit.x() + "\tcrouched\t" + slit.z() + "\t" + String.join("|", blockers));
        }
        for (int i = 0; i <= 85; i++) {
            var feet = new Vec(21.75 + .10 * i, .62, GATE_Z);
            var blockers = physics(fitted).diagnosticBodyBlockers(feet, HunterPosture.CROUCH_HEIGHT, RADIUS);
            if (!physics(fitted).bodyBlocked(feet, HunterPosture.CROUCH_HEIGHT, RADIUS)
                    || blockers.stream().noneMatch(name -> name.startsWith(GATE)))
                failures.add("Raised capsule does not contact the gate or its piers at " + feet + " " + blockers);
            rows.add("gate-span-body\t" + feet.x() + "\tcrouched\t" + feet.z() + "\t" + String.join("|", blockers));
        }
        for (double x : GATE_WALK_X) for (boolean crouch : POSTURES) {
            double height = HunterPosture.height(crouch);
            Vec feet = supported(fitted, x, 72.68, crouch);
            for (int step = 0; step < 24; step++) {
                var next = fitted.resolveMove(feet, x, feet.z() + .055, height);
                if (next == null) break;
                feet = next;
            }
            var hit = physics(fitted).diagnosticBodyBlockers(new Vec(x, feet.y(), feet.z() + .055), height, RADIUS);
            if (feet.z() < 72.9 || feet.z() >= GATE_Z || fitted.roomAt(x, feet.y(), feet.z()) != STAGING
                    || hit.stream().noneMatch(name -> name.startsWith(GATE)))
                failures.add("Player did not stop at the physical gate " + feet + " crouch=" + crouch + " " + hit);
            rows.add("walk\t" + x + "\t" + crouch + "\t" + feet.z() + "\t" + String.join("|", hit));
        }
        for (double x : new double[]{23.5, 25.5, 27.5, 28.8}) for (double dx : new double[]{-.18, 0, .18}) {
            for (double speed : new double[]{3.1, 4.65}) for (boolean raw : POSTURES) {
                var jump = jump(fitted, x, dx, speed, raw);
                var landing = physics(fitted).support(jump.end().x(), jump.end().z(), jump.end().y(), .08);
                if (!jump.landed() || jump.leftStaging() || jump.furthestZ() >= GATE_Z || !jump.gateContact()
                        || landing == null || Math.abs(landing.y() - jump.end().y()) > .04) {
                    var ground = physics(fitted).support(jump.end().x(), jump.end().z(), 0, .45);
                    var feet = new Vec(jump.end().x(), ground == null ? 0 : ground.y(), jump.end().z());
                    var blockers = physics(fitted).diagnosticBodyBlockers(feet, HunterPosture.CROUCH_HEIGHT, RADIUS);
                    failures.add("Gate jump failed supported owned landing x=" + x + " dx=" + dx + " speed=" + speed
                            + " raw=" + raw + " " + jump + " ground blockers=" + blockers);
                }
                rows.add("jump\t" + x + "\t" + speed + "/" + dx + "/" + raw + "\t" + jump.end().z() + "\t" + jump.gateContact());
            }
        }
        for (double x : new double[]{22.1, 29.8}) {
            var ghost = new LanGhostSpatial(fitted, STAGING);
            try {
                int tick = approach(ghost, 26, 60, 0);
                if (x < 26) {
                    tick = approach(ghost, 20.4, 60, tick);
                    tick = approach(ghost, 20.4, 71.8, tick);
                    ghost.configureSpeed(50);
                    tick = approach(ghost, 21.25, 72.22, tick, .083);
                    tick = approach(ghost, 21.68, 72.4, tick, .083);
                    tick = approach(ghost, x, 72.6, tick, .083);
                    ghost.configureSpeed(100);
                } else {
                    tick = approach(ghost, 31.6, 60, tick);
                    tick = approach(ghost, 31.6, 72.68, tick);
                    tick = approach(ghost, x, 72.68, tick);
                }
                for (int i = 0; i < 12; i++) ghost.step(0, 100, ++tick);
                failures.add("Host-owned ghost crossed the closed gate at " + x);
            } catch (IllegalArgumentException rejected) {
                var pose = ghost.pose();
                var hit = physics(fitted).diagnosticBodyBlockers(new Vec(pose.x(), pose.y(), pose.z() + .31),
                        HunterPosture.STANDING_HEIGHT, RADIUS);
                if (!"spectral room boundary; use DRIFT".equals(rejected.getMessage()) || pose.room() != STAGING
                        || Math.abs(pose.x() - x) > .18 || pose.z() < 72.43 || pose.z() >= GATE_Z
                        || hit.stream().noneMatch(name -> name.startsWith(GATE)))
                    failures.add("Ghost stop did not identify the authored gate " + pose + " " + hit + " " + rejected);
                rows.add("ghost\t" + x + "\tstanding\t" + pose.z() + "\t" + String.join("|", hit));
            }
        }
        Files.write(out.resolve("town-road-closure.tsv"), rows);
        return rows.size() - 1;
    }

    private static Jump jump(HouseMap map, double x, double dx, double speed, boolean raw) {
        Vec feet = supported(map, x, 72.7, false);
        double height = HunterPosture.CROUCH_HEIGHT;
        boolean[] gateContact = {false};
        var collision = new DefaultPlayerMotion.Collision() {
            public boolean clear(double x, double y, double z, double height) {
                var point = new Vec(x, y, z);
                boolean clear = raw ? !physics(map).bodyBlocked(point, height, RADIUS) : map.airborneClear(x, y, z, height);
                if (!clear && z > 73 && physics(map).diagnosticBodyBlockers(point, height, RADIUS).stream()
                        .anyMatch(name -> name.startsWith(GATE))) gateContact[0] = true;
                return clear;
            }
            public double landing(double x, double z, double from, double to) { return map.jumpLanding(x, z, from, to); }
        };
        var motion = new DefaultPlayerMotion();
        motion.jump(feet.x(), feet.y(), feet.z(), dx * speed, Math.sqrt(1 - dx * dx) * speed, height, collision);
        double furthest = feet.z();
        boolean leftStaging = false;
        for (int tick = 0; tick < 250 && motion.airborne(); tick++) {
            motion.advance(.01, height, collision);
            furthest = Math.max(furthest, motion.z());
            leftStaging |= map.roomAt(motion.x(), motion.y(), motion.z()) != STAGING;
        }
        return new Jump(new Vec(motion.x(), motion.y(), motion.z()), furthest, !motion.airborne(), leftStaging, gateContact[0]);
    }

    private static int approach(LanGhostSpatial ghost, double x, double z, int tick) {
        return approach(ghost, x, z, tick, .16);
    }

    private static int approach(LanGhostSpatial ghost, double x, double z, int tick, double tolerance) {
        for (int i = 0; i < 120; i++) {
            double dx = x - ghost.pose().x(), dz = z - ghost.pose().z(), length = Math.hypot(dx, dz);
            if (length <= tolerance) return tick;
            ghost.step((int)Math.round(dx / length * 100), (int)Math.round(dz / length * 100), ++tick);
        }
        throw new IllegalArgumentException("Ghost could not reach staging waypoint " + x + ", " + z);
    }

    private static void capture(HouseMap map, Path path, View view, boolean crouch) throws Exception {
        var viewEye = eye(map, view, crouch);
        var renderer = new SceneRenderer();
        renderer.setRenderSize(880, 580);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.x = viewEye.x();
        renderer.z = viewEye.z();
        renderer.eyeHeight = viewEye.y();
        renderer.yaw = Math.atan2(26 - viewEye.x(), 80 - viewEye.z());
        renderer.pitch = Math.atan2(.95 - renderer.eyeHeight, Math.hypot(26 - viewEye.x(), 80 - viewEye.z()));
        renderer.environmentLight = 1.45;
        renderer.weatherModule().setTimeOfDay(.52);
        renderer.drawNetwork(map, List.of(), -1, 0);
        check(ImageIO.write(renderer.image(), "png", path.toFile()), "Could not render " + path);
    }

    private static Vec eye(HouseMap map, View view, boolean crouch) {
        var feet = supported(map, view.x(), view.z(), crouch);
        return new Vec(feet.x(), feet.y() + HunterPosture.eye(crouch), feet.z());
    }

    private static Vec supported(HouseMap map, double x, double z, boolean crouch) {
        var support = physics(map).support(x, z, 0, .45);
        check(support != null, "No staging support at " + x + ", " + z);
        var feet = new Vec(x, support.y(), z);
        check(map.roomAt(x, feet.y(), z) == STAGING && HunterPosture.fits(map, feet, crouch),
                "Staging pose does not fit " + feet + " crouch=" + crouch);
        return feet;
    }

    private static AuthoredSitePhysics physics(HouseMap map) { return map.nativeInvestigation().physics(); }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
