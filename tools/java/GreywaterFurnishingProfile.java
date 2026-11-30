package org.beckenburg;

import com.sun.management.ThreadMXBean;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.gpu.GpuDesktop;
import org.beckenburg.gpu.OpenGlWorldRenderer;

/** Replays the same processing and cold-store views against either packaged Greywater variant. */
public final class GreywaterFurnishingProfile {
    private static final String FITTED_PROPERTY = "beckenburg.review.greywaterProcessingFurnishings";
    private static final int WIDTH = 768;
    private static final int HEIGHT = 480;
    private static final long WAIT_NANOS = TimeUnit.SECONDS.toNanos(15);
    private static final List<Pose> ROUTE = List.of(
        new Pose(38.6, 48.9, 42.35, .85, 43.3), new Pose(36, 48.45, 44.55, .90, 48.2),
        new Pose(36, 41, 42.20, 1, 44.30), new Pose(36, 35, 39.20, .92, 31.66),
        new Pose(39.20, 33.60, 39.20, .92, 31.66), new Pose(39.20, 32.58, 39.20, .92, 31.66),
        new Pose(39.20, 33.60, 42.50, 1.05, 35), new Pose(36, 35, 43, 1.25, 35),
        new Pose(44.5, 35, 51, 1.25, 35), new Pose(48, 35, 55, 1.25, 35),
        new Pose(56, 35, 57.8, .72, 29.2), new Pose(57.8, 32.37, 57.8, .72, 29.2),
        new Pose(57.8, 30.65, 57.8, .72, 29.2));

    private record Pose(double x, double z, double aimX, double aimY, double aimZ) {
        private static double interpolate(double from, double to, double fraction) {
            return from + (to - from) * fraction;
        }

        Pose along(Pose end, double fraction) {
            return new Pose(interpolate(x, end.x, fraction), interpolate(z, end.z, fraction),
                interpolate(aimX, end.aimX, fraction), interpolate(aimY, end.aimY, fraction),
                interpolate(aimZ, end.aimZ, fraction));
        }

        void setCamera(SceneRenderer renderer) {
            renderer.x = x;
            renderer.z = z;
            renderer.yaw = Math.atan2(aimX - x, aimZ - z);
            renderer.pitch = Math.atan2(aimY - renderer.eyeHeight, Math.hypot(aimX - x, aimZ - z));
        }
    }

    private record PlannedFrame(String phase, int index, Pose camera) {}

    private record Sample(PlannedFrame frame, long cpuNs, long readbackNs, long allocatedBytes, long gcMs,
            SceneRenderer.FrameDiagnostics scene, OpenGlWorldRenderer.FrameTiming gpu,
            OpenGlWorldRenderer.UploadStats uploads, OpenGlWorldRenderer.TextureStats textures) {}

