package org.beckenburg;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Socket;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.editor.EditorGlbReader;

/** Exercises the fitted Eight Pines boiler, sealed roof opening and retained service paths. */
final class EightPinesHeatingPlantReview {
    private static final HouseMap.Site SITE = HouseMap.Site.PINES;
    private static final String PROPERTY = "beckenburg.review.eightPinesHeatingPlant";
    private static final String RESOURCE = "/org/beckenburg/sites/wld-16/heating-plant/";
    private static final String STEM = "motor-lodge-heating-plant";
    private static final String PRIOR_PROPERTY = "beckenburg.review.eightPinesManagerLiving";
    private static final String PRIOR_RESOURCE = "/org/beckenburg/sites/wld-16/manager-living/";
    private static final String PRIOR_STEM = "motor-lodge-manager-living";
    private static final String PRIOR_REVISION = "a9b11f20da834f53e773f393f27c5f45f5a1473a84322ea80dcbc62a61ff2309-2dca4f147f800dae";
    private static final String PRIOR_HCS = "9e1695a700e64414eddb930509b29790e2c14586144adfe68b974d2462d70a8e";
    private static final String PRIOR_GLB = "f3e00f91b692ca2235cf01f0bb9c52f2cc36b3232039d8274a85f16881a537ad";
    private static final String ORDINARY_REVISION = "c313cf0ddfbe4e359d3396af7a7aaf9311b5df2af8daddc292bb7b70f3bf1c34-9397893568f4d284";
    private static final String ORDINARY_HCS = "9c4d25697726ff83993f03371caa10c37fa3fc712ab86c03d3a572b455c3893a";
    private static final String CAP = "30:Ceiling cap plant", PREFIX = "Eight Pines plant ";
    private static final String BOILER = PREFIX + "worn modern boiler 01", DUCT = PREFIX + "steel flue duct";
    private static final String FLASHING = PREFIX + "sealed roof flashing", HOOD = PREFIX + "rain hood and stays";
    private static final List<String> NEW_PARTS = List.of(BOILER, PREFIX + "red riser and drop", PREFIX + "red wall anchors and floor flange",
            PREFIX + "blue riser and drop", PREFIX + "blue wall anchors and floor flange", DUCT, FLASHING, HOOD);
    private static final List<String> MEMBERS = List.of(STEM + ".glb", STEM + ".hcs2", "runtime-input.tsv", "door-schedule.tsv");
    private static final boolean[] BOTH = {false, true};
    private static final int PLANT = 11, LAUNDRY_LEAF = 1403, SERVICE_LEAF = 1405;
    private static final Vec HUB = at(42.50, 49), BOILER_FEET = at(40.79, 48.90);
    private static final double STACK_X = 39.74, STACK_Z = 48.90;

    private record Route(String name, int leaf, List<Vec> points) {}
    private record Trace(Vec end, Vec blocked) { boolean complete() { return blocked == null; } }
    private record View(String name, Vec feet, Vec target, boolean lamp) {}
    private record Record(String name, int faces, byte[] bytes) {}

