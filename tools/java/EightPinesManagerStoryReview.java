package org.beckenburg;

import java.awt.Font;
import java.awt.font.LineBreakMeasurer;
import java.awt.font.TextAttribute;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.text.AttributedString;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.editor.DefaultPlayerMotion;

/** Reviews the signed Eight Pines manager fit through actual player and loose-object physics. */
final class EightPinesManagerStoryReview {
    private static final HouseMap.Site SITE = HouseMap.Site.PINES;
    private static final String PROPERTY = "beckenburg.review.eightPinesManagerStory";
    private static final String BASELINE_PROPERTY = "beckenburg.review.eightPinesManagerStoryBaseline";
    private static final String RESOURCE = "/org/beckenburg/sites/wld-16/manager-story/";
    private static final String STEM = "motor-lodge-manager-story";
    private static final String STORY_HCS = "41c438f82c533ac85a9c8a32bab954af998409532bad69a017efc4edf7a28071";
    private static final String FIT_RESOURCE = "/org/beckenburg/sites/wld-16/manager-toilet-fit/";
    private static final String FIT_STEM = "motor-lodge-manager-toilet-fit";
    private static final String TOILET = "Eight Pines manager bath toilet";
    private static final String BATH_FLOOR = "Eight Pines manager bath supported tile floor";
    private static final double TOILET_X = .05575, TOILET_Z = -.0295;
    private static final String PRIOR_PROPERTY = "beckenburg.review.eightPinesHeatingPlant";
    private static final String PRIOR_RESOURCE = "/org/beckenburg/sites/wld-16/heating-plant/";
    private static final String PRIOR_STEM = "motor-lodge-heating-plant";
    private static final String PRIOR_REVISION = "cb839bf13a9cfb16a43ca38a766d6235fd439a64574293cd7fe43840098af3da-2dca4f147f800dae";
    private static final String PRIOR_HCS = "12e0452c521aa4f9b7341c8d0cd01596c81bddd2a971f4e753e0a09817f863bb";
    private static final String PRIOR_GLB = "02b192c8975c19f736ca17880635a74cbd01bc5e34af2163f538bef1052563de";
    private static final String ORDINARY_REVISION = "c313cf0ddfbe4e359d3396af7a7aaf9311b5df2af8daddc292bb7b70f3bf1c34-9397893568f4d284";
    private static final String ORDINARY_HCS = "9c4d25697726ff83993f03371caa10c37fa3fc712ab86c03d3a572b455c3893a";
    private static final String TABLE = "Eight Pines manager side table 01";
    private static final int MANAGER = 9;
    private static final double TOP = .6400001645088196;
    private static final boolean[] BOTH = {false, true};
    private static final List<String> MANAGER_MASKS = List.of("", "1402", "1422", "1402,1422");

    private record Belonging(String key, LooseClutter.Kind kind, double x, double z, double yaw, String hash, String note, String capture) {}
    private record Route(String name, boolean blocked, List<String> masks, List<Vec> points) {}
    private record Trace(Vec end, Vec blocked) { boolean complete() { return blocked == null; } }
    private record Jump(Vec feet, boolean airborne, int owner) {}
    private record BathView(String name, Vec feet, Vec target, boolean crouched) {}

    private static final Belonging LEDGER = new Belonging("PINES_MANAGER_TRAVELLER_REGISTER", LooseClutter.Kind.BOOK, 10.57, 49.405, -.21,
            "cbeb20e3f7d0575e196cc3c14c6b16607a2c9d1623cb22301b62f523126a3bc8",
            "late 2022",
            "manager-register-examined");
    private static final Belonging MUG = new Belonging("PINES_MANAGER_SHIFT_MUG", LooseClutter.Kind.MUG, 10.815, 49.57, -.48,
            "449cdc544ed7304630ad63a128acabb03d8fb3b85182abdb04d7b50c90d3320a",
            "dried tea", "manager-shift-mug-examined");

