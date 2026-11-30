package org.beckenburg;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Room;
import org.beckenburg.LevelDefinition.Vec;

/** Exercises both east bay fits against their retained Parish wall and door geometry. */
final class ParishChapelEastReview {
    private static final String ARCHITECTURE = "beckenburg.review.parishArchitecture";
    private static final String DETAIL = "beckenburg.review.parishDetail";
    private static final double[] BUTTRESS_CENTRES = {14.29, 18.42, 21.58, 25.71};
    private static final Set<String> RETAINED_ROUTES = Set.of(
        "L13", "L16", "L17", "L18", "chapel-altar-access", "chapel-north-pew-access",
        "chapel-south-pew-access", "chapel-votive-access"
    );
    private static final Set<Integer> CHAPEL_DOORS = Set.of(1503, 1508, 1509);

    public static void main(String[] args) throws Exception {
        boolean archive = args.length == 4 && args[3].equals("--packaged");
        if (args.length != 3 && !archive) {
            throw new IllegalArgumentException("ParishChapelEastReview <packet> <pane-probes.tsv> <output> [--packaged]");
        }
        Path packet = Path.of(args[0]);
        Path probes = Path.of(args[1]);
        Path output = Files.createDirectories(Path.of(args[2]));
        System.clearProperty(DETAIL);
        System.setProperty(ARCHITECTURE, "true");
        var original = new HouseMap(HouseMap.Site.CHURCH);
        require(original.nativeSite() && original.valid(), "The retained Parish architecture is unavailable");

        var hashes = new HashMap<String, String>();
        for (String line : Files.readAllLines(packet.resolve("source-hashes.tsv"))) {
            String[] fields = line.split("\t");
            hashes.put(fields[0], fields[1]);
        }
        byte[] layout = Files.readAllBytes(packet.resolve("runtime-input.tsv"));
        require(hash(layout).equals(hashes.get("runtime-input.tsv")), "Runtime signature mismatch");
        var rows = WharfNativeLevel.rows(new ByteArrayInputStream(layout));
        HouseMap fitted = archive ? packaged(hashes, layout, original) : mount(packet, hashes, rows, original);
        require(fitted.valid() && RitualSites.valid(fitted), "Lost chapel ritual");
        probes(original, fitted, probes, output);
        grounds(original, fitted);
        paths(original, fitted, rows, output);
        sightAndRoof(original, fitted);
        for (HouseMap map : List.of(original, fitted)) {
            String version = map == original ? "original" : "fitted";
            capture(map, new Vec(38.35, 0, 17.6), new Vec(34, 2.35, 17.5),
                output.resolve("east-north-" + version + ".png"));
            capture(map, new Vec(38.35, 0, 22.4), new Vec(34, 2.35, 22.55),
                output.resolve("east-south-" + version + ".png"));
            capture(map, new Vec(28.5, 0, 20.1), new Vec(34, 2.35, 20),
                output.resolve("chapel-interior-" + version + ".png"));
        }
        System.out.println("PASS 3 matched player-height facade/interior views");
        System.out.println("SCENE " + fitted.level().revision() + " " + fitted.nativeInvestigation().physics().sha256());
    }

    private static HouseMap packaged(Map<String, String> hashes, byte[] layout, HouseMap original) throws Exception {
        String folder = "/org/beckenburg/sites/church/detail/";
        for (String name : List.of("parish-detail.glb", "parish-detail.hcs2", "runtime-input.tsv")) {
            try (var input = ParishChapelEastReview.class.getResourceAsStream(folder + name)) {
                require(input != null, "Missing archive resource " + name);
                byte[] packaged = input.readAllBytes();
                require(hash(packaged).equals(hashes.get(name)), "Unsigned archive resource " + name);
                if (name.equals("runtime-input.tsv")) {
                    require(Arrays.equals(packaged, layout), "Archive uses different room data");
                }
            }
        }
        System.clearProperty(ARCHITECTURE);
        System.setProperty(DETAIL, "true");
        var fitted = new HouseMap(HouseMap.Site.CHURCH);
        require(fitted.nativeSite()
                && fitted.nativeInvestigation().physics().sha256().equals(hashes.get("parish-detail.hcs2")),
            "Detail option selected a different collision source");
        var forNetwork = HouseMap.forNetworkRevision(HouseMap.Site.CHURCH, fitted.level().revision());
        require(forNetwork.nativeInvestigation() == fitted.nativeInvestigation()
                && !original.level().revision().equals(fitted.level().revision()),
            "Named detail revision did not bind its exact scene");
        System.out.println("PASS archive selection and signed detail resources");
        return fitted;
    }