    private GreywaterFurnishingProfile() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 3 || !List.of("baseline", "fitted").contains(args[0])
                || !List.of("ordinary", "high-resolution").contains(args[2])) {
            throw new IllegalArgumentException("GreywaterFurnishingProfile <baseline|fitted> <output> <ordinary|high-resolution>");
        }
        System.setProperty(FITTED_PROPERTY, Boolean.toString(args[0].equals("fitted")));
        Path output = Files.createDirectories(Path.of(args[1]));
        boolean highResolution = args[2].equals("high-resolution");

        // Use the ordinary hidden OpenGL worker and its shutdown path from the shaded archive.
        var start = GpuDesktop.class.getDeclaredMethod("startGpu");
        var stop = GpuDesktop.class.getDeclaredMethod("stopReviewGpu");
        start.setAccessible(true);
        stop.setAccessible(true);
        long begin = System.nanoTime();
        try {
            start.invoke(null);
            long contextNs = System.nanoTime() - begin;
            var gpu = (OpenGlWorldRenderer) GpuWorldRenderer.active();
            begin = System.nanoTime();
            var map = new HouseMap(HouseMap.Site.GREYWATER);
            long mapNs = System.nanoTime() - begin;
            var nativeScene = map.nativeInvestigation();
            if (nativeScene == null || !map.valid()) throw new IllegalStateException("Wrong Greywater source");
            long settledAt = System.nanoTime() - TimeUnit.SECONDS.toNanos(2);
            for (var door : nativeScene.doors()) map.toggleDoor(door.spec().portal().id(), settledAt);

            var samples = replay(map, gpu, highResolution);
            Files.writeString(output.resolve("environment.txt"), String.format(Locale.ROOT,
                "arm=%s%nwaiter=%s%nrevision=%s%ncollision_sha=%s%ncollision_triangles=%d%ngpu=%s%njava=%s%nos=%s%nresolution=%dx%d%ncontext_ms=%.3f%nmap_build_ms=%.3f%n",
                args[0], args[2], map.level().revision(), nativeScene.physics().sha256(), nativeScene.physics().triangleCount(),
                gpu.rendererDescription(), System.getProperty("java.runtime.version"), System.getProperty("os.name"),
                WIDTH, HEIGHT, contextNs / 1e6, mapNs / 1e6));
            writeFrames(output.resolve("frames.csv"), samples);
            System.out.printf("PASS %s %s %d exact physical frames%n", args[0], map.level().revision(), samples.size());
        } finally {
            stop.invoke(null);
        }
    }

    private static List<Sample> replay(HouseMap map, OpenGlWorldRenderer gpu, boolean highResolution) {
        var renderer = new SceneRenderer();
        renderer.setRenderSize(WIDTH, HEIGHT);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.eyeHeight = HunterPosture.STANDING_EYE;
        renderer.roomLights = new RoomLighting();
        renderer.lamp = true;
        renderer.environmentLight = 1.35;
        renderer.setLampHardware(EquipmentTiers.Tier.III, false);
        var allocation = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        var collectors = ManagementFactory.getGarbageCollectorMXBeans();
        long thread = Thread.currentThread().getId();
        var samples = new ArrayList<Sample>();

        for (var frame : plan()) {
            var camera = frame.camera();
            if (!HunterPosture.fits(map, new Vec(camera.x(), 0, camera.z()), false)) {
                throw new IllegalStateException("Unsupported authored camera " + frame);
            }
            camera.setCamera(renderer);
            long allocatedBefore = allocation.getThreadAllocatedBytes(thread);
            long gcBefore = collectionTime(collectors);
            long begin = System.nanoTime();
            renderer.drawNetwork(map, List.of(), -1, 2.5);
            long cpuNs = System.nanoTime() - begin;
            if (!awaitFrame(renderer, gpu, highResolution)) throw new IllegalStateException("Missing physical readback " + frame);
            long readbackNs = System.nanoTime() - begin;

            var diagnostic = renderer.frameDiagnostics();
            var timing = gpu.frameTiming();
            var uploads = gpu.uploadStats();
            var textures = gpu.textureStats();
            long id = renderer.submittedGpuFrameId();
            if (!diagnostic.gpu() || timing.frameId() != id || uploads.frameId() != id || textures.frameId() != id) {
                throw new IllegalStateException("Counters do not belong to completed physical frame " + id);
            }
            samples.add(new Sample(frame, cpuNs, readbackNs, allocation.getThreadAllocatedBytes(thread) - allocatedBefore,
                collectionTime(collectors) - gcBefore, diagnostic, timing, uploads, textures));
        }
        return samples;
    }

    private static boolean awaitFrame(SceneRenderer renderer, OpenGlWorldRenderer gpu, boolean highResolution) {
        if (!highResolution) return renderer.awaitSubmittedGpuPrewarm(WAIT_NANOS, () -> false);
        // The ordinary short park can pick up the Windows timer quantum. This control polls the same frame ID.
        long expected = renderer.submittedGpuFrameId();
        long deadline = System.nanoTime() + WAIT_NANOS;
        for (int polls = 0; System.nanoTime() < deadline; polls++) {
            var frame = gpu.latest();
            if (frame != null && frame.frameId() == expected) return true;
            if ((polls & 127) == 0) Thread.yield();
            else Thread.onSpinWait();
        }
        return false;
    }

    private static long collectionTime(List<GarbageCollectorMXBean> collectors) {
        return collectors.stream().mapToLong(GarbageCollectorMXBean::getCollectionTime).sum();
    }

    private static List<PlannedFrame> plan() {
        var plan = new ArrayList<PlannedFrame>();
        var processing = ROUTE.get(0);
        var coldStore = ROUTE.get(ROUTE.size() - 1);
        plan.add(new PlannedFrame("cold", 0, processing));
        for (String phase : List.of("discover", "prime", "motion1", "motion2")) addMotion(plan, phase);
        for (int i = 0; i < 20; i++) plan.add(new PlannedFrame("still-process", i, processing));
        plan.add(new PlannedFrame("relocate", 0, coldStore));
        for (int i = 0; i < 20; i++) plan.add(new PlannedFrame("still-cold-store", i, coldStore));
        return plan;
    }

    private static void addMotion(List<PlannedFrame> plan, String phase) {
        int index = 0;
        for (int i = 1; i < ROUTE.size(); i++) {
            for (int step = 1; step <= 5; step++) {
                plan.add(new PlannedFrame(phase, index++, ROUTE.get(i - 1).along(ROUTE.get(i), step / 5.0)));
            }
        }
        for (int i = ROUTE.size() - 2; i >= 0; i--) {
            for (int step = 1; step <= 5; step++) {
                plan.add(new PlannedFrame(phase, index++, ROUTE.get(i + 1).along(ROUTE.get(i), step / 5.0)));
            }
        }
    }

    private static void writeFrames(Path path, List<Sample> samples) throws Exception {
        try (var csv = Files.newBufferedWriter(path)) {
            csv.write("mode,frame,x,z,aim_x,aim_y,aim_z,cpu_ms,e2e_ms,build_ms,geometry_ms,gl_issue_ms,gl_total_ms,gl_transfer_ms,"
                + "cpu_alloc,gc_ms,submitted_triangles,light_samples,shadow_rays,light_cache_hits,invalidated_cells,vertex_uploaded_bytes,"
                + "vertex_reused_bytes,uploaded_batches,reused_batches,texture_upload_bytes\n");
            for (var sample : samples) {
                var frame = sample.frame();
                var camera = frame.camera();
                var diagnostics = sample.scene();
                var lighting = diagnostics.lighting();
                var gpu = sample.gpu();
                var uploads = sample.uploads();
                csv.write(String.format(Locale.ROOT,
                    "%s,%d,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d%n",
                    frame.phase(), frame.index(), camera.x(), camera.z(), camera.aimX(), camera.aimY(), camera.aimZ(),
                    sample.cpuNs() / 1e6, sample.readbackNs() / 1e6, diagnostics.sceneBuildNs() / 1e6, diagnostics.geometryNs() / 1e6,
                    gpu.drawIssueNs() / 1e6, gpu.totalNs() / 1e6, gpu.readbackAndCopyNs() / 1e6, sample.allocatedBytes(), sample.gcMs(),
                    diagnostics.submittedTriangles(), lighting.samples(), lighting.shadowRays(), lighting.cacheHits(), lighting.invalidatedCells(),
                    uploads.uploadedBytes(), uploads.reusedBytes(), uploads.uploadedBatches(), uploads.reusedBatches(), sample.textures().uploadedBytes()));
            }
        }
    }
}
