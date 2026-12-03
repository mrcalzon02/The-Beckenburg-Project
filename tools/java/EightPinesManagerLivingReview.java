package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Socket;
import org.beckenburg.LevelDefinition.Vec;

/** Reviews the signed Eight Pines manager living fit and shared fixture controls. */
final class EightPinesManagerLivingReview {
    private static final HouseMap.Site SITE = HouseMap.Site.PINES;
    private static final String PROPERTY = "beckenburg.review.eightPinesManagerLiving";
    private static final String RESOURCE = "/org/beckenburg/sites/wld-16/manager-living/";
    private static final String STEM = "motor-lodge-manager-living";
    private static final String PRIOR_PROPERTY = "beckenburg.review.eightPinesManagerBath";
    private static final String PRIOR_RESOURCE = "/org/beckenburg/sites/wld-16/manager-bath/";
    private static final String PRIOR_STEM = "motor-lodge-manager-bath";
    private static final String PRIOR_REVISION = "e8d402dd6c1c258670b5b68cbf7217d1f980064f857b860f5ba3a9f49814cbcd-0912fc16dbd98392";
    private static final String PRIOR_HCS = "5b68221b8e063bc44fb37fe47d09cf036a3b038d5f1bff9fae5e65aa0d8ea485";
    private static final String PRIOR_GLB = "8aecdc4d6374e579f1c0f1a7c7d8c8e1fc04f3a925d0191131886a3b0b7def13";
    private static final String ORDINARY_REVISION = "c313cf0ddfbe4e359d3396af7a7aaf9311b5df2af8daddc292bb7b70f3bf1c34-9397893568f4d284";
    private static final String ORDINARY_HCS = "9c4d25697726ff83993f03371caa10c37fa3fc712ab86c03d3a572b455c3893a";
    private static final int MANAGER = 9, OFFICE_LEAF = 1402, BATH_LEAF = 1422;
    private static final String[] LEAF_STATES = {"", "1402", "1422", "1402,1422"};
    private static final boolean[] BOTH = {false, true};
    private static final String KITCHEN = "Eight Pines manager kitchen sink";
    private static final String BATH = "Eight Pines manager bath basin";
    private static final String WASHER = "Eight Pines laundry washer 01";
    private static final List<String> MEMBERS = List.of(STEM + ".glb", STEM + ".hcs2", "runtime-input.tsv", "door-schedule.tsv");
    private static final Vec ROOM = at(9.50, 45), BATH_INSIDE = at(10.53, 41.07), BATH_AISLE = at(10.60, 41.42);
    private static final Vec COOK = at(11.42, 43.65), SINK = at(11.42, 42.45), CHAIR = at(9.60, 48.38), TABLE = at(10.75, 48.88);
    private static final Vec BASIN = new Vec(10.54, .004, 41.09);
    private static final Vec SINK_AIM = new Vec(12.475, 1.13, 42.45), BASIN_AIM = new Vec(10.53, 1.07, 40.461);

    private record Route(String name, int door, boolean inherited, boolean obstacle, List<Vec> points) {}
    private record Trace(Vec end, Vec blocked) { boolean complete() { return blocked == null; } }
    private record View(String name, Vec feet, Vec target) {}

