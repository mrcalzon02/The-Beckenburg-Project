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
import java.util.Locale;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

/** Reviews the manager's fitted bath against the signed Eight Pines Housekeeping map. */
final class EightPinesManagerBathReview {
    private static final HouseMap.Site SITE = HouseMap.Site.PINES;
    private static final String PROPERTY = "beckenburg.review.eightPinesManagerBath";
    private static final String RESOURCE = "/org/beckenburg/sites/wld-16/manager-bath/";
    private static final String STEM = "motor-lodge-manager-bath";
    private static final String PRIOR_PROPERTY = "beckenburg.review.eightPinesHousekeeping";
    private static final String PRIOR_RESOURCE = "/org/beckenburg/sites/wld-16/housekeeping/";
    private static final String PRIOR_STEM = "motor-lodge-housekeeping";
    private static final String PRIOR_REVISION = "ef9e9dc44766041612ffa3132ca8dd4b7764e993cda1fc970d4ed40c7ff7da15-4af0fa6190ab895b";
    private static final String PRIOR_COLLISION = "8ec9284eea119a37be1f4e81de626c40daab596abaf6cac5be7c0a72618c6059";
    private static final String PRIOR_RENDER = "f9362dd7277dd9432afae0dc2b63b9394d11b4bcc908621d1973bf340d437d23";
    private static final String ORDINARY_REVISION = "c313cf0ddfbe4e359d3396af7a7aaf9311b5df2af8daddc292bb7b70f3bf1c34-9397893568f4d284";
    private static final String ORDINARY_COLLISION = "9c4d25697726ff83993f03371caa10c37fa3fc712ab86c03d3a572b455c3893a";
    private static final String PREFIX = "Eight Pines manager bath ";
    private static final String BATH_SPACE = "manager-bath", BATH_LIGHT = "pines-manager-bath-light";
    private static final int MANAGER = 9, OFFICE_LEAF = 1402, BATH_LEAF = 1422;
    private static final boolean[] BOTH = {false, true};
    private static final Vec BEDROOM = at(9.50, 45), ENTRY = at(9.50, 41.07), BATH = at(10.53, 41.07), AISLE = at(10.60, 41.42);

    private record Route(String name, List<Vec> points) {}
    private record Sweep(Vec end, Vec blocked, List<Integer> owners, List<String> spaces) {
        boolean complete() { return blocked == null; }
    }
    private record View(String name, Vec feet, Vec target, boolean crouch) {}

    public static void main(String[] args) throws Exception {
        check(args.length == 3 && List.of("--isolated", "--packaged").contains(args[1]),
                "EightPinesManagerBathReview <output> --isolated|--packaged <signed-packet>");
        Path out = Files.createDirectories(Path.of(args[0]));
        Path packet = Path.of(args[2]);
        boolean packaged = args[1].equals("--packaged");
        System.getProperties().stringPropertyNames().stream().filter(key -> key.startsWith("beckenburg.review.eightPines"))
                .forEach(System::clearProperty);
        var ordinary = new HouseMap(SITE);
        check(ordinary.level().revision().equals(ORDINARY_REVISION) && physics(ordinary).sha256().equals(ORDINARY_COLLISION),
                "Ordinary Eight Pines must still load signed Town Road");
        System.setProperty(PRIOR_PROPERTY, "true");
        var prior = new HouseMap(SITE);
        check(prior.level().revision().equals(PRIOR_REVISION) && physics(prior).sha256().equals(PRIOR_COLLISION)
                        && HouseMap.forNetworkRevision(SITE, PRIOR_REVISION).nativeInvestigation() == prior.nativeInvestigation(),
                "Expected the signed Housekeeping reference");
        System.clearProperty(PRIOR_PROPERTY);
        var fitted = loadFitted(packet, packaged);
        var rows = new ArrayList<>(List.of("control\tdoor_state\tcrouched\treversed\tcompleted\tlast_supported\tblocked\towners\tspaces"));
        checkAuthority(prior, fitted, packet, rows);
        verifyInheritedRoutes(prior, fitted, rows);
        verifyBathRoutes(fitted, rows);
        verifyPrivacy(prior, fitted, rows);
        verifyPower(prior, fitted, rows);
        captureViews(prior, fitted, out);
        if (packaged) {
            System.setProperty(PRIOR_PROPERTY, "true");
            check(new HouseMap(SITE).nativeInvestigation() == fitted.nativeInvestigation(), "Housekeeping took precedence over manager bath");
            System.clearProperty(PROPERTY);
            check(new HouseMap(SITE).nativeInvestigation() == prior.nativeInvestigation(), "Clearing manager bath changed Housekeeping");
            rejectInactive(fitted.level().revision());
            System.clearProperty(PRIOR_PROPERTY);
            check(HouseMap.forNetworkRevision(SITE, ORDINARY_REVISION).nativeInvestigation() == ordinary.nativeInvestigation(),
                    "Named manager bath displaced ordinary network dispatch");
        }
        Files.write(out.resolve("manager-bath-runtime.tsv"), rows);
        System.out.println("MANAGER BATH " + prior.level().revision() + " -> " + fitted.level().revision());
        System.out.println("COLLISION " + physics(prior).sha256() + " -> " + physics(fitted).sha256());
        System.out.println("PASS inherited manager routes, private operable bath, supported sanitary fixtures and EP-09");
    }

