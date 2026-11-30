package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

/** Verifies the raised chapel and the retained windows, doors, sightlines, and routes. */
final class ParishChapelVaultAudit {
    private static final Path PARENT = Path.of("development/levels/rebuild/parish-detail-pass");
    private static final Path SERVICE = Path.of("development/levels/rebuild/parish-service-furnishing-pass");
    private static final String DETAIL_PROPERTY = "beckenburg.review.parishDetail";
    private static final String SERVICE_PROPERTY = "beckenburg.review.parishServiceFurnishings";
    private static final Set<Integer> PORTALS = Set.of(1503, 1508, 1509);
    private static final Set<String> ROUTES = Set.of(
        "L13", "L16", "L17", "L18", "chapel-altar-access", "chapel-north-pew-access",
        "chapel-south-pew-access", "chapel-votive-access"
    );

    public static void main(String[] args) throws Exception {
        if (args.length != 3 || !Set.of("parent", "service", "vault").contains(args[0])) {
            throw new IllegalArgumentException("ParishChapelVaultAudit <parent|service|vault> <expected-hcs-sha> <output>");
        }
        boolean fitted = !args[0].equals("parent");
        boolean service = args[0].equals("service");
        boolean overlay = args[0].equals("vault");
        Path output = Files.createDirectories(Path.of(args[2]));
        System.clearProperty(DETAIL_PROPERTY);
        System.clearProperty(SERVICE_PROPERTY);
        System.setProperty(service ? SERVICE_PROPERTY : DETAIL_PROPERTY, "true");
        if (!overlay) {
            if (service) {
                verifyResources(SERVICE, "service-furnishings", "parish-service-furnishings");
            } else {
                verifyResources(PARENT, "detail", "parish-detail");
            }
        }
        var map = new HouseMap(HouseMap.Site.CHURCH);
        require(map.valid() && map.nativeSite() && RitualSites.valid(map), "Invalid named Parish");
        var scene = map.nativeInvestigation();
        require(scene.physics().sha256().equals(args[1]), "Unexpected mounted native collision");
        require(HouseMap.forNetworkRevision(HouseMap.Site.CHURCH, map.level().revision()).nativeInvestigation() == scene,
            "Packaged network lookup did not mount the authored scene");
        double height = fitted ? 6.05 : 4;
        require(map.level().room(5).height() == height
                && scene.spaces().stream().anyMatch(s -> s.id().equals("chapel") && s.height() == height),
            "Unexpected signed side chapel room height");
        var overhead = scene.spaceAt(30, 5.15, 20);
        require((overhead != null && overhead.id().equals("chapel")) == fitted, "Raised room ownership did not follow the web");
        closure(scene.physics(), fitted);
        glazingAndSeating(map);
        approaches(map, output);
        capture(map, new Vec(26.73, 0, 20.10), new Vec(32, 3.83, 20),
            output.resolve("chapel-entry.png"));
        capture(map, new Vec(28.6, 0, 24.35), new Vec(31.5, 3.82, 15.4),
            output.resolve("chapel-north.png"));
        capture(map, new Vec(29.28, 0, 15.55), new Vec(31.6, 4.17, 23.1),
            output.resolve("chapel-south.png"));
        capture(map, new Vec(38.35, 0, 17.6), new Vec(34, 2.35, 17.5),
            output.resolve("chapel-garden.png"));
        System.out.println("PASS four supported matched player camera positions");
        System.out.println("SCENE " + map.level().revision() + " " + scene.physics().sha256());
    }

    private static void verifyResources(Path source, String folder, String stem) throws Exception {
        String prefix = "/org/beckenburg/sites/church/" + folder + "/";
        for (String file : List.of(stem + ".glb", stem + ".hcs2", "runtime-input.tsv", "source-hashes.tsv")) {
            try (var resource = ParishChapelVaultAudit.class.getResourceAsStream(prefix + file)) {
                require(resource != null && Arrays.equals(resource.readAllBytes(), Files.readAllBytes(source.resolve(file))),
                    "Packaged Parish resource differs from source " + file);
            }
        }
    }