    public static void main(String[] args) throws Exception {
        check(args.length == 3 && List.of("--isolated", "--packaged").contains(args[1]),
                "EightPinesManagerLivingReview <output> --isolated|--packaged <signed-packet>");
        var out = Files.createDirectories(Path.of(args[0]));
        var packet = Path.of(args[2]);
        boolean packaged = args[1].equals("--packaged");
        System.getProperties().stringPropertyNames().stream().filter(key -> key.startsWith("beckenburg.review.eightPines"))
                .forEach(System::clearProperty);
        var ordinary = new HouseMap(SITE);
        check(ordinary.level().revision().equals(ORDINARY_REVISION) && physics(ordinary).sha256().equals(ORDINARY_HCS),
                "Ordinary Eight Pines must still use signed Town Road");
        System.setProperty(PRIOR_PROPERTY, "true");
        var prior = new HouseMap(SITE);
        check(prior.level().revision().equals(PRIOR_REVISION) && physics(prior).sha256().equals(PRIOR_HCS)
                        && HouseMap.forNetworkRevision(SITE, PRIOR_REVISION).nativeInvestigation() == prior.nativeInvestigation(),
                "The living fit must use the signed manager bath as its reference");
        System.clearProperty(PRIOR_PROPERTY);
        var fitted = loadFitted(packet, packaged);
        verifyAuthority(prior, fitted, packet);
        var movement = movement(prior, fitted);
        var taps = verifySinks(fitted, out);
        captureFurnishings(prior, fitted, out);
        if (packaged) {
            System.setProperty(PRIOR_PROPERTY, "true");
            check(new HouseMap(SITE).nativeInvestigation() == fitted.nativeInvestigation(), "Manager Bath took precedence over Manager Living");
            System.clearProperty(PROPERTY);
            check(new HouseMap(SITE).nativeInvestigation() == prior.nativeInvestigation(), "Clearing Manager Living changed Manager Bath");
            rejectInactive(fitted.level().revision());
            System.clearProperty(PRIOR_PROPERTY);
            check(HouseMap.forNetworkRevision(SITE, ORDINARY_REVISION).nativeInvestigation() == ordinary.nativeInvestigation(),
                    "Manager Living displaced ordinary network dispatch");
        }
        Files.write(out.resolve("manager-living-movement.tsv"), movement);
        Files.write(out.resolve("manager-living-sinks.tsv"), taps);
        System.out.println("MANAGER LIVING " + prior.level().revision() + " -> " + fitted.level().revision());
        System.out.println("COLLISION " + physics(prior).sha256() + " -> " + physics(fitted).sha256());
        System.out.println("PASS 246 sweeps, paired furnish captures and two exact native fixture flows");
    }

    private static HouseMap loadFitted(Path packet, boolean packaged) throws Exception {
        var signatures = new LinkedHashMap<String, String>();
        var root = packaged ? RESOURCE : "/";
        for (String line : Files.readAllLines(packet.resolve("source-hashes.tsv"))) {
            String[] fields = line.split("\t", -1);
            check(fields.length == 2 && fields[1].matches("[0-9a-f]{64}") && signatures.put(fields[0], fields[1]) == null,
                    "Invalid Manager Living signature " + line);
        }
        check(signatures.size() == MEMBERS.size() && signatures.keySet().containsAll(MEMBERS), "Incomplete Manager Living signatures");
        var names = new ArrayList<>(MEMBERS);
        names.add("source-hashes.tsv");
        for (String name : names) {
            byte[] bytes = Files.readAllBytes(packet.resolve(name));
            var resource = PinesNativeLevel.class.getResource(root + name);
            check(resource != null && (!packaged || resource.getProtocol().equals("jar")), "Missing loaded resource " + name);
            check(Arrays.equals(bytes, resourceBytes(root + name)), "Loaded resource differs from signed source " + name);
            check(name.equals("source-hashes.tsv") || digest(bytes).equals(signatures.get(name)), "Wrong signed file hash " + name);
        }
        HouseMap fitted;
        if (packaged) {
            System.setProperty(PROPERTY, "true");
            fitted = new HouseMap(SITE);
            check(HouseMap.forNetworkRevision(SITE, fitted.level().revision()).nativeInvestigation() == fitted.nativeInvestigation(),
                    "Manager Living does not serve its own network revision");
            rejectInactive(PRIOR_REVISION);
            rejectInactive(ORDINARY_REVISION);
        } else {
            var source = SurveyedNativeLevel.load("wld-16", STEM, "pines", "domestic", root);
            fitted = new HouseMap(SITE, source.level(), null, source.scene());
        }
        check(physics(fitted).sha256().equals(signatures.get(STEM + ".hcs2")), "Runtime is not using the signed Manager Living HCS");
        return fitted;
    }

