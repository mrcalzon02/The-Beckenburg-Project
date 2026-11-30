package org.beckenburg;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;

/** Captures matched Morrow floor frames and times one settings arm per JVM. */
public final class MorrowFloorNormalReview {
    private static final int WIDTH = 640, HEIGHT = 400;
    private static final double TARGET_X = 28, TARGET_Z = 48.8;
    private static final String ALBEDO = "beckenburg.review.morrowEntranceFinish";
    private static final String NORMAL = "beckenburg.experimental.morrowEntranceNormal";

    private record Frame(double ms, int[] color, long[] depth, GpuWorldRenderer.Result gpu) {}

    private final Path output;
    private final boolean useGpu;
    private final HouseMap map;
    private final SceneRenderer camera;
    private final StringBuilder receipt = new StringBuilder();
    private final StringBuilder times = new StringBuilder("phase,ms\n");

    private MorrowFloorNormalReview(Path output, boolean useGpu) {
        this.output = output;
        this.useGpu = useGpu;
        map = new HouseMap(HouseMap.Site.MORROW);
        var scene = map.nativeInvestigation();
        boolean baked = Boolean.getBoolean(ALBEDO);
        long tagged = scene.model().triangles().stream()
            .filter(t -> RuntimeTextureMipPolicy.bakedFloor(t.material())).count();
        if (tagged != (baked ? 2 : 0)) throw new AssertionError("Unexpected baked walking faces: " + tagged);
        if (!map.traversable(TARGET_X, 0, TARGET_Z) || Math.abs(map.groundHeight(TARGET_X, TARGET_Z, 0)) > .00001)
            throw new AssertionError("The sampled entrance floor must remain walkable at Y=0");
        receipt.append("level_revision=").append(map.level().revision()).append('\n');
        receipt.append("collision_sha256=").append(scene.physics().sha256()).append('\n');
        receipt.append("albedo=").append(baked).append('\n');
        receipt.append("normal=").append(Boolean.getBoolean(NORMAL)).append('\n');
        if (useGpu) receipt.append("gpu=").append(GpuWorldRenderer.active().rendererDescription()).append('\n');
        camera = new SceneRenderer();
        camera.setRenderSize(WIDTH, HEIGHT);
        camera.setPsxPreset(PsxPipeline.Preset.OFF);
        camera.roomLights = new RoomLighting();
        pose(-1, true);
    }

    private void pose(int side, boolean flashlight) {
        camera.x = TARGET_X + side * 1.4;
        camera.z = TARGET_Z;
        camera.eyeHeight = 1.32;
        camera.yaw = Math.atan2(TARGET_X - camera.x, 0);
        camera.pitch = Math.atan2(-camera.eyeHeight, 1.4);
        camera.lamp = flashlight;
    }

    private Frame draw(boolean read) throws Exception {
        long start = System.nanoTime();
        camera.drawNetwork(map, List.of(), -1, 2.5);
        if (!useGpu) {
            double elapsed = (System.nanoTime() - start) / 1e6;
            if (!read) return new Frame(elapsed, null, null, null);
            var depth = camera.depths();
            long[] bits = new long[depth.length];
            for (int i = 0; i < depth.length; i++) bits[i] = Double.doubleToRawLongBits(depth[i]);
            return new Frame(elapsed, camera.image().getRGB(0, 0, WIDTH, HEIGHT, null, 0, WIDTH), bits, null);
        }
        var gpu = GpuWorldRenderer.active();
        long id = camera.submittedGpuFrameId();
        long deadline = System.nanoTime() + 30_000_000_000L;
        GpuWorldRenderer.Result completed;
        while ((completed = gpu.latest()) == null || completed.frameId() != id) {
            if (System.nanoTime() > deadline) throw new AssertionError("Waiting for actual OpenGL frame " + id);
            Thread.sleep(1);
        }
        double elapsed = (System.nanoTime() - start) / 1e6;
        if (!read) return new Frame(elapsed, null, null, null);
        var depth = completed.depth();
        long[] bits = new long[depth.length];
        for (int i = 0; i < depth.length; i++) bits[i] = Float.floatToRawIntBits(depth[i]);
        return new Frame(elapsed, completed.argb(), bits, completed);
    }

