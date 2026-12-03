package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import javax.imageio.ImageIO;

/** Runs the real packaged geometry in matching stock and baked-material cameras. */
public final class MorrowEntranceBakeReview {
    private static final HouseMap.Site SITE = HouseMap.Site.MORROW;

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static boolean sameCorner(GlbProps.Vertex a, GlbProps.Vertex b) {
        return a.x() == b.x() && a.y() == b.y() && a.z() == b.z()
            && a.nx() == b.nx() && a.ny() == b.ny() && a.nz() == b.nz();
    }

    private static SceneRenderer camera() {
        var view = new SceneRenderer();
        view.setRenderSize(640, 400);
        view.roomLights = new RoomLighting();
        view.x = 26.7;
        view.z = 51.4;
        view.eyeHeight = 1.62;
        view.yaw = 2.55;
        view.pitch = -.42;
        view.lamp = true;
        return view;
    }

    private static void draw(SceneRenderer view, HouseMap map) {
        view.drawNetwork(map, List.of(), -1, 2.5);
    }

    private static int[] pixels(SceneRenderer view) {
        return view.image().getRGB(0, 0, 640, 400, null, 0, 640);
    }

    private static GpuWorldRenderer.Result completed(SceneRenderer view, HouseMap map) throws Exception {
        draw(view, map);
        var gpu = GpuWorldRenderer.active();
        long id = view.submittedGpuFrameId(), deadline = System.nanoTime() + 30_000_000_000L;
        while (gpu.latest() == null || gpu.latest().frameId() != id) {
            if (System.nanoTime() > deadline) throw new AssertionError("Waiting for OpenGL frame " + id);
            Thread.sleep(1);
        }
        return gpu.latest();
    }

    public static void main(String[] args) throws Exception {
        Path output = Files.createDirectories(Path.of(args[0]));
        System.clearProperty("beckenburg.review.morrowEntranceFinish");
        var base = SurveyedNativeLevel.load("wld-14", "lightstation", "morrow", "coast");
        var stock = new HouseMap(SITE, base.level(), WorldTerrainSurface.of(base.level()), base.scene());
        System.setProperty("beckenburg.review.morrowEntranceFinish", "true");
        var baked = new HouseMap(SITE);
        check(stock.level().equals(baked.level()), "Finish must preserve the ordinary gameplay revision");
        var earlier = stock.nativeInvestigation().model().triangles();
        var finished = baked.nativeInvestigation().model().triangles();
        check(earlier.size() == finished.size(), "Triangle count must be exact");
        int refinished = 0;
        for (int i = 0; i < earlier.size(); i++) {
            var a = earlier.get(i);
            var b = finished.get(i);
            check(sameCorner(a.a(), b.a()) && sameCorner(a.b(), b.b()) && sameCorner(a.c(), b.c()),
                "Finish modified the model positions or geometry normals");
            if (RuntimeTextureMipPolicy.bakedFloor(b.material())) refinished++;
        }
        check(refinished == 2, "Apply the bake to the exact two foyer walking-face triangles, found " + refinished);
        var previous = camera();
        var current = camera();
        draw(previous, stock);
        draw(current, baked);
        int changed = 0;
        int[] original = pixels(previous), candidate = pixels(current);
        for (int i = 0; i < original.length; i++) if (original[i] != candidate[i]) changed++;
        check(changed > 1500 && Arrays.equals(previous.depths(), current.depths()),
            "Software must paint the actual floor without changing depth, changed=" + changed);
        ImageIO.write(previous.image(), "png", output.resolve("entrance-stock-software.png").toFile());
        ImageIO.write(current.image(), "png", output.resolve("entrance-baked-software.png").toFile());
        System.out.println("PASS software finish changed " + changed + " pixels, identical full depth");
        if (args.length < 2) return;

        Class<?> desktop = Class.forName("org.beckenburg.gpu.GpuDesktop");
        var start = desktop.getDeclaredMethod("startGpu");
        start.setAccessible(true);
        var stop = desktop.getDeclaredMethod("stopReviewGpu");
        stop.setAccessible(true);
        start.invoke(null);
        try {
            var stockView = camera();
            var bakedView = camera();
            var oldFrame = completed(stockView, stock);
            var newFrame = completed(bakedView, baked);
            var gpu = GpuWorldRenderer.active();
            var mips = gpu.getClass().getMethod("mipStats").invoke(gpu);
            long chains = ((Number)mips.getClass().getMethod("builtChains").invoke(mips)).longValue();
            long extra = ((Number)mips.getClass().getMethod("extraRgbaBytesEstimate").invoke(mips)).longValue();
            check(chains == 1 && extra == RuntimeTextureMipPolicy.extraRgbaBytes(768, 1152),
                "Build precisely the entrance floor chain, got " + mips);
            check(Arrays.equals(oldFrame.depth(), newFrame.depth()), "OpenGL full depth must match");
            stockView.pinCompletedGpuFrame(oldFrame);
            draw(stockView, stock);
            bakedView.pinCompletedGpuFrame(newFrame);
            draw(bakedView, baked);
            check(!Arrays.equals(pixels(stockView), pixels(bakedView)), "OpenGL draws the unique floor finish");
            ImageIO.write(stockView.image(), "png", output.resolve("entrance-stock-opengl.png").toFile());
            ImageIO.write(bakedView.image(), "png", output.resolve("entrance-baked-opengl.png").toFile());
            System.out.println("PASS " + gpu.rendererDescription() + ", matching depth and " + extra + " estimated mip bytes");
        } finally {
            stop.invoke(null);
        }
    }
}