    private static HouseMap mount(Path packet, Map<String, String> hashes, List<String[]> rows, HouseMap original)
            throws Exception {
        var steps = new HashSet<String>();
        var heights = new HashMap<String, Double>();
        for (String[] row : rows) {
            switch (row[0]) {
                case "STEP" -> steps.add(row[1]);
                case "ROOM", "SPACE" -> heights.put(row[1], Double.parseDouble(row[8]));
            }
        }
        var nativeSource = original.nativeInvestigation();
        var spaces = nativeSource.spaces().stream().map(s -> new NativeInvestigationScene.Space(
            s.id(), s.owner(), s.x0(), s.z0(), s.x1(), s.z1(), s.floor(), heights.get(s.id()), s.outside(), s.accessible()
        )).toList();
        String model = hashes.keySet().stream().filter(name -> name.endsWith(".glb")).findFirst().orElseThrow();
        String collision = model.replace(".glb", ".hcs2");
        NativeInvestigationScene trial;
        try (var modelInput = Files.newInputStream(packet.resolve(model));
             var collisionInput = Files.newInputStream(packet.resolve(collision))) {
            trial = NativeInvestigationScene.read(modelInput, hashes.get(model), collisionInput, hashes.get(collision),
                steps, spaces, nativeSource.doors().stream().map(NativeInvestigationDoor::spec).toList());
        }
        var stock = original.level();
        var rooms = new ArrayList<>(stock.rooms());
        for (String[] row : rows) {
            if (row[0].equals("ROOM")) {
                int id = Integer.parseInt(row[2]);
                Room room = rooms.get(id);
                rooms.set(id, new Room(id, room.name(), room.x0(), room.z0(), room.x1(), room.z1(), room.y(),
                    Double.parseDouble(row[8]), room.finish(), room.acoustic(), room.spawn()));
            }
        }
        var level = new LevelDefinition(stock.id(), trial.revision(), stock.title(), rooms, stock.portals(),
            stock.stairs(), stock.voids(), stock.props(), stock.sockets(), stock.colliders(), stock.dock(),
            stock.ambience(), stock.water(), stock.sounds());
        return new HouseMap(HouseMap.Site.CHURCH, level, null, trial);
    }

    private static void probes(HouseMap original, HouseMap fitted, Path input, Path output) throws Exception {
        var before = original.nativeInvestigation().physics();
        var after = fitted.nativeInvestigation().physics();
        var result = new ArrayList<String>(List.of("bay\tcolour\tx\ty\tz\toptical\tbody\tequipment"));
        var panes = new HashMap<String, Integer>();
        var palettes = new HashMap<String, Set<String>>();
        for (String line : Files.readAllLines(input)) {
            String[] row = line.split("\t");
            Vec centre = point(row, 2);
            var exterior = new Vec(34.21, centre.y(), centre.z());
            var interior = new Vec(33.75, centre.y(), centre.z());
            require(!before.clearSight(exterior, interior) && after.clearSight(exterior, interior),
                "Missing glass sight " + line);
            boolean body = after.bodyBlocked(new Vec(centre.x(), centre.y() - .05, centre.z()), .10, .035);
            boolean equipment = !fitted.clearObjectPath(exterior.x(), exterior.y(), exterior.z(),
                interior.x(), interior.y(), interior.z(), .035, .035);
            require(body && equipment, "Unsealed glazing " + line + " body=" + body + " equipment=" + equipment);
            panes.merge(row[0], 1, Integer::sum);
            palettes.computeIfAbsent(row[0], name -> new HashSet<>()).add(row[1]);
            result.add(line + "\ttrue\ttrue\ttrue");
        }
        require(panes.equals(Map.of("north", 58, "south", 58))
                && palettes.values().stream().allMatch(set -> set.size() == 5),
            "Incomplete paired glazed field");
        Files.write(output.resolve("optical.tsv"), result);

        var lead = new HashMap<String, Integer>();
        for (String side : List.of("north", "south")) {
            double centre = side.equals("north") ? 16.65 : 23.35;
            for (int column = 0; column < 24; column++) {
                for (int row = 0; row < 24; row++) {
                    double z = centre - .91 + .079 * column;
                    double y = 1.53 + .087 * row;
                    var hit = after.firstOpticalHit(new Vec(34.24, y, z), new Vec(33.75, y, z));
                    if (hit != null && hit.component().equals("Chapel east " + side + " raised lead lattice")) {
                        lead.merge(side, 1, Integer::sum);
                    }
                }
            }
        }
        require(lead.size() == 2 && lead.values().stream().allMatch(n -> n >= 35), "Lead disappeared " + lead);
        int wall = 0;
        for (int column = 0; column < 118; column++) {
            double z = 14.09 + .10 * column;
            if (z >= 19.132 && z <= 20.868) {
                continue;
            }
            for (double y : new double[]{.15, .94, 1.37, 3.64, 3.75}) {
                var exterior = new Vec(34.27, y, z);
                var interior = new Vec(33.70, y, z);
                require(!before.clearSight(exterior, interior) && !after.clearSight(exterior, interior),
                    "Unintended aperture " + z + "," + y);
                wall++;
            }
        }
        System.out.println("PASS 116 clear-sight panes block bodies/equipment, lead " + lead + ", " + wall
            + " opaque wall samples");
    }

