package org.beckenburg;

import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

/** Reviews the fitted sanitary compartments inside the signed Eight Pines guest rooms. */
final class EightPinesGuestBathReview {
    private static final HouseMap.Site SITE = HouseMap.Site.PINES;
    private static final String TOWN = "/org/beckenburg/sites/wld-16/town-road/";
    private static final String TOWN_REVISION = "c313cf0ddfbe4e359d3396af7a7aaf9311b5df2af8daddc292bb7b70f3bf1c34-9397893568f4d284";
    private static final String TOWN_COLLISION = "9c4d25697726ff83993f03371caa10c37fa3fc712ab86c03d3a572b455c3893a";
    private static final String PAIR_REVISION = "7034e18ed8e4c70d2a0e3e862cd69141f940a5cbc8c582da9eec97ab23f541b5-41cc8ec15a806d5b";
    private static final String PAIR_COLLISION = "688df1d546c640b673008d8f2181eaee4c92cf8fcfc184ebe78456cceef004e7";
    private static final BathPacket PAIR = new BathPacket("motor-lodge-guest-bath", "beckenburg.review.eightPinesGuestBath",
            "/org/beckenburg/sites/wld-16/guest-bath/", List.of(new Bath(2, 1414), new Bath(6, 1415)));
    private static final BathPacket ALL = new BathPacket("motor-lodge-guest-bath-roster", "beckenburg.review.eightPinesGuestBathRoster",
            "/org/beckenburg/sites/wld-16/guest-bath-roster/", List.of(new Bath(1, 1416), new Bath(3, 1417), new Bath(4, 1418),
            new Bath(5, 1419), new Bath(7, 1420), new Bath(8, 1421)));
    private static final double STEP = .045;
    private static final double RADIUS = .22;
    private static final boolean[] POSTURES = {false, true};

    private record Route(String id, int leaf, int from, int to) {}
    private record BathPacket(String stem, String property, String resource, List<Bath> added) {}
    private record Bath(int guest, int leaf) {
        int owner() { return guest < 5 ? guest - 1 : guest; }
        String bedroom() { return "room" + guest; }
        String space() { return bedroom() + "-bath"; }
        String component() { return "Eight Pines " + bedroom() + " bath"; }
        double reflect(double x) { return guest < 5 ? x : 52 - x; }
        double shiftZ(double z) { return z + ((guest - 1) % 4 - 1) * 5; }
        Vec point(double x, double y, double z) { return new Vec(reflect(x), y, shiftZ(z)); }
    }
    private record Sweep(Vec end, Vec rejected, List<Integer> owners, List<String> spaces) {
        boolean complete() { return rejected == null; }
    }
    private record View(String name, int room, double x, double z, Vec target, boolean crouch) {}
    private record VertexKey(int x, int y, int z) {}

