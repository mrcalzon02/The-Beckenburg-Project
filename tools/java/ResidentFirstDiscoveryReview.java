package org.beckenburg;

import com.sun.management.ThreadMXBean;
import java.awt.image.BufferedImage;
import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.gpu.GpuDesktop;
import org.beckenburg.gpu.OpenGlWorldRenderer;

/** Replays cold resident preparation and physical OpenGL color/depth controls. */
public final class ResidentFirstDiscoveryReview {
    private static final int COLD_STORE_DOOR = 1004;
    private static final Camera PROCESS = new Camera(38.6, 48.9, 42.35, .85, 43.3);
    private static final Camera COLD_STORE = new Camera(56, 34.10, 57.8, .65, 29.2);
    private static final Camera THRESHOLD = new Camera(44.50, 35.00, 52.00, 1.20, 35.00);
    private static final Camera CANDLES = new Camera(22, 11.6, 22, 1.95, 8.25);
    private static final Camera CHAPEL_WINDOW = new Camera(28.50, 20.10, 34, 2.35, 20);

    private record Camera(double x, double z, double aimX, double aimY, double aimZ) {}
    private record Capture(String stage, double cpu, double elapsed, double geometry, long allocated,
            long rays, long normalRays, long triangles, long bytes, long reusedBytes, String rgb, String depth) {}

    private ResidentFirstDiscoveryReview() {}

    public static void main(String[] args) throws Exception {
        if (args.length == 3 && args[0].equals("--compare")) {
            compareFrames(Path.of(args[1]), Path.of(args[2]));
            return;
        }
        if (args.length != 2 || !List.of("greywater", "parish").contains(args[1])) {
            throw new IllegalArgumentException("ResidentFirstDiscoveryReview <output> <greywater|parish> or --compare <baseline CSV> <candidate CSV>");
        }
        var output = Files.createDirectories(Path.of(args[0]));
        boolean parish = args[1].equals("parish");
        System.setProperty(parish ? "beckenburg.review.parishDetail" : "beckenburg.review.greywaterProcessingFurnishings", "true");
        var start = GpuDesktop.class.getDeclaredMethod("startGpu");
        var stop = GpuDesktop.class.getDeclaredMethod("stopReviewGpu");
        start.setAccessible(true);
        stop.setAccessible(true);
        try {
            start.invoke(null);
            var gpu = (OpenGlWorldRenderer) GpuWorldRenderer.active();
            var map = new HouseMap(parish ? HouseMap.Site.CHURCH : HouseMap.Site.GREYWATER);
            if (!map.valid() || map.nativeInvestigation() == null) throw new IllegalStateException("Wrong native source");
            var renderer = new SceneRenderer();
            renderer.setRenderSize(768, 480);
            renderer.setPsxPreset(PsxPipeline.Preset.OFF);
            renderer.eyeHeight = HunterPosture.STANDING_EYE;
            renderer.roomLights = new RoomLighting();
            renderer.lamp = true;
            renderer.environmentLight = 1.35;
            renderer.setLampHardware(EquipmentTiers.Tier.III, false);
            var captures = parish ? parish(map, renderer, gpu, output) : greywater(map, renderer, gpu);
            writeFrames(output.resolve("frames.csv"), captures);
            System.out.printf("PASS %s %d exact frames%n", map.level().revision(), captures.size());
        } finally {
            stop.invoke(null);
        }
    }

    private static List<Capture> greywater(HouseMap map, SceneRenderer renderer, OpenGlWorldRenderer gpu) throws Exception {
        var captures = new ArrayList<Capture>();
        for (var door : map.nativeInvestigation().doors()) toggleSettled(map, door.spec().portal().id());
        captures.add(draw("first-processing", PROCESS, map, renderer, gpu, null));
        captures.add(draw("discover-cold-store", COLD_STORE, map, renderer, gpu, null));
        captures.add(draw("warm-cold-store", COLD_STORE, map, renderer, gpu, null));
        var open = draw("cold-threshold", THRESHOLD, map, renderer, gpu, null);
        toggleSettled(map, COLD_STORE_DOOR);
        var closed = draw("closed-threshold", THRESHOLD, map, renderer, gpu, null);
        toggleSettled(map, COLD_STORE_DOOR);
        var reopened = draw("reopened-threshold", THRESHOLD, map, renderer, gpu, null);
        if (open.depth.equals(closed.depth) || !open.depth.equals(reopened.depth)) {
            throw new IllegalStateException("Missing physical door depth change or restoration");
        }
        captures.addAll(List.of(open, closed, reopened));
        return captures;
    }

    private static List<Capture> parish(HouseMap map, SceneRenderer renderer, OpenGlWorldRenderer gpu, Path output) throws Exception {
        renderer.lamp = false;
        renderer.environmentLight = 1;
        var lit = draw("parish-candles-powered", CANDLES, map, renderer, gpu, output);
        renderer.roomLights.setBreaker(false);
        renderer.environmentPowerOn = false;
        var blackout = draw("parish-candles-blackout", CANDLES, map, renderer, gpu, output);
        if (!lit.rgb.equals(blackout.rgb) || !lit.depth.equals(blackout.depth)) {
            throw new IllegalStateException("Parish candle view changed under blackout");
        }
        renderer.lamp = true;
        return List.of(lit, blackout, draw("parish-chapel-windows", CHAPEL_WINDOW, map, renderer, gpu, output));
    }