    private static HouseMap loadFitted(Path packet, boolean packaged) throws Exception {
        var signatures = new LinkedHashMap<String, String>();
        for (String line : Files.readAllLines(packet.resolve("source-hashes.tsv"))) {
            var fields = line.split("\t", -1);
            check(fields.length == 2 && fields[1].matches("[0-9a-f]{64}") && signatures.put(fields[0], fields[1]) == null,
                    "Invalid manager bath signature " + line);
        }
        var folder = packaged ? RESOURCE : "/";
        var members = List.of(STEM + ".glb", STEM + ".hcs2", "runtime-input.tsv", "door-schedule.tsv");
        check(signatures.keySet().equals(new java.util.HashSet<>(members)), "Incomplete signed manager bath packet");
        for (String name : List.of(STEM + ".glb", STEM + ".hcs2", "runtime-input.tsv", "door-schedule.tsv", "source-hashes.tsv")) {
            var bytes = Files.readAllBytes(packet.resolve(name));
            var resource = PinesNativeLevel.class.getResource(folder + name);
            check(resource != null && (!packaged || resource.getProtocol().equals("jar")), "Missing production member " + name);
            check(Arrays.equals(bytes, resourceBytes(folder + name)), "Loaded member differs from signed packet " + name);
            check(name.equals("source-hashes.tsv") || digest(bytes).equals(signatures.get(name)), "Invalid hash for " + name);
        }
        HouseMap map;
        if (packaged) {
            System.setProperty(PROPERTY, "true");
            map = new HouseMap(SITE);
            check(HouseMap.forNetworkRevision(SITE, map.level().revision()).nativeInvestigation() == map.nativeInvestigation(),
                    "Manager bath does not serve its named network revision");
            rejectInactive(ORDINARY_REVISION);
            rejectInactive(PRIOR_REVISION);
        } else {
            var nativeLevel = SurveyedNativeLevel.load("wld-16", STEM, "pines", "domestic", folder);
            map = new HouseMap(SITE, nativeLevel.level(), null, nativeLevel.scene());
        }
        check(physics(map).sha256().equals(signatures.get(STEM + ".hcs2")), "Missing signed manager bath collision");
        return map;
    }

