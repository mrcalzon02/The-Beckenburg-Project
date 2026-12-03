package org.beckenburg;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.editor.DefaultPlayerMotion;

/** Replays the two reported reception jumps and nearby doorway controls on ordinary Eight Pines. */
final class EightPinesReceptionJumpReview {
    private static final String PRIOR_ARCHIVE = "9dd61916d1d1692c877de387960b8e2807570aee45402536fd5c9c97cfe62262";
    private static final String REVISION = "c313cf0ddfbe4e359d3396af7a7aaf9311b5df2af8daddc292bb7b70f3bf1c34-9397893568f4d284";
    private static final String COLLISION = "9c4d25697726ff83993f03371caa10c37fa3fc712ab86c03d3a572b455c3893a";
    private static final String LEAF = "f1f0c2d39023e8c172fc8c85e20520f9a7d1d9d4ee8b380c57aacf4ce4530ed9";
    private static final int DOOR = 1401, RECEPTION = 4, DRIVE = 13;
    private static final double STEP = .01, SPRINT = 4.65, RADIUS = .22;

    private record Launch(double x, double z, double dx, double dz) {}
    private record Flight(Vec feet, boolean airborne, int steps, List<Integer> owners) {}
    private record Approach(Vec feet, boolean complete, List<Integer> owners) {}

    private static final List<Launch> RECEPTIONS = List.of(
            new Launch(18.65, 50.35, -1, -.5), new Launch(18.65, 50.40, -1, -.5));
    private static final List<Vec> STALLS = List.of(
            new Vec(17.73500098360706, .9406000059500005, 50.14204567809255),
            new Vec(17.610228390462566, .9220000061250003, 50.1712502459018));
    private static final List<Vec> OPEN_LANDINGS = List.of(
            new Vec(17.693410119, 0, 50.121250246), new Vec(17.610228390, 0, 50.171250246));

    public static void main(String[] args) throws Exception {
        check(args.length == 1 || args.length == 2 && List.of("--before", "--town-road").contains(args[1]),
                "EightPinesReceptionJumpReview <output> [--before|--town-road]");
        check(System.getProperties().stringPropertyNames().stream().noneMatch(key -> key.startsWith("beckenburg.review.")),
                "Use ordinary dispatch without review overrides");
        boolean before = args.length == 2 && args[1].equals("--before");
        boolean townRoad = args.length == 2 && args[1].equals("--town-road");
        Path out = Files.createDirectories(Path.of(args[0]));
        if (before) verifyBeforeArchive();
        if (townRoad) System.setProperty(PinesNativeLevel.TOWN_ROAD_PROPERTY, "true");

        var map = new HouseMap(HouseMap.Site.PINES);
        check(map.valid() && map.level().id().equals("wld-16") && map.nativeInvestigation() != null
                        && HouseMap.forNetworkRevision(HouseMap.Site.PINES, map.level().revision()).nativeInvestigation() == map.nativeInvestigation(),
                "Dispatch did not open a signed Eight Pines scene");
        if (before || townRoad) {
            check(map.level().revision().equals(REVISION) && map.nativeInvestigation().physics().sha256().equals(COLLISION),
                    "Historical controls require exact signed Town Road");
        }
        var door = map.nativeInvestigation().doors().stream().filter(candidate -> candidate.spec().portal().id() == DOOR)
                .findFirst().orElseThrow();
        check(door.spec().leafSourceSha256().equals(LEAF) && !map.doorOpen(DOOR), "Reception leaf or initial state changed");

        var rows = new ArrayList<>(List.of("check\tcondition\tx\tfeet_y\tz\tcompleted\towners\tsteps"));
        var collision = before ? beforeCollision(map) : map.playerJumpCollision();
        verifyHardware(map, door, collision, before, rows);
        verifyReceptionJumps(map, collision, false, before, rows);
        verifyThreshold(map, false, rows);
        verifyBoundaries(map, collision, rows);
        capture(map, out.resolve("reception-jamb-closed.png"));

        map.toggleDoor(DOOR, System.nanoTime() - 1_000_000_000L);
        check(map.doorOpen(DOOR), "Reception door did not open for the controls");
        verifyReceptionJumps(map, collision, true, before, rows);
        verifyThreshold(map, true, rows);
        capture(map, out.resolve("reception-jamb-open.png"));

        Files.write(out.resolve("reception-jumps.tsv"), rows);
        System.out.println("PINES " + map.level().revision() + " collision=" + map.nativeInvestigation().physics().sha256());
        System.out.println("DEV-889 " + (before ? "original closed stalls reproduced" : "both closed jumps land")
                + ", open jump and walking controls pass, " + (rows.size() - 1) + " probes");
    }

