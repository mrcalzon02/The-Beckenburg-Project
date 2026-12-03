package org.beckenburg;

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
import java.util.Locale;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

/** Reviews the relocated linen shelf against the signed Eight Pines guest-bath roster. */
final class EightPinesHousekeepingReview {
    private static final HouseMap.Site SITE = HouseMap.Site.PINES;
    private static final String PROPERTY = "beckenburg.review.eightPinesHousekeeping";
    private static final String RESOURCE = "/org/beckenburg/sites/wld-16/housekeeping/";
    private static final String STEM = "motor-lodge-housekeeping";
    private static final String PRIOR_PROPERTY = "beckenburg.review.eightPinesGuestBathRoster";
    private static final String PRIOR_RESOURCE = "/org/beckenburg/sites/wld-16/guest-bath-roster/";
    private static final String PRIOR_REVISION = "832fee9b73ae5b828c7ed59fa92d1bf93da8e9810f80f8751490dcae3f5e70e9-4af0fa6190ab895b";
    private static final String PRIOR_COLLISION = "7586bc65497aa84f6d8950f9ff87905d6d3ec9474e3cc8054b63d088dd34048d";
    private static final String ORDINARY_REVISION = "c313cf0ddfbe4e359d3396af7a7aaf9311b5df2af8daddc292bb7b70f3bf1c34-9397893568f4d284";
    private static final String ORDINARY_COLLISION = "9c4d25697726ff83993f03371caa10c37fa3fc712ab86c03d3a572b455c3893a";
    private static final String SHELF = "Eight Pines laundry linen shelf 01";
    private static final int LAUNDRY = 10;
    private static final double STEP = .045, RADIUS = .22;
    private static final boolean[] POSTURES = {false, true};

    private record Route(String name, int leaf, int from, int to, List<Vec> points) {}
    private record Sweep(Vec end, Vec rejected, List<Integer> owners) {
        boolean complete() { return rejected == null; }
    }
    private record View(String name, Vec feet, Vec target, boolean crouch) {}

    private static final Vec FOLDING = at(44.31, 43.99), SHELF_WORK = at(44.30, 44.88), UNDER_SHELF = at(44.30, 45.40);
    private static final int[] SERVICE_DOORS = {1403, 1404, 1405};
    private static final List<Route> ROUTES = List.of(
            new Route("eastwalk to laundry", 1404, 12, LAUNDRY, List.of(at(37.5, 43), at(42.5, 43))),
            new Route("laundry to plant", 1403, LAUNDRY, 11, List.of(at(42.5, 43), at(42.5, 49))),
            new Route("plant to service", 1405, 11, 12, List.of(at(42.5, 49), at(51, 49), at(51, 37))),
            new Route("washer working position", 0, LAUNDRY, LAUNDRY, List.of(at(42.5, 43), at(43.7, 42.38))),
            new Route("folding approach", 0, LAUNDRY, LAUNDRY, List.of(at(43.7, 42.38), at(43.7, 43.60), FOLDING)));
    private static final List<View> VIEWS = List.of(
            new View("linen-shelf-from-washer", at(43.7, 42.38), new Vec(44.25, .93, 45.47), false),
            new View("linen-shelf-from-folding", FOLDING, new Vec(44.30, .99, 45.52), false),
            new View("linen-shelf-brackets", FOLDING, new Vec(44.30, 1.26, 45.57), true));