    private static void closure(AuthoredSitePhysics physics, boolean fitted) {
        int above = 0;
        for (double x : new double[]{26.18, 26.40, 27.0, 28.3, 30, 31.7, 33, 33.60, 33.82}) {
            for (double z : new double[]{14.32, 14.65, 15.40, 16.65, 17.65, 18.42, 19.28, 20, 21.58, 22.35, 23.35, 24.6, 25.68}) {
                var from = new Vec(x, 3.30, z);
                var to = new Vec(x, 6.65, z);
                var hit = physics.firstOpticalHit(from, to);
                require(hit != null && (fitted ? hit.component().startsWith("Parish side chapel ")
                        || hit.component().startsWith("side-chapel eave") : hit.component().endsWith("Ceiling cap chapel")),
                    "Incorrect overhead closure at " + from + " " + hit);
                require(!physics.clearEquipmentSegment(from, to), "Equipment crosses ceiling " + from);
                above++;
            }
        }
        int freed = 0;
        for (double x : new double[]{28.8, 29.40, 30, 30.60, 31.20}) {
            for (double z : new double[]{14.35, 16.4, 18.42, 20, 21.58, 23.45, 25.65}) {
                require(physics.clearSight(new Vec(x, 3.68, z), new Vec(x, 5.16, z)) == fitted,
                    "Unexpected free space below ridge at " + x + "," + z);
                freed++;
            }
        }
        int seams = 0;
        for (double z : new double[]{14.32, 15.8, 16.65, 18.42, 20, 21.58, 23.35, 25.65}) {
            for (double y : new double[]{3.61, 3.819, 3.89, 4.01, 4.18}) {
                require(!physics.clearSight(new Vec(33.0, y, z), new Vec(34.34, y, z)),
                    "East roof-wall light leak at " + y + "," + z);
                require(!physics.clearSight(new Vec(27.0, y, z), new Vec(25.85, y, z)),
                    "West roof-wall light leak at " + y + "," + z);
                seams += 2;
            }
        }
        for (double x : new double[]{26.9, 27.85, 28.80, 30.0, 31.2, 32.15, 33.10}) {
            for (double y : new double[]{3.40, 3.79, 3.95, 4.12, 4.30}) {
                require(!physics.clearSight(new Vec(x, y, 14.52), new Vec(x, y, 13.72)),
                    "North gable or lower wall leaks at " + x + "," + y);
                require(!physics.clearSight(new Vec(x, y, 25.48), new Vec(x, y, 26.24)),
                    "South gable or lower wall leaks at " + x + "," + y);
                seams += 2;
            }
        }
        System.out.printf("PASS %d overhead optical/equipment blocks, %d expected ridge-volume rays, %d wall/eave/gable rays%n",
            above, freed, seams);
    }

    private static void glazingAndSeating(HouseMap map) throws Exception {
        var physics = map.nativeInvestigation().physics();
        int panes = 0;
        for (String line : Files.readAllLines(PARENT.resolve("chapel-pane-probes.tsv"))) {
            Vec middle = point(line.split("\t"), 2);
            Vec inside = new Vec(33.75, middle.y(), middle.z());
            Vec outside = new Vec(34.21, middle.y(), middle.z());
            require(physics.clearSight(inside, outside)
                    && physics.bodyBlocked(new Vec(middle.x(), middle.y() - .05, middle.z()), .10, .035)
                    && !map.clearObjectPath(inside.x(), inside.y(), inside.z(), outside.x(), outside.y(), outside.z(), .035, .035),
                "Retained chapel pane changed: " + line);
            panes++;
        }
        require(panes == 116, "Missing chapel pane samples");
        int sightlines = 0;
        for (double z : new double[]{17.05, 18.30}) {
            for (double offset : new double[]{-.5, 0, .5}) {
                for (double y : new double[]{1.25, 1.62}) {
                    var hit = physics.firstOpticalHit(new Vec(32.35 + offset, y, z - .03), new Vec(32.35, 1.52, 15));
                    require(hit != null && hit.component().equals("Parish chapel fit altar 01"), "Chapel altar view changed");
                    sightlines++;
                }
            }
        }
        for (double z : new double[]{14.29, 18.42, 21.58, 25.71}) {
            require(map.resolveMove(new Vec(35.4, 0, z), 34.48, z) == null, "Buttress contact lost at " + z);
            for (double x : new double[]{34.14, 34.30, 34.47, 34.65, 34.82}) {
                for (double offset : new double[]{-.27, -.135, 0, .135, .27}) {
                    var at = physics.support(x, z + offset, 0, .008);
                    require(at != null && Math.abs(at.y()) < .000001, "Buttress grade support lost at " + x + "," + z);
                }
            }
        }
        System.out.printf("PASS %d clear panes still block equipment and bodies, %d altar sightlines, four buttresses and 100 bearings%n",
            panes, sightlines);
    }

