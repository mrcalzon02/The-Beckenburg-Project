package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

/** Tests the same physical kitchen routes and exact camera poses before and after fitout. */
final class BlackthornServantsFurnishingReview {
    private record Camera(String room, double x, double z, double targetX, double targetZ, double targetY) {}

    private static final List<Camera> CAMERAS = List.of(
        new Camera("kitchen", 33.55, 27.20, 31.5, 21.88, .77),
        new Camera("scullery", 37.16, 25.68, 38.40, 21.45, .72),
        new Camera("pantry", 31.14, 19.10, 30.90, 15.40, .86));

    public static void main(String[] args) throws Exception {
        boolean furnished = args[2].equals("furnished");
        Path root = Path.of(args[1]);
        Path output = root.resolve(args[2]);
        System.setProperty(MansionNativeLevel.REVIEW_PROPERTY, "true");
        var map = new HouseMap(HouseMap.Site.MANSION);
        require(map.nativeSite() && map.valid() && RitualSites.valid(map), "Invalid native Blackthorn archive");
        var collision = map.nativeInvestigation().physics();
        var names = new java.util.HashSet<String>();
        for (int i = 0; i < collision.componentCount(); i++) names.add(collision.componentName(i));
        var routes = new LinkedHashMap<String, List<Vec>>();
        var report = new ArrayList<>(List.of("check\tresult"));
        report.add("collision_sha256\t" + collision.sha256());
        int parts = 0, bodies = 0, workingFaces = 0;
        for (String line : Files.readAllLines(Path.of(args[0]))) {
            var fields = line.split("\t");
            switch (fields[0]) {
                case "PART" -> {
                    require(names.contains(fields[1]) == furnished, "Unexpected collision source " + fields[1]);
                    parts++;
                }
                case "BODY" -> {
                    var at = point(fields);
                    boolean walk = map.traversable(at.x(), at.y(), at.z());
                    require(walk != furnished, "Unexpected foot occupancy at " + fields[1] + " at " + at);
                    bodies++;
                }
                case "ROUTE" -> routes.computeIfAbsent(fields[1], ignored -> new ArrayList<>()).add(point(fields));
                case "FACE" -> {
                    workFace(map, fields, furnished);
                    workingFaces++;
                }
                default -> throw new AssertionError("Unknown fitout probe " + fields[0]);
            }
        }
        require(parts == 15 && bodies == 11, "Furniture probe population changed");
        report.add("fixture_components\tPASS " + parts + " accountable native parts and " + bodies + " occupied footprints");
        require(workingFaces == 14, "Working front probe population changed");
        report.add("work_faces\tPASS " + workingFaces + " supported work positions, including both taps and all six drawer pulls");
        for (var route : routes.entrySet()) bothWays(map, route.getKey(), route.getValue());
        report.add("circulation\tPASS " + routes.size() + " supported routes in both directions and postures");
        require(map.roomAt(31, 0, 17.2) == -1 && "pantry".equals(map.architecturalRoomAt(31, 0, 17.2))
                && map.resolveMove(new Vec(31, 0, 20.75), 31, 19.25) == null
                && !map.clearLineOfSight(31, 1.3, 20.75, 31, 1.3, 19.25), "Pantry context seal changed");
        report.add("pantry\tPASS Retained context ownership and solid kitchen doorway");
        for (var setup : CAMERAS) {
            Path file = output.resolve("blackthorn-" + setup.room() + "-" + args[2] + ".png");
            capture(map, setup, file);
            if (furnished) {
                Path old = root.resolve("original/blackthorn-" + setup.room() + "-original.png");
                int changed = changedPixels(old, file);
                require(changed > 4000, "Furniture is missing from actual rendered " + setup.room() + " view: " + changed);
                report.add("render_" + setup.room() + "\tPASS " + changed + " pixels changed from the identical supported camera");
            }
        }
        Files.writeString(output.resolve("fitout-checks.tsv"), String.join("\n", report) + "\n");
        System.out.println("Blackthorn " + args[2] + " route, footprint and viewport controls passed");
    }

