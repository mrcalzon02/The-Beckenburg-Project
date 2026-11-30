package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

/** Reviews the same entry and sitting room through stock and named game dispatch. */
public final class MorrowEntryFurnishingReview {
    private static final HouseMap.Site SITE = HouseMap.Site.MORROW;
    private static final String FLAG = "beckenburg.review.morrowEntryFurnishings";

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void crossing(HouseMap map, Vec a, Vec b) {
        for (double height : new double[]{HunterPosture.STANDING_HEIGHT, HunterPosture.CROUCH_HEIGHT}) {
            check(map.resolveMove(a, b.x(), b.z(), height) != null
                && map.resolveMove(b, a.x(), a.z(), height) != null, "Blocked route from " + a + " to " + b);
        }
    }

    private static void capture(Path path, HouseMap map, double x, double z, double yaw) throws Exception {
        check(map.traversable(x, 0, z), "Unsupported camera " + x + "," + z);
        var view = new SceneRenderer();
        view.setRenderSize(640, 400);
        view.roomLights = new RoomLighting();
        view.x = x;
        view.z = z;
        view.yaw = yaw;
        view.eyeHeight = 1.62;
        view.pitch = -.25;
        view.lamp = true;
        view.drawNetwork(map, List.of(), -1, 2.5);
        ImageIO.write(view.image(), "png", path.toFile());
    }

    public static void main(String[] args) throws Exception {
        var folder = Files.createDirectories(Path.of(args[0]));
        System.clearProperty(FLAG);
        System.clearProperty("beckenburg.review.morrowEntranceFinish");
        System.clearProperty("beckenburg.experimental.morrowEntranceNormal");
        var original = new HouseMap(SITE);
        System.setProperty(FLAG, "true");
        var fitted = new HouseMap(SITE);
        check(!original.level().revision().equals(fitted.level().revision())
                && original.level().rooms().equals(fitted.level().rooms())
                && original.level().portals().equals(fitted.level().portals())
                && original.level().sockets().equals(fitted.level().sockets()),
            "The new named revision retains room, route and interaction authority");
        check(HouseMap.forNetworkRevision(SITE, fitted.level().revision()).level().equals(fitted.level()),
            "Peers reconstruct the furnished map revision through ordinary dispatch");

        var objects = new double[][]{
            {25.14, 50.62, 26.0, 50.62}, {25.04, 52.58, 25.85, 52.58},
            {26.85, 53.00, 27.78, 53.00}, {17.66, 44.10, 18.98, 44.05},
            {17.67, 46.77, 18.92, 47.11}, {19.31, 45.36, 20.03, 45.36},
            {22.86, 51.77, 22.08, 51.77},
        };
        for (var object : objects) {
            check(original.traversable(object[0], 0, object[1])
                && !fitted.traversable(object[0], 0, object[1]),
                "Missing new furniture collision at " + object[0] + "," + object[1]);
            check(fitted.traversable(object[2], 0, object[3]),
                "Blocked working space at " + object[2] + "," + object[3]);
        }
        for (var map : List.of(original, fitted)) {
            map.toggleDoor(1200, System.nanoTime() - 5_000_000_000L);
            crossing(map, new Vec(30, 0, 54.91), new Vec(30, 0, 53.13));
            crossing(map, new Vec(24.82, 0, 48), new Vec(23.19, 0, 48));
            crossing(map, new Vec(31.17, 0, 48), new Vec(32.82, 0, 48));
            crossing(map, new Vec(21, 0, 42.83), new Vec(21, 0, 41.16));
        }

        capture(folder.resolve("keeper-entry-stock.png"), original, 28.1, 49.35, -1.00);
        capture(folder.resolve("keeper-entry-fitted.png"), fitted, 28.1, 49.35, -1.00);
        capture(folder.resolve("keeper-sitting-stock.png"), original, 21.75, 48.5, -2.37);
        capture(folder.resolve("keeper-sitting-fitted.png"), fitted, 21.75, 48.5, -2.37);
        check(Files.mismatch(folder.resolve("keeper-entry-stock.png"), folder.resolve("keeper-entry-fitted.png")) != -1
            && Files.mismatch(folder.resolve("keeper-sitting-stock.png"), folder.resolve("keeper-sitting-fitted.png")) != -1,
            "Both furnished rooms must draw a different scene");

        var editor = new LevelAuthoringSession(SITE);
        editor.save();
        check(new HouseMap(SITE).level().equals(original.level()),
            "An existing editable Morrow file retains its original geometry authority");
        System.out.println("PASS " + fitted.level().revision()
            + " seven colliding furnishings, seven working approaches, four bidirectional routes, and saved-source fallback");
    }
}