    private static void checkAuthority(HouseMap prior, HouseMap fitted, Path packet, List<String> rows) throws Exception {
        var a = prior.level();
        var b = fitted.level();
        var nativeA = prior.nativeInvestigation();
        var nativeB = fitted.nativeInvestigation();
        check(prior.valid() && fitted.valid() && RitualSites.valid(prior) && RitualSites.valid(fitted)
                        && a.rooms().equals(b.rooms()) && a.dock().equals(b.dock()) && a.sounds().equals(b.sounds())
                        && a.water().equals(b.water()) && prior.van().placement().equals(fitted.van().placement()),
                "Manager bath changed room identities, cases, rites, sound, water or staging");
        check(b.portals().stream().filter(portal -> portal.id() != BATH_LEAF).toList().equals(a.portals())
                        && b.portals().size() == a.portals().size() + 1
                        && nativeB.doors().stream().filter(door -> door.spec().portal().id() != BATH_LEAF).map(NativeInvestigationDoor::spec).toList()
                        .equals(nativeA.doors().stream().map(NativeInvestigationDoor::spec).toList()), "An inherited leaf changed");
        check(b.sockets().stream().filter(socket -> !socket.id().equals(BATH_LIGHT)).toList().equals(a.sockets())
                        && b.sockets().size() == a.sockets().size() + 1, "An inherited service changed");
        var child = nativeB.spaces().stream().filter(space -> space.id().equals(BATH_SPACE)).findFirst().orElseThrow();
        check(nativeB.spaces().stream().filter(space -> !space.id().equals(BATH_SPACE)).toList().equals(nativeA.spaces())
                        && nativeB.spaces().size() == nativeA.spaces().size() + 1 && child.owner() == MANAGER
                        && child.accessible() && !child.outside() && child.x0() == 10.04 && child.x1() == 12.754
                        && child.z0() == 40.246 && child.z1() == 41.72,
                "Expected one accessible child within manager owner 9");
        var door = nativeB.doors().stream().filter(leaf -> leaf.spec().portal().id() == BATH_LEAF).findFirst().orElseThrow();
        var portal = door.spec().portal();
        check(portal.a() == MANAGER && portal.b() == MANAGER && !portal.alongX() && portal.x() == 9.98 && portal.z() == 41.07
                        && portal.width() == .88 && portal.door() && !fitted.doorOpen(BATH_LEAF)
                        && List.of(door.spec().roomA(), door.spec().roomB()).containsAll(List.of("manager", BATH_SPACE)),
                "Manager bath leaf identity, hinge plane or default state changed");
        var priorHcs = resourceBytes(PRIOR_RESOURCE + PRIOR_STEM + ".hcs2");
        var currentHcs = Files.readAllBytes(packet.resolve(STEM + ".hcs2"));
        check(currentHcs.length > priorHcs.length && Arrays.equals(priorHcs, 12, priorHcs.length, currentHcs, 12, priorHcs.length),
                "Manager bath changed inherited native HCS records");
        var priorGlb = resourceBytes(PRIOR_RESOURCE + PRIOR_STEM + ".glb");
        var currentGlb = Files.readAllBytes(packet.resolve(STEM + ".glb"));
        check(digest(priorGlb).equals(PRIOR_RENDER), "Incorrect predecessor GLB");
        var priorFaces = nativeA.model().triangles();
        var newFaces = nativeB.model().triangles();
        check(newFaces.size() > priorFaces.size(), "Missing signed rendered bathroom");
        // The GLB writer compacts unused buffer views. Compare the decoded predecessor surfaces.
        for (int i = 0; i < priorFaces.size(); i++) {
            var oldFace = priorFaces.get(i);
            var newFace = newFaces.get(i);
            check(oldFace.a().equals(newFace.a()) && oldFace.b().equals(newFace.b()) && oldFace.c().equals(newFace.c())
                            && GlbProps.materialName(oldFace.material()).equals(GlbProps.materialName(newFace.material())),
                    "An inherited render face moved or changed material at index " + i);
        }
        rows.add("authority\towner 9 and leaf 1422\t-\t-\ttrue\t" + child + "\t-\t" + physics(fitted).sha256() + "\t" + digest(currentGlb));
    }

    private static void verifyInheritedRoutes(HouseMap prior, HouseMap fitted, List<String> rows) {
        var cupboard = prior.level().socket("hide", MANAGER);
        check(LevelClosets.cupboard(cupboard) && cupboard.id().equals("pines-manager-cupboard"), "Missing signed manager cupboard");
        var outward = LevelClosets.world(cupboard, 0, 0, 1.10);
        var inside = LevelClosets.world(cupboard, 0, 0, 0);
        var routes = List.of(new Route("office to manager", List.of(at(15.5, 45), BEDROOM)),
                new Route("bed working side", List.of(BEDROOM, at(9.30, 42.86))),
                new Route("cupboard approach and interior", List.of(BEDROOM, at(9.50, 48), outward, inside)),
                new Route("linen press", List.of(BEDROOM, at(11.65, 47.95))),
                new Route("manager switch", List.of(BEDROOM, at(7.25, 43.65), at(6.64, 43.65), at(6.64, 43.04))));
        for (var route : routes) for (boolean officeOpen : BOTH) for (boolean bathOpen : BOTH) {
            prior.applyDoorSnapshot(officeOpen ? "1402" : "");
            fitted.applyDoorSnapshot(officeOpen ? (bathOpen ? "1402,1422" : "1402") : (bathOpen ? "1422" : ""));
            for (boolean crouch : BOTH) for (boolean reverse : BOTH) {
                var before = walk(prior, route, crouch, reverse);
                var after = walk(fitted, route, crouch, reverse);
                boolean expected = officeOpen || !route.name().equals("office to manager");
                check(after.equals(before) && after.complete() == expected,
                        "Changed inherited manager route " + route.name() + " from " + before + " to " + after);
                add(rows, route.name(), "office=" + officeOpen + ",bath=" + bathOpen, crouch, reverse, after);
            }
        }
        fitted.applyDoorSnapshot("");
        prior.applyDoorSnapshot("");
    }