    private static void capture(HouseMap map, Camera setup, Path file) throws Exception {
        require(setup.room().equals(map.architecturalRoomAt(setup.x(), 0, setup.z()))
                && map.traversable(setup.x(), 0, setup.z()), "Camera is unsupported in " + setup.room());
        var view = new SceneRenderer();
        view.setRenderSize(640, 400);
        view.setLampHardware(EquipmentTiers.Tier.III, false);
        view.x = setup.x();
        view.z = setup.z();
        view.eyeHeight = HunterPosture.STANDING_EYE;
        view.yaw = Math.atan2(setup.targetX() - view.x, setup.targetZ() - view.z);
        view.pitch = Math.atan2(setup.targetY() - view.eyeHeight, Math.hypot(setup.targetX() - view.x, setup.targetZ() - view.z));
        view.drawNetwork(map, List.of(), -1, 0);
        require(ImageIO.write(view.image(), "png", file.toFile()), "Could not write exact native view " + file);
    }

    private static int changedPixels(Path old, Path current) throws Exception {
        var a = ImageIO.read(old.toFile());
        var b = ImageIO.read(current.toFile());
        require(a.getWidth() == b.getWidth() && a.getHeight() == b.getHeight(), "Capture dimensions differ");
        int changed = 0;
        for (int y = 0; y < a.getHeight(); y++) for (int x = 0; x < a.getWidth(); x++) {
            int before = a.getRGB(x, y), after = b.getRGB(x, y);
            int error = 0;
            for (int shift = 0; shift <= 16; shift += 8)
                error += Math.abs(((before >> shift) & 255) - ((after >> shift) & 255));
            if (error > 18) changed++;
        }
        return changed;
    }

    private static void workFace(HouseMap map, String[] fields, boolean furnished) {
        String label = fields[1] + " " + fields[2];
        var stance = new Vec(number(fields, 4), number(fields, 5), number(fields, 6));
        require(fields[3].equals(map.architecturalRoomAt(stance.x(), stance.y(), stance.z())), "Wrong working space for " + label);
        for (double height : new double[]{HunterPosture.STANDING_HEIGHT, HunterPosture.CROUCH_HEIGHT}) {
            require(map.traversable(stance.x(), stance.y(), stance.z(), height), "Obstructed work position for " + label + " at " + stance);
        }
        if (furnished || fields[1].equals("range")) {
            double dx = number(fields, 7) * .018, dz = number(fields, 8) * .018;
            var surface = new Vec(number(fields, 9), number(fields, 10), number(fields, 11));
            require(map.clearLineOfSight(stance.x(), surface.y(), stance.z(), surface.x() + dx, surface.y(), surface.z() + dz),
                "The aisle ray is blocked before " + label);
            require(!map.clearLineOfSight(stance.x(), surface.y(), stance.z(), surface.x() - dx, surface.y(), surface.z() - dz),
                "No actual front mesh at " + label);
        }
    }

    private static void bothWays(HouseMap map, String label, List<Vec> route) {
        var reversed = new ArrayList<>(route);
        Collections.reverse(reversed);
        for (double height : new double[]{HunterPosture.STANDING_HEIGHT, HunterPosture.CROUCH_HEIGHT}) {
            if (label.startsWith("pantry ")) {
                inspectSealedPantry(map, route, height);
                inspectSealedPantry(map, reversed, height);
            } else {
                NativeSchoolInteriorReview.walk(map, route, height, label);
                NativeSchoolInteriorReview.walk(map, reversed, height, label + " return");
            }
        }
    }

    private static void inspectSealedPantry(HouseMap map, List<Vec> route, double height) {
        var at = route.get(0);
        require(map.traversable(at.x(), at.y(), at.z(), height), "Unsupported context inspection origin " + at);
        for (var end : route.subList(1, route.size())) {
            var from = at;
            int steps = (int) Math.ceil(Math.hypot(end.x() - from.x(), end.z() - from.z()) / .13);
            for (int i = 1; i <= steps; i++) {
                double t = (double) i / steps;
                at = map.resolveMove(at, from.x() + (end.x() - from.x()) * t, from.z() + (end.z() - from.z()) * t, height);
                require(at != null && Math.abs(at.y() - end.y()) < .05
                        && "pantry".equals(map.architecturalRoomAt(at.x(), at.y(), at.z()))
                        && map.roomAt(at.x(), at.y(), at.z()) == -1, "Pantry interior inspection lost support or context ownership at " + at);
            }
        }
    }

    private static Vec point(String[] fields) {
        return new Vec(number(fields, 2), number(fields, 3), number(fields, 4));
    }

    private static double number(String[] fields, int index) { return Double.parseDouble(fields[index]); }

    private static void require(boolean pass, String error) {
        if (!pass) throw new AssertionError(error);
    }
}