    public static void main(String[] args) throws Exception {
        check(args.length == 3 && List.of("--isolated", "--packaged").contains(args[1]),
                "EightPinesManagerStoryReview <output> --isolated|--packaged <signed-packet>");
        Path out = Files.createDirectories(Path.of(args[0])), packet = Path.of(args[2]);
        boolean packaged = args[1].equals("--packaged");
        boolean toiletFit = Files.isRegularFile(packet.resolve(FIT_STEM + ".glb"));
        String property = !toiletFit && PinesNativeLevel.class.getResource(FIT_RESOURCE + "source-hashes.tsv") != null
                ? BASELINE_PROPERTY : PROPERTY;
        System.getProperties().stringPropertyNames().stream().filter(key -> key.startsWith("beckenburg.review.eightPines"))
                .forEach(System::clearProperty);
        var ordinary = new HouseMap(SITE);
        check(ordinary.level().revision().equals(ORDINARY_REVISION) && physics(ordinary).sha256().equals(ORDINARY_HCS),
                "Ordinary Eight Pines must still use signed Town Road");
        System.setProperty(PRIOR_PROPERTY, "true");
        var prior = new HouseMap(SITE);
        check(prior.level().revision().equals(PRIOR_REVISION) && physics(prior).sha256().equals(PRIOR_HCS)
                        && HouseMap.forNetworkRevision(SITE, PRIOR_REVISION).nativeInvestigation() == prior.nativeInvestigation(),
                "Wrong signed Heating Plant predecessor");
        System.clearProperty(PRIOR_PROPERTY);
        var fitted = loadFitted(packet, packaged, toiletFit, property);
        verifyAuthority(prior, fitted, packet, toiletFit);
        var routes = verifyRoutes(prior, fitted);
        var jumps = verifyJumps(prior, fitted, ordinary, packaged);
        var items = verifyBelongings(prior, fitted, out);
        if (toiletFit) {
            var baseline = loadToiletBaseline(packaged);
            check(physics(baseline).sha256().equals(STORY_HCS), "Wrong historical Manager Story bathroom baseline");
            var bath = verifyToiletAisle(baseline, fitted);
            Files.write(out.resolve("manager-toilet-aisle.tsv"), bath);
            captureToiletViews(baseline, fitted, out);
            System.out.println("PASS " + (bath.size()-1) + " manager bathroom aisle and body collision checks");
        }
        if (packaged) {
            System.setProperty(PRIOR_PROPERTY, "true");
            check(new HouseMap(SITE).nativeInvestigation() == fitted.nativeInvestigation(), "Heating Plant took precedence over Manager Story");
            System.clearProperty(property);
            check(new HouseMap(SITE).nativeInvestigation() == prior.nativeInvestigation(), "Clearing Manager Story changed Heating Plant");
            rejectInactive(fitted.level().revision());
            System.clearProperty(PRIOR_PROPERTY);
            check(HouseMap.forNetworkRevision(SITE, ORDINARY_REVISION).nativeInvestigation() == ordinary.nativeInvestigation(),
                    "Manager Story displaced ordinary network dispatch");
        }
        Files.write(out.resolve("manager-story-routes.tsv"), routes);
        Files.write(out.resolve("manager-story-jumps.tsv"), jumps);
        Files.write(out.resolve("manager-story-items.tsv"), items);
        System.out.println("MANAGER STORY " + prior.level().revision() + " -> " + fitted.level().revision());
        System.out.println("COLLISION " + physics(prior).sha256() + " -> " + physics(fitted).sha256());
        System.out.println("PASS " + (routes.size()-1) + " walk sweeps, " + (jumps.size()-1) + " jump and landing controls, two signed tabletop objects");
    }

    private static HouseMap loadFitted(Path packet, boolean packaged, boolean toiletFit, String property) throws Exception {
        var signatures = new LinkedHashMap<String, String>();
        String stem = toiletFit ? FIT_STEM : STEM;
        String folder = packaged ? (toiletFit ? FIT_RESOURCE : RESOURCE) : "/";
        var members = List.of(stem + ".glb", stem + ".hcs2", "runtime-input.tsv", "door-schedule.tsv");
        for (String line : Files.readAllLines(packet.resolve("source-hashes.tsv"))) {
            String[] fields = line.split("\t", -1);
            check(fields.length == 2 && fields[1].matches("[0-9a-f]{64}") && signatures.put(fields[0], fields[1]) == null,
                    "Invalid Manager Story signature " + line);
        }
        check(signatures.size() == members.size() && signatures.keySet().containsAll(members), "Incomplete story signatures");
        var names = new ArrayList<>(members);
        names.add("source-hashes.tsv");
        for (String name : names) {
            byte[] bytes = Files.readAllBytes(packet.resolve(name));
            var resource = PinesNativeLevel.class.getResource(folder + name);
            check(resource != null && (!packaged || resource.getProtocol().equals("jar")), "Missing signed story package member " + name);
            check(Arrays.equals(bytes, resourceBytes(folder + name)), "Loaded resource differs from signed bytes " + name);
            check(name.equals("source-hashes.tsv") || digest(bytes).equals(signatures.get(name)), "Wrong signed resource hash " + name);
        }
        HouseMap fitted;
        if (packaged) {
            System.setProperty(property, "true");
            fitted = new HouseMap(SITE);
            check(HouseMap.forNetworkRevision(SITE, fitted.level().revision()).nativeInvestigation() == fitted.nativeInvestigation(),
                    "Manager Story does not serve the named network revision");
            rejectInactive(ORDINARY_REVISION);
            rejectInactive(PRIOR_REVISION);
        } else {
            var source = SurveyedNativeLevel.load("wld-16", stem, "pines", "domestic", folder);
            fitted = new HouseMap(SITE, source.level(), null, source.scene());
        }
        check(physics(fitted).sha256().equals(signatures.get(stem + ".hcs2")), "Runtime missed the signed Manager Story HCS");
        return fitted;
    }

    private static HouseMap loadToiletBaseline(boolean packaged) throws Exception {
        if (!packaged) {
            var original = SurveyedNativeLevel.load("wld-16", STEM, "pines", "domestic", RESOURCE);
            return new HouseMap(SITE, original.level(), null, original.scene());
        }
        System.clearProperty(PROPERTY);
        System.setProperty(BASELINE_PROPERTY, "true");
        var baseline = new HouseMap(SITE);
        check(HouseMap.forNetworkRevision(SITE, baseline.level().revision()).nativeInvestigation() == baseline.nativeInvestigation(),
                "Historical Manager Story does not serve its named network revision");
        System.clearProperty(BASELINE_PROPERTY);
        System.setProperty(PROPERTY, "true");
        rejectInactive(baseline.level().revision());
        return baseline;
    }