    public static void main(String[] args) throws Exception {
        check(args.length == 3 && List.of("--isolated", "--packaged").contains(args[1]),
                "EightPinesHeatingPlantReview <output> --isolated|--packaged <signed-packet>");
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
                "Wrong signed Manager Living predecessor");
        System.clearProperty(PRIOR_PROPERTY);
        var fitted = loadFitted(packet, packaged);
        verifyAuthority(prior, fitted, packet);
        var routes = verifyRoutes(prior, fitted);
        var geometry = verifyGeometry(prior, fitted);
        captureViews(prior, fitted, out);
        if (packaged) {
            System.setProperty(PRIOR_PROPERTY, "true");
            check(new HouseMap(SITE).nativeInvestigation() == fitted.nativeInvestigation(), "Manager Living took precedence over Heating Plant");
            System.clearProperty(PROPERTY);
            check(new HouseMap(SITE).nativeInvestigation() == prior.nativeInvestigation(), "Clearing Heating Plant changed Manager Living");
            rejectInactive(fitted.level().revision());
            System.clearProperty(PRIOR_PROPERTY);
            check(HouseMap.forNetworkRevision(SITE, ORDINARY_REVISION).nativeInvestigation() == ordinary.nativeInvestigation(),
                    "Heating Plant took over ordinary network dispatch");
        }
        Files.write(out.resolve("heating-plant-movement.tsv"), routes);
        Files.write(out.resolve("heating-plant-geometry.tsv"), geometry);
        System.out.println("HEATING PLANT " + prior.level().revision() + " -> " + fitted.level().revision());
        System.out.println("COLLISION " + physics(prior).sha256() + " -> " + physics(fitted).sha256());
        System.out.println("PASS 56 retained service and boiler sweeps, native bearings, roof, bore and hood");
    }

    private static HouseMap loadFitted(Path packet, boolean packaged) throws Exception {
        var signatures = new LinkedHashMap<String, String>();
        var folder = packaged ? RESOURCE : "/";
        for (String line : Files.readAllLines(packet.resolve("source-hashes.tsv"))) {
            String[] fields = line.split("\t", -1);
            check(fields.length == 2 && fields[1].matches("[0-9a-f]{64}") && signatures.put(fields[0], fields[1]) == null,
                    "Invalid Heating Plant signature " + line);
        }
        check(signatures.size() == MEMBERS.size() && signatures.keySet().containsAll(MEMBERS), "Incomplete Heating Plant signatures");
        var members = new ArrayList<>(MEMBERS);
        members.add("source-hashes.tsv");
        for (String name : members) {
            var bytes = Files.readAllBytes(packet.resolve(name));
            var resource = PinesNativeLevel.class.getResource(folder + name);
            check(resource != null && (!packaged || resource.getProtocol().equals("jar")), "Missing loaded source " + name);
            check(Arrays.equals(bytes, resourceBytes(folder + name)), "Loaded source differs from signed bytes " + name);
            check(name.equals("source-hashes.tsv") || digest(bytes).equals(signatures.get(name)), "Wrong hash for " + name);
        }
        HouseMap fitted;
        if (packaged) {
            System.setProperty(PROPERTY, "true");
            fitted = new HouseMap(SITE);
            check(HouseMap.forNetworkRevision(SITE, fitted.level().revision()).nativeInvestigation() == fitted.nativeInvestigation(),
                    "Named Heating Plant does not serve its own network revision");
            rejectInactive(PRIOR_REVISION);
            rejectInactive(ORDINARY_REVISION);
        } else {
            var source = SurveyedNativeLevel.load("wld-16", STEM, "pines", "domestic", folder);
            fitted = new HouseMap(SITE, source.level(), null, source.scene());
        }
        check(physics(fitted).sha256().equals(signatures.get(STEM + ".hcs2")), "Runtime missed the signed Heating Plant HCS");
        return fitted;
    }

    private static void verifyAuthority(HouseMap prior, HouseMap fitted, Path packet) throws Exception {
        var a = prior.level();
        var b = fitted.level();
        var oldScene = prior.nativeInvestigation();
        var newScene = fitted.nativeInvestigation();
        check(prior.valid() && fitted.valid() && RitualSites.valid(prior) && RitualSites.valid(fitted)
                        && a.rooms().equals(b.rooms()) && a.portals().equals(b.portals()) && a.sockets().equals(b.sockets())
                        && a.water().equals(b.water()) && a.sounds().equals(b.sounds()) && a.dock().equals(b.dock())
                        && prior.van().placement().equals(fitted.van().placement()) && oldScene.spaces().equals(newScene.spaces())
                        && prior.fixtures().states().equals(fitted.fixtures().states())
                        && oldScene.doors().stream().map(NativeInvestigationDoor::spec).toList()
                        .equals(newScene.doors().stream().map(NativeInvestigationDoor::spec).toList()),
                "Heating Plant changed inherited room, leaf, service, fixture, staging or case identity");
        var oldLayout = new String(resourceBytes(PRIOR_RESOURCE + "runtime-input.tsv"), StandardCharsets.UTF_8);
        var newLayout = Files.readString(packet.resolve("runtime-input.tsv"));
        check(oldLayout.substring(oldLayout.indexOf('\n')).equals(newLayout.substring(newLayout.indexOf('\n')))
                        && Arrays.equals(resourceBytes(PRIOR_RESOURCE + "door-schedule.tsv"), Files.readAllBytes(packet.resolve("door-schedule.tsv"))),
                "Heating Plant changed inherited layout or door schedule rows");
        var oldRecords = records(resourceBytes(PRIOR_RESOURCE + PRIOR_STEM + ".hcs2"));
        var newRecords = records(Files.readAllBytes(packet.resolve(STEM + ".hcs2")));
        check(oldRecords.size() == 476 && newRecords.size() == oldRecords.size() + NEW_PARTS.size()
                        && newRecords.subList(oldRecords.size(), newRecords.size()).stream().map(Record::name).toList().equals(NEW_PARTS),
                "Unexpected installed plant component list");
        int cap = 0;
        for (int i = 0; i < oldRecords.size(); i++) {
            var before = oldRecords.get(i);
            var after = newRecords.get(i);
            check(before.name().equals(after.name()), "Inherited native component reordered " + before.name());
            if (before.name().equals(CAP)) {
                check(before.faces() == 12 && after.faces() == 40, "The localized cap cut is missing");
                cap++;
            } else {
                check(Arrays.equals(before.bytes(), after.bytes()), "An unrelated native record changed " + before.name());
            }
        }
        byte[] oldGlb = resourceBytes(PRIOR_RESOURCE + PRIOR_STEM + ".glb");
        check(cap == 1 && digest(oldGlb).equals(PRIOR_GLB), "Wrong signed plant cap or predecessor render");
        var oldFaces = withoutCap(oldScene, oldGlb, 12);
        var newFaces = withoutCap(newScene, Files.readAllBytes(packet.resolve(STEM + ".glb")), 40);
        check(newFaces.size() > oldFaces.size(), "Signed render does not contain the new boiler geometry");
        for (int i = 0; i < oldFaces.size(); i++) {
            var aFace = oldFaces.get(i);
            var bFace = newFaces.get(i);
            check(aFace.a().equals(bFace.a()) && aFace.b().equals(bFace.b()) && aFace.c().equals(bFace.c())
                            && GlbProps.materialName(aFace.material()).equals(GlbProps.materialName(bFace.material())),
                    "An unrelated rendered surface changed at " + i);
        }
    }

    private static List<GlbProps.Triangle> withoutCap(NativeInvestigationScene scene, byte[] glb, int capFaces) throws Exception {
        var source = EditorGlbReader.readLevel(glb);
        var nodes = source.primitives().stream().map(EditorGlbReader.Primitive::node).distinct()
                .filter(node -> source.nodeName(node).equals("Ceiling cap plant")).toList();
        var runtime = scene.model().triangles();
        check(nodes.size() == 1 && runtime.size() == source.faces().size(), "Signed cap node or face order missing");
        int node = nodes.get(0);
        var retained = new ArrayList<GlbProps.Triangle>(runtime.size() - capFaces);
        for (int i = 0; i < runtime.size(); i++) if (source.faces().get(i).primitive().node() != node) retained.add(runtime.get(i));
        check(runtime.size() - retained.size() == capFaces, "Unexpected decoded plant cap size");
        return retained;
    }

    private static List<Record> records(byte[] bytes) {
        var buffer = ByteBuffer.wrap(bytes);
        check(buffer.getInt() == 0x48435332, "Expected native HCS2 packet");
        int count = buffer.getInt(), faces = buffer.getInt(), actualFaces = 0;
        var records = new ArrayList<Record>(count);
        for (int i = 0; i < count; i++) {
            int start = buffer.position();
            var name = new byte[Short.toUnsignedInt(buffer.getShort())];
            buffer.get(name);
            buffer.get();
            int length = buffer.getInt();
            buffer.position(buffer.position() + length * 37);
            records.add(new Record(new String(name, StandardCharsets.UTF_8), length, Arrays.copyOfRange(bytes, start, buffer.position())));
            actualFaces += length;
        }
        check(!buffer.hasRemaining() && actualFaces == faces, "Inconsistent HCS packet counts");
        return records;
    }

    private static List<String> verifyRoutes(HouseMap prior, HouseMap fitted) {
        var rows = new ArrayList<>(List.of("route\tcrouched\treversed\theld_closed\tcomplete\tlast_supported\tblocked\tprior_equal"));
        var routes = new ArrayList<>(List.of(
                new Route("laundry to plant", LAUNDRY_LEAF, List.of(at(42.50, 43), HUB)),
                new Route("plant to service", SERVICE_LEAF, List.of(HUB, at(51, 49), at(51, 37))),
                new Route("generator access", 0, List.of(HUB, at(44.20, 48.50))),
                new Route("breaker access", 0, List.of(HUB, at(42.50, 50.64), at(41.15, 50.64))),
                new Route("plant switch access", 0, List.of(HUB, at(43.80, 50.64), at(43.80, 51.30))),
                new Route("boiler working access", 0, List.of(HUB, BOILER_FEET))));
        for (double x : new double[]{42.10, 42.30, 42.50, 42.70, 42.90, 43.10}) {
            routes.add(new Route("generator/boiler aisle " + x, 0, List.of(at(x, 47.69), at(x, 48.70))));
        }
        for (var route : routes) for (boolean crouch : BOTH) for (boolean reverse : BOTH) {
            var points = new ArrayList<>(route.points());
            if (reverse) Collections.reverse(points);
            for (int closed : route.leaf() == 0 ? new int[]{0} : new int[]{0, route.leaf()}) {
                String open = closed == LAUNDRY_LEAF ? "1405" : closed == SERVICE_LEAF ? "1403" : "1403,1405";
                prior.applyDoorSnapshot(open);
                fitted.applyDoorSnapshot(open);
                var before = walk(prior, points, crouch);
                var after = walk(fitted, points, crouch);
                check(after.complete() == (closed == 0) && after.equals(before),
                        "Changed service sweep " + route.name() + " at closed=" + closed + " " + before + " -> " + after);
                rows.add(String.join("\t", route.name(), "" + crouch, "" + reverse, "" + closed, "" + after.complete(),
                        "" + after.end(), "" + after.blocked(), "true"));
            }
        }
        check(rows.size() == 57, "Expected exactly 56 retained route and posture controls");
        prior.applyDoorSnapshot("");
        fitted.applyDoorSnapshot("");
        for (boolean crouch : BOTH) {
            var before = walk(prior, List.of(BOILER_FEET, at(39.95, 48.9)), crouch);
            var after = walk(fitted, List.of(BOILER_FEET, at(39.95, 48.9)), crouch);
            check(before.complete() && !after.complete() && after.blocked().x() > 40.39, "The fitted boiler front did not obstruct the body " + after);
            rows.add("boiler body control\t" + crouch + "\tfalse\t0\tfalse\t" + after.end() + "\t" + after.blocked() + "\tfalse");
            verifyControl(prior, fitted, fitted.level().socket("generator", PLANT), at(44.20, 49.04), InteractionFocus.Kind.GENERATOR, crouch, rows);
            verifyControl(prior, fitted, fitted.level().socket("breaker", PLANT), at(41.15, 50.10), InteractionFocus.Kind.BREAKER, crouch, rows);
            verifyControl(prior, fitted, fitted.level().socket("switch", PLANT), at(43.80, 51.30), InteractionFocus.Kind.SWITCH, crouch, rows);
        }
        return rows;
    }

    private static void verifyControl(HouseMap prior, HouseMap fitted, Socket socket, Vec start, InteractionFocus.Kind kind,
                                      boolean crouch, List<String> rows) {
        check(socket != null && socket.room() == PLANT, "Missing inherited plant control " + kind);
        Vec feet = supported(fitted, start, crouch);
        check(fitted.roomAt(feet.x(), feet.y(), feet.z()) == PLANT, "Plant working point changed ownership " + feet);
        var look = aim(feet, new Vec(socket.x(), socket.y(), socket.z()), crouch);
        var before = InteractionFocus.pick(prior, look, List.of());
        var after = InteractionFocus.pick(fitted, look, List.of());
        check(after != null && after.kind() == kind && after.equals(before), "Inherited plant control no longer aims " + kind + " " + after);
        rows.add(kind + " aim\t" + crouch + "\tfalse\t0\ttrue\t" + feet + "\t" + after + "\ttrue");
    }

    private static List<String> verifyGeometry(HouseMap prior, HouseMap fitted) {
        var rows = new ArrayList<>(List.of("control\tx\tz\tasserted_surface\thit_height_or_support"));
        var p = physics(fitted);
        var original = physics(prior);
        var sole = new LinkedHashSet<Vec>();
        for (int i = 0; i < p.triangleCount(); i++) {
            var triangle = p.triangle(i);
            if (p.componentName(triangle.component()).equals(BOILER)) for (var point : List.of(triangle.a(), triangle.b(), triangle.c())) {
                if (Math.abs(point.y()) < 1e-6) sole.add(point);
            }
        }
        check(sole.size() == 4, "Expected four stock boiler foot contacts " + sole);
        for (var point : sole) {
            var floor = p.support(point.x(), point.z(), .04, .05);
            var priorFloor = original.support(point.x(), point.z(), .04, .05);
            check(floor != null && priorFloor != null && Math.abs(floor.y()) < 1e-6 && floor.y() == priorFloor.y()
                            && p.componentName(p.triangle(floor.triangle()).component())
                            .equals(original.componentName(original.triangle(priorFloor.triangle()).component())),
                    "A stock foot lost the inherited plant slab " + point);
            rows.add("stock boiler foot\t" + point.x() + "\t" + point.z() + "\tplant slab\t" + floor.y());
        }
        for (String color : List.of("red", "blue")) {
            double z = color.equals("red") ? 49.80 : 47.98;
            String metal = PREFIX + color + " wall anchors and floor flange";
            var flange = p.firstOpticalHit(new Vec(39.71, .014, z), new Vec(39.22, .014, z));
            var clamp = p.firstOpticalHit(new Vec(39.71, 1.66, z + .052), new Vec(39.22, 1.66, z + .052));
            var floor = p.support(39.32, z, .04, .05);
            check(flange != null && flange.component().equals(metal) && clamp != null && clamp.component().equals(metal)
                            && floor != null && Math.abs(floor.y()) < 1e-6, "Bad wall clamp or floor flange " + color + " " + flange + " " + clamp);
            rows.add("wall clamp and founded flange\t39.32\t" + z + "\t" + metal + "\t" + floor.y());
        }
        var duct = p.firstOpticalHit(new Vec(40.14, 2.42, STACK_Z), new Vec(STACK_X, 2.42, STACK_Z));
        check(duct != null && duct.component().equals(DUCT), "No actual fitted optical duct wall " + duct);
        rows.add("steel duct wall\t" + STACK_X + "\t" + STACK_Z + "\t" + duct.component() + "\t2.42");
        for (double x : new double[]{39.25, 39.544, 39.572, 39.61, 39.74, 39.87, 39.908, 42.50}) {
            for (double z : new double[]{48.64, 48.732, 48.77, 48.90, 49.03, 49.068, 49.166}) {
                Vec low = new Vec(x, 2.802, z), high = new Vec(x, 3.72, z);
                var old = original.firstOpticalHit(low, high);
                var up = p.firstOpticalHit(low, high);
                var down = p.firstOpticalHit(high, low);
                boolean inCut = x > 39.57 && x < 39.91 && z > 48.73 && z < 49.07;
                var allowed = List.of(CAP, FLASHING, DUCT, HOOD);
                check(old != null && old.component().equals(CAP) && up != null && down != null && allowed.contains(up.component())
                                && allowed.contains(down.component()) && (!inCut || !up.component().equals(CAP)),
                        "Roof seal admits a direct ray or has no true penetration at " + x + "," + z + " " + up + " " + down);
                check(!fitted.clearLineOfSight(low.x(), low.y(), low.z(), high.x(), high.y(), high.z()),
                        "Gameplay sight bypassed the fitted roof at " + x + "," + z);
                rows.add("roof two-sided\t" + x + "\t" + z + "\t" + up.component() + " / " + down.component()
                        + "\t" + (low.y() + up.fraction() * (high.y() - low.y())));
            }
        }
        for (double dx : new double[]{-.062, 0, .062}) for (double dz : new double[]{-.062, 0, .062}) {
            Vec low = new Vec(STACK_X + dx, 2.802, STACK_Z + dz), high = new Vec(STACK_X + dx, 3.041, STACK_Z + dz);
            check(p.clearSight(low, high) && !original.clearSight(low, high), "No genuine open bore below rain hood " + low);
            rows.add("clear axial bore\t" + low.x() + "\t" + low.z() + "\topen\t" + high.y());
        }
        var hood = p.firstOpticalHit(new Vec(STACK_X, 3.55, STACK_Z), new Vec(STACK_X, 3.72, STACK_Z));
        check(hood != null && hood.component().equals(HOOD) && fitted.sheltered(HUB.x(), 1.62, HUB.z()),
                "Missing rain hood or inherited plant shelter " + hood);
        rows.add("rain hood above open bore\t" + STACK_X + "\t" + STACK_Z + "\t" + hood.component() + "\t" + (3.55 + .17 * hood.fraction()));
        return rows;
    }

    private static void captureViews(HouseMap prior, HouseMap fitted, Path out) throws Exception {
        for (var view : List.of(new View("plant-interior", at(43.14, 49.00), new Vec(39.70, 1.37, 48.87), true),
                new View("plant-roof", at(35.19, 48.70), new Vec(40.05, 2.97, 48.96), false))) {
            capture(prior, view, out.resolve(view.name() + "-before.png"));
            capture(fitted, view, out.resolve(view.name() + "-after.png"));
        }
        var detail = new View("plant-couplings-and-flue", at(40.61, 50.10), new Vec(39.54, 2.23, 49.19), true);
        capture(fitted, detail, out.resolve(detail.name() + ".png"));
    }

    private static void capture(HouseMap map, View view, Path path) throws Exception {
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
        renderer.lamp = view.lamp();
        renderer.lampIntensity = .85;
        renderer.drawNetwork(map, List.of(), -1, PLANT);
        check(ImageIO.write(renderer.image(), "png", path.toFile()), "Could not capture " + path);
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

    private static LooseClutter.Observer aim(Vec feet, Vec point, boolean crouch) {
        double dx = point.x() - feet.x(), dz = point.z() - feet.z(), eye = HunterPosture.eye(crouch);
        return new LooseClutter.Observer(0, feet.x(), feet.y(), feet.z(), Math.atan2(dx, dz),
                Math.atan2(point.y() - feet.y() - eye, Math.hypot(dx, dz)), true, eye);
    }

    private static Vec at(double x, double z) { return new Vec(x, 0, z); }
    private static AuthoredSitePhysics physics(HouseMap map) { return map.nativeInvestigation().physics(); }

    private static byte[] resourceBytes(String name) throws Exception {
        try (var stream = PinesNativeLevel.class.getResourceAsStream(name)) {
            check(stream != null, "Missing signed resource " + name);
            return stream.readAllBytes();
        }
    }

    private static String digest(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static void rejectInactive(String revision) {
        try {
            HouseMap.forNetworkRevision(SITE, revision);
            throw new AssertionError("Inactive map revision accepted " + revision);
        } catch (IllegalArgumentException ex) {
            check(ex.getMessage().equals("incompatible level revision"), "Unexpected network rejection " + ex);
        }
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