    private static void verifyBeforeArchive() throws Exception {
        Path file = Path.of(HouseMap.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        var digest = MessageDigest.getInstance("SHA-256");
        try (var input = new DigestInputStream(Files.newInputStream(file), digest)) {
            input.transferTo(OutputStream.nullOutputStream());
        }
        check(HexFormat.of().formatHex(digest.digest()).equals(PRIOR_ARCHIVE), "Use the exact retained archive for --before");
    }

    private static DefaultPlayerMotion.Collision beforeCollision(HouseMap map) {
        return new DefaultPlayerMotion.Collision() {
            public boolean clear(double x, double y, double z, double height) { return map.airborneClear(x, y, z, height); }
            public double landing(double x, double z, double from, double to) { return map.jumpLanding(x, z, from, to); }
        };
    }

    private static DefaultPlayerMotion.Collision withoutLateralDescent(DefaultPlayerMotion.Collision collision) {
        return new DefaultPlayerMotion.Collision() {
            public boolean clear(double x, double y, double z, double height) { return collision.clear(x, y, z, height); }
            public double landing(double x, double z, double from, double to) { return collision.landing(x, z, from, to); }
        };
    }

    private static void verifyHardware(HouseMap map, NativeInvestigationDoor door, DefaultPlayerMotion.Collision collision,
                                       boolean before, List<String> rows) throws Exception {
        var pose = door.closedPose();
        var faces = pose.model().triangles();
        check(faces.size() == 712, "The signed door face count changed");
        // The signed GLB orders the handle mesh's 168 triangles before the slab and trim.
        var panelFaces = faces.subList(168, faces.size());
        var panel = AuthoredSitePhysics.meshObstacles("Reception slab and trim", new GlbProps.Model(panelFaces));
        double height = HunterPosture.CROUCH_HEIGHT;
        for (var stall : STALLS) {
            var handle = new Vec(stall.x(), stall.y() - .02, stall.z());
            check(pose.physics().bodyBlocked(handle, height, RADIUS) && !panel.bodyBlocked(handle, height, RADIUS)
                            && !map.airborneClear(handle.x(), handle.y(), handle.z(), height)
                            && !collision.clear(handle.x(), handle.y(), handle.z(), height),
                    "Ordinary capsule contact with the real handle changed at " + handle);
            if (!before) check(collision.allowLateralDescent(handle.x(), handle.y(), handle.z(), height),
                    "The actual jump adapter did not identify handle-only descent contact " + handle);
            var floor = standingGround(map, stall.x(), stall.z(), DRIVE);
            check(HunterPosture.fits(map, floor, true) && !HunterPosture.fits(map, floor, false),
                    "Standing or crouched clearance beside the closed handle changed " + floor);
            row(rows, "handle-only capsule contact", "closed", handle, true, List.of(DRIVE), 0);
        }
        var portal = door.spec().portal();
        var slab = new Vec(portal.x(), .55, portal.z());
        check(panel.bodyBlocked(slab, height, RADIUS) && !collision.clear(slab.x(), slab.y(), slab.z(), height),
                "The jump controller admitted a capsule inside the closed slab " + slab);
        if (!before) check(!collision.allowLateralDescent(slab.x(), slab.y(), slab.z(), height),
                "The actual jump adapter allowed descent recovery through the closed slab " + slab);
        check(!map.clearLineOfSight(portal.x(), 1.3, portal.z() + .55, portal.x(), 1.3, portal.z() - .55),
                "The closed leaf lost its optical barrier");
        row(rows, "slab body and optics", "closed", slab, true, List.of(), 0);
    }

    private static void verifyReceptionJumps(HouseMap map, DefaultPlayerMotion.Collision collision, boolean open,
                                             boolean before, List<String> rows) {
        for (int i = 0; i < RECEPTIONS.size(); i++) {
            var launch = RECEPTIONS.get(i);
            var flight = jump(map, launch, collision);
            var condition = (open ? "open" : "closed") + " Z" + launch.z();
            if (!before) {
                var control = jump(map, launch, withoutLateralDescent(collision));
                if (open) {
                    check(control.equals(flight), "Recovery changed an open reception jump " + condition + " " + control + " -> " + flight);
                } else {
                    verifyStall(control, i, condition);
                    row(rows, "recovery disabled", condition, control.feet(), !control.airborne(), control.owners(), control.steps());
                }
            }
            if (before && !open) {
                verifyStall(flight, i, condition);
            } else {
                verifyLanded(map, flight, "reception jump " + condition);
                if (open) {
                    check(distance(flight.feet(), OPEN_LANDINGS.get(i)) < 1e-6,
                            "The open reception trajectory changed " + condition + " " + flight);
                } else {
                    var stall = STALLS.get(i);
                    double shift = Math.hypot(flight.feet().x() - stall.x(), flight.feet().z() - stall.z());
                    check(shift > 0 && shift < .051 && flight.steps() < 70,
                            "Expected prompt grade-level recovery next to the original stall " + condition + " " + flight);
                }
            }
            row(rows, "oblique sprint jump", condition, flight.feet(), !flight.airborne(), flight.owners(), flight.steps());
        }
    }

    private static void verifyStall(Flight flight, int index, String condition) {
        check(flight.airborne() && distance(flight.feet(), STALLS.get(index)) < 1e-7 && flight.owners().equals(List.of(DRIVE)),
                "The reported stall did not reproduce " + condition + " " + flight);
    }

    private static void verifyBoundaries(HouseMap map, DefaultPlayerMotion.Collision collision, List<String> rows) {
        var names = List.of("closed reception slab", "solid reception wall", "west return", "town gate");
        var launches = List.of(new Launch(18, 50.55, 0, -1), new Launch(19.35, 50.85, 0, -1),
                new Launch(19.5, 65, -1, 0), new Launch(27.5, 72.7, 0, 1));
        for (int i = 0; i < launches.size(); i++) {
            var flight = jump(map, launches.get(i), collision);
            verifyLanded(map, flight, names.get(i));
            var control = jump(map, launches.get(i), withoutLateralDescent(collision));
            check(control.equals(flight), "Recovery changed a non-handle boundary " + names.get(i) + " " + control + " -> " + flight);
            row(rows, "boundary sprint jump", names.get(i), flight.feet(), !flight.airborne(), flight.owners(), flight.steps());
        }
    }

    private static Flight jump(HouseMap map, Launch launch, DefaultPlayerMotion.Collision collision) {
        var start = standingGround(map, launch.x(), launch.z(), DRIVE);
        check(HunterPosture.fits(map, start, false), "No standing launch support " + start);
        var motion = new DefaultPlayerMotion();
        double scale = SPRINT / Math.hypot(launch.dx(), launch.dz());
        double height = HunterPosture.CROUCH_HEIGHT;
        motion.jump(start.x(), start.y(), start.z(), launch.dx() * scale, launch.dz() * scale, height, collision);
        var owners = new LinkedHashSet<>(List.of(DRIVE));
        int ticks = 0;
        while (ticks < 250 && motion.airborne()) {
            motion.advance(STEP, height, collision);
            owners.add(map.roomAt(motion.x(), motion.y(), motion.z()));
            ticks++;
        }
        return new Flight(new Vec(motion.x(), motion.y(), motion.z()), motion.airborne(), ticks, List.copyOf(owners));
    }

    private static void verifyLanded(HouseMap map, Flight flight, String label) {
        var ground = standingGround(map, flight.feet().x(), flight.feet().z(), DRIVE);
        check(!flight.airborne() && flight.owners().equals(List.of(DRIVE)) && Math.abs(flight.feet().y() - ground.y()) < 1e-6
                        && HunterPosture.fits(map, flight.feet(), true),
                "Expected an owned, supported landing for " + label + " " + flight);
    }

    private static void verifyThreshold(HouseMap map, boolean open, List<String> rows) {
        for (boolean crouch : new boolean[]{false, true}) for (boolean inward : new boolean[]{true, false}) {
            int startOwner = inward ? DRIVE : RECEPTION, endOwner = inward ? RECEPTION : DRIVE;
            double startZ = inward ? 50.85 : 49.12, endZ = inward ? 49.12 : 50.85;
            var start = standingGround(map, 18, startZ, startOwner);
            var track = walk(map, start, endZ, crouch, startOwner);
            var owners = open ? List.of(startOwner, endOwner) : List.of(startOwner);
            var condition = (open ? "open" : "closed") + (crouch ? " crouched" : " standing") + (inward ? " inward" : " outward");
            check(track.complete() == open && track.owners().equals(owners) && HunterPosture.fits(map, track.feet(), crouch),
                    "Reception threshold crossing changed " + condition + " " + track);
            row(rows, "ordinary threshold walk", condition, track.feet(), track.complete(), track.owners(), 0);
        }
    }

    private static Approach walk(HouseMap map, Vec start, double endZ, boolean crouch, int owner) {
        var feet = start;
        var owners = new LinkedHashSet<>(List.of(owner));
        for (int i = 1; i <= 40; i++) {
            double z = start.z() + (endZ - start.z()) * i / 40;
            var next = map.resolveMove(feet, start.x(), z, HunterPosture.height(crouch));
            if (next == null) return new Approach(feet, false, List.copyOf(owners));
            feet = next;
            owners.add(map.roomAt(feet.x(), feet.y(), feet.z()));
        }
        return new Approach(feet, true, List.copyOf(owners));
    }

    private static Vec standingGround(HouseMap map, double x, double z, int owner) {
        var ground = map.nativeInvestigation().physics().support(x, z, 0, .25);
        check(ground != null && map.roomAt(x, ground.y(), z) == owner, "No authored ground in room " + owner + " at " + x + ", " + z);
        return new Vec(x, ground.y(), z);
    }

    private static void capture(HouseMap map, Path file) throws Exception {
        var renderer = new SceneRenderer();
        renderer.setRenderSize(880, 580);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        var feet = standingGround(map, 18.72, 51.81, DRIVE);
        renderer.x = feet.x();
        renderer.z = feet.z();
        renderer.eyeHeight = feet.y() + HunterPosture.STANDING_EYE;
        renderer.yaw = Math.atan2(18 - feet.x(), 49.88 - feet.z());
        renderer.pitch = Math.atan2(1.04 - renderer.eyeHeight, Math.hypot(18 - feet.x(), 49.88 - feet.z()));
        renderer.environmentLight = 1.45;
        renderer.weatherModule().setTimeOfDay(.52);
        renderer.lamp = true;
        renderer.lampIntensity = .85;
        renderer.drawNetwork(map, List.of(), -1, 0);
        check(ImageIO.write(renderer.image(), "png", file.toFile()), "Could not write " + file);
    }

    private static void row(List<String> rows, String check, String condition, Vec at, boolean complete, List<Integer> owners, int steps) {
        rows.add(String.format(Locale.ROOT, "%s\t%s\t%.9f\t%.9f\t%.9f\t%b\t%s\t%d",
                check, condition, at.x(), at.y(), at.z(), complete, owners, steps));
    }

    private static double distance(Vec a, Vec b) {
        return Math.hypot(Math.hypot(a.x() - b.x(), a.z() - b.z()), a.y() - b.y());
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