    private static void verifyAuthority(HouseMap prior, HouseMap fitted, Path packet, boolean toiletFit) throws Exception {
        var a = prior.level();
        var b = fitted.level();
        var oldScene = prior.nativeInvestigation();
        var newScene = fitted.nativeInvestigation();
        check(prior.valid() && fitted.valid() && RitualSites.valid(prior) && RitualSites.valid(fitted)
                        && a.rooms().equals(b.rooms()) && a.portals().equals(b.portals()) && a.water().equals(b.water()) && a.sounds().equals(b.sounds())
                        && a.dock().equals(b.dock()) && prior.van().placement().equals(fitted.van().placement()) && oldScene.spaces().equals(newScene.spaces())
                        && newScene.spaces().size() == 33 && prior.fixtures().states().equals(fitted.fixtures().states())
                        && oldScene.doors().stream().map(NativeInvestigationDoor::spec).toList().equals(newScene.doors().stream().map(NativeInvestigationDoor::spec).toList()),
                "Story changed an inherited room, leaf, service, fixture, stage or case identity");
        check(b.sockets().size() == a.sockets().size() + 2 && b.sockets().stream().filter(socket -> !socket.type().equals("native_loose")).toList()
                        .equals(a.sockets()) && prior.clutter().states().isEmpty(), "Unexpected inherited service or belonging change");
        var priorLayout = new String(resourceBytes(PRIOR_RESOURCE + "runtime-input.tsv"), StandardCharsets.UTF_8).lines().skip(1).toList();
        var layout = Files.readAllLines(packet.resolve("runtime-input.tsv"));
        check(priorLayout.equals(layout.stream().skip(1).filter(row -> !row.startsWith("LOOSE\t")).toList())
                        && Arrays.equals(resourceBytes(PRIOR_RESOURCE + "door-schedule.tsv"), Files.readAllBytes(packet.resolve("door-schedule.tsv"))),
                "Story changed inherited signed declarations");
        for (var item : List.of(LEDGER, MUG)) {
            var row = layout.stream().filter(line -> line.startsWith("LOOSE\t" + item.key() + "\t")).findFirst().orElseThrow();
            var placement = new LooseClutter.NativePlacements();
            var socket = placement.add("wld-16", row.split("\t", -1));
            check(socket.room() == MANAGER && socket.x() == item.x() && socket.y() == TOP && socket.z() == item.z() && socket.yaw() == item.yaw()
                            && socket.style().equals(item.kind().name()), "Unexpected signed placement for " + item.key());
            placement.verify(newScene);
            try {
                placement.verify(oldScene);
                throw new AssertionError("Loader accepted an unsupported prior placement " + item.key());
            } catch (IOException rejected) {
                check(rejected.getMessage().equals("Missing physical support for " + item.key()), "Unrelated loader failure " + rejected);
            }
            check(digest(resourceBytes("/org/beckenburg/models/" + item.kind().mesh() + ".glb")).equals(item.hash()),
                    "Wrong original loose GLB " + item.kind().mesh());
        }
        var oldModel = resourceBytes(PRIOR_RESOURCE + PRIOR_STEM + ".glb");
        var storyModel = toiletFit ? resourceBytes(RESOURCE + STEM + ".glb") : Files.readAllBytes(packet.resolve(STEM + ".glb"));
        var storyPhysics = toiletFit ? resourceBytes(RESOURCE + STEM + ".hcs2") : Files.readAllBytes(packet.resolve(STEM + ".hcs2"));
        check(digest(oldModel).equals(PRIOR_GLB) && Arrays.equals(oldModel, storyModel),
                "Manager Story changed the inherited static GLB");
        verifyBearingBytes(resourceBytes(PRIOR_RESOURCE + PRIOR_STEM + ".hcs2"), storyPhysics);
        if (toiletFit) {
            check(digest(storyPhysics).equals(STORY_HCS), "Historical Manager Story HCS changed");
            var storyLayout = new String(resourceBytes(RESOURCE + "runtime-input.tsv"), StandardCharsets.UTF_8).lines().toList();
            check(storyLayout.subList(1, storyLayout.size()).equals(layout.subList(1, layout.size())),
                    "Toilet placement changed the inherited Manager Story layout");
            verifyToiletBytes(storyPhysics, Files.readAllBytes(packet.resolve(FIT_STEM + ".hcs2")));
        }
    }

    private static void verifyToiletBytes(byte[] before, byte[] after) {
        check(before.length == after.length && Arrays.equals(before, 0, 12, after, 0, 12), "Native collision layout changed shape");
        var original = ByteBuffer.wrap(before);
        var fitted = ByteBuffer.wrap(after);
        original.position(12);
        int moved = 0;
        while (original.hasRemaining()) {
            int component = original.position();
            var name = new byte[Short.toUnsignedInt(original.getShort())];
            original.get(name);
            original.get();
            int count = original.getInt();
            int start = original.position(), end = start + count * 37;
            if (new String(name, StandardCharsets.UTF_8).equals(TOILET)) {
                moved++;
                check(count == 750 && Arrays.equals(before, component, start, after, component, start), "Original toilet collision identity changed");
                for (int i = start; i < end; i += 37) {
                    check(before[i+36] == after[i+36], "Toilet collision flags changed");
                    for (int v = i; v < i+36; v += 12) {
                        check(Math.abs(fitted.getFloat(v) - original.getFloat(v) - TOILET_X) < .000002
                                        && fitted.getInt(v+4) == original.getInt(v+4)
                                        && Math.abs(fitted.getFloat(v+8) - original.getFloat(v+8) - TOILET_Z) < .000004,
                                "Toilet triangle did not follow the fitted model placement");
                    }
                }
            } else {
                check(Arrays.equals(before, component, end, after, component, end), "Unrelated collision changed during toilet placement");
            }
            original.position(end);
        }
        check(moved == 1, "Expected one moved manager toilet collision component");
    }