    private static void verifyBathRoutes(HouseMap map, List<String> rows) {
        var routes = List.of(new Route("bath threshold", List.of(ENTRY, BATH)),
                new Route("bath from bedroom", List.of(BEDROOM, at(9.50, 42.1), ENTRY, BATH)));
        for (boolean open : BOTH) {
            if (open) map.toggleDoor(BATH_LEAF);
            check(map.doorOpen(BATH_LEAF) == open, "Bath leaf action rejected");
            for (var route : routes) for (boolean crouch : BOTH) for (boolean reverse : BOTH) {
                var sweep = walk(map, route, crouch, reverse);
                var spaces = reverse ? List.of(BATH_SPACE, "manager") : List.of("manager", BATH_SPACE);
                check(sweep.complete() == open && sweep.owners().equals(List.of(MANAGER))
                                && sweep.spaces().equals(open ? spaces : spaces.subList(0, 1)),
                        "Wrong native leaf clearance or child transition " + route.name() + " " + sweep);
                if (!open) check(Math.abs(sweep.blocked().x() - 9.98) < .40, "Unrelated obstruction stopped bath crossing " + sweep);
                add(rows, route.name(), "bath=" + open, crouch, reverse, sweep);
            }
        }
        var fixtures = List.of(new Route("basin", List.of(BATH, at(10.54, 41.09))),
                new Route("toilet", List.of(BATH, AISLE, at(11.24, 41.42))),
                new Route("shower", List.of(BATH, AISLE, at(11.24, 41.42), at(11.68, 41.42), at(12.26, 41.18))));
        for (var fixture : fixtures) {
            verifyBearing(map, fixture.name());
            for (boolean crouch : BOTH) for (boolean reverse : BOTH) {
                var sweep = walk(map, fixture, crouch, reverse);
                check(sweep.complete() && sweep.spaces().equals(List.of(BATH_SPACE)) && sweep.owners().equals(List.of(MANAGER)),
                        "Missing continuous working route to " + fixture.name() + " " + sweep);
                double expectedY = fixture.name().equals("shower") && !reverse ? .00619 : .004;
                check(Math.abs(sweep.end().y() - expectedY) < .001, "Wrong signed support elevation " + fixture.name() + " " + sweep);
                add(rows, fixture.name(), "bath=true", crouch, reverse, sweep);
            }
        }
        map.toggleDoor(BATH_LEAF);
    }

    private static void verifyBearing(HouseMap map, String fixture) {
        var physics = physics(map);
        String name = PREFIX + fixture;
        int component = -1;
        for (int i = 0; i < physics.componentCount(); i++) if (physics.componentName(i).equals(name)) component = i;
        check(component >= 0, "Missing fixture collision " + name);
        boolean bearing = false, solid = false;
        for (int i = 0; i < physics.triangleCount(); i++) {
            var face = physics.triangle(i);
            if (face.component() != component) continue;
            solid |= (face.flags() & AuthoredSitePhysics.BODY) != 0;
            for (var point : List.of(face.a(), face.b(), face.c())) {
                if (Math.abs(point.y()) > .02) continue;
                var support = physics.support(point.x(), point.z(), 0, .08);
                bearing |= support != null && Math.abs(support.y() - point.y()) <= .02;
            }
        }
        check(solid && bearing, "Missing grounded solid fixture " + name);
    }

