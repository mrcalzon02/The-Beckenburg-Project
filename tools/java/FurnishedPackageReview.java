package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.ToDoubleFunction;
import javax.imageio.ImageIO;
import org.beckenburg.HouseMap.Site;
import org.beckenburg.LevelDefinition.Vec;

/** Verifies named room fittings and the current legacy media seating on the archive classpath. */
public final class FurnishedPackageReview {
    private record RoomReview(Site site, String foundation, String fitted) {}
    private static final List<RoomReview> ROOMS = List.of(
        new RoomReview(Site.MANSION, "mansionNative", "mansionServantsFurnishings"),
        new RoomReview(Site.CHURCH, "parishNative", "parishVestryFit"),
        new RoomReview(Site.ACADEMY, "academyNative", "academyLectureFurnishings"),
        new RoomReview(Site.FARMHOUSE, "farmhouseNative", "farmhouseDomesticFurnishings"),
        new RoomReview(Site.MANSION, "mansionServantsFurnishings", "mansionDiningFurnishings"),
        new RoomReview(Site.CHURCH, "parishVestryFit", "parishChapelFit"),
        new RoomReview(Site.ACADEMY, "academyLectureFurnishings", "academyDiningFurnishings"));

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static HouseMap selectReview(Site site, String property, boolean enabled) {
        String previous = System.setProperty(property, Boolean.toString(enabled));
        try {
            return new HouseMap(site);
        } finally {
            if (previous == null) System.clearProperty(property);
            else System.setProperty(property, previous);
        }
    }

    private static HouseMap legacyMap(Site site) {
        return switch (site) {
            case CHURCH -> selectReview(site, ParishNativeLevel.LEGACY_PROPERTY, true);
            case ASYLUM -> selectReview(site, AsylumNativeLevel.REVIEW_PROPERTY, false);
            default -> new HouseMap(site);
        };
    }

    private static void fittedRoom(RoomReview review) {
        String prefix = "beckenburg.review.";
        var legacy = legacyMap(review.site());
        var foundation = selectReview(review.site(), prefix + review.foundation(), true);
        System.setProperty(prefix + review.fitted(), "true");
        try {
            var fitted = new HouseMap(review.site());
            var oldScene = foundation.nativeInvestigation();
            var newScene = fitted.nativeInvestigation();
            check(legacy.nativeInvestigation() == null && oldScene != null && newScene != null,
                review.site() + " preserves both existing sources");
            check(oldScene.spaces().equals(newScene.spaces())
                    && foundation.level().rooms().equals(fitted.level().rooms())
                    && foundation.level().portals().equals(fitted.level().portals())
                    && newScene.model().triangles().size() > oldScene.model().triangles().size(),
                review.site() + " retains ownership and openings with added furnishings");
            check(!foundation.level().revision().equals(fitted.level().revision())
                    && HouseMap.forNetworkRevision(review.site(), fitted.level().revision()).level().equals(fitted.level()),
                review.site() + " reconstructed the exact fitted scene");
            System.out.println("PASS " + review.site() + " fitted package " + fitted.level().revision());
        } finally {
            System.clearProperty(prefix + review.fitted());
        }
    }

    private static double backMedian(List<Vec> backrest, ToDoubleFunction<Vec> axis) {
        var values = backrest.stream().mapToDouble(axis).sorted().toArray();
        return values[values.length / 2];
    }

    private static void mediaRoom(Site site, Path output, boolean baseline) throws Exception {
        var map = legacyMap(site);
        check(map.nativeInvestigation() == null, site + " retains the legacy media source");
        var level = map.level();
        var prop = level.props().stream().filter(p -> p.mesh().equals("armchair_1")).findFirst().orElseThrow();
        var tv = level.props().stream().filter(p -> p.room() == prop.room() && p.mesh().equals("tv_mp_1"))
            .findFirst().orElseThrow();
        var chair = new SceneryInstances.Instance(new SceneryInstances.Template(prop.mesh()), prop.room(),
            prop.x(), prop.y(), prop.z(), prop.scale(), prop.scale(), prop.scale(), prop.yaw(), null);
        var vertices = java.util.stream.IntStream.range(0, chair.template.vertexCount()).mapToObj(chair::point).toList();
        double low = vertices.stream().mapToDouble(Vec::y).min().orElseThrow();
        double high = vertices.stream().mapToDouble(Vec::y).max().orElseThrow();
        double cutoff = low + .88 * (high - low);
        var backrest = vertices.stream().filter(v -> v.y() >= cutoff).toList();
        double fx = chair.cx - backMedian(backrest, Vec::x);
        double fz = chair.cz - backMedian(backrest, Vec::z);
        double length = Math.hypot(fx, fz);
        fx /= length;
        fz /= length;
        double dx = tv.x() - chair.cx, dz = tv.z() - chair.cz;
        double facing = (fx * dx + fz * dz) / Math.hypot(dx, dz);
        if (baseline) {
            check(facing < -.85, site + " prior wall-facing layout");
        } else {
            double px = chair.cx + .86 * fx, pz = chair.cz + .86 * fz;
            check(facing > .98 && dz > 0 && map.traversable(px, prop.y(), pz)
                    && map.clearLineOfSight(px, prop.y() + 1.1, pz, tv.x(), tv.y() + .27, tv.z()),
                site + " chair faces its screen with supported access and an open sightline");
        }
        var renderer = new SceneRenderer();
        double cameraX = tv.x() + 1.25, cameraZ = tv.z() + .25;
        check(map.traversable(cameraX, prop.y(), cameraZ), site + " supported camera");
        renderer.setRenderSize(640, 400);
        renderer.roomLights = new RoomLighting();
        renderer.x = cameraX;
        renderer.z = cameraZ;
        renderer.eyeHeight = prop.y() + 1.62;
        renderer.yaw = Math.atan2(tv.x() + 2.25 - cameraX, tv.z() - 1.55 - cameraZ);
        renderer.pitch = -.30;
        renderer.lamp = true;
        renderer.drawNetwork(map, List.of(), -1, 2.5);
        ImageIO.write(renderer.image(), "png", output.resolve(site.name().toLowerCase(Locale.ROOT) + ".png").toFile());
        System.out.printf(Locale.ROOT, "PASS %s %s seat front dot %.4f%n", site, baseline ? "prior" : "fitted", facing);
    }

    public static void main(String[] args) throws Exception {
        var output = Files.createDirectories(Path.of(args[0]));
        boolean baseline = args.length > 1 && args[1].equals("--baseline");
        if (!baseline) for (var room : ROOMS) fittedRoom(room);
        for (var site : List.of(Site.FARMHOUSE, Site.ASYLUM, Site.MANSION)) mediaRoom(site, output, baseline);
    }
}