    private static List<String> verifyToiletAisle(HouseMap baseline, HouseMap fitted) {
        baseline.applyDoorSnapshot("1422");
        fitted.applyDoorSnapshot("1422");
        var rows = new ArrayList<>(List.of("route\tz_m\tcrouched\treversed\told_completed\tfitted_completed\tfitted_tile_samples"));
        for (double z : new double[]{41.35, 41.42, 41.48}) for (boolean crouched : BOTH) for (boolean reversed : BOTH) {
            Vec left = at(10.79, z), right = at(11.68, z);
            var path = reversed ? List.of(right, left) : List.of(left, right);
            var before = walk(baseline, path, crouched);
            var after = walk(fitted, path, crouched);
            check(after.complete() && before.complete() == (z > 41.35), "Unexpected transverse aisle clearance at " + z + " " + before + " " + after);
            int samples = 0;
            for (double x = left.x(); x <= right.x(); x += .04) {
                Vec feet = supported(fitted, at(x, z), crouched);
                var collision = physics(fitted);
                var support = collision.support(x, z, feet.y(), .008);
                var space = fitted.nativeInvestigation().spaceAt(x, feet.y(), z);
                check(support != null && Math.abs(support.y() - .004) < .00001
                                && collision.componentName(collision.triangle(support.triangle()).component()).equals(BATH_FLOOR)
                                && space != null && space.id().equals("manager-bath"), "Aisle lost signed bath tile support at " + feet);
                samples++;
            }
            rows.add("bath aisle\t" + z + "\t" + crouched + "\t" + reversed + "\t" + before.complete() + "\t" + after.complete() + "\t" + samples);
        }
        for (boolean crouched : BOTH) {
            var path = List.of(at(11.35575, 41.42), at(11.35575, 41.03));
            var before = walk(baseline, path, crouched);
            var after = walk(fitted, path, crouched);
            check(!before.complete() && !after.complete() && before.end().z() > after.end().z(), "A fitted toilet must still obstruct its bowl approach");
            rows.add("bowl body contact\t41.03\t" + crouched + "\tfalse\tfalse\tfalse\t0");
        }
        return rows;
    }

    private static void captureToiletViews(HouseMap baseline, HouseMap fitted, Path out) throws Exception {
        for (var view : List.of(new BathView("manager-bath-entry", at(9.33, 41.08), new Vec(11.12, 1.10, 41.02), false),
                new BathView("manager-toilet-mount", at(11.92, 41.32), new Vec(11.33, .51, 40.80), false),
                new BathView("manager-toilet-side", at(11.92, 41.32), new Vec(11.32, .46, 40.74), true))) {
            capture(baseline, view.feet(), view.target(), out.resolve(view.name() + "-before.png"), null, view.crouched());
            capture(fitted, view.feet(), view.target(), out.resolve(view.name() + "-after.png"), null, view.crouched());
        }
        baseline.applyDoorSnapshot("");
        fitted.applyDoorSnapshot("");
    }

    private static void verifyBearingBytes(byte[] before, byte[] after) {
        check(before.length == after.length && Arrays.equals(before, 0, 12, after, 0, 12), "Signed native layout size changed");
        var parsed = ByteBuffer.wrap(before);
        check(parsed.getInt() == 0x48435332 && parsed.getInt() == 484, "Unexpected native scene header");
        parsed.getInt();
        int edited = 0, parts = 0;
        while (parsed.hasRemaining()) {
            int index = parsed.position();
            var name = new byte[Short.toUnsignedInt(parsed.getShort())];
            parsed.get(name);
            parsed.get();
            int count = parsed.getInt();
            int start = parsed.position(), end = start + count * 37;
            if (new String(name, StandardCharsets.UTF_8).equals(TABLE)) {
                parts++;
                check(count == 470 && Arrays.equals(before, index, start, after, index, start), "Table identity changed");
                for (int i = start; i < end; i += 37) {
                    check(Arrays.equals(before, i, i + 36, after, i, i + 36), "Native table geometry moved");
                    if (before[i + 36] == after[i + 36]) continue;
                    check(before[i + 36] == (AuthoredSitePhysics.BODY | AuthoredSitePhysics.OPTICAL)
                                    && after[i + 36] == (before[i + 36] | AuthoredSitePhysics.LOOSE_SUPPORT),
                            "Table changed player body, optical or walking flags");
                    for (int vertex = 0; vertex < 3; vertex++) check(Math.abs(parsed.getFloat(i + vertex * 12 + 4) - TOP) < .00001,
                            "Loose support is not on the exact tabletop");
                    edited++;
                }
            } else {
                check(Arrays.equals(before, index, end, after, index, end), "An unrelated native record changed");
            }
            parsed.position(end);
        }
        check(parts == 1 && edited == 2, "Expected one table and two object-only bearing flags");
    }