    private static void verifyAuthority(HouseMap prior, HouseMap fitted, Path packet) throws Exception {
        var a = prior.level();
        var b = fitted.level();
        var priorScene = prior.nativeInvestigation();
        var newScene = fitted.nativeInvestigation();
        check(prior.valid() && fitted.valid() && RitualSites.valid(prior) && RitualSites.valid(fitted)
                        && a.rooms().equals(b.rooms()) && a.portals().equals(b.portals()) && a.water().equals(b.water())
                        && a.sounds().equals(b.sounds()) && a.dock().equals(b.dock()) && prior.van().placement().equals(fitted.van().placement())
                        && priorScene.spaces().equals(newScene.spaces())
                        && priorScene.doors().stream().map(NativeInvestigationDoor::spec).toList()
                        .equals(newScene.doors().stream().map(NativeInvestigationDoor::spec).toList()),
                "Living fit changed inherited rooms, leaves, services, water or rites");
        check(b.sockets().size() == a.sockets().size() + 2 && b.sockets().stream().filter(socket -> !List.of(KITCHEN, BATH).contains(socket.id()))
                        .toList().equals(a.sockets()), "Existing services changed or a tap socket is missing");
        check(b.sockets().contains(new Socket(KITCHEN, "native-device", MANAGER, 12.435, .92, 42.45, Math.PI / 2, "SINK_KITCHEN"))
                        && b.sockets().contains(new Socket(BATH, "native-device", MANAGER, 10.53, .86, 40.491, 0, "SINK_BATH")),
                "Native tap positions, types or facing changed");
        check(prior.fixtures().nativeDevice(KITCHEN) == null && prior.fixtures().nativeDevice(BATH) == null
                        && prior.fixtures().nativeDevice(WASHER) != null && prior.fixtures().nativeDevice(WASHER).equals(fitted.fixtures().nativeDevice(WASHER)),
                "Existing fixture ordering or identity changed");
        check(Arrays.equals(resourceBytes(PRIOR_RESOURCE + "door-schedule.tsv"), Files.readAllBytes(packet.resolve("door-schedule.tsv"))),
                "Signed door schedule changed");
        byte[] aHcs = resourceBytes(PRIOR_RESOURCE + PRIOR_STEM + ".hcs2"), bHcs = Files.readAllBytes(packet.resolve(STEM + ".hcs2"));
        check(bHcs.length > aHcs.length && Arrays.equals(aHcs, 12, aHcs.length, bHcs, 12, aHcs.length),
                "A retained signed HCS record changed");
        check(digest(resourceBytes(PRIOR_RESOURCE + PRIOR_STEM + ".glb")).equals(PRIOR_GLB), "Wrong signed reference render");
        var oldFaces = priorScene.model().triangles();
        var newFaces = newScene.model().triangles();
        check(newFaces.size() > oldFaces.size(), "Signed living fit has no new visible faces");
        for (int i = 0; i < oldFaces.size(); i++) {
            var oldFace = oldFaces.get(i);
            var newFace = newFaces.get(i);
            check(oldFace.a().equals(newFace.a()) && oldFace.b().equals(newFace.b()) && oldFace.c().equals(newFace.c())
                            && GlbProps.materialName(oldFace.material()).equals(GlbProps.materialName(newFace.material())),
                    "A retained active render face changed at " + i);
        }
    }

