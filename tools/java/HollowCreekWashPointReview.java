package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Socket;
import org.beckenburg.LevelDefinition.Vec;

/** Verifies the signed camp choices and the wash point in the actual game archive. */
final class HollowCreekWashPointReview {
    private static final HouseMap.Site SITE = HouseMap.Site.HOLLOW_CREEK;
    private static final String LEGACY = "native-site-v1-91bcce0d098df35d";
    private static final String FURNISHINGS = "native-site-v1-e982a6e5e9ec43ae";
    private static final String PICNIC = "native-site-v1-c4abb588a6feb1ea";
    private static final String WASH = "native-site-v1-e90734effc3c8df5";
    private static final String SCENE = "d2aae5f3ed97262d4a52b63a87de8841beba875fb7f757fc7bc890ef76952cee";
    private static final String PHYSICS = "19832e8374a61bfa6d3fdb4754283a6f5d41b31e033a50a04a078d5b5775871a";
    private static final String MODEL = "e80cf9a222cd30213b0ebc6743846b694de2b734031266d2d1dcb95f644f9986";
    private static final double[] HEIGHTS = { HunterPosture.STANDING_HEIGHT, HunterPosture.CROUCH_HEIGHT };

    private record Pose(String name, double x, double z, double eye, Vec target) {}

    private static void check(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }

    private static void rejects(Runnable action, String reason) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError(reason);
    }

    private static LevelDefinition selected(String revision, int count, String physicsSha) {
        var map = new HouseMap(SITE);
        var level = map.level();
        check(level.revision().equals(revision), "Unexpected revision " + level.revision());
        check(HollowCreekScene.instances(level).size() == count, "Unexpected scene instances " + revision);
        check(HollowCreekLevel.physics(level).sha256().equals(physicsSha), "Unexpected collision " + revision);
        return level;
    }

    private static void checkNetwork(LevelDefinition picnic, LevelDefinition wash) {
        var mounted = HouseMap.forNetworkRevision(SITE, wash.revision()).level();
        check(HollowCreekLevel.physics(mounted) == HollowCreekLevel.physics(wash)
            && HollowCreekScene.instances(mounted) == HollowCreekScene.instances(wash), "Network selection lost signed scene or collision");
        rejects(() -> HouseMap.forNetworkRevision(SITE, picnic.revision()), "Wrong selected network revision accepted");

        var binding = wash.socket("native_scene", 13);
        check(binding.id().equals("hc-native-scene-wash-point") && binding.style().equals(SCENE + "|" + PHYSICS),
            "Wash socket is missing its signed manifest");
        var replacement = new Socket(binding.id(), binding.type(), binding.room(), binding.x(), binding.y(),
            binding.z(), binding.yaw(), picnic.socket("native_scene", 13).style());
        var sockets = wash.sockets().stream().map(socket -> socket.equals(binding) ? replacement : socket).toList();
        var mismatched = new LevelDefinition(wash.id(), "native-site-v1", wash.title(), wash.rooms(), wash.portals(),
            wash.stairs(), wash.voids(), wash.props(), sockets, wash.colliders(), wash.dock(), wash.ambience(), wash.water(), wash.sounds());
        rejects(() -> HollowCreekLevel.physics(mismatched), "Wrong collision signature accepted");
        rejects(() -> HollowCreekScene.instances(mismatched), "Wrong scene signature accepted");
        System.clearProperty(HollowCreekLevel.WASH_POINT_PROPERTY);
        rejects(() -> HouseMap.forNetworkRevision(SITE, wash.revision()), "Wrong advertised network revision accepted");
        check(HollowCreekLevel.physics(wash) == HollowCreekLevel.physics(mounted)
            && HollowCreekScene.instances(wash) == HollowCreekScene.instances(mounted), "Live map changed after property toggle");
    }

    private static Vec ground(AuthoredSitePhysics physics, double x, double z) {
        var support = physics.support(x, z, .4, .65);
        return support == null ? null : new Vec(x, support.y(), z);
    }

    private static boolean usable(AuthoredSitePhysics physics, Vec at) {
        return at != null && physics.traversable(at, HEIGHTS[0]) && physics.traversable(at, HEIGHTS[1]);
    }

    private static boolean travel(AuthoredSitePhysics physics, Vec from, Vec to, double height) {
        if (from == null || to == null || !physics.traversable(from, height)) return false;
        int steps = (int)Math.ceil(Math.hypot(to.x()-from.x(), to.z()-from.z()) / .05);
        var at = from;
        for (int i = 1; i <= steps; i++) {
            double t = (double)i / steps;
            at = physics.resolveMove(at, from.x()+(to.x()-from.x())*t, from.z()+(to.z()-from.z())*t, height);
            if (at == null) return false;
        }
        return true;
    }

    private static boolean bothWays(AuthoredSitePhysics physics, Vec from, Vec to) {
        for (double height : HEIGHTS)
            if (!travel(physics, from, to, height) || !travel(physics, to, from, height)) return false;
        return true;
    }

    private static String checkApproach(AuthoredSitePhysics before, AuthoredSitePhysics after,
        double ax, double az, double bx, double bz, double width) {
        double dx = bx-ax, dz = bz-az, length = Math.hypot(dx, dz);
        int points = 0, sweeps = 0;
        for (int lane = -5; lane <= 5; lane++) {
            double offset = lane * (width / 2 - .22) / 5.0;
            Vec previous = null, priorFit = null;
            for (int i = 0; i <= 100; i++) {
                double x = ax + dx*i/100 - dz/length*offset, z = az + dz*i/100 + dx/length*offset;
                var base = ground(before, x, z);
                var fitted = ground(after, x, z);
                check(usable(before, base) && usable(after, fitted) && Math.abs(base.y()-fitted.y()) < .00001,
                    "Washhouse approach moved or narrowed at " + x + ", " + z);
                points++;
                if (previous != null) {
                    check(bothWays(before, previous, base) && bothWays(after, priorFit, fitted), "Washhouse sweep blocked at " + base);
                    sweeps++;
                }
                previous = base;
                priorFit = fitted;
            }
        }
        return points + "\t" + sweeps;
    }

    private static void checkStation(AuthoredSitePhysics before, AuthoredSitePhysics after) {
        var junction = ground(after, 49, 54);
        var front = ground(after, 49.71, 53.49);
        var bend = ground(after, 49.66, 52.72);
        var handle = ground(after, 50.01, 52.72);
        check(bothWays(after, junction, front) && bothWays(after, junction, bend) && bothWays(after, bend, handle),
            "New working stations must have both standing and crouched round trips");
        var eye = new Vec(front.x(), front.y()+1.22, front.z());
        var outlet = after.firstOpticalHit(eye, new Vec(50.19, .92735, 53.21));
        check(outlet != null && outlet.component().startsWith("Hollow Creek wash point"), "Outward spout is obstructed " + outlet);
        var rim = after.firstOpticalHit(new Vec(49.89, .92735, 53.265), new Vec(50.30, .92735, 53.265));
        var bore = after.firstOpticalHit(new Vec(49.89, .92735, 53.21), new Vec(50.30, .92735, 53.21));
        check(rim != null && rim.component().contains("open spout ferrule") && bore != null
            && bore.component().contains("recessed spout throat") && .41*(bore.fraction()-rim.fraction()) > .055,
            "Spout has lost its measured recess");
        var operator = new Vec(handle.x(), handle.y()+1.44, handle.z());
        var grip = after.firstOpticalHit(operator, new Vec(50.83, 2.022, 52.75));
        check(grip != null && grip.component().contains("iron pump"), "Handle is obstructed " + grip);
        var pail = after.firstOpticalHit(new Vec(50.095, .82, 53.21), new Vec(50.095, .30, 53.21));
        check(pail != null && pail.component().contains("galvanized pail"), "Pail is outside the spout receiver");
        var ground = before.support(49, 54, .30, .03);
        check(ground != null && Math.abs(junction.y()-ground.y()) < .00002 && usable(after, junction),
            "Cleansing owner lost clearance");
        System.out.println("PASS wash point working positions " + front + " and " + handle);
    }

    private static void capture(HouseMap map, Path directory) throws Exception {
        var physics = HollowCreekLevel.physics(map.level());
        var out = Files.createDirectories(directory);
        var renderer = new SceneRenderer();
        renderer.setRenderSize(880, 620);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.setLampHardware(EquipmentTiers.Tier.III, false);
        renderer.roomLights = new RoomLighting();
        renderer.environmentLight = 1.35;
        renderer.lamp = true;
        var receipt = new StringBuilder("pose\tx\ty\tz\tsha256\n");
        for (var pose : List.of(
            new Pose("wash-approach", 47.88, 54.72, 1.62, new Vec(50.60, 1.10, 53.37)),
            new Pose("wash-spout", 49.24, 54.15, 1.62, new Vec(50.53, 1.14, 53.37)),
            new Pose("pail-bearing", 49.71, 53.49, .92, new Vec(50.43, .77, 53.23)))) {
            var at = ground(physics, pose.x(), pose.z());
            check(usable(physics, at), "Unsupported camera " + pose);
            renderer.x = at.x();
            renderer.z = at.z();
            renderer.eyeHeight = at.y() + pose.eye();
            var t = pose.target();
            renderer.pitch = Math.atan2(t.y()-renderer.eyeHeight, Math.hypot(t.x()-at.x(), t.z()-at.z()));
            renderer.yaw = Math.atan2(t.x()-at.x(), t.z()-at.z());
            renderer.drawNetwork(map, List.of(), -1, 2.5);
            var png = out.resolve(pose.name()+".png");
            ImageIO.write(renderer.image(), "png", png.toFile());
            var hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(png)));
            receipt.append(pose.name()).append('\t').append(at.x()).append('\t').append(at.y())
                .append('\t').append(at.z()).append('\t').append(hash).append('\n');
        }
        Files.writeString(out.resolve("captures.tsv"), receipt);
    }

    public static void main(String[] args) throws Exception {
        var out = Files.createDirectories(Path.of(args[0]));
        System.clearProperty(HollowCreekLevel.WASH_POINT_PROPERTY);
        System.clearProperty(HollowCreekLevel.PICNIC_PROPERTY);
        System.clearProperty(HollowCreekLevel.FURNISHING_PROPERTY);
        selected(LEGACY, 598, "0f961b9d63f826381e860837f37f21448f74d2728015c3578b6ca9b048b4c4e4");
        System.setProperty(HollowCreekLevel.FURNISHING_PROPERTY, "true");
        selected(FURNISHINGS, 601, "fb7f5c376b2c3e65ac33c4dee156e06bfc3df3b4fe583693c1d302ad3328aaf7");
        System.setProperty(HollowCreekLevel.PICNIC_PROPERTY, "true");
        var picnic = selected(PICNIC, 602, "d215ed6d8a82e1f2ff3ba4d7b1a5dd22c85e3a1fe067b08a6d32853d8b35b0ce");
        var beforeMap = new HouseMap(SITE);
        System.setProperty(HollowCreekLevel.WASH_POINT_PROPERTY, "true");
        var afterMap = new HouseMap(SITE);
        var wash = selected(WASH, 603, PHYSICS);
        var instances = HollowCreekScene.instances(wash);
        var pump = instances.stream().filter(m -> m.id().equals("level_hc_native_390_0")).findFirst().orElseThrow();
        check(instances.size() == 603 && pump.sha().equals(MODEL)
            && HollowCreekScene.model(pump).triangles().size() == 848, "Signed pump model failed");
        check(wash.rooms().equals(picnic.rooms()) && wash.portals().equals(picnic.portals()) && wash.dock().equals(picnic.dock())
            && wash.sockets().stream().filter(s -> !s.type().equals("native_scene")).toList()
                .equals(picnic.sockets().stream().filter(s -> !s.type().equals("native_scene")).toList()),
            "Retained rooms, paths, van or service sockets changed");
        checkNetwork(picnic, wash);

        var before = HollowCreekLevel.physics(picnic);
        var after = HollowCreekLevel.physics(wash);
        check(after.sha256().equals(PHYSICS) && after.componentCount() == before.componentCount()+6
            && after.triangleCount() == before.triangleCount()+848, "Signed collision does not match fitted model bounds");
        checkStation(before, after);
        var north = checkApproach(before, after, 42, 58.941176, 49, 54, 2.0);
        var south = checkApproach(before, after, 44, 48, 49, 54, 1.5);
        var report = "PASS selections " + LEGACY + " " + FURNISHINGS + " " + PICNIC + " " + wash.revision()
            + "\nPASS signed scene, collision, network handshake and mismatch rejection\n"
            + "washhouse_approach\tstanding_and_crouched_points\tbidirectional_sweeps\n"
            + "north\t" + north + "\nsouth\t" + south + "\n";
        Files.writeString(out.resolve("washhouse-approaches.tsv"),
            "approach\tstanding_and_crouched_points\tbidirectional_sweeps\n"
                + "north\t" + north + "\nsouth\t" + south + "\n");
        System.out.print(report);
        capture(beforeMap, out.resolve("before"));
        capture(afterMap, out.resolve("fitted"));
    }
}