    public static void main(String[] args) throws Exception {
        if (!(args.length == 2 && args[1].equals("--baseline"))
                && !(args.length == 3 && List.of("--isolated", "--packaged").contains(args[1]))) {
            throw new IllegalArgumentException("EightPinesHousekeepingReview <output> --baseline or --isolated|--packaged <signed-packet>");
        }
        var out = Files.createDirectories(Path.of(args[0]));
        System.getProperties().stringPropertyNames().stream().filter(key -> key.startsWith("beckenburg.review.eightPines"))
                .forEach(System::clearProperty);
        var ordinary = new HouseMap(SITE);
        check(ordinary.level().revision().equals(ORDINARY_REVISION) && physics(ordinary).sha256().equals(ORDINARY_COLLISION)
                        && HouseMap.forNetworkRevision(SITE, ORDINARY_REVISION).nativeInvestigation() == ordinary.nativeInvestigation(),
                "Ordinary Eight Pines must still serve signed Town Road");
        System.setProperty(PRIOR_PROPERTY, "true");
        var before = new HouseMap(SITE);
        check(before.level().revision().equals(PRIOR_REVISION) && physics(before).sha256().equals(PRIOR_COLLISION)
                        && HouseMap.forNetworkRevision(SITE, PRIOR_REVISION).nativeInvestigation() == before.nativeInvestigation(),
                "The shelf reference must be the exact signed guest-bath roster");
        System.clearProperty(PRIOR_PROPERTY);
        for (var view : VIEWS) capture(before, out.resolve(view.name() + "-before.png"), view);
        var rows = new ArrayList<>(List.of("map\tcontrol\tstate\tcrouch\treturn\tcomplete\tend\towners\trejected"));
        var priorSweeps = verifyServiceRoutes(before, "before", rows);
        if (args[1].equals("--baseline")) {
            Files.write(out.resolve("linen-shelf-runtime.tsv"), rows);
            System.out.println("BASELINE " + before.level().revision() + " controls=" + priorSweeps.size());
            return;
        }
        boolean packaged = args[1].equals("--packaged");
        var packet = Path.of(args[2]);
        var fitted = loadFitted(packet, packaged);
        verifyAuthority(before, fitted, packet);
        verifyShelfGeometry(before, fitted, rows);
        var fittedSweeps = verifyServiceRoutes(fitted, "fitted", rows);
        for (int i = 0; i < priorSweeps.size(); i++) {
            check(sameSweep(priorSweeps.get(i), fittedSweeps.get(i)), "Changed inherited service sweep " + rows.get(1 + i));
        }
        verifyWorkingApproach(before, fitted, rows);
        for (var view : VIEWS) capture(fitted, out.resolve(view.name() + "-fitted.png"), view);
        if (packaged) {
            System.clearProperty(PROPERTY);
            check(new HouseMap(SITE).nativeInvestigation() == ordinary.nativeInvestigation(), "Clearing housekeeping changed ordinary dispatch");
            rejectInactive(fitted.level().revision());
            System.setProperty(PRIOR_PROPERTY, "true");
            check(new HouseMap(SITE).nativeInvestigation() == before.nativeInvestigation(), "Clearing housekeeping changed roster dispatch");
            System.clearProperty(PRIOR_PROPERTY);
        }
        Files.write(out.resolve("linen-shelf-runtime.tsv"), rows);
        System.out.println("PINES " + before.level().revision() + " -> " + fitted.level().revision());
        System.out.println("COLLISION " + physics(before).sha256() + " -> " + physics(fitted).sha256());
        System.out.println("HOUSEKEEPING " + fittedSweeps.size() + " unchanged service sweeps, both shelf approaches and returns, standing/crouched overhang");
    }

    private static HouseMap loadFitted(Path packet, boolean packaged) throws Exception {
        String folder = packaged ? RESOURCE : "/";
        var signed = new LinkedHashMap<String, String>();
        for (String row : Files.readAllLines(packet.resolve("source-hashes.tsv"))) {
            var fields = row.split("\t", -1);
            check(fields.length == 2 && fields[1].matches("[0-9a-f]{64}") && signed.put(fields[0], fields[1]) == null,
                    "Invalid signature row " + row);
        }
        for (String name : List.of(STEM + ".glb", STEM + ".hcs2", "runtime-input.tsv", "door-schedule.tsv", "source-hashes.tsv")) {
            var bytes = Files.readAllBytes(packet.resolve(name));
            if (!name.equals("source-hashes.tsv")) check(digest(bytes).equals(signed.get(name)), "Wrong signed member " + name);
            var resource = PinesNativeLevel.class.getResource(folder + name);
            check(resource != null && (!packaged || resource.getProtocol().equals("jar")), "Missing loaded member " + name);
            try (var stream = resource.openStream()) {
                check(Arrays.equals(stream.readAllBytes(), bytes), "Loaded member differs from the signed packet " + name);
            }
        }
        HouseMap fitted;
        if (packaged) {
            System.setProperty(PROPERTY, "true");
            fitted = new HouseMap(SITE);
            check(HouseMap.forNetworkRevision(SITE, fitted.level().revision()).nativeInvestigation() == fitted.nativeInvestigation(),
                    "The housekeeping selector did not serve its own network revision");
            rejectInactive(ORDINARY_REVISION);
            rejectInactive(PRIOR_REVISION);
            System.setProperty(PRIOR_PROPERTY, "true");
            check(new HouseMap(SITE).nativeInvestigation() == fitted.nativeInvestigation(), "The predecessor took precedence over housekeeping");
            System.clearProperty(PRIOR_PROPERTY);
        } else {
            var source = SurveyedNativeLevel.load("wld-16", STEM, "pines", "domestic", folder);
            fitted = new HouseMap(SITE, source.level(), null, source.scene());
        }
        check(!fitted.level().revision().equals(PRIOR_REVISION) && physics(fitted).sha256().equals(signed.get(STEM + ".hcs2")),
                "The fitted map did not load its signed collision");
        return fitted;
    }