    private static List<String> verifyRoutes(HouseMap prior, HouseMap fitted) {
        var result = new ArrayList<>(List.of("route\topen_leaves\tcrouched\treversed\tcompleted\tend\tblocked\tprior_equal"));
        Vec room = at(9.5, 45), bath = at(10.53, 41.07), aisle = at(10.60, 41.42), hub = at(42.5, 49);
        Vec cook = at(11.42, 43.65), sink = at(11.42, 42.45), chair = at(9.60, 48.38), table = at(10.75, 48.88);
        var cupboard = prior.level().socket("hide", MANAGER);
        Vec coverFront = LevelClosets.world(cupboard, 0, 0, 1.10), coverInside = LevelClosets.world(cupboard, 0, 0, 0);
        var routes = new ArrayList<>(List.of(
                manager("office to manager", room, at(15.5, 45)),
                manager("bed working side", room, at(9.30, 42.86)),
                manager("cupboard approach", room, at(9.50, 48), coverFront),
                manager("cupboard interior", coverFront, coverInside),
                manager("linen press", room, at(11.65, 47.95)),
                manager("manager switch", room, at(7.25, 43.65), at(6.64, 43.65), at(6.64, 43.04)),
                bath("bath entry", room, bath),
                bath("bath basin", room, bath, at(10.54, 41.09)),
                bath("bath toilet", room, bath, aisle, at(11.24, 41.42)),
                bath("bath shower", room, bath, aisle, at(11.24, 41.42), at(11.68, 41.42), at(12.26, 41.18)),
                manager("cooktop action", room, at(10.75, 44.10), cook),
                manager("cooktop to sink", cook, sink),
                manager("chair approach", room, at(9.60, 47.90), chair),
                manager("table approach", room, at(10.35, 47.15), table),
                manager("chair to table", chair, at(10.75, 48.36), table),
                obstruction("solid kitchen", cook, at(12.51, 43.65)),
                obstruction("solid chair", chair, at(9.60, 49.30)),
                obstruction("solid table", table, at(10.75, 49.48)),
                service("laundry to plant", "1405", at(42.50, 43), hub),
                service("plant to service", "1403", hub, at(51, 49), at(51, 37)),
                service("generator access", "", hub, at(44.20, 48.50)),
                service("breaker access", "", hub, at(42.50, 50.64), at(41.15, 50.64)),
                service("plant switch access", "", hub, at(43.80, 50.64), at(43.80, 51.30)),
                service("boiler working access", "", hub, at(40.79, 48.90))));
        for (double x : new double[]{42.10, 42.30, 42.50, 42.70, 42.90, 43.10}) {
            routes.add(service("generator/boiler aisle " + x, "", at(x, 47.69), at(x, 48.70)));
        }
        for (var route : routes) for (String mask : route.masks()) for (boolean crouch : BOTH) for (boolean reverse : BOTH) {
            if (route.blocked() && reverse) continue;
            prior.applyDoorSnapshot(mask);
            fitted.applyDoorSnapshot(mask);
            var points = new ArrayList<>(route.points());
            if (reverse) Collections.reverse(points);
            var before = walk(prior, points, crouch);
            var after = walk(fitted, points, crouch);
            check(after.equals(before), "Story changed inherited walk " + route.name() + " " + mask + " " + before + " -> " + after);
            result.add(String.join("\t", route.name(), mask, "" + crouch, "" + reverse, "" + after.complete(), "" + after.end(), "" + after.blocked(), "true"));
        }
        check(result.size() == 303, "Expected 246 manager and 56 plant route sweeps");
        prior.applyDoorSnapshot("");
        fitted.applyDoorSnapshot("");
        return result;
    }