    private static void grounds(HouseMap original, HouseMap fitted) {
        var before = original.nativeInvestigation().physics();
        var after = fitted.nativeInvestigation().physics();
        for (double centre : BUTTRESS_CENTRES) {
            for (double x : new double[]{34.14, 34.30, 34.47, 34.65, 34.82}) {
                for (double offset : new double[]{-.27, -.135, 0, .135, .27}) {
                    var earlier = before.support(x, centre + offset, 0, .008);
                    var current = after.support(x, centre + offset, 0, .008);
                    require(earlier != null && current != null && Math.abs(earlier.y() - current.y()) < .000001,
                        "Lost grade contact at " + x + "," + (centre + offset));
                    require(before.componentName(before.triangle(earlier.triangle()).component()).equals("terrain-site:surface"),
                        "Wrong buttress foundation");
                }
            }
            var stance = new Vec(35.4, 0, centre);
            require(original.resolveMove(stance, 34.48, centre) != null && fitted.resolveMove(stance, 34.48, centre) == null,
                "Exterior buttress absent at " + centre);
        }
        System.out.println("PASS 100 identical ground bearings and four founded pier body contacts");
    }

    private record Approach(String name, List<Vec> points) {}

    private static void paths(HouseMap original, HouseMap fitted, List<String[]> runtime, Path output) throws Exception {
        var approaches = new ArrayList<Approach>();
        approaches.add(new Approach("inboard garden aisle around the open leaf", List.of(
            new Vec(35.31, 0, 13.2), new Vec(35.31, 0, 18.7), new Vec(35.68, 0, 19.15),
            new Vec(35.68, 0, 21.0), new Vec(35.31, 0, 21.65), new Vec(35.31, 0, 26.82)
        )));
        approaches.add(new Approach("outboard garden aisle", List.of(new Vec(35.82, 0, 13.2), new Vec(35.82, 0, 26.82))));
        for (String line : Files.readAllLines(Path.of("development/levels/rebuild/parish-nave-fit-pass/routes.tsv"))) {
            String[] row = line.split("\t");
            if (RETAINED_ROUTES.contains(row[1])) {
                var route = new ArrayList<Vec>();
                for (int i = 2; i < row.length; i += 3) {
                    route.add(point(row, i));
                }
                approaches.add(new Approach(row[1], route));
            }
        }
        approaches.add(new Approach("L30", List.of(
            new Vec(35.65, 0, 20), new Vec(35.55, 0, 33.35), new Vec(35.55, 0, 34.45), new Vec(33.96, 0, 35.86),
            new Vec(32.30, 0, 35.91), new Vec(27.85, 0, 37), new Vec(27.85, 0, 42.2), new Vec(22, 0, 45)
        )));
        require(approaches.size() == 11, "Missing retained approaches");
        for (HouseMap map : List.of(original, fitted)) {
            for (var door : map.nativeInvestigation().doors()) {
                var frame = door.spec();
                int portal = frame.portal().id();
                if (CHAPEL_DOORS.contains(portal)) {
                    require(NativeSchoolInteriorReview.sweep(map.nativeInvestigation().physics(), frame),
                        "Blocked leaf sweep " + portal);
                    NativeSchoolInteriorReview.audit(map, frame, false);
                    map.toggleDoor(portal, System.nanoTime() - 2_000_000_000L);
                    NativeSchoolInteriorReview.audit(map, frame, true);
                }
            }
            for (Approach approach : approaches) {
                walkBothDirections(map, approach.points(), approach.name());
            }
            var crypt = new ArrayList<Vec>();
            for (String[] row : runtime) {
                if (row[0].equals("POINT") && row[4].equals("L35")) {
                    Vec point = point(row, 1);
                    var bearing = map.nativeInvestigation().physics().support(point.x(), point.z(), point.y(), .24);
                    require(bearing != null, "Missing crypt tread");
                    crypt.add(new Vec(point.x(), bearing.y(), point.z()));
                }
            }
            require(crypt.size() > 3, "Crypt stairs absent");
            walkBothDirections(map, crypt, "L35 crypt stairs");
        }
        Files.write(output.resolve("routes.tsv"), approaches.stream().map(Approach::name).toList());
        System.out.println("PASS 11 approaches, 3 door full sweeps/states and L35 crypt stair, both directions and postures");
    }