    private static final List<Route> ROUTES = List.of(
            new Route("route-05", 1402, 4, 9),
            new Route("route-11", 1403, 10, 11),
            new Route("route-12", 1405, 11, 12),
            new Route("route-15", 1406, 12, 0),
            new Route("route-16", 1407, 12, 1),
            new Route("route-17", 1408, 12, 2),
            new Route("route-18", 1409, 12, 3),
            new Route("route-19", 1410, 12, 5),
            new Route("route-20", 1411, 12, 6),
            new Route("route-21", 1412, 12, 7),
            new Route("route-22", 1413, 12, 8));
    public static void main(String[] args) throws Exception {
        if (!(args.length == 2 && args[1].equals("--baseline"))
                && !(args.length == 3 && List.of("--isolated", "--packaged", "--all-baths-isolated", "--all-baths").contains(args[1]))) {
            throw new IllegalArgumentException("EightPinesGuestBathReview <output> --baseline or "
                    + "--isolated|--packaged|--all-baths-isolated|--all-baths <signed-packet>");
        }
        var out = Files.createDirectories(Path.of(args[0]));
        boolean baseline = args[1].equals("--baseline");
        boolean all = args[1].startsWith("--all-baths");
        boolean packaged = args[1].equals("--packaged") || args[1].equals("--all-baths");
        BathPacket selection = all ? ALL : PAIR;
        var bathrooms = new ArrayList<>(PAIR.added());
        if (all) bathrooms.addAll(ALL.added());
        bathrooms.sort(Comparator.comparingInt(Bath::guest));
        System.getProperties().stringPropertyNames().stream().filter(key -> key.startsWith("beckenburg.review.eightPines"))
                .forEach(System::clearProperty);

        var ordinary = new HouseMap(SITE);
        System.setProperty(PinesNativeLevel.TOWN_ROAD_PROPERTY, "true");
        var parent = new HouseMap(SITE);
        check(parent.level().revision().equals(TOWN_REVISION) && physics(parent).sha256().equals(TOWN_COLLISION)
                        && SiteCatalog.playable(SITE) && HouseMap.forNetworkRevision(SITE, TOWN_REVISION).nativeInvestigation() == parent.nativeInvestigation(),
                "The historical guest bath reference must serve exact signed Town Road");
        System.clearProperty(PinesNativeLevel.TOWN_ROAD_PROPERTY);
        var oldLayout = resourceText(TOWN + "runtime-input.tsv");
        var checks = new ArrayList<>(List.of("map\troute\tdoor_open\tcrouch\treturn\tcomplete\tx\ty\tz\towners\tfirst_blocked_target"));
        var parentSweeps = inheritedSweeps(parent, oldLayout, "ordinary", checks);
        var controls = new ArrayList<>(List.of("map\tcontrol\tname\tsetting\tcrouch\tresult"));
        verifyFurnishings(parent, "ordinary", bathrooms, controls);
        guestCaptures(parent, out, "before", bathrooms);

        if (!baseline) {
            var packet = Path.of(args[2]);
            var reference = all ? signedPair() : parent;
            var fitted = loadFitted(packet, selection, packaged);
            var inheritedDirectory = all ? PAIR.resource() : TOWN;
            verifyAuthority(reference, fitted, inheritedDirectory, packet, selection.added());
            verifyRetainedGeometry(reference, fitted, selection.added());
            if (all) {
                verifyInheritedPacketBytes(packet);
                verifyToiletOrientation(reference, fitted, bathrooms, controls);
            }
            var fittedSweeps = inheritedSweeps(fitted, oldLayout, "fitted", checks);
            for (int i = 0; i < parentSweeps.size(); i++) {
                check(sameSweep(parentSweeps.get(i), fittedSweeps.get(i)), "Changed inherited sweep " + checks.get(1 + i + parentSweeps.size()));
            }
            verifyFurnishings(fitted, "fitted", bathrooms, controls);
            verifyBathrooms(fitted, bathrooms, out, controls);
            guestCaptures(fitted, out, "fitted", bathrooms);
            if (packaged) {
                rejectInactive(ordinary.level().revision());
                System.clearProperty(selection.property());
                var restored = new HouseMap(SITE);
                check(restored.nativeInvestigation() == ordinary.nativeInvestigation()
                                && HouseMap.forNetworkRevision(SITE, ordinary.level().revision()).nativeInvestigation() == ordinary.nativeInvestigation(),
                        "Clearing the guest bath override did not restore ordinary dispatch");
                rejectInactive(fitted.level().revision());
                System.setProperty(PinesNativeLevel.TOWN_ROAD_PROPERTY, "true");
                check(new HouseMap(SITE).nativeInvestigation() == parent.nativeInvestigation(),
                        "The existing explicit Town Road selector changed");
                System.clearProperty(PinesNativeLevel.TOWN_ROAD_PROPERTY);
                if (all) {
                    check(signedPair().nativeInvestigation() == reference.nativeInvestigation(),
                            "Clearing all-eight review did not restore the signed two-room review when requested");
                }
            }
            System.out.println("FITTED " + fitted.level().revision() + " collision=" + physics(fitted).sha256());
        }
        Files.write(out.resolve("guest-room-sweeps.tsv"), checks);
        Files.write(out.resolve("guest-room-controls.tsv"), controls);
        String reference = ordinary.nativeInvestigation() == parent.nativeInvestigation() ? "ORDINARY" : "HISTORICAL TOWN ROAD";
        System.out.println(reference + " " + parent.level().revision() + " collision=" + physics(parent).sha256());
        System.out.println("GUEST ROOMS 44 open-door sweeps, 44 closed-door sweeps, " + (controls.size() - 1) + " other controls");
    }

    private static HouseMap signedPair() {
        System.setProperty(PAIR.property(), "true");
        var map = new HouseMap(SITE);
        check(map.level().revision().equals(PAIR_REVISION) && physics(map).sha256().equals(PAIR_COLLISION)
                        && HouseMap.forNetworkRevision(SITE, PAIR_REVISION).nativeInvestigation() == map.nativeInvestigation(),
                "Expected the exact signed two-room guest-bath scene");
        System.clearProperty(PAIR.property());
        return map;
    }