    private static List<String> verifyJumps(HouseMap prior, HouseMap fitted, HouseMap ordinary, boolean packaged) {
        var result = new ArrayList<>(List.of("control\tx\tz\tvelocity_z_or_leaf\tsteps\tlast_pose\tprior_equal"));
        check(Double.isNaN(prior.jumpLanding(10.68, 49.47, .66, .62)) && Double.isNaN(fitted.jumpLanding(10.68, 49.47, .66, .62)),
                "Object-only tabletop became a hunter landing");
        result.add("tabletop landing excluded\t10.68\t49.47\t-\t0\tNaN\ttrue");
        for (double x : new double[]{10.56, 10.68, 10.80}) for (double z : new double[]{48.65, 48.82}) {
            for (double momentum : new double[]{1.15, 1.20, 1.25, 1.37, 1.44, 1.48, 1.51, 1.60, 3}) {
                var before = flight(prior, x, z, 0, momentum, .1, 24, true);
                var after = flight(fitted, x, z, 0, momentum, .1, 24, true);
                check(after.equals(before), "Object-only bearing changed a tabletop-adjacent jump " + x + " " + z + " " + momentum);
                result.add("tabletop adjacent\t" + x + "\t" + z + "\t" + momentum + "\t" + after.size() + "\t" + after.get(after.size()-1) + "\ttrue");
            }
        }
        for (boolean open : BOTH) {
            prior.applyDoorSnapshot(open ? "1401" : "");
            fitted.applyDoorSnapshot(open ? "1401" : "");
            ordinary.applyDoorSnapshot(open ? "1401" : "");
            for (double z : new double[]{50.35, 50.40}) {
                supported(prior, at(18.65, z), false);
                supported(fitted, at(18.65, z), false);
                double speed = 4.65 / Math.hypot(1, .5);
                var before = flight(prior, 18.65, z, -speed, -.5 * speed, .01, 250, false);
                var after = flight(fitted, 18.65, z, -speed, -.5 * speed, .01, 250, false);
                var landing = after.get(after.size()-1);
                check(after.equals(before) && landing.owner() == 13 && (!open || !landing.airborne() && Math.abs(landing.feet().y()) < .001),
                        "Story changed an inherited named reception trajectory " + open + " " + landing);
                result.add("reception geometry control\t18.65\t" + z + "\t" + open + "\t" + after.size() + "\t" + landing + "\ttrue");
                var ordinaryFlight = flight(ordinary, 18.65, z, -speed, -.5 * speed, .01, 250, true);
                var ordinaryLanding = ordinaryFlight.get(ordinaryFlight.size()-1);
                check(!ordinaryLanding.airborne() && ordinaryLanding.owner() == 13 && Math.abs(ordinaryLanding.feet().y()) < .001,
                        "Ordinary reception recovery regressed " + open + " " + ordinaryLanding);
                result.add("ordinary reception support\t18.65\t" + z + "\t" + open + "\t" + ordinaryFlight.size() + "\t" + ordinaryLanding + "\ttrue");
                if (packaged) {
                    var pastNamed = flight(prior, 18.65, z, -speed, -.5 * speed, .01, 250, true);
                    var newNamed = flight(fitted, 18.65, z, -speed, -.5 * speed, .01, 250, true);
                    check(newNamed.equals(pastNamed) && newNamed.equals(ordinaryFlight), "Packaged named reception recovery changed");
                }
            }
        }
        prior.applyDoorSnapshot("");
        fitted.applyDoorSnapshot("");
        ordinary.applyDoorSnapshot("");
        return result;
    }

    private static List<Jump> flight(HouseMap map, double x, double z, double dx, double dz, double step, int limit, boolean recovery) {
        // Include the original stress starts beside the chair edge where a full standing capsule can touch furniture.
        Double floor = map.supportNear(x, z, 0);
        check(floor != null, "No signed floor beneath jump probe " + x + "," + z);
        var controller = new DefaultPlayerMotion();
        var playerCollision = map.playerJumpCollision();
        // Isolated packet construction omits named registration. Compare its geometry with the same adapter on both sides.
        DefaultPlayerMotion.Collision collision = recovery ? playerCollision : new DefaultPlayerMotion.Collision() {
            public boolean clear(double px, double py, double pz, double height) { return playerCollision.clear(px, py, pz, height); }
            public double landing(double px, double pz, double from, double to) { return playerCollision.landing(px, pz, from, to); }
        };
        double height = HunterPosture.CROUCH_HEIGHT;
        controller.jump(x, floor, z, dx, dz, height, collision);
        var trace = new ArrayList<Jump>();
        for (int i = 0; i < limit && controller.active(); i++) {
            controller.advance(step, height, collision);
            Vec feet = new Vec(controller.x(), controller.y(), controller.z());
            trace.add(new Jump(feet, controller.airborne(), map.roomAt(feet.x(), feet.y(), feet.z())));
        }
        check(!trace.isEmpty(), "No launch trajectory at " + x + "," + z);
        return trace;
    }