    private static List<String> movement(HouseMap prior, HouseMap fitted) {
        var rows = new ArrayList<>(List.of("route\topen_leaves\tcrouched\treverse\tcomplete\tlast_supported\tblocked\tprior_equal"));
        var bathEntry = List.of(ROOM, at(9.50, 42.1), at(9.50, 41.07), BATH_INSIDE);
        var cupboard = prior.level().socket("hide", MANAGER);
        check(LevelClosets.cupboard(cupboard), "Missing manager cupboard");
        var coverFront = LevelClosets.world(cupboard, 0, 0, 1.10);
        var coverInside = LevelClosets.world(cupboard, 0, 0, 0);
        var routes = List.of(
                inherited("office to manager", OFFICE_LEAF, List.of(at(15.5, 45), ROOM)),
                inherited("bed working side", 0, List.of(ROOM, at(9.30, 42.86))),
                inherited("cupboard approach", 0, List.of(ROOM, at(9.50, 48), coverFront)),
                inherited("cupboard interior", 0, List.of(coverFront, coverInside)),
                inherited("linen press", 0, List.of(ROOM, at(11.65, 47.95))),
                inherited("manager switch", 0, List.of(ROOM, at(7.25, 43.65), at(6.64, 43.65), at(6.64, 43.04))),
                inherited("bath entry", BATH_LEAF, bathEntry),
                inherited("bath basin", BATH_LEAF, append(bathEntry, BASIN)),
                inherited("bath toilet", BATH_LEAF, append(bathEntry, BATH_AISLE, at(11.24, 41.42))),
                inherited("bath shower", BATH_LEAF, append(bathEntry, BATH_AISLE, at(11.24, 41.42), at(11.68, 41.42), at(12.26, 41.18))),
                dry("cooktop action", false, ROOM, at(10.75, 44.10), COOK),
                dry("cooktop to sink", false, COOK, SINK),
                dry("chair approach", false, ROOM, at(9.60, 47.90), CHAIR),
                dry("table approach", false, ROOM, at(10.35, 47.15), TABLE),
                dry("chair to table", false, CHAIR, at(10.75, 48.36), TABLE),
                dry("solid kitchen", true, COOK, at(12.51, 43.65)),
                dry("solid chair", true, CHAIR, at(9.60, 49.30)),
                dry("solid table", true, TABLE, at(10.75, 49.48)));
        for (var route : routes) for (boolean crouch : BOTH) for (boolean reverse : BOTH) for (String state : LEAF_STATES) {
            if (route.obstacle() && (reverse || !state.isEmpty())) continue;
            prior.applyDoorSnapshot(state);
            fitted.applyDoorSnapshot(state);
            var points = new ArrayList<>(route.points());
            if (reverse) Collections.reverse(points);
            var after = walk(fitted, points, crouch);
            var before = walk(prior, points, crouch);
            boolean expected = !route.obstacle() && (route.door() == 0 || state.contains(Integer.toString(route.door())));
            check(after.complete() == expected && (!route.inherited() || after.equals(before))
                            && (!route.obstacle() || before.complete()), "Changed sweep " + route.name() + " " + state + " " + after);
            if (route.door() == BATH_LEAF && !expected) check(Math.abs(after.blocked().x() - 9.98) < .40,
                    "An unrelated obstruction stopped bath entry " + after);
            if (!route.inherited() && expected) check(after.end().y() == 0 && fitted.roomAt(after.end().x(), after.end().y(), after.end().z()) == MANAGER,
                    "Dry furnishing approach lost its hard floor or manager owner " + after);
            rows.add(String.join("\t", route.name(), state, "" + crouch, "" + reverse, "" + after.complete(),
                    "" + after.end(), "" + after.blocked(), "" + after.equals(before)));
        }
        check(rows.size() == 247, "Expected exactly 246 inherited and new movement sweeps");
        prior.applyDoorSnapshot("");
        fitted.applyDoorSnapshot("");
        return rows;
    }

    private static List<String> verifySinks(HouseMap map, Path out) throws Exception {
        var rows = new ArrayList<>(List.of("control\tdevice\tcrouched\tfooting\ttarget_or_result"));
        check(HunterPosture.fits(map, SINK, false) && HunterPosture.fits(map, BASIN, false), "Working sink stance lost native support");
        for (boolean crouch : BOTH) {
            check(HunterPosture.fits(map, SINK, crouch) && HunterPosture.fits(map, BASIN, crouch), "Sink stance lost posture support");
            verifyAim(map, KITCHEN, SINK, SINK_AIM, crouch, true, "spout", rows);
            verifyAim(map, BATH, BASIN, BASIN_AIM, crouch, true, "spout", rows);
            verifyAim(map, KITCHEN, SINK, new Vec(12.12, .65, 42.45), crouch, false, "cabinet control", rows);
            verifyAim(map, KITCHEN, COOK, new Vec(12.40, .968, 43.685), crouch, false, "hob control", rows);
            verifyAim(map, BATH, at(9.50, 41.07), BASIN_AIM, crouch, false, "closed leaf control", rows);
        }
        var dryCenter = physics(map).firstOpticalHit(new Vec(12.435, 1.10, 42.45), new Vec(12.435, .70, 42.45));
        check(dryCenter != null && dryCenter.component().equals(KITCHEN) && 1.10 - .40 * dryCenter.fraction() < .77,
                "An opaque roof or other face is blocking the open bowl " + dryCenter);
        rows.add("open bowl\t" + KITCHEN + "\t-\t-\t" + dryCenter);
        var peer = new HouseMap(SITE, map.level(), null, map.nativeInvestigation()).fixtures();
        verifyWater(map, peer, KITCHEN, BATH, SINK, SINK_AIM, "manager-kitchen-sink", out, rows);
        verifyWater(map, peer, BATH, KITCHEN, BASIN, BASIN_AIM, "manager-bath-sink", out, rows);
        return rows;
    }