    private static HouseMap loadFitted(Path packet, BathPacket selection, boolean packaged) throws Exception {
        String stem = selection.stem();
        String source = packaged ? selection.resource() : "/";
        var signed = new LinkedHashMap<String, String>();
        for (String line : Files.readAllLines(packet.resolve("source-hashes.tsv"))) {
            var fields = line.split("\t", -1);
            check(fields.length == 2 && fields[1].matches("[0-9a-f]{64}") && signed.put(fields[0], fields[1]) == null,
                    "Invalid packet signature declaration " + line);
        }
        for (String name : List.of(stem + ".glb", stem + ".hcs2", "runtime-input.tsv", "door-schedule.tsv", "source-hashes.tsv")) {
            var resource = PinesNativeLevel.class.getResource(source + name);
            check(resource != null && (!packaged || resource.getProtocol().equals("jar")), "Missing loaded packet member " + name);
            var bytes = Files.readAllBytes(packet.resolve(name));
            if (!name.equals("source-hashes.tsv")) {
                check(digest(bytes).equals(signed.get(name)), "Packet member did not match its signature " + name);
            }
            try (var stream = resource.openStream()) {
                check(Arrays.equals(stream.readAllBytes(), bytes), "Wrong loaded packet member " + name);
            }
        }

        HouseMap fitted;
        if (packaged) {
            System.setProperty(selection.property(), "true");
            fitted = new HouseMap(SITE);
            check(HouseMap.forNetworkRevision(SITE, fitted.level().revision()).nativeInvestigation() == fitted.nativeInvestigation(),
                    "Named review did not serve its own network revision");
            rejectInactive(TOWN_REVISION);
            System.setProperty(PinesNativeLevel.TOWN_ROAD_PROPERTY, "true");
            if (selection == ALL) System.setProperty(PAIR.property(), "true");
            check(new HouseMap(SITE).nativeInvestigation() == fitted.nativeInvestigation(),
                    "The explicit predecessor took precedence over the new review");
            if (selection == ALL) {
                rejectInactive(PAIR_REVISION);
                System.clearProperty(PAIR.property());
            }
            System.clearProperty(PinesNativeLevel.TOWN_ROAD_PROPERTY);
        } else {
            var level = SurveyedNativeLevel.load("wld-16", stem, "pines", "domestic", source);
            fitted = new HouseMap(SITE, level.level(), null, level.scene());
        }
        check(!fitted.level().revision().equals(TOWN_REVISION) && physics(fitted).sha256().equals(signed.get(stem + ".hcs2")),
                "The fitted map did not load the signed collision");
        return fitted;
    }