    private static void toggleSettled(HouseMap map, int door) {
        map.toggleDoor(door, System.nanoTime() - TimeUnit.SECONDS.toNanos(2));
    }

    private static Capture draw(String tag, Camera camera, HouseMap map, SceneRenderer renderer,
            OpenGlWorldRenderer gpu, Path captures) throws Exception {
        if (!HunterPosture.fits(map, new Vec(camera.x, 0, camera.z), false)) {
            throw new IllegalStateException("Unsupported camera " + tag);
        }
        renderer.x = camera.x;
        renderer.z = camera.z;
        renderer.yaw = Math.atan2(camera.aimX - camera.x, camera.aimZ - camera.z);
        renderer.pitch = Math.atan2(camera.aimY - renderer.eyeHeight, Math.hypot(camera.aimX - camera.x, camera.aimZ - camera.z));
        var allocation = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long thread = Thread.currentThread().getId();
        long before = allocation.getThreadAllocatedBytes(thread);
        long started = System.nanoTime();
        renderer.drawNetwork(map, List.of(), -1, 2.5);
        long cpu = System.nanoTime() - started;
        long allocated = allocation.getThreadAllocatedBytes(thread) - before;
        long expected = renderer.submittedGpuFrameId();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        GpuWorldRenderer.Result frame;
        int poll = 0;
        while ((frame = gpu.latest()) == null || frame.frameId() != expected) {
            if (System.nanoTime() >= deadline) throw new IllegalStateException("Missing exact frame " + tag);
            if ((poll++ & 127) == 0) Thread.yield();
            else Thread.onSpinWait();
        }
        long wall = System.nanoTime() - started;
        var diagnostics = renderer.frameDiagnostics();
        var uploads = gpu.uploadStats();
        if (uploads.frameId() != expected || !diagnostics.gpu()) throw new IllegalStateException("Incorrect physical counters " + tag);
        if (captures != null) {
            var image = new BufferedImage(frame.width(), frame.height(), BufferedImage.TYPE_INT_ARGB);
            image.setRGB(0, 0, frame.width(), frame.height(), frame.argb(), 0, frame.width());
            if (!ImageIO.write(image, "png", captures.resolve(tag + ".png").toFile())) throw new IllegalStateException("PNG writer unavailable");
        }
        var color = ByteBuffer.allocate(frame.argb().length * Integer.BYTES);
        for (int argb : frame.argb()) color.putInt(argb);
        var depth = ByteBuffer.allocate(frame.depth().length * Integer.BYTES);
        for (float value : frame.depth()) depth.putInt(Float.floatToRawIntBits(value));
        var digest = MessageDigest.getInstance("SHA-256");
        return new Capture(tag, cpu / 1e6, wall / 1e6, diagnostics.geometryNs() / 1e6, allocated,
            diagnostics.lighting().shadowRays(), diagnostics.lighting().normalRays(), diagnostics.submittedTriangles(),
            uploads.uploadedBytes(), uploads.reusedBytes(), HexFormat.of().formatHex(digest.digest(color.array())),
            HexFormat.of().formatHex(digest.digest(depth.array())));
    }

    private static void writeFrames(Path path, List<Capture> captures) throws Exception {
        try (var out = Files.newBufferedWriter(path)) {
            out.write("stage,cpu_ms,end_to_end_ms,geometry_ms,main_thread_allocated_bytes,shadow_rays,normal_rays,triangles,vertex_uploaded_bytes,vertex_reused_bytes,rgb_sha256,depth_sha256\n");
            for (var frame : captures) {
                out.write(String.format(Locale.ROOT, "%s,%.4f,%.4f,%.4f,%d,%d,%d,%d,%d,%d,%s,%s%n",
                    frame.stage, frame.cpu, frame.elapsed, frame.geometry, frame.allocated, frame.rays, frame.normalRays,
                    frame.triangles, frame.bytes, frame.reusedBytes, frame.rgb, frame.depth));
            }
        }
    }

    private static void compareFrames(Path before, Path after) throws Exception {
        var expected = Files.readAllLines(before);
        var candidate = Files.readAllLines(after);
        if (expected.size() < 2 || expected.size() != candidate.size() || !expected.get(0).equals(candidate.get(0))) {
            throw new IllegalStateException("Frame count or columns differ");
        }
        var header = List.of(expected.get(0).split(","));
        for (String field : List.of("stage", "rgb_sha256", "depth_sha256", "shadow_rays", "normal_rays", "triangles",
                "vertex_uploaded_bytes", "vertex_reused_bytes")) {
            int column = header.indexOf(field);
            if (column < 0) throw new IllegalStateException("Missing parity column " + field);
            for (int row = 1; row < expected.size(); row++) {
                if (!expected.get(row).split(",")[column].equals(candidate.get(row).split(",")[column])) {
                    throw new IllegalStateException("Frame " + row + " differs in " + field);
                }
            }
        }
        System.out.printf("PASS %d matched frames with exact ARGB, depth, rays and VBO counts%n", expected.size() - 1);
    }
}