    private static void verifyAim(HouseMap map, String fixture, Vec feet, Vec point, boolean crouch, boolean expected,
                                  String control, List<String> rows) {
        var device = map.fixtures().nativeDevice(fixture);
        check(device != null && device.room() == MANAGER && map.fixtures().embedded(device.id()), "Missing native sink " + fixture);
        var target = InteractionFocus.pick(map, aim(feet, point, crouch), List.of());
        boolean isFixture = target != null && target.kind() == InteractionFocus.Kind.FIXTURE && target.id().equals("" + device.id());
        check(isFixture == expected, "Wrong " + control + " interaction " + fixture + " " + target);
        if (expected) check(target.name().equals(fixture.equals(KITCHEN) ? "Kitchen sink" : "Wash basin"), "Wrong tap prompt " + target);
        if (control.equals("closed leaf control")) check(target != null && target.kind() == InteractionFocus.Kind.DOOR
                        && target.id().equals(Integer.toString(BATH_LEAF)), "Closed leaf did not occlude the bathroom tap");
        rows.add(String.join("\t", control, fixture, "" + crouch, "" + feet, "" + target));
    }

    private static void verifyWater(HouseMap map, HauntedFixtures peer, String fixture, String other, Vec feet, Vec point, String stem,
                                    Path out, List<String> rows) throws Exception {
        var fixtures = map.fixtures();
        var id = fixtures.nativeDevice(fixture).id();
        var observer = aim(feet, point, false);
        var camera = new View(stem, feet, new Vec(point.x(), point.y() - .25, point.z()));
        var dry = out.resolve(stem + "-dry.png");
        var running = out.resolve(stem + "-running.png");
        fixtures.power(false);
        render(map, camera, dry);
        fixtures.toggleFocused(id, observer, 1);
        int sounds = 0;
        for (int tick = 1; tick <= 135; tick++) {
            sounds += (int) fixtures.advance(tick).stream().filter(cue -> cue.source().id() == id && cue.cue() == LanSound.Cue.RUNNING_WATER).count();
        }
        check(fixtures.state(id).water() == 810 && sounds == 22 && !fixtures.nativeDevice(other).active()
                        && fixtures.nativeDevice(other).water() == 0, "Filling, positional water cue or basin independence failed " + fixture);
        render(map, camera, running);
        int changed = changedPixels(dry, running);
        check(changed > 3_000, "The signed water surface does not visibly fill the bowl " + fixture + " " + changed);
        sync(fixtures, peer, id);
        fixtures.toggleFocused(id, observer, 136);
        for (int tick = 136; tick <= 220; tick++) fixtures.advance(tick);
        sync(fixtures, peer, id);
        check(!fixtures.state(id).active() && fixtures.state(id).water() == 0, "Aimed shutoff did not drain " + fixture);
        rows.add("fill, shutoff and remote state with electrical supply off\t" + fixture + "\tfalse\t" + feet
                + "\t810 -> 0, 22 water cues, " + changed + " changed pixels");
    }

    private static void sync(HauntedFixtures host, HauntedFixtures peer, int id) {
        for (String frame : host.frames()) peer.accept(LanProtocol.parts(frame));
        check(host.state(id).equals(peer.state(id)), "Fixture wire replay changed the replicated state " + id);
    }

    private static int changedPixels(Path dry, Path wet) throws Exception {
        var a = ImageIO.read(dry.toFile());
        var b = ImageIO.read(wet.toFile());
        int changed = 0;
        for (int y = 0; y < a.getHeight(); y++) for (int x = 0; x < a.getWidth(); x++) if (a.getRGB(x, y) != b.getRGB(x, y)) changed++;
        return changed;
    }