    private static List<String> verifyBelongings(HouseMap prior, HouseMap fitted, Path out) throws Exception {
        var rows = new ArrayList<>(List.of("object\tcrouched\tmesh_reach_m\tsole_points\ttable_release_y\tfloor_release_y"
                + "\tpre_pickup_exam_matches\tF5_matches\texamination"));
        Vec camera = at(10.69, 48.53), tabletop = new Vec(10.68, .67, 49.49);
        capture(prior, camera, tabletop, out.resolve("manager-side-table-before.png"));
        capture(fitted, camera, tabletop, out.resolve("manager-side-table-after.png"));
        var original = fitted.clutter().states();
        check(original.size() == 2, "Expected two independently signed loose belongings");
        for (var item : List.of(LEDGER, MUG)) for (boolean crouch : BOTH) {
            var map = fresh(fitted);
            var clutter = map.clutter();
            var seed = clutter.authoredItem(item.key());
            check(seed != null && seed.kind() == item.kind() && seed.x() == item.x() && seed.z() == item.z() && seed.yaw() == item.yaw(),
                    "Wrong original item seed " + item.key());
            for (int tick = 0; tick < 30; tick++) clutter.advance(List.of());
            check(clutter.states().equals(original), "Untouched belongings moved from their signed bearings");
            int sole = verifySole(map, item, seed);
            var feet = supported(map, at(seed.x(), seed.z() - .62), crouch);
            check(map.roomAt(feet.x(), feet.y(), feet.z()) == MANAGER, "The operating point lost manager ownership");
            var observer = look(0, feet, new Vec(seed.x(), seed.y(), seed.z()), crouch);
            var target = focus(map, observer, seed);
            var note = SiteStories.nativeBelonging(map.level().id(), item.key());
            var aimed = clutter.aimed(observer);
            var hint = clutter.hint(observer);
            check(note.contains(item.note()) && aimed != null && aimed.id() == seed.id() && hint.startsWith(note),
                    "Before pickup the mesh and examination must select " + item.key() + " crouched=" + crouch + " but found " + aimed + " " + hint);
            clutter.takeFocused(seed.id(), observer, 1);
            check(clutter.held(0) == seed.id() && clutter.hint(observer).startsWith(note)
                            && note.equals(clutter.authoredDescription(seed.id())), "Pickup or held examination lost item identity");
            try {
                clutter.action("DROP", seed.id(), new LooseClutter.Observer(1, feet.x(), feet.y(), feet.z(), 0, 0, true), 2);
                throw new AssertionError("Another seat released the held item");
            } catch (IllegalArgumentException denied) {
                check(denied.getMessage().equals("object is not in your hand"), "Incorrect held-object release rejection " + denied);
            }
            verifySnapshots(fitted, clutter, seed);
            if (!crouch) {
                clutter.action("ROTATE", seed.id(), observer, 2);
                var held = clutter.authoredItem(item.key());
                check(held.yaw() > seed.yaw() + .30 && held.holder() == 0, "Held mesh did not rotate");
                capture(map, feet, new Vec(held.x(), held.y(), held.z()), out.resolve(item.capture() + ".png"), clutter.authoredDescription(seed.id()));
            }
            clutter.action("DROP", seed.id(), new LooseClutter.Observer(0, feet.x(), feet.y(), feet.z(), 0, 0, true), 3);
            for (int tick = 0; tick < 45; tick++) clutter.advance(List.of());
            var settled = clutter.authoredItem(item.key());
            check(settled.holder() == -1 && Math.abs(settled.y() - seed.y()) < .004 && Math.hypot(settled.x() - seed.x(), settled.z() - seed.z()) < .002,
                    "Released item did not settle on the actual tabletop " + settled);
            int adjacent = original.stream().filter(state -> state.id() != seed.id()).findFirst().orElseThrow().id();
            try {
                clutter.action("TAKE", adjacent, observer, 4);
                throw new AssertionError("F5 picked up the adjacent belonging while aiming at " + item.key());
            } catch (IllegalArgumentException denied) {
                check(denied.getMessage().equals("aim at an unheld object within two metres"), "Unexpected F5 rejection " + denied);
            }
            clutter.action("TAKE", seed.id(), observer, 4);
            check(clutter.held(0) == seed.id() && clutter.hint(observer).startsWith(note),
                    "Native F5 did not take and examine the targeted belonging " + item.key());
            Vec floorFeet = supported(map, at(10.38, 46.70), false);
            clutter.action("DROP", seed.id(), new LooseClutter.Observer(0, floorFeet.x(), floorFeet.y(), floorFeet.z(), 0, 0, true), 5);
            for (int tick = 0; tick < 45; tick++) clutter.advance(List.of());
            var floor = clutter.authoredItem(item.key());
            check(floor.holder() == -1 && Math.abs(floor.y() - seed.kind().half - .001) < .004
                            && map.roomAt(floor.x(), 0, floor.z()) == MANAGER, "Released item did not settle on the original floor " + floor);
            check(fresh(fitted).clutter().states().equals(original), "Fresh mission did not reset authored belongings");
            rows.add(item.key() + "\t" + crouch + "\t" + target.distance() + "\t" + sole + "\t" + settled.y() + "\t" + floor.y()
                    + "\ttrue\ttrue\t" + note);
        }
        return rows;
    }

    private static int verifySole(HouseMap map, Belonging item, LooseClutter.State seed) {
        var footprint = new LinkedHashSet<Vec>();
        double cos = Math.cos(seed.yaw()), sin = Math.sin(seed.yaw());
        for (var face : GlbProps.model(item.kind().mesh()).triangles()) for (var point : List.of(face.a(), face.b(), face.c())) {
            if (point.y() < .003) {
                double x = seed.x() + point.x() * cos - point.z() * sin;
                double z = seed.z() + point.x() * sin + point.z() * cos;
                footprint.add(new Vec(Math.round(x * 1e8) / 1e8, 0, Math.round(z * 1e8) / 1e8));
            }
        }
        var p = physics(map);
        check(footprint.size() == (item.kind() == LooseClutter.Kind.BOOK ? 8 : 16), "Unexpected stock bearing sole " + item.key() + " " + footprint.size());
        for (var point : footprint) {
            var bearing = p.supportForLooseObject(point.x(), point.z(), TOP, .006);
            check(bearing != null && p.componentName(p.triangle(bearing.triangle()).component()).equals(TABLE)
                            && Math.abs(bearing.y()-TOP) < .00001 && p.support(point.x(), point.z(), TOP, .006) == null,
                    "Wrong support or leaked walking support beneath " + item.key() + " " + point);
        }
        return footprint.size();
    }

    private static void verifySnapshots(HouseMap fitted, LooseClutter host, LooseClutter.State item) {
        var peer = fresh(fitted).clutter();
        String snapshot = host.snapshot(false);
        peer.accept(snapshot.substring(8));
        check(peer.snapshot(false).equals(snapshot) && peer.held(0) == item.id(), "Witness lost held item authority");
        String ghost = host.snapshot(true);
        check(Arrays.stream(ghost.substring(8).split(";")).anyMatch(line -> line.startsWith(item.id() + "," + item.kind() + ",0,0,0,") && line.endsWith(",-2")),
                "Spectral snapshot leaked the held item's position");
    }