    private static void verifyPrivacy(HouseMap prior, HouseMap fitted, List<String> rows) {
        for (boolean open : BOTH) {
            if (open) fitted.toggleDoor(BATH_LEAF);
            for (boolean crouch : BOTH) {
                double eye = HunterPosture.eye(crouch);
                var from = new Vec(ENTRY.x(), eye, ENTRY.z());
                var to = new Vec(BATH.x(), eye, BATH.z());
                check(clear(fitted, from, to) == open && clear(prior, from, to), "Sight across fitted threshold did not follow the leaf");
                double wallZ = 41.80;
                from = new Vec(11.60, eye, 42.42);
                to = new Vec(11.60, eye, 41.39);
                var hit = physics(fitted).firstOpticalHit(from, to);
                check(hit != null && hit.component().equals(PREFIX + "south partition") && !clear(fitted, from, to) && clear(prior, from, to)
                                && physics(fitted).diagnosticBodyBlockers(at(11.60, wallZ), HunterPosture.height(crouch), .22).contains(hit.component()),
                        "Bath privacy needs the fitted physical partition at both eye heights " + hit);
                rows.add("privacy\tbath=" + open + "\t" + crouch + "\t-\ttrue\t" + hit.component() + "\t-\t[9]\t[manager, manager-bath]");
            }
        }
        fitted.toggleDoor(BATH_LEAF);
    }

    private static void verifyPower(HouseMap prior, HouseMap fitted, List<String> rows) {
        var circuit = new RoomLighting();
        var plate = fitted.level().socket("switch", MANAGER);
        var main = fitted.level().socket("light", MANAGER);
        var lamp = fitted.level().sockets().stream().filter(socket -> socket.id().equals(BATH_LIGHT)).findFirst().orElseThrow();
        check(plate.id().equals("pines-manager-switch") && plate.style().equals("EP-09")
                        && plate.equals(prior.level().socket("switch", MANAGER)) && main.id().equals("pines-manager-light")
                        && lamp.type().equals("light") && lamp.room() == MANAGER && lamp.x() == 11.48 && lamp.y() == 2.35 && lamp.z() == 40.424,
                "Manager bath lamp must stay on the signed EP-09 branch");
        for (boolean crouch : BOTH) {
            Vec feet = supported(fitted, at(6.64, 43.04), crouch);
            check(circuit.aimed(fitted, feet.x(), feet.y(), feet.z(), Math.atan2(plate.x()-feet.x(), plate.z()-feet.z())) == MANAGER,
                    "Manager switch blocked by the bath addition");
        }
        var lighting = new FixtureLighting(fitted);
        check(lighting.sources().stream().anyMatch(source -> source.room() == MANAGER && Math.abs(source.x() - lamp.x()) < .12
                        && Math.abs(source.y() - lamp.y()) < .12 && Math.abs(source.z() - lamp.z()) < .12),
                "No real light source at the signed manager bath fitting");
        lighting.frame(circuit, 0);
        double wetLit = lampEnergy(lighting, lamp), dryLit = lampEnergy(lighting, main);
        check(!circuit.toggle(MANAGER) && circuit.supplied(), "EP-09 touched the main supply");
        for (int owner = 0; owner < HouseMap.INDOOR_ROOMS; owner++) if (owner != MANAGER) {
            check(circuit.on(owner), "Manager switch changed room " + owner);
        }
        lighting.frame(circuit, 1);
        double wetDark = lampEnergy(lighting, lamp), dryDark = lampEnergy(lighting, main);
        check(wetLit > wetDark && dryLit > dryDark && circuit.toggle(MANAGER), "Both manager lights must follow EP-09");
        circuit.setBreaker(false);
        lighting.frame(circuit, 2);
        check(!circuit.supplied() && wetLit > lampEnergy(lighting, lamp) && dryLit > lampEnergy(lighting, main), "EP-09 bypassed the breaker");
        rows.add(String.format(Locale.ROOT, "EP-09\tbath and bedroom\t-\t-\ttrue\t%.6f -> %.6f\t%.6f -> %.6f\t[9]\t%s",
                wetLit, wetDark, dryLit, dryDark, lamp.id()));
    }

    private static double lampEnergy(FixtureLighting lighting, LevelDefinition.Socket lamp) {
        return lighting.sample(MANAGER, lamp.x(), lamp.y() - .55, lamp.z()).energy();
    }