    private static void captureFurnishings(HouseMap prior, HouseMap fitted, Path out) throws Exception {
        var views = List.of(new View("manager-kitchenette", at(10.42, 44.92), new Vec(12.36, .93, 43.22)),
                new View("manager-sitting-area", at(9.70, 46.90), new Vec(9.93, .64, 49.24)));
        for (var view : views) {
            render(prior, view, out.resolve(view.name() + "-before.png"));
            render(fitted, view, out.resolve(view.name() + "-after.png"));
        }
    }

    private static void render(HouseMap map, View view, Path output) throws Exception {
        var feet = supported(map, view.feet(), false);
        var look = aim(feet, view.target(), false);
        var renderer = new SceneRenderer();
        renderer.setRenderSize(880, 580);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.x = feet.x();
        renderer.z = feet.z();
        renderer.eyeHeight = look.eyeY();
        renderer.yaw = look.yaw();
        renderer.pitch = look.pitch();
        renderer.environmentLight = 1.45;
        renderer.weatherModule().setTimeOfDay(.52);
        renderer.lamp = true;
        renderer.lampIntensity = .85;
        renderer.drawNetwork(map, List.of(), -1, MANAGER);
        check(ImageIO.write(renderer.image(), "png", output.toFile()), "Could not capture " + output);
    }

    private static Trace walk(HouseMap map, List<Vec> path, boolean crouch) {
        Vec feet = supported(map, path.get(0), crouch);
        for (var end : path.subList(1, path.size())) {
            Vec start = feet;
            int steps = Math.max(1, (int) Math.ceil(Math.hypot(end.x() - start.x(), end.z() - start.z()) / .045));
            for (int i = 1; i <= steps; i++) {
                double t = (double) i / steps;
                double x = start.x() + (end.x() - start.x()) * t, z = start.z() + (end.z() - start.z()) * t;
                Vec next = map.resolveMove(feet, x, z, HunterPosture.height(crouch));
                if (next == null) return new Trace(feet, new Vec(x, feet.y(), z));
                feet = next;
            }
        }
        return new Trace(feet, null);
    }

    private static Vec supported(HouseMap map, Vec point, boolean crouch) {
        Double floor = map.supportNear(point.x(), point.z(), point.y());
        check(floor != null && map.traversable(point.x(), floor, point.z(), HunterPosture.height(crouch)), "No supported feet at " + point);
        return new Vec(point.x(), floor, point.z());
    }

    private static Route inherited(String name, int door, List<Vec> path) { return new Route(name, door, true, false, path); }
    private static Route dry(String name, boolean obstacle, Vec... points) { return new Route(name, 0, false, obstacle, List.of(points)); }
    private static Vec at(double x, double z) { return new Vec(x, 0, z); }

    private static List<Vec> append(List<Vec> path, Vec... points) {
        var result = new ArrayList<>(path);
        result.addAll(List.of(points));
        return result;
    }

    private static LooseClutter.Observer aim(Vec feet, Vec target, boolean crouch) {
        double dx = target.x() - feet.x(), dz = target.z() - feet.z(), eye = HunterPosture.eye(crouch);
        return new LooseClutter.Observer(0, feet.x(), feet.y(), feet.z(), Math.atan2(dx, dz),
                Math.atan2(target.y() - feet.y() - eye, Math.hypot(dx, dz)), true, eye);
    }

    private static AuthoredSitePhysics physics(HouseMap map) { return map.nativeInvestigation().physics(); }

    private static byte[] resourceBytes(String name) throws Exception {
        try (var stream = PinesNativeLevel.class.getResourceAsStream(name)) {
            check(stream != null, "Missing signed resource " + name);
            return stream.readAllBytes();
        }
    }

    private static String digest(byte[] data) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    }

    private static void rejectInactive(String revision) {
        try {
            HouseMap.forNetworkRevision(SITE, revision);
            throw new AssertionError("Inactive revision accepted " + revision);
        } catch (IllegalArgumentException ex) {
            check(ex.getMessage().equals("incompatible level revision"), "Wrong revision rejection " + ex);
        }
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