    private void preserve(Frame frame, String label) throws Exception {
        var colors = ByteBuffer.allocate(frame.color().length * Integer.BYTES);
        for (int color : frame.color()) colors.putInt(color);
        var depth = ByteBuffer.allocate(frame.depth().length * Long.BYTES);
        for (long sample : frame.depth()) depth.putLong(sample);
        receipt.append(label).append("_rgb=").append(sha256(colors)).append('\n');
        receipt.append(label).append("_depth=").append(sha256(depth)).append('\n');
        if (useGpu) {
            camera.pinCompletedGpuFrame(frame.gpu());
            camera.drawNetwork(map, List.of(), -1, 2.5);
        }
        ImageIO.write(camera.image(), "png", output.resolve(label + ".png").toFile());
    }

    private static String sha256(ByteBuffer bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes.array()));
    }

    private int projectedPixel(double x, double z) {
        var p = camera.editorProjection(x, 0, z);
        if (p == null || p[0] < 0 || p[0] >= WIDTH || p[1] < 0 || p[1] >= HEIGHT) return -1;
        return (int)p[1] * WIDTH + (int)p[0];
    }

    private void saveDirectionalSamples(Frame west, Frame east) throws Exception {
        var points = new StringBuilder("x,z,west_rgb,east_rgb\n");
        for (int column = -38; column <= 38; column++) {
            for (int row = -38; row <= 38; row++) {
                double x = TARGET_X + (column + .5) / 96;
                double z = TARGET_Z + (row + .5) / 96;
                pose(-1, true);
                int fromWest = projectedPixel(x, z);
                pose(1, true);
                int fromEast = projectedPixel(x, z);
                if (fromWest >= 0 && fromEast >= 0) points.append(String.format(Locale.ROOT, "%.7f,%.7f,%06x,%06x%n",
                    x, z, west.color()[fromWest] & 0xffffff, east.color()[fromEast] & 0xffffff));
            }
        }
        Files.writeString(output.resolve("world-samples.csv"), points);
    }

    private void textureStats() throws Exception {
        var gpu = GpuWorldRenderer.active();
        var textures = gpu.getClass().getMethod("textureStats").invoke(gpu);
        var mips = gpu.getClass().getMethod("mipStats").invoke(gpu);
        receipt.append("cold_texture_bytes=").append(textures.getClass().getMethod("uploadedBytes").invoke(textures)).append('\n');
        receipt.append("cold_mip_chains=").append(mips.getClass().getMethod("builtChains").invoke(mips)).append('\n');
        receipt.append("cold_mip_estimated_extra_bytes=")
            .append(mips.getClass().getMethod("extraRgbaBytesEstimate").invoke(mips)).append('\n');
    }

    private void run(int samples) throws Exception {
        var cold = draw(true);
        if (useGpu) textureStats();
        times.append(String.format(Locale.ROOT, "cold,%.6f%n", cold.ms()));
        preserve(cold, "west");
        for (int i = 0; i < 10; i++) draw(false);
        for (int i = 0; i < samples; i++) times.append(String.format(Locale.ROOT, "warm,%.6f%n", draw(false).ms()));
        pose(1, true);
        var east = draw(true);
        preserve(east, "east");
        pose(-1, false);
        preserve(draw(true), "lamp-off");
        saveDirectionalSamples(cold, east);
        Files.writeString(output.resolve("receipt.txt"), receipt);
        Files.writeString(output.resolve("frames.csv"), times);
        System.out.print(receipt);
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 3 || (!args[1].equals("software") && !args[1].equals("gpu")))
            throw new IllegalArgumentException("Usage: MorrowFloorNormalReview OUTPUT (software|gpu) WARM_SAMPLES");
        Path output = Files.createDirectories(Path.of(args[0]));
        int samples = Integer.parseInt(args[2]);
        if (samples < 1) throw new IllegalArgumentException("WARM_SAMPLES must be positive");
        if (args[1].equals("software")) {
            new MorrowFloorNormalReview(output, false).run(samples);
            return;
        }
        Class<?> desktop = Class.forName("org.beckenburg.gpu.GpuDesktop");
        var start = desktop.getDeclaredMethod("startGpu");
        start.setAccessible(true);
        var stop = desktop.getDeclaredMethod("stopReviewGpu");
        stop.setAccessible(true);
        start.invoke(null);
        try {
            new MorrowFloorNormalReview(output, true).run(samples);
        } finally {
            stop.invoke(null);
        }
    }
}