    private static void sightAndRoof(HouseMap original, HouseMap fitted) {
        for (HouseMap map : List.of(original, fitted)) {
            var physics = map.nativeInvestigation().physics();
            for (double z : new double[]{17.05, 18.30}) {
                for (double offset : new double[]{-.5, 0, .5}) {
                    for (double y : new double[]{1.25, 1.62}) {
                        var hit = physics.firstOpticalHit(new Vec(32.35 + offset, y, z - .03), new Vec(32.35, 1.52, 15));
                        require(hit != null && hit.component().equals("Parish chapel fit altar 01"),
                            "Chapel altar sightline lost");
                    }
                }
            }
            for (double x : new double[]{26.62, 28, 30, 32, 33.72}) {
                for (double z : new double[]{14.62, 16.65, 20, 23.35, 25.42}) {
                    var hit = physics.firstOpticalHit(new Vec(x, 3.47, z), new Vec(x, 6.70, z));
                    require(hit != null && hit.component().equals("91:Ceiling cap chapel"), "Retained ceiling profile changed");
                }
            }
        }
        System.out.println("PASS 12 seated/standing altar rays and 25 unchanged chapel cap readings per mounted scene");
    }

    private static void walkBothDirections(HouseMap map, List<Vec> points, String name) {
        var reverse = new ArrayList<>(points);
        Collections.reverse(reverse);
        for (double height : new double[]{HunterPosture.STANDING_HEIGHT, HunterPosture.CROUCH_HEIGHT}) {
            NativeSchoolInteriorReview.walk(map, points, height, name);
            NativeSchoolInteriorReview.walk(map, reverse, height, name + " return");
        }
    }

    private static void capture(HouseMap map, Vec from, Vec to, Path path) throws Exception {
        var support = map.nativeInvestigation().physics().support(from.x(), from.z(), from.y(), 1);
        require(support != null && map.traversable(from.x(), support.y(), from.z()), "Unsupported camera " + from);
        var renderer = new SceneRenderer();
        renderer.setRenderSize(880, 580);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.x = from.x();
        renderer.z = from.z();
        renderer.eyeHeight = support.y() + HunterPosture.STANDING_EYE;
        renderer.yaw = Math.atan2(to.x() - renderer.x, to.z() - renderer.z);
        renderer.pitch = Math.atan2(to.y() - renderer.eyeHeight, Math.hypot(to.x() - renderer.x, to.z() - renderer.z));
        renderer.lamp = true;
        renderer.setLampHardware(EquipmentTiers.Tier.III, false);
        renderer.environmentLight = 1.35;
        renderer.drawNetwork(map, List.of(), -1, 0);
        require(ImageIO.write(renderer.image(), "png", path.toFile()), "PNG encoder unavailable");
    }

    private static Vec point(String[] row, int index) {
        return new Vec(Double.parseDouble(row[index]), Double.parseDouble(row[index + 1]), Double.parseDouble(row[index + 2]));
    }

    private static String hash(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static void require(boolean condition, String error) {
        if (!condition) {
            throw new AssertionError(error);
        }
    }
}
