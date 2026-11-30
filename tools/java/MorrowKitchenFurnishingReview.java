package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

/** Checks the working kitchen from the packaged Morrow scene on real capsule routes. */
public final class MorrowKitchenFurnishingReview {
    private static final HouseMap.Site SITE = HouseMap.Site.MORROW;
    private static final String ENTRY = "beckenburg.review.morrowEntryFurnishings";
    private static final String KITCHEN = "beckenburg.review.morrowKitchenFurnishings";

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static void sweep(HouseMap map, String label, double height, double[] positions, int start, int end, int stride) {
        var from = new Vec(positions[start], 0, positions[start + 1]);
        check(map.traversable(from.x(), from.y(), from.z(), height), label + " begins on an obstructed stance " + from);
        for (int index = start + stride; index != end; index += stride) {
            double x = positions[index], z = positions[index + 1];
            double dx = x - from.x(), dz = z - from.z();
            int steps = Math.max(1, (int)Math.ceil(Math.hypot(dx, dz) / 1.25));
            double previousX = from.x(), previousZ = from.z();
            for (int step = 1; step <= steps; step++) {
                double nextX = previousX + dx * step / steps, nextZ = previousZ + dz * step / steps;
                var result = map.resolveMove(from, nextX, nextZ, height);
                check(result != null, label + " blocks movement from " + from + " to " + nextX + ", " + nextZ);
                from = result;
            }
        }
    }

    private static void route(HouseMap map, String label, double... positions) {
        for (double height : new double[]{HunterPosture.STANDING_HEIGHT, HunterPosture.CROUCH_HEIGHT}) {
            sweep(map, label, height, positions, 0, positions.length, 2);
            sweep(map, label, height, positions, positions.length - 2, -2, -2);
        }
    }

    private static void capture(HouseMap map, Path png, double x, double z, double toX, double toZ) throws Exception {
        check(map.traversable(x, 0, z), "Unsupported kitchen camera at " + x + ", " + z);
        var renderer = new SceneRenderer();
        renderer.setRenderSize(640, 400);
        renderer.roomLights = new RoomLighting();
        renderer.x = x;
        renderer.z = z;
        renderer.yaw = Math.atan2(toX - x, toZ - z);
        renderer.eyeHeight = 1.62;
        renderer.pitch = -.23;
        renderer.lamp = true;
        renderer.drawNetwork(map, List.of(), -1, 2.5);
        ImageIO.write(renderer.image(), "png", png.toFile());
    }

    public static void main(String[] args) throws Exception {
        var output = Files.createDirectories(Path.of(args[0]));
        System.clearProperty(ENTRY);
        System.clearProperty(KITCHEN);
        var original = new HouseMap(SITE);
        System.setProperty(ENTRY, "true");
        var earlier = new HouseMap(SITE);
        System.clearProperty(ENTRY);
        System.setProperty(KITCHEN, "true");
        var fitted = new HouseMap(SITE);
        check(!original.level().revision().equals(earlier.level().revision())
            && !earlier.level().revision().equals(fitted.level().revision())
            && earlier.level().rooms().equals(fitted.level().rooms())
            && earlier.level().portals().equals(fitted.level().portals())
            && earlier.level().sockets().equals(fitted.level().sockets()), "The fitted revision retains known schedules and entrances");
        check(HouseMap.forNetworkRevision(SITE, fitted.level().revision()).level().equals(fitted.level()),
            "Ordinary dispatch rebuilt the named kitchen revision");

        for (var map : List.of(earlier, fitted)) {
            map.toggleDoor(1201, System.nanoTime() - 5_000_000_000L);
            route(map, "foyer opening", 31.10, 48, 32.90, 48, 37, 48);
            route(map, "store opening", 36, 41.05, 36, 42.95, 37, 48);
            route(map, "stair opening", 37, 48, 41.14, 49.39, 42.90, 49.39);
            route(map, "service door", 37, 48, 38.50, 52.8, 38.50, 55.0);
        }
        route(fitted, "range front", 37, 48, 34.2, 46.1, 33.58, 44.08);
        route(fitted, "prep edge", 37, 48, 40.25, 46.15, 40.25, 45.23);
        route(fitted, "provision labels", 37, 48, 39.65, 47.25, 40.55, 47.25);
        route(fitted, "washbasin", 37, 48, 38.4, 44.55, 39.45, 43.68);
        route(fitted, "bench toward table", 37, 48, 36.57, 51.73, 35.9, 51.84, 35, 51.84);
        route(fitted, "kitchen switch", 37, 48, 40.3, 50.8, 40.98, 51.90);

        for (var fixture : new double[][]{{33.58, 42.59}, {41.29,44.88}, {41.52,47.23}}) {
            check(earlier.traversable(fixture[0], 0, fixture[1]) && !fitted.traversable(fixture[0], 0, fixture[1]),
                "Furnishing lacks physical collision at " + fixture[0] + ", " + fixture[1]);
        }
        check(!fitted.traversable(35, 0, 52.48), "The turned bench retains its body collision");
        capture(earlier, output.resolve("morrow-kitchen-range-before.png"), 35.53, 45.37, 33.58, 42.7);
        capture(fitted, output.resolve("morrow-kitchen-range-fitted.png"), 35.53, 45.37, 33.58, 42.7);
        capture(earlier, output.resolve("morrow-kitchen-prep-before.png"), 38.60, 46.55, 41.1, 45.78);
        capture(fitted, output.resolve("morrow-kitchen-prep-fitted.png"), 38.60, 46.55, 41.1, 45.78);
        capture(earlier, output.resolve("morrow-kitchen-dining-before.png"), 37.4, 51.75, 34.8, 51.52);
        capture(fitted, output.resolve("morrow-kitchen-dining-fitted.png"), 37.4, 51.75, 34.8, 51.52);
        System.out.println("PASS " + fitted.level().revision() + " four retained routes, six usable approaches and four physical footprints");
    }
}