    private static void captureViews(HouseMap prior, HouseMap fitted, Path out) throws Exception {
        var bedroom = new View("manager-bedroom", at(8.69, 44.53), new Vec(9.85, 1.13, 41.50), false);
        capture(prior, out.resolve(bedroom.name() + "-before.png"), bedroom);
        capture(fitted, out.resolve(bedroom.name() + "-after.png"), bedroom);
        fitted.toggleDoor(BATH_LEAF);
        for (var view : List.of(new View("manager-bath-entry", at(9.33, 41.08), new Vec(11.12, 1.10, 41.02), false),
                new View("manager-toilet-mount", at(11.92, 41.32), new Vec(11.30, .51, 40.81), false),
                new View("manager-shower", at(10.87, 41.39), new Vec(12.35, 1.12, 41.05), false))) {
            capture(fitted, out.resolve(view.name() + ".png"), view);
        }
        fitted.toggleDoor(BATH_LEAF);
    }

    private static void capture(HouseMap map, Path path, View view) throws Exception {
        var feet = supported(map, view.feet(), view.crouch());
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
        renderer.lampIntensity = .85;
        renderer.drawNetwork(map, List.of(), -1, MANAGER);
        check(ImageIO.write(renderer.image(), "png", path.toFile()), "Could not write " + path);
    }

    private static Sweep walk(HouseMap map, Route route, boolean crouch, boolean reverse) {
        var points = new ArrayList<>(route.points());
        if (reverse) Collections.reverse(points);
        Vec last = supported(map, points.get(0), crouch);
        var owners = new ArrayList<Integer>();
        var spaces = new ArrayList<String>();
        record(map, last, owners, spaces);
        double height = HunterPosture.height(crouch);
        for (var target : points.subList(1, points.size())) {
            Vec start = last;
            int steps = Math.max(1, (int) Math.ceil(Math.hypot(target.x() - start.x(), target.z() - start.z()) / .045));
            for (int n = 1; n <= steps; n++) {
                double fraction = (double) n / steps;
                double x = start.x() + fraction * (target.x() - start.x()), z = start.z() + fraction * (target.z() - start.z());
                var next = map.resolveMove(last, x, z, height);
                if (next == null) return new Sweep(last, new Vec(x, last.y(), z), owners, spaces);
                last = next;
                record(map, last, owners, spaces);
            }
        }
        return new Sweep(last, null, owners, spaces);
    }

    private static void record(HouseMap map, Vec feet, List<Integer> owners, List<String> spaces) {
        int room = map.roomAt(feet.x(), feet.y(), feet.z());
        var space = map.nativeInvestigation().spaceAt(feet.x(), feet.y(), feet.z());
        if (owners.isEmpty() || owners.get(owners.size() - 1) != room) owners.add(room);
        String name = space == null ? "" : space.id();
        if (spaces.isEmpty() || !spaces.get(spaces.size() - 1).equals(name)) spaces.add(name);
    }

    private static Vec supported(HouseMap map, Vec point, boolean crouch) {
        Double y = map.supportNear(point.x(), point.z(), point.y());
        check(y != null && map.traversable(point.x(), y, point.z(), HunterPosture.height(crouch)), "No supported position " + point);
        return new Vec(point.x(), y, point.z());
    }

    private static void add(List<String> rows, String name, String state, boolean crouch, boolean reverse, Sweep sweep) {
        rows.add(String.join("\t", name, state, "" + crouch, "" + reverse, "" + sweep.complete(),
                "" + sweep.end(), "" + sweep.blocked(), "" + sweep.owners(), "" + sweep.spaces()));
    }

    private static Vec at(double x, double z) { return new Vec(x, 0, z); }

    private static boolean clear(HouseMap map, Vec from, Vec to) {
        return map.clearLineOfSight(from.x(), from.y(), from.z(), to.x(), to.y(), to.z());
    }

    private static AuthoredSitePhysics physics(HouseMap map) { return map.nativeInvestigation().physics(); }

    private static byte[] resourceBytes(String name) throws Exception {
        try (var stream = PinesNativeLevel.class.getResourceAsStream(name)) {
            check(stream != null, "Missing runtime resource " + name);
            return stream.readAllBytes();
        }
    }

    private static String digest(byte[] contents) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contents));
    }

    private static void rejectInactive(String revision) {
        try {
            HouseMap.forNetworkRevision(SITE, revision);
            throw new AssertionError("Inactive map revision accepted " + revision);
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().equals("incompatible level revision"), "Wrong network rejection " + expected);
        }
    }

    private static void check(boolean accepted, String message) {
        if (!accepted) throw new AssertionError(message);
    }
}
