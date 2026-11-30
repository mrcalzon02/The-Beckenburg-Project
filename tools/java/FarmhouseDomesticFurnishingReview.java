package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

/** Exercises support, room routes and on-foot furnishing approaches on both measured Farm scenes. */
public final class FarmhouseDomesticFurnishingReview {
    private static final HouseMap.Site SITE = HouseMap.Site.FARMHOUSE;
    private static final String ORIGINAL = "beckenburg.review.farmhouseNative";
    private static final String FITTED = "beckenburg.review.farmhouseDomesticFurnishings";

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static void route(HouseMap map, String name, double... points) {
        for (int i = 0; i + 3 < points.length; i += 2) {
            double x = points[i], z = points[i + 1];
            double dx = points[i + 2] - x, dz = points[i + 3] - z;
            int steps = Math.max(1, (int)Math.ceil(Math.hypot(dx, dz) / 1.25));
            for (int step = 0; step < steps; step++) {
                var from = new Vec(x + dx * step / steps, 0, z + dz * step / steps);
                var to = new Vec(x + dx * (step + 1) / steps, 0, z + dz * (step + 1) / steps);
                for (double height : new double[]{HunterPosture.STANDING_HEIGHT, HunterPosture.CROUCH_HEIGHT}) {
                    check(map.traversable(from.x(), from.y(), from.z(), height)
                        && map.traversable(to.x(), to.y(), to.z(), height)
                        && map.resolveMove(from, to.x(), to.z(), height) != null
                        && map.resolveMove(to, from.x(), from.z(), height) != null,
                        name + " blocks movement from " + from + " to " + to + " at height " + height);
                }
            }
        }
    }

    private static void capture(HouseMap map, Path path, double x, double z, double toX, double toZ) throws Exception {
        check(map.traversable(x, 0, z), "Unsupported inspection camera at " + x + ", " + z);
        var renderer = new SceneRenderer();
        renderer.setRenderSize(640, 400);
        renderer.roomLights = new RoomLighting();
        renderer.x = x;
        renderer.z = z;
        renderer.yaw = Math.atan2(toX - x, toZ - z);
        renderer.eyeHeight = 1.62;
        renderer.pitch = -.24;
        renderer.lamp = true;
        renderer.drawNetwork(map, List.of(), -1, 2.5);
        ImageIO.write(renderer.image(), "png", path.toFile());
    }

    public static void main(String[] args) throws Exception {
        var output = Files.createDirectories(Path.of(args[0]));
        System.clearProperty(ORIGINAL);
        System.clearProperty(FITTED);
        check(new HouseMap(SITE).nativeInvestigation() == null, "The stock Farm still selects its legacy scene");
        System.setProperty(ORIGINAL, "true");
        var measured = new HouseMap(SITE);
        System.clearProperty(ORIGINAL);
        System.setProperty(FITTED, "true");
        var fitted = new HouseMap(SITE);

        check(measured.level().rooms().equals(fitted.level().rooms())
            && measured.level().portals().equals(fitted.level().portals())
            && measured.nativeInvestigation().spaces().equals(fitted.nativeInvestigation().spaces())
            && !measured.level().revision().equals(fitted.level().revision()), "Measured room and route authority retained");
        check(HouseMap.forNetworkRevision(SITE, fitted.level().revision()).level().equals(fitted.level()),
            "Ordinary network dispatch reconstructs the fitted revision");

        for (var map : List.of(measured, fitted)) {
            map.toggleDoor(1203, System.nanoTime() - 5_000_000_000L);
            route(map, "mudroom to parlour", 23, 25, 20, 25, 16, 24);
            route(map, "parlour to dining", 16, 24, 16, 20, 16, 18);
            route(map, "dining to kitchen", 16, 18, 16, 16, 16, 14.5);
            route(map, "dining to stairs", 16, 18, 18.5, 18, 18.5, 19.2, 20, 19.2, 21.2, 19.2);
        }

        route(fitted, "north armchair front", 16, 24, 16, 23.10, 14.71, 23.10);
        route(fitted, "sofa front", 16, 23.10, 13.70, 23.10, 13.70, 24.18);
        route(fitted, "south armchair front", 16, 24, 16, 25.35, 14.69, 25.35);
        route(fitted, "sideboard drawers", 16, 24, 18.45, 23.45, 18.45, 22.50, 18.45, 22.03);
        route(fitted, "north two dining places", 16, 17, 15.8, 16.35, 14.42, 16.35, 13.54, 16.35);
        route(fitted, "south two dining places", 16, 19.2, 15.8, 19.63, 14.42, 19.63, 13.54, 19.63);
        route(fitted, "west dining head place", 13.54, 16.35, 12.55, 16.35, 12.55, 17.32);
        route(fitted, "east dining head place", 16, 17.32, 15.37, 17.32);

        var centers = new double[][]{
            {14.53, 24.18}, {12.90, 24.18}, {14.77, 22.28}, {14.77, 26.28}, {19.48, 22.50},
            {13.98, 17.95}, {13.54, 16.95}, {14.42, 16.95}, {13.54, 18.95}, {14.42, 18.95},
            {12.75, 17.95}, {15.21, 17.95},
        };
        for (var p : centers) {
            check(measured.traversable(p[0], 0, p[1]) && !fitted.traversable(p[0], 0, p[1]),
                "Expected a fitted obstacle at " + p[0] + ", " + p[1]);
        }

        capture(measured, output.resolve("farm-parlour-measured.png"), 17.2, 24.8, 14.2, 24.15);
        capture(fitted, output.resolve("farm-parlour-fitted.png"), 17.2, 24.8, 14.2, 24.15);
        capture(measured, output.resolve("farm-dining-measured.png"), 17.0, 19.2, 13.75, 17.86);
        capture(fitted, output.resolve("farm-dining-fitted.png"), 17.0, 19.2, 13.75, 17.86);
        System.out.println("PASS " + fitted.level().revision() + " four retained routes, eight working approaches and twelve fitted obstacles");
    }
}