    private static void verifyAuthority(HouseMap parent, HouseMap fitted, String inheritedDirectory,
                                        Path packet, List<Bath> baths) throws Exception {
        int count = baths.size();
        var oldLayout = resourceText(inheritedDirectory + "runtime-input.tsv");
        var layout = Files.readString(packet.resolve("runtime-input.tsv"));
        var newLines = additions(oldLayout.lines().skip(1).toList(), layout.lines().skip(1).toList(), "layout declaration");
        check(newLines.size() == 2 * count && newLines.stream().filter(line -> line.startsWith("SPACE\t")).count() == count
                        && newLines.stream().filter(line -> line.startsWith("SERVICE\t")).count() == count,
                "The signed layout must add only the new owned bath spaces and their lamps " + newLines);
        var doorRows = additions(resourceText(inheritedDirectory + "door-schedule.tsv").lines().toList(),
                Files.readAllLines(packet.resolve("door-schedule.tsv")), "door schedule row");
        check(doorRows.stream().map(row -> Integer.parseInt(row.substring(0, row.indexOf('\t')))).sorted().toList()
                        .equals(baths.stream().map(Bath::leaf).sorted().toList()),
                "Expected only the new fitted bath leaves " + doorRows);
        var before = parent.level();
        var after = fitted.level();
        check(parent.valid() && fitted.valid() && RitualSites.valid(parent) && RitualSites.valid(fitted)
                        && before.rooms().equals(after.rooms()) && before.dock().equals(after.dock())
                        && before.sounds().equals(after.sounds()) && before.water().equals(after.water())
                        && parent.van().placement().equals(fitted.van().placement()),
                "Inherited rooms, services, rites or van changed");
        var extraPortals = additions(before.portals(), after.portals(), "portal");
        var extraSockets = additions(before.sockets(), after.sockets(), "socket");
        var extraDoors = additions(parent.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec).toList(),
                fitted.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec).toList(), "door specification");
        var spaces = additions(parent.nativeInvestigation().spaces(), fitted.nativeInvestigation().spaces(), "owned space");
        check(extraPortals.size() == count && extraDoors.size() == count && extraSockets.size() == count && spaces.size() == count,
                "The signed review does not have one new child space, leaf and lamp per fitted bath");
        for (var bath : baths) {
            int room = bath.owner();
            var space = spaces.stream().filter(child -> child.id().equals(bath.space())).findFirst().orElseThrow();
            var host = before.room(room);
            check(space.owner() == room && space.accessible() && !space.outside() && space.floor() == host.y()
                            && space.x0() >= host.x0() && space.x1() <= host.x1() && space.z0() >= host.z0() && space.z1() <= host.z1(),
                    "The child bathroom is not wholly inside " + bath.bedroom() + " " + space);
            var door = extraDoors.stream().filter(child -> child.portal().id() == bath.leaf()).findFirst().orElseThrow();
            var portal = door.portal();
            check(extraPortals.contains(portal) && portal.a() == room && portal.b() == room && portal.door()
                            && List.of(door.roomA(), door.roomB()).containsAll(List.of(bath.bedroom(), space.id())),
                    "Bath leaf changed the public room graph " + door);
            check(extraSockets.stream().anyMatch(lamp -> lamp.type().equals("light") && lamp.room() == room
                            && space.contains(lamp.x(), lamp.y(), lamp.z())),
                    "Missing signed light inside " + space.id());
        }
    }

    private static <T> List<T> additions(List<T> inherited, List<T> fitted, String label) {
        var extra = new ArrayList<>(fitted);
        for (T value : inherited) check(extra.remove(value), "Missing or changed inherited " + label + " " + value);
        return extra;
    }

    private static void verifyRetainedGeometry(HouseMap parent, HouseMap fitted, List<Bath> baths) {
        var a = physics(parent);
        var b = physics(fitted);
        check(b.triangleCount() > a.triangleCount() && b.componentCount() > a.componentCount(), "Missing new physical geometry");
        for (int i = 0; i < a.componentCount(); i++) {
            check(a.componentName(i).equals(b.componentName(i)), "Changed inherited HCS component at " + i);
        }
        for (int i = 0; i < a.triangleCount(); i++) {
            check(a.triangle(i).equals(b.triangle(i)), "Changed inherited HCS triangle at " + i);
        }
        var before = parent.nativeInvestigation().model().triangles();
        var after = fitted.nativeInvestigation().model().triangles();
        check(after.size() > before.size(), "Missing new render geometry");
        for (int i = 0; i < before.size(); i++) {
            var old = before.get(i);
            var kept = after.get(i);
            check(old.a().equals(kept.a()) && old.b().equals(kept.b()) && old.c().equals(kept.c())
                            && GlbProps.materialName(old.material()).equals(GlbProps.materialName(kept.material())),
                    "Changed inherited GLB face at " + i);
        }
        var addedRender = after.subList(before.size(), after.size()).stream()
                .map(face -> List.of(vertex(face.a()), vertex(face.b()), vertex(face.c()))).toList();
        var rendered = new HashSet<List<VertexKey>>();
        for (var triangle : addedRender) {
            rendered.add(faceKey(triangle));
        }
        for (int i = a.triangleCount(); i < b.triangleCount(); i++) {
            var face = b.triangle(i);
            String name = b.componentName(face.component());
            check(baths.stream().anyMatch(bath -> name.startsWith(bath.component() + " ")),
                    "New collision geometry outside the guest bath assemblies " + name);
            var triangle = List.of(face.a(), face.b(), face.c());
            check(rendered.contains(faceKey(triangle)) || addedRender.stream().anyMatch(render -> sameTriangle(triangle, render)),
                    "Bath collision face missing from the GLB " + name + " " + face);
        }
    }

    private static void verifyInheritedPacketBytes(Path packet) throws Exception {
        var pairHcs = resourceBytes(PAIR.resource() + PAIR.stem() + ".hcs2");
        var allHcs = Files.readAllBytes(packet.resolve(ALL.stem() + ".hcs2"));
        check(allHcs.length > pairHcs.length && Arrays.equals(pairHcs, 12, pairHcs.length, allHcs, 12, pairHcs.length),
                "The eight-room HCS changed signed two-room component bytes after its header");
        var pairGlb = resourceBytes(PAIR.resource() + PAIR.stem() + ".glb");
        var allGlb = Files.readAllBytes(packet.resolve(ALL.stem() + ".glb"));
        int oldStart = glbBinaryStart(pairGlb), newStart = glbBinaryStart(allGlb);
        int length = ByteBuffer.wrap(pairGlb).order(ByteOrder.LITTLE_ENDIAN).getInt(oldStart - 8);
        int newLength = ByteBuffer.wrap(allGlb).order(ByteOrder.LITTLE_ENDIAN).getInt(newStart - 8);
        check(newLength >= length && Arrays.equals(pairGlb, oldStart, oldStart + length, allGlb, newStart, newStart + length),
                "The eight-room GLB changed the signed two-room binary payload");
    }

    private static int glbBinaryStart(byte[] glb) {
        var header = ByteBuffer.wrap(glb).order(ByteOrder.LITTLE_ENDIAN);
        check(header.getInt(0) == 0x46546c67 && header.getInt(16) == 0x4e4f534a, "Invalid signed GLB header");
        int offset = 28 + header.getInt(12);
        check(header.getInt(offset - 4) == 0x004e4942, "Invalid signed GLB binary chunk");
        return offset;
    }

    private static void verifyToiletOrientation(HouseMap pair, HouseMap fitted, List<Bath> baths, List<String> rows) {
        for (var bath : baths) {
            var template = PAIR.added().get(bath.guest() < 5 ? 0 : 1);
            var original = componentTriangles(physics(pair), template.component() + " toilet");
            var installed = componentTriangles(physics(fitted), bath.component() + " toilet");
            check(original.size() == installed.size() && !original.isEmpty(),
                    "Toilet source faces changed in " + bath.bedroom());
            var first = original.get(0).a();
            var counterpart = installed.get(0).a();
            double dx = counterpart.x() - first.x(), dz = counterpart.z() - first.z();
            check(Math.abs(dx) < .00001 && Math.abs(dz - bath.shiftZ(0)) < .00001,
                    "Toilet geometry is not at its signed room-relative position in " + bath.bedroom());
            for (int i = 0; i < original.size(); i++) {
                var before = original.get(i);
                var after = installed.get(i);
                check(before.flags() == after.flags() && translatedVertex(before.a(), after.a(), dx, dz)
                                && translatedVertex(before.b(), after.b(), dx, dz) && translatedVertex(before.c(), after.c(), dx, dz),
                        "Toilet no longer matches the installed C7 model and orientation in " + bath.bedroom() + " at face " + i);
            }
            rows.add(String.format(Locale.ROOT, "fitted\ttoilet orientation\t%s\tC7 placement\t-\t%d unchanged faces, Z shift %.3f",
                    bath.bedroom(), installed.size(), dz));
        }
    }

    private static List<AuthoredSitePhysics.Triangle> componentTriangles(AuthoredSitePhysics physics, String name) {
        int part = -1;
        for (int i = 0; i < physics.componentCount(); i++) if (physics.componentName(i).equals(name)) part = i;
        check(part >= 0, "Missing authored component " + name);
        var result = new ArrayList<AuthoredSitePhysics.Triangle>();
        for (int i = 0; i < physics.triangleCount(); i++) {
            var face = physics.triangle(i);
            if (face.component() == part) result.add(face);
        }
        return result;
    }

    private static boolean translatedVertex(Vec before, Vec after, double dx, double dz) {
        return distance(new Vec(before.x() + dx, before.y(), before.z() + dz), after) <= .00001;
    }

    private static Vec vertex(GlbProps.Vertex point) { return new Vec(point.x(), point.y(), point.z()); }

    private static List<VertexKey> faceKey(List<Vec> triangle) {
        return triangle.stream()
                .map(point -> new VertexKey(Float.floatToIntBits((float)point.x()), Float.floatToIntBits((float)point.y()),
                        Float.floatToIntBits((float)point.z())))
                .sorted(Comparator.comparingInt(VertexKey::x).thenComparingInt(VertexKey::y).thenComparingInt(VertexKey::z))
                .toList();
    }

    private static boolean sameTriangle(List<Vec> a, List<Vec> b) {
        // HCS stores transformed coordinates as float32. The GLB loader retains the node's double transform.
        for (int i = 0; i < 3; i++) {
            if (distance(a.get(0), b.get(i)) > .00001) continue;
            for (int direction : new int[]{1, 2}) {
                if (distance(a.get(1), b.get((i + direction) % 3)) <= .00001
                        && distance(a.get(2), b.get((i + 2 * direction) % 3)) <= .00001) return true;
            }
        }
        return false;
    }

    private static List<Sweep> inheritedSweeps(HouseMap map, String layout, String name, List<String> rows) {
        var points = new LinkedHashMap<String, List<Vec>>();
        for (String line : layout.lines().toList()) {
            var fields = line.split("\t");
            if (fields[0].equals("POINT")) points.computeIfAbsent(fields[1], key -> new ArrayList<>())
                    .add(new Vec(Double.parseDouble(fields[2]), Double.parseDouble(fields[3]), Double.parseDouble(fields[4])));
        }
        var results = new ArrayList<Sweep>();
        for (var route : ROUTES) {
            check(points.containsKey(route.id()) && !map.doorOpen(route.leaf()), "Missing inherited route or closed leaf " + route);
            for (boolean open : new boolean[]{false, true}) {
                if (open) setDoor(map, route.leaf());
                for (boolean crouch : POSTURES) for (boolean returning : new boolean[]{false, true}) {
                    var path = new ArrayList<>(points.get(route.id()));
                    if (returning) java.util.Collections.reverse(path);
                    int from = returning ? route.to() : route.from(), to = returning ? route.from() : route.to();
                    var trace = walk(map, path, crouch, from);
                    check(trace.complete() == open && trace.owners().equals(open ? List.of(from, to) : List.of(from)),
                            name + " " + route.id() + " open=" + open + " crouch=" + crouch + " return=" + returning + " " + trace);
                    recordSweep(rows, name, route.id(), open, crouch, returning, trace);
                    results.add(trace);
                }
            }
            setDoor(map, route.leaf());
        }
        check(results.size() == 88, "Unexpected inherited sweep count " + results.size());
        return results;
    }

    private static Sweep walk(HouseMap map, List<Vec> points, boolean crouch, int owner) {
        var origin = points.get(0);
        var feet = supported(map, origin.x(), origin.z(), owner, crouch);
        var owners = new LinkedHashSet<>(List.of(owner));
        var spaces = new LinkedHashSet<>(List.of(map.nativeInvestigation().spaceAt(feet.x(), feet.y(), feet.z()).id()));
        for (var target : points.subList(1, points.size())) {
            var from = feet;
            double dx = target.x() - from.x(), dz = target.z() - from.z();
            int steps = (int)Math.ceil(Math.hypot(dx, dz) / STEP);
            for (int i = 1; i <= steps; i++) {
                double x = from.x() + dx * i / steps, z = from.z() + dz * i / steps;
                var next = map.resolveMove(feet, x, z, HunterPosture.height(crouch));
                if (next == null) return new Sweep(feet, new Vec(x, feet.y(), z), List.copyOf(owners), List.copyOf(spaces));
                feet = next;
                owners.add(map.roomAt(feet.x(), feet.y(), feet.z()));
                var actualSpace = map.nativeInvestigation().spaceAt(feet.x(), feet.y(), feet.z());
                if (actualSpace != null) spaces.add(actualSpace.id());
            }
        }
        return new Sweep(feet, null, List.copyOf(owners), List.copyOf(spaces));
    }

    private static boolean sameSweep(Sweep parent, Sweep fitted) {
        return parent.complete() == fitted.complete() && parent.owners().equals(fitted.owners()) && parent.spaces().equals(fitted.spaces())
                && distance(parent.end(), fitted.end()) < .001
                && (parent.complete() || distance(parent.rejected(), fitted.rejected()) < .001);
    }

    private static void verifyFurnishings(HouseMap map, String name, List<Bath> baths, List<String> rows) {
        for (int room : new int[]{1, 6, 9}) {
            var cover = map.level().socket("hide", room);
            check(LevelClosets.cupboard(cover), "Missing signed cupboard in " + room);
            for (int density : new int[]{0, 100}) {
                map.configureHiding(density);
                check(LevelClosets.available(map.level(), room, density) == (density == 100), "Changed cupboard availability " + cover.id());
                for (boolean crouch : POSTURES) {
                    var path = List.of(LevelClosets.world(cover, 0, 0, 1.10), LevelClosets.world(cover, 0, 0, 0));
                    var trace = walk(map, path, crouch, room);
                    check(trace.complete() && trace.owners().equals(List.of(room)), "Blocked cupboard entry " + cover.id() + " " + trace);
                    rows.add(name + "\tcupboard\t" + cover.id() + "\t" + density + "\t" + crouch + "\t" + trace.end());
                }
            }
        }
        check(HidingBudget.candidates(map.level()).size() == HidingBudget.MAXIMUM, "Eight Pines changed its hiding allowance");
        var lighting = new RoomLighting();
        var fixtures = new FixtureLighting(map);
        for (var bath : baths) {
            int room = bath.owner();
            var plate = map.level().socket("switch", room);
            var light = map.level().socket("light", room);
            check(plate.style().equals(String.format(Locale.ROOT, "EP-%02d", room)), "Changed guest circuit " + plate);
            for (boolean crouch : POSTURES) {
                double x = plate.x() + (bath.guest() < 5 ? .48 : -.48);
                var feet = supported(map, x, plate.z(), room, crouch);
                double yaw = Math.atan2(plate.x() - feet.x(), 0);
                check(lighting.aimed(map, feet.x(), feet.y(), feet.z(), yaw) == room, "Lost working aim to " + plate.id());
                rows.add(name + "\tguest switch aim\t" + plate.id() + "\t" + plate.style() + "\t" + crouch + "\t" + feet);
            }
            fixtures.frame(lighting, 0);
            double lit = fixtures.sample(room, light.x(), light.y() - .62, light.z()).energy();
            check(!lighting.toggle(room) && otherBranchesOn(lighting, room) && lighting.supplied(), "Guest branches stopped being independent");
            fixtures.frame(lighting, 1);
            double dark = fixtures.sample(room, light.x(), light.y() - .62, light.z()).energy();
            check(lit > dark && lighting.toggle(room), "Fitted guest light did not respond to its switch " + light.id());
            rows.add(String.format(Locale.ROOT, "%s\tguest lamp energy\t%s\t%s\t-\t%.6f -> %.6f", name, light.id(), plate.style(), lit, dark));
        }
    }

    private static boolean otherBranchesOn(RoomLighting lighting, int owner) {
        for (int room = 0; room < HouseMap.INDOOR_ROOMS; room++) if (room != owner && !lighting.on(room)) return false;
        return true;
    }

    private static void verifyBathrooms(HouseMap map, List<Bath> baths, Path out, List<String> rows) throws Exception {
        var fixtureFailures = new ArrayList<String>();
        for (var bath : baths) {
            var space = map.nativeInvestigation().spaces().stream().filter(child -> child.id().equals(bath.space()))
                    .findFirst().orElseThrow();
            int owner = bath.owner();
            int leaf = bath.leaf();
            var door = map.nativeInvestigation().doors().stream().filter(candidate -> candidate.spec().portal().id() == leaf)
                    .findFirst().orElseThrow();
            var portal = door.spec().portal();
            double x = (space.x0() + space.x1()) / 2, z = (space.z0() + space.z1()) / 2;
            boolean alongX = portal.alongX();
            double dx = alongX ? 0 : Math.copySign(1, x - portal.x()), dz = alongX ? Math.copySign(1, z - portal.z()) : 0;
            var entry = new Vec(portal.x() - .62 * dx, portal.y(), portal.z() - .62 * dz);
            var interior = new Vec(portal.x() + .55 * dx, portal.y(), portal.z() + .55 * dz);
            String bedroom = door.spec().roomA().equals(space.id()) ? door.spec().roomB() : door.spec().roomA();
            check(!map.doorOpen(leaf), "The private bath leaf must start closed " + leaf);
            for (boolean open : new boolean[]{false, true}) {
                if (open) setDoor(map, leaf);
                for (boolean crouch : POSTURES) {
                    double eye = HunterPosture.eye(crouch);
                    check(map.clearLineOfSight(entry.x(), entry.y() + eye, entry.z(), interior.x(), interior.y() + eye, interior.z()) == open,
                            "Bathroom sightline did not follow the fitted leaf state " + leaf + " open=" + open + " crouch=" + crouch);
                    for (boolean entering : new boolean[]{true, false}) {
                        var path = entering ? List.of(entry, interior) : List.of(interior, entry);
                        var trace = walk(map, path, crouch, owner);
                        var names = entering ? List.of(bedroom, space.id()) : List.of(space.id(), bedroom);
                        check(trace.complete() == open && trace.owners().equals(List.of(owner))
                                        && trace.spaces().equals(open ? names : names.subList(0, 1)),
                                "Bath threshold must stay supported and preserve the guest owner " + space.id() + " open=" + open + " " + trace);
                        rows.add("fitted\tbath threshold\t" + space.id() + "\t" + open + "/" + entering + "\t" + crouch
                                + "\t" + trace.end() + " " + trace.spaces());
                    }
                }
            }
            String prefix = bath.component();
            verifyPartition(map, space, door, dx, dz, prefix, rows);
            verifyBathroomPower(map, space, rows);
            var target = new Vec(x, space.floor() + 1.2, z);
            capture(map, out.resolve(space.id() + "-from-bedroom.png"), new View(space.id(), owner, entry.x(), entry.z(), target, false));
            capture(map, out.resolve(space.id() + "-inside.png"), new View(space.id(), owner, interior.x(), interior.z(), target, false));
            if (bath.guest() == 1 || bath.guest() == 2) {
                var name = bath.space() + "-fixture-fit";
                capture(map, out.resolve(name + ".png"),
                        new View(name, owner, 11.80, bath.shiftZ(28.71), bath.point(11.28, .66, 29.46), false));
            }
            try {
                verifyFixtureAccess(map, bath, interior, rows);
            } catch (AssertionError failure) {
                fixtureFailures.add(failure.getMessage());
            }
            setDoor(map, leaf);
        }
        check(fixtureFailures.isEmpty(), String.join(System.lineSeparator(), fixtureFailures));
    }

    private static void verifyFixtureAccess(HouseMap map, Bath bath, Vec entry, List<String> rows) {
        int room = bath.owner();
        String prefix = bath.component();
        checkFixtureBearing(map, prefix + " basin");
        checkFixtureBearing(map, prefix + " toilet");
        checkFixtureBearing(map, prefix + " shower");
        var basin = bath.point(10.54, 0, 28.91);
        var aisle = bath.point(10.60, 0, 28.58);
        var toilet = bath.point(11.24, 0, 28.58);
        var shower = bath.point(12.26, 0, 28.82);
        var sites = List.of("basin", "toilet", "shower");
        var approaches = List.of(List.of(entry, basin), List.of(entry, aisle, toilet), List.of(entry, aisle, toilet, shower));
        for (int i = 0; i < sites.size(); i++) for (boolean crouch : POSTURES) {
            var route = new ArrayList<>(approaches.get(i));
            var outward = walk(map, route, crouch, room);
            java.util.Collections.reverse(route);
            var back = walk(map, route, crouch, room);
            check(outward.complete() && back.complete() && outward.spaces().equals(List.of(bath.space()))
                            && back.spaces().equals(List.of(bath.space())),
                    "No continuous supported bath fixture approach " + prefix + " " + sites.get(i) + " crouch=" + crouch
                            + " " + outward + " " + back);
            rows.add("fitted\tfixture approach\t" + prefix + " " + sites.get(i) + "\treturn\t" + crouch + "\t" + outward.end());
        }
    }

    private static void checkFixtureBearing(HouseMap map, String component) {
        var physics = physics(map);
        int part = -1;
        for (int i = 0; i < physics.componentCount(); i++) if (physics.componentName(i).equals(component)) part = i;
        check(part >= 0, "Missing authored fixture " + component);
        boolean bearing = false, blocksBody = false;
        for (int i = 0; i < physics.triangleCount(); i++) {
            var face = physics.triangle(i);
            if (face.component() != part) continue;
            blocksBody |= (face.flags() & AuthoredSitePhysics.BODY) != 0;
            for (var point : List.of(face.a(), face.b(), face.c())) {
                if (Math.abs(point.y()) > .02) continue;
                var beneath = physics.support(point.x(), point.z(), 0, .08);
                bearing |= beneath != null && Math.abs(point.y() - beneath.y()) <= .02;
            }
        }
        check(bearing && blocksBody, "Bathroom fixture has no physical bearing or body geometry " + component);
    }

    private static void verifyPartition(HouseMap map, NativeInvestigationScene.Space space, NativeInvestigationDoor door,
                                        double dx, double dz, String prefix, List<String> rows) {
        var portal = door.spec().portal();
        for (boolean crouch : POSTURES) {
            double eye = space.floor() + HunterPosture.eye(crouch);
            boolean found = false;
            for (double offset : new double[]{-.92, -.76, -.62, .62, .76, .92}) {
                // The tangent sweep deliberately looks through the wall beside the open leaf.
                double px = portal.x() + dz * offset, pz = portal.z() + dx * offset;
                var from = new Vec(px - .42 * dx, eye, pz - .42 * dz);
                var to = new Vec(px + .42 * dx, eye, pz + .42 * dz);
                if (!space.contains(to.x(), to.y(), to.z())) continue;
                var hit = physics(map).firstOpticalHit(from, to);
                if (hit != null && hit.component().startsWith(prefix)
                        && !map.clearLineOfSight(from.x(), from.y(), from.z(), to.x(), to.y(), to.z())) {
                    var feet = new Vec(px, space.floor(), pz);
                    check(physics(map).diagnosticBodyBlockers(feet, HunterPosture.height(crouch), RADIUS).contains(hit.component()),
                            "Bathroom privacy has no corresponding physical section " + hit.component());
                    rows.add("fitted\tphysical privacy\t" + space.id() + "\topen\t" + crouch + "\t" + hit.component());
                    found = true;
                    break;
                }
            }
            check(found, "No apparent private partition alongside " + space.id() + " at eye height " + eye);
        }
    }

    private static void verifyBathroomPower(HouseMap map, NativeInvestigationScene.Space space, List<String> rows) {
        int room = space.owner();
        var lamp = map.level().sockets().stream().filter(socket -> socket.type().equals("light") && socket.room() == room
                && space.contains(socket.x(), socket.y(), socket.z())).findFirst().orElseThrow();
        var circuits = new RoomLighting();
        var lights = new FixtureLighting(map);
        check(lights.sources().stream().anyMatch(source -> source.room() == room && Math.abs(source.x() - lamp.x()) < .2
                        && Math.abs(source.z() - lamp.z()) < .2 && Math.abs(source.y() - lamp.y()) < .2),
                "Bathroom lamp did not become a physical light source " + lamp.id());
        lights.frame(circuits, 0);
        double lit = lights.sample(room, lamp.x(), lamp.y() - .48, lamp.z()).energy();
        check(!circuits.toggle(room) && otherBranchesOn(circuits, room), "Bath load did not follow its parent switch");
        lights.frame(circuits, 1);
        double dark = lights.sample(room, lamp.x(), lamp.y() - .48, lamp.z()).energy();
        check(lit > dark, "Bathroom light did not respond to the signed parent circuit " + lamp.id());
        rows.add(String.format(Locale.ROOT, "fitted\tbath light energy\t%s\t%d\t-\t%.6f -> %.6f", lamp.id(), room, lit, dark));
    }

    private static void guestCaptures(HouseMap map, Path out, String suffix, List<Bath> baths) throws Exception {
        for (var bath : baths) setDoor(map, 1405 + bath.guest());
        for (var bath : baths) {
            String name = "room-" + bath.guest() + "-at-the-door";
            var view = new View(name, bath.owner(), bath.reflect(12.32), bath.shiftZ(27.5), bath.point(9.32, 1.12, 27.8), false);
            capture(map, out.resolve(view.name() + "-" + suffix + ".png"), view);
        }
        for (var bath : baths) setDoor(map, 1405 + bath.guest());
    }

    private static void capture(HouseMap map, Path dest, View view) throws Exception {
        var feet = supported(map, view.x(), view.z(), view.room(), view.crouch());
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
        renderer.drawNetwork(map, List.of(), -1, 0);
        check(ImageIO.write(renderer.image(), "png", dest.toFile()), "Could not render " + dest);
    }

    private static Vec supported(HouseMap map, double x, double z, int room, boolean crouch) {
        var support = physics(map).support(x, z, 0, .4);
        check(support != null && map.roomAt(x, support.y(), z) == room, "Missing ground in room " + room + " at " + x + ", " + z);
        var feet = new Vec(x, support.y(), z);
        check(HunterPosture.fits(map, feet, crouch), "No supported pose at " + feet + " crouch=" + crouch);
        return feet;
    }

    private static void recordSweep(List<String> rows, String map, String route, boolean open, boolean crouch,
                                    boolean returning, Sweep trace) {
        rows.add(String.format(Locale.ROOT, "%s\t%s\t%b\t%b\t%b\t%b\t%.6f\t%.6f\t%.6f\t%s\t%s",
                map, route, open, crouch, returning, trace.complete(),
                trace.end().x(), trace.end().y(), trace.end().z(), trace.owners(), trace.rejected()));
    }

    private static void setDoor(HouseMap map, int id) { map.toggleDoor(id, System.nanoTime() - 1_000_000_000L); }

    private static double distance(Vec a, Vec b) { return Math.hypot(Math.hypot(a.x() - b.x(), a.z() - b.z()), a.y() - b.y()); }

    private static byte[] resourceBytes(String resource) throws Exception {
        try (var input = PinesNativeLevel.class.getResourceAsStream(resource)) {
            check(input != null, "Missing signed resource " + resource);
            return input.readAllBytes();
        }
    }

    private static String resourceText(String resource) throws Exception {
        return new String(resourceBytes(resource), StandardCharsets.UTF_8);
    }

    private static String digest(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static void rejectInactive(String revision) {
        try {
            HouseMap.forNetworkRevision(SITE, revision);
            throw new AssertionError("Accepted inactive Eight Pines revision " + revision);
        } catch (IllegalArgumentException rejected) {
            check("incompatible level revision".equals(rejected.getMessage()), "Unexpected revision error " + rejected);
        }
    }

    private static AuthoredSitePhysics physics(HouseMap map) { return map.nativeInvestigation().physics(); }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