    private static void approaches(HouseMap map, Path output) throws Exception {
        var audited = new HashSet<Integer>();
        for (var door : map.nativeInvestigation().doors()) {
            var frame = door.spec();
            int portal = frame.portal().id();
            if (PORTALS.contains(portal)) {
                require(NativeSchoolInteriorReview.sweep(map.nativeInvestigation().physics(), frame), "Door swing clipped " + portal);
                NativeSchoolInteriorReview.audit(map, frame, false);
                map.toggleDoor(portal, System.nanoTime() - 2_000_000_000L);
                NativeSchoolInteriorReview.audit(map, frame, true);
                audited.add(portal);
            }
        }
        require(audited.equals(PORTALS), "Missing chapel door");
        var names = new ArrayList<String>();
        for (String line : Files.readAllLines(Path.of("development/levels/rebuild/parish-nave-fit-pass/routes.tsv"))) {
            String[] row = line.split("\t");
            if (ROUTES.contains(row[1])) {
                var points = new ArrayList<Vec>();
                for (int index = 2; index < row.length; index += 3) {
                    points.add(point(row, index));
                }
                walk(map, points, row[1], names);
            }
        }
        require(new HashSet<>(names).equals(ROUTES), "Missing native chapel routes");
        walk(map, List.of(new Vec(35.31, 0, 13.2), new Vec(35.31, 0, 18.7), new Vec(35.68, 0, 19.15),
            new Vec(35.68, 0, 21.0), new Vec(35.31, 0, 21.65), new Vec(35.31, 0, 26.82)), "garden inboard", names);
        walk(map, List.of(new Vec(35.82, 0, 13.2), new Vec(35.82, 0, 26.82)), "garden outboard", names);
        walk(map, List.of(new Vec(35.65, 0, 20), new Vec(35.55, 0, 33.35), new Vec(35.55, 0, 34.45),
            new Vec(33.96, 0, 35.86), new Vec(32.30, 0, 35.91), new Vec(27.85, 0, 37),
            new Vec(27.85, 0, 42.2), new Vec(22, 0, 45)), "L30", names);
        var crypt = new ArrayList<Vec>();
        for (String line : Files.readAllLines(PARENT.resolve("runtime-input.tsv"))) {
            String[] row = line.split("\t");
            if (row[0].equals("POINT") && row[4].equals("L35")) {
                Vec point = point(row, 1);
                var tread = map.nativeInvestigation().physics().support(point.x(), point.z(), point.y(), .24);
                require(tread != null, "Missing crypt tread");
                crypt.add(new Vec(point.x(), tread.y(), point.z()));
            }
        }
        require(crypt.size() > 3, "Missing crypt profile");
        walk(map, crypt, "L35 crypt stairs", names);
        Files.write(output.resolve("routes.tsv"), names);
        System.out.printf("PASS %d bidirectional standing/crouched routes, %d closed/open leaf sweeps%n", names.size(), audited.size());
    }

    private static void walk(HouseMap map, List<Vec> points, String name, List<String> audit) {
        var reverse = new ArrayList<>(points);
        Collections.reverse(reverse);
        for (double height : new double[]{HunterPosture.STANDING_HEIGHT, HunterPosture.CROUCH_HEIGHT}) {
            NativeSchoolInteriorReview.walk(map, points, height, name);
            NativeSchoolInteriorReview.walk(map, reverse, height, name + " return");
        }
        audit.add(name);
    }

    private static void capture(HouseMap map, Vec from, Vec to, Path output) throws Exception {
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
        require(ImageIO.write(renderer.image(), "png", output.toFile()), "PNG encoder unavailable");
    }

    private static Vec point(String[] row, int index) {
        return new Vec(Double.parseDouble(row[index]), Double.parseDouble(row[index + 1]), Double.parseDouble(row[index + 2]));
    }

    private static void require(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }
}
