package org.beckenburg;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

/** Verifies the signed chancel flame geometry and light that reach both world renderers. */
public final class ParishCandleLightingReview {
    private static final Vec WEST = new Vec(19.35, 2.07, 8.25);
    private static final Vec EAST = new Vec(24.65, 2.07, 8.25);
    private static final double[] WICKS = {-.65, -.43, -.21, 0, .21, .43, .65};
    private static final String CORE = "Parish candle flame core";
    private static final String OUTER = "Parish candle flame outer";

    private ParishCandleLightingReview() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("ParishCandleLightingReview <output>");
        var output = Files.createDirectories(Path.of(args[0]));
        System.setProperty("beckenburg.review.parishDetail", "true");
        var map = new HouseMap(HouseMap.Site.CHURCH);
        require(map.valid() && map.nativeInvestigation() != null && RitualSites.valid(map), "Missing native Parish");

        var fixture = new FixtureLighting(map);
        var points = fixture.sources().stream().filter(source -> source.kind() == FixtureLighting.Kind.FIRELIGHT).toList();
        require(points.size() == 2, "Expected exactly two chancel candle groups");
        checkSource(map, points, WEST);
        checkSource(map, points, EAST);

        var level = map.level();
        var sockets = level.sockets().stream().filter(socket -> !socket.style().equals(FixtureLighting.CANDLE_GROUP_STYLE)).toList();
        var unlitLevel = new LevelDefinition(level.id(), level.revision(), level.title(), level.rooms(), level.portals(),
            level.stairs(), level.voids(), level.props(), sockets, level.colliders(), level.dock(), level.ambience(),
            level.water(), level.sounds());
        var unlitMap = new HouseMap(HouseMap.Site.CHURCH, unlitLevel, null, map.nativeInvestigation());
        var unlit = new FixtureLighting(unlitMap);
        var circuits = new RoomLighting();
        fixture.frame(circuits, 0);
        unlit.frame(circuits, 0);
        checkWicks(map.nativeInvestigation().model(), fixture);

        var receivers = List.of(new Vec(20.45, 1.55, 7.90), new Vec(23.55, 1.55, 7.90));
        var lit = receivers.stream().map(point -> sample(fixture, map, point)).toList();
        for (int index = 0; index < lit.size(); index++) {
            var before = sample(unlit, map, receivers.get(index));
            var after = lit.get(index);
            require(after.r() - before.r() > .10 && after.r() - before.r() > after.g() - before.g()
                && after.g() - before.g() > after.b() - before.b(), "Missing warm light on altar-side receiver " + index);
        }
        for (var shadow : List.of(new Vec(17.50, 1.96, 8.25), new Vec(26.50, 1.96, 8.25), new Vec(22, 1.55, 12.5))) {
            require(sample(fixture, map, shadow).equals(sample(unlit, map, shadow)), "Light escaped a wall or its radius " + shadow);
        }

        long warmedRevision = fixture.frameRevision();
        circuits.toggle(4);
        circuits.setBreaker(false);
        fixture.frame(circuits, 120);
        require(warmedRevision == fixture.frameRevision() && lit.equals(receivers.stream().map(point -> sample(fixture, map, point)).toList())
            && fixture.frameStats().shadowRays() == 0, "Blackout changed flames or repeated stationary rays");
        checkWicks(map.nativeInvestigation().model(), fixture);

        var powered = capture(map, new RoomLighting(), output.resolve("chancel-candles-powered.png"));
        var blackout = capture(map, circuits, output.resolve("chancel-candles-blackout.png"));
        var omitted = capture(unlitMap, circuits, output.resolve("chancel-candles-source-off.png"));
        require(Arrays.equals(powered.pixels(), blackout.pixels()) && Arrays.equals(powered.depths(), blackout.depths()),
            "Visible chancel changed under blackout");
        long changed = 0;
        for (int index = 0; index < blackout.pixels().length; index++) {
            if (blackout.pixels()[index] != omitted.pixels()[index]) changed++;
        }
        require(changed > 250, "No visible pooled lighting or wick flame in the matched render");
        System.out.printf("PASS %s, two warm lights, fourteen emissive wicks, adjacent shadow, breaker independence, same depth, %,d changed pixels with flame sockets omitted%n",
            level.revision(), changed);
    }

    private static void checkSource(HouseMap map, List<FixtureLighting.Source> points, Vec at) {
        require(points.stream().anyMatch(point -> point.room() == 4 && point.fixture() == 0
            && point.x() == at.x() && point.y() == at.y() && point.z() == at.z() && point.radius() <= 2.65)
            && map.roomAt(at.x(), at.y(), at.z()) == 4, "Invalid authored candle source " + at);
    }

    private static FixtureLighting.RGB sample(FixtureLighting light, HouseMap map, Vec point) {
        return light.sample(map.roomAt(point.x(), point.y(), point.z()), point.x(), point.y(), point.z());
    }

    private static void checkWicks(GlbProps.Model model, FixtureLighting light) {
        var flameNames = List.of(CORE, OUTER);
        var surfaces = model.triangles().stream()
            .filter(triangle -> flameNames.contains(GlbProps.materialName(triangle.material())))
            .collect(Collectors.groupingBy(triangle -> GlbProps.materialName(triangle.material())));
        require(surfaces.keySet().containsAll(flameNames), "Missing authored core or outer flame meshes");
        int glass = GlbProps.surfaceMaterial("Parish candle review non-emitting glass", new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB));
        require(light.emission(glass, WEST.x(), WEST.y(), WEST.z()).energy() == 0, "Candle source erroneously glows ordinary glass");
        for (var group : List.of(WEST, EAST)) for (double offset : WICKS) for (var surface : surfaces.values()) {
            double wick = group.x() + offset;
            var triangle = surface.stream().filter(t -> Math.abs(t.a().x() - wick) < .04
                && t.a().y() > 2.02 && t.a().y() < 2.20 && Math.abs(t.a().z() - group.z()) < .04).findFirst().orElseThrow();
            var vertex = triangle.a();
            int material = triangle.material();
            var glow = light.emission(material, vertex.x(), vertex.y(), vertex.z());
            require(glow.r() > 1 && glow.r() == glow.g() && glow.r() == glow.b(), "Missing authored glow at wick " + wick);
            var prepared = light.prepareVertex(4, material, vertex.x(), vertex.y(), vertex.z(), 0, 1, 0, false);
            var packed = new float[8];
            prepared.writeTinted(packed, 0, 0xffffff);
            require(packed[5] == (float) glow.r() && packed[6] == (float) glow.g() && packed[7] == (float) glow.b(),
                "Resident GPU vertex lost the flame glow at wick " + wick);
        }
    }

    private static SceneRenderer capture(HouseMap map, RoomLighting circuits, Path path) throws Exception {
        var camera = new Vec(22, 0, 11.6);
        require(map.traversable(camera.x(), camera.y(), camera.z()), "Unsupported candle review camera");
        var renderer = new SceneRenderer();
        renderer.setRenderSize(880, 580);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.x = camera.x();
        renderer.z = camera.z();
        renderer.yaw = Math.PI;
        renderer.eyeHeight = camera.y() + HunterPosture.STANDING_EYE;
        renderer.pitch = .09;
        renderer.lamp = false;
        renderer.roomLights = circuits;
        renderer.environmentPowerOn = circuits.supplied();
        renderer.drawNetwork(map, List.of(), -1, 0);
        require(ImageIO.write(renderer.image(), "png", path.toFile()), "Missing PNG encoder");
        return renderer;
    }

    private static void require(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }
}