    private static void verifyAuthority(HouseMap before, HouseMap fitted, Path packet) throws Exception {
        String prior = new String(resourceBytes(PRIOR_RESOURCE + "runtime-input.tsv"), StandardCharsets.UTF_8);
        String candidate = Files.readString(packet.resolve("runtime-input.tsv"));
        check(prior.substring(prior.indexOf('\n')).equals(candidate.substring(candidate.indexOf('\n'))),
                "Housekeeping changed an existing runtime declaration");
        check(Arrays.equals(resourceBytes(PRIOR_RESOURCE + "door-schedule.tsv"), Files.readAllBytes(packet.resolve("door-schedule.tsv"))),
                "Housekeeping changed an existing fitted leaf");
        var a = before.level();
        var b = fitted.level();
        check(before.valid() && fitted.valid() && RitualSites.valid(before) && RitualSites.valid(fitted)
                        && a.rooms().equals(b.rooms()) && a.portals().equals(b.portals()) && a.sockets().equals(b.sockets())
                        && a.dock().equals(b.dock()) && a.sounds().equals(b.sounds()) && a.water().equals(b.water())
                        && before.van().placement().equals(fitted.van().placement())
                        && before.nativeInvestigation().spaces().equals(fitted.nativeInvestigation().spaces())
                        && before.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec).toList()
                        .equals(fitted.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec).toList()),
                "Housekeeping changed existing rooms, doors, services, rites, water or van");
        var washer = before.fixtures().nativeDevice("Eight Pines laundry washer 01");
        check(washer != null && washer.equals(fitted.fixtures().nativeDevice("Eight Pines laundry washer 01")),
                "The original working washer fixture changed");
    }

    private static void verifyShelfGeometry(HouseMap before, HouseMap fitted, List<String> rows) {
        var a = physics(before);
        var b = physics(fitted);
        check(a.componentCount() == b.componentCount() && a.triangleCount() == b.triangleCount(), "Changed the signed HCS shape count");
        var oldShelf = new ArrayList<AuthoredSitePhysics.Triangle>();
        var newShelf = new ArrayList<AuthoredSitePhysics.Triangle>();
        for (int i = 0; i < a.componentCount(); i++) check(a.componentName(i).equals(b.componentName(i)), "Changed inherited HCS component " + i);
        for (int i = 0; i < a.triangleCount(); i++) {
            var old = a.triangle(i);
            var now = b.triangle(i);
            if (a.componentName(old.component()).equals(SHELF)) {
                check(old.component() == now.component() && old.flags() == now.flags()
                                && sameEdge(old.a(), old.b(), now.a(), now.b()) && sameEdge(old.b(), old.c(), now.b(), now.c())
                                && sameEdge(old.c(), old.a(), now.c(), now.a()),
                        "The shelf changed source size, shape or physics flags at face " + i);
                oldShelf.add(old);
                newShelf.add(now);
            } else {
                check(old.equals(now), "Changed unrelated HCS face " + a.componentName(old.component()) + " at " + i);
            }
        }
        check(!oldShelf.isEmpty() && !newShelf.equals(oldShelf), "No moved linen shelf geometry");
        var priorModel = before.nativeInvestigation().model().triangles();
        var fittedModel = fitted.nativeInvestigation().model().triangles();
        check(priorModel.size() == fittedModel.size(), "Changed the signed GLB face count");
        int moved = 0;
        for (int i = 0; i < priorModel.size(); i++) {
            var old = priorModel.get(i);
            var now = fittedModel.get(i);
            check(GlbProps.materialName(old.material()).equals(GlbProps.materialName(now.material())), "Changed inherited render material " + i);
            if (old.a().equals(now.a()) && old.b().equals(now.b()) && old.c().equals(now.c())) continue;
            check(sameUv(old.a(), now.a()) && sameUv(old.b(), now.b()) && sameUv(old.c(), now.c())
                            && oldShelf.stream().anyMatch(face -> sameFace(face, old))
                            && newShelf.stream().anyMatch(face -> sameFace(face, now)),
                    "Changed an unrelated rendered face or moved shelf UVs " + i);
            moved++;
        }
        check(moved == newShelf.size(), "Visible and physical shelf face counts differ " + moved + "/" + newShelf.size());
        var wall = a.firstOpticalHit(new Vec(44.3, 1.25, 45.5), new Vec(44.3, 1.25, 46));
        check(wall != null && wall.component().contains("laundry") && Math.abs((45.5 + .5 * wall.fraction()) - 45.76) < .003,
                "Missing measured original masonry face behind the shelf " + wall);
        var bearing = newShelf.stream().flatMap(face -> java.util.stream.Stream.of(face.a(), face.b(), face.c()))
                .filter(point -> point.y() > 1.19 && point.y() < 1.34 && point.z() >= 45.759 && point.z() <= 45.765)
                .toList();
        check(bearing.stream().anyMatch(point -> point.x() < 44.15) && bearing.stream().anyMatch(point -> point.x() > 44.45),
                "Both low iron brackets must land on the measured original masonry");
        rows.add("fitted\tsigned shelf geometry\t" + moved + " rendered and collision faces\t-\t-\ttrue\t" + wall.component() + "\t-\t-");
    }

    private static boolean sameEdge(Vec a, Vec b, Vec c, Vec d) { return Math.abs(distance(a, b) - distance(c, d)) < .00002; }

    private static boolean sameUv(GlbProps.Vertex a, GlbProps.Vertex b) { return a.u() == b.u() && a.v() == b.v(); }

    private static boolean sameFace(AuthoredSitePhysics.Triangle hcs, GlbProps.Triangle render) {
        var a = List.of(hcs.a(), hcs.b(), hcs.c());
        var b = List.of(vertex(render.a()), vertex(render.b()), vertex(render.c()));
        for (int i = 0; i < 3; i++) {
            if (distance(a.get(0), b.get(i)) > .00001) continue;
            for (int direction : new int[]{1, 2}) {
                if (distance(a.get(1), b.get((i + direction) % 3)) <= .00001
                        && distance(a.get(2), b.get((i + 2 * direction) % 3)) <= .00001) return true;
            }
        }
        return false;
    }

    private static List<Sweep> verifyServiceRoutes(HouseMap map, String name, List<String> rows) {
        var results = new ArrayList<Sweep>();
        for (int leaf : SERVICE_DOORS) setDoor(map, leaf, true);
        for (var route : ROUTES) for (boolean crouch : POSTURES) for (boolean returning : new boolean[]{false, true}) {
            var path = new ArrayList<>(route.points());
            if (returning) Collections.reverse(path);
            int from = returning ? route.to() : route.from(), to = returning ? route.from() : route.to();
            for (boolean open : route.leaf() == 0 ? new boolean[]{true} : new boolean[]{true, false}) {
                if (route.leaf() != 0) setDoor(map, route.leaf(), open);
                var trace = sweep(map, path, crouch, from);
                check(trace.complete() == open && trace.owners().equals(open && from != to ? List.of(from, to) : List.of(from)),
                        name + " " + route.name() + " open=" + open + " crouch=" + crouch + " return=" + returning + " " + trace);
                control(rows, name, route.name(), open ? "open" : "closed", crouch, returning, trace);
                results.add(trace);
            }
            if (route.leaf() != 0) setDoor(map, route.leaf(), true);
        }
        for (int leaf : SERVICE_DOORS) setDoor(map, leaf, false);
        check(results.size() == 32, "Expected 32 service sweeps");
        return results;
    }

    private static void verifyWorkingApproach(HouseMap before, HouseMap fitted, List<String> rows) {
        for (boolean crouch : POSTURES) {
            var forward = List.of(FOLDING, SHELF_WORK);
            var blocked = sweep(before, forward, crouch, LAUNDRY);
            check(!blocked.complete(), "Original floor shelf did not reproduce its working obstruction " + blocked);
            control(rows, "before", "linen shelf working approach", "shelf", crouch, false, blocked);
            for (boolean returning : new boolean[]{false, true}) {
                var arrived = sweep(fitted, returning ? List.of(SHELF_WORK, FOLDING) : forward, crouch, LAUNDRY);
                check(arrived.complete() && arrived.owners().equals(List.of(LAUNDRY)), "Unusable shelf working approach " + arrived);
                control(rows, "fitted", "linen shelf working approach", "shelf", crouch, returning, arrived);
            }
            var under = sweep(fitted, List.of(SHELF_WORK, UNDER_SHELF), crouch, LAUNDRY);
            check(under.complete() == crouch && under.owners().equals(List.of(LAUNDRY)), "Wrong access below the shelf " + under);
            if (!crouch) check(physics(fitted).diagnosticBodyBlockers(under.rejected(), HunterPosture.STANDING_HEIGHT, RADIUS).contains(SHELF),
                    "Standing stops at something other than the shelf");
            control(rows, "fitted", "linen shelf overhang", "shelf", crouch, false, under);
        }
        double y = supported(fitted, UNDER_SHELF, LAUNDRY, true).y();
        check(!HunterPosture.fits(fitted, new Vec(UNDER_SHELF.x(), y, UNDER_SHELF.z()), false),
                "Standing capsule fits at the tucked shelf sample");
    }

    private static Sweep sweep(HouseMap map, List<Vec> path, boolean crouch, int owner) {
        var feet = supported(map, path.get(0), owner, crouch);
        var owners = new LinkedHashSet<>(List.of(owner));
        for (var target : path.subList(1, path.size())) {
            var from = feet;
            double dx = target.x() - from.x(), dz = target.z() - from.z();
            int steps = (int)Math.ceil(Math.hypot(dx, dz) / STEP);
            for (int i = 1; i <= steps; i++) {
                double x = from.x() + dx * i / steps, z = from.z() + dz * i / steps;
                var next = map.resolveMove(feet, x, z, HunterPosture.height(crouch));
                if (next == null) return new Sweep(feet, new Vec(x, feet.y(), z), List.copyOf(owners));
                feet = next;
                owners.add(map.roomAt(feet.x(), feet.y(), feet.z()));
            }
        }
        return new Sweep(feet, null, List.copyOf(owners));
    }

    private static boolean sameSweep(Sweep a, Sweep b) {
        return a.complete() == b.complete() && a.owners().equals(b.owners()) && distance(a.end(), b.end()) < .001
                && (a.complete() || distance(a.rejected(), b.rejected()) < .001);
    }

    private static void capture(HouseMap map, Path path, View view) throws Exception {
        var feet = supported(map, view.feet(), LAUNDRY, view.crouch());
        var renderer = new SceneRenderer();
        renderer.setRenderSize(880, 580);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.x = feet.x();
        renderer.z = feet.z();
        renderer.eyeHeight = feet.y() + HunterPosture.eye(view.crouch());
        renderer.yaw = Math.atan2(view.target().x() - feet.x(), view.target().z() - feet.z());
        renderer.pitch = Math.atan2(view.target().y() - renderer.eyeHeight,
                Math.hypot(view.target().x() - feet.x(), view.target().z() - feet.z()));
        renderer.environmentLight = 1.45;
        renderer.weatherModule().setTimeOfDay(.52);
        renderer.lamp = true;
        renderer.lampIntensity = .70;
        renderer.drawNetwork(map, List.of(), -1, 0);
        check(ImageIO.write(renderer.image(), "png", path.toFile()), "Could not render " + path);
    }

    private static Vec supported(HouseMap map, Vec point, int owner, boolean crouch) {
        var floor = physics(map).support(point.x(), point.z(), point.y(), .25);
        check(floor != null && map.roomAt(point.x(), floor.y(), point.z()) == owner, "No signed ground in room " + owner + " at " + point);
        var feet = new Vec(point.x(), floor.y(), point.z());
        check(HunterPosture.fits(map, feet, crouch), "No supported posture at " + feet + " crouch=" + crouch);
        return feet;
    }

    private static void control(List<String> rows, String name, String test, String state, boolean crouch, boolean returning, Sweep trace) {
        rows.add(String.format(Locale.ROOT, "%s\t%s\t%s\t%b\t%b\t%b\t%s\t%s\t%s",
                name, test, state, crouch, returning, trace.complete(), trace.end(), trace.owners(), trace.rejected()));
    }

    private static void setDoor(HouseMap map, int id, boolean open) {
        if (map.doorOpen(id) != open) map.toggleDoor(id, System.nanoTime() - 1_000_000_000L);
    }

    private static void rejectInactive(String revision) {
        try {
            HouseMap.forNetworkRevision(SITE, revision);
            throw new AssertionError("Accepted inactive Eight Pines revision " + revision);
        } catch (IllegalArgumentException rejected) {
            check("incompatible level revision".equals(rejected.getMessage()), "Unexpected revision error " + rejected);
        }
    }

    private static byte[] resourceBytes(String resource) throws Exception {
        try (var stream = PinesNativeLevel.class.getResourceAsStream(resource)) {
            check(stream != null, "Missing signed member " + resource);
            return stream.readAllBytes();
        }
    }

    private static String digest(byte[] bytes) throws Exception { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }

    private static Vec at(double x, double z) { return new Vec(x, 0, z); }

    private static Vec vertex(GlbProps.Vertex point) { return new Vec(point.x(), point.y(), point.z()); }

    private static double distance(Vec a, Vec b) { return Math.hypot(Math.hypot(a.x() - b.x(), a.z() - b.z()), a.y() - b.y()); }

    private static AuthoredSitePhysics physics(HouseMap map) { return map.nativeInvestigation().physics(); }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