    private static InteractionFocus.Target focus(HouseMap map, LooseClutter.Observer pose, LooseClutter.State state) {
        var target = InteractionFocus.pick(map, pose, List.of());
        check(target != null && target.kind() == InteractionFocus.Kind.CLUTTER && target.id().equals("" + state.id()),
                "Aim missed actual loose mesh " + state + " " + target);
        return target;
    }

    private static Route manager(String name, Vec... points) { return new Route(name, false, MANAGER_MASKS, List.of(points)); }

    private static Route bath(String name, Vec room, Vec... towardBath) {
        var path = new ArrayList<>(List.of(room, at(9.50, 42.1), at(9.50, 41.07)));
        path.addAll(List.of(towardBath));
        return new Route(name, false, MANAGER_MASKS, path);
    }

    private static Route obstruction(String name, Vec... points) { return new Route(name, true, List.of(""), List.of(points)); }
    private static Route service(String name, String oneOpen, Vec... points) {
        return new Route(name, false, oneOpen.isEmpty() ? List.of("1403,1405") : List.of("1403,1405", oneOpen), List.of(points));
    }

    private static Trace walk(HouseMap map, List<Vec> path, boolean crouch) {
        Vec feet = supported(map, path.get(0), crouch);
        for (var end : path.subList(1, path.size())) {
            Vec start = feet;
            int steps = Math.max(1, (int) Math.ceil(Math.hypot(end.x()-start.x(), end.z()-start.z()) / .045));
            for (int step = 1; step <= steps; step++) {
                double t = (double) step / steps;
                double x = start.x() + (end.x()-start.x()) * t, z = start.z() + (end.z()-start.z()) * t;
                Vec next = map.resolveMove(feet, x, z, HunterPosture.height(crouch));
                if (next == null) return new Trace(feet, new Vec(x, feet.y(), z));
                feet = next;
            }
        }
        return new Trace(feet, null);
    }

    private static void capture(HouseMap map, Vec point, Vec target, Path out) throws Exception {
        capture(map, point, target, out, null);
    }

    private static void capture(HouseMap map, Vec point, Vec target, Path out, String note) throws Exception {
        capture(map, point, target, out, note, false);
    }

    private static void capture(HouseMap map, Vec point, Vec target, Path out, String note, boolean crouched) throws Exception {
        var feet = supported(map, point, crouched);
        var pose = look(0, feet, target, crouched);
        var renderer = new SceneRenderer();
        renderer.setRenderSize(900, 600);
        if (crouched) renderer.setFieldOfView(103);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.x = feet.x();
        renderer.z = feet.z();
        renderer.eyeHeight = pose.eyeY();
        renderer.yaw = pose.yaw();
        renderer.pitch = pose.pitch();
        renderer.environmentLight = 1.45;
        renderer.weatherModule().setTimeOfDay(.52);
        renderer.lamp = true;
        renderer.lampIntensity = .85;
        renderer.drawNetwork(map, List.of(), -1, MANAGER);
        var frame = renderer.image();
        if (note != null) {
            var graphics = frame.createGraphics();
            try {
                Font font = new Font(Font.SANS_SERIF, Font.PLAIN, 13);
                var label = new AttributedString(note);
                label.addAttribute(TextAttribute.FONT, font);
                var reader = new LineBreakMeasurer(label.getIterator(), graphics.getFontRenderContext());
                int width = Math.min(448, frame.getWidth()-24), lines = 0;
                while (reader.getPosition() < note.length()) {
                    var row = reader.nextLayout(width-20);
                    check(row.getBounds().getWidth() <= width-20, "An examination line clips horizontally");
                    lines++;
                }
                check(lines * graphics.getFontMetrics(font).getHeight() + 14 <= frame.getHeight()-116,
                        "The examination panel clips vertically");
                LanWorldPanel.drawBelongingDescription(graphics, frame.getWidth(), frame.getHeight(), note);
            } finally {
                graphics.dispose();
            }
        }
        check(ImageIO.write(frame, "png", out.toFile()), "Could not save " + out);
    }

    private static Vec supported(HouseMap map, Vec point, boolean crouch) {
        Double y = map.supportNear(point.x(), point.z(), point.y());
        check(y != null && map.traversable(point.x(), y, point.z(), HunterPosture.height(crouch)), "No supported feet at " + point);
        return new Vec(point.x(), y, point.z());
    }

    private static LooseClutter.Observer look(int seat, Vec feet, Vec point, boolean crouch) {
        double dx = point.x()-feet.x(), dz = point.z()-feet.z(), eye = HunterPosture.eye(crouch);
        return new LooseClutter.Observer(seat, feet.x(), feet.y(), feet.z(), Math.atan2(dx, dz),
                Math.atan2(point.y()-feet.y()-eye, Math.hypot(dx, dz)), true, eye);
    }

    private static Vec at(double x, double z) { return new Vec(x, 0, z); }
    private static AuthoredSitePhysics physics(HouseMap map) { return map.nativeInvestigation().physics(); }
    private static HouseMap fresh(HouseMap map) { return new HouseMap(SITE, map.level(), null, map.nativeInvestigation()); }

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
        } catch (IllegalArgumentException denied) {
            check(denied.getMessage().equals("incompatible level revision"), "Unexpected network rejection " + denied);
        }
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
