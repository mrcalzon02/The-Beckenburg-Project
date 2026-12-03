package org.beckenburg;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import javax.imageio.ImageIO;

/** Run stock and baked arms in fresh JVMs against the same packaged Manor revision. */
public final class BlackthornKitchenBakeReview {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static String digest(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static SceneRenderer camera() {
        var view = new SceneRenderer();
        view.setRenderSize(640, 400);
        view.roomLights = new RoomLighting();
        view.x = 33.2;
        view.z = 26.4;
        view.eyeHeight = 1.62;
        view.yaw = -2.6;
        view.pitch = -.44;
        view.lamp = true;
        return view;
    }

    private static void draw(SceneRenderer view, HouseMap map) {
        view.drawNetwork(map, List.of(), -1, 2.5);
    }

    public static void main(String[] args) throws Exception {
        Path output = Files.createDirectories(Path.of(args[0]));
        boolean bake = Boolean.parseBoolean(args[1]);
        System.setProperty("beckenburg.review.mansionNative", "true");
        System.setProperty("beckenburg.review.blackthornKitchenFinish", Boolean.toString(bake));
        var map = new HouseMap(HouseMap.Site.MANSION);
        var scene = map.nativeInvestigation();
        check(scene != null, "Review the pointer to the actual measured Manor");
        long treated = scene.model().triangles().stream()
            .filter(triangle -> RuntimeTextureMipPolicy.bakedFloor(triangle.material())).count();
        check(treated == (bake ? 2 : 0), "Unexpected treated kitchen surfaces " + treated);
        var view = camera();
        var room = scene.spaceAt(view.x, 0, view.z);
        check(map.traversable(view.x, 0, view.z) && room != null && room.id().equals("kitchen"),
            "Camera must use the real, supported Manor kitchen");

        draw(view, map);
        var depths = ByteBuffer.allocate(view.depths().length * Double.BYTES);
        for (double depth : view.depths()) depths.putDouble(depth);
        ImageIO.write(view.image(), "png", output.resolve("kitchen-software.png").toFile());
        System.out.println("REVISION " + map.level().revision());
        System.out.println("SOFTWARE_DEPTH " + digest(depths.array()));
        if (args.length < 3) return;

        Class<?> desktop = Class.forName("org.beckenburg.gpu.GpuDesktop");
        var start = desktop.getDeclaredMethod("startGpu");
        start.setAccessible(true);
        var stop = desktop.getDeclaredMethod("stopReviewGpu");
        stop.setAccessible(true);
        start.invoke(null);
        try {
            view = camera();
            draw(view, map);
            var gpu = GpuWorldRenderer.active();
            long id = view.submittedGpuFrameId(), deadline = System.nanoTime() + 30_000_000_000L;
            while (gpu.latest() == null || gpu.latest().frameId() != id) {
                if (System.nanoTime() > deadline) throw new AssertionError("Waiting for OpenGL frame " + id);
                Thread.sleep(1);
            }
            var frame = gpu.latest();
            var mip = gpu.getClass().getMethod("mipStats").invoke(gpu);
            int chains = ((Number)mip.getClass().getMethod("builtChains").invoke(mip)).intValue();
            long bytes = ((Number)mip.getClass().getMethod("extraRgbaBytesEstimate").invoke(mip)).longValue();
            check(chains == (bake ? 1 : 0) && bytes == (bake ? RuntimeTextureMipPolicy.extraRgbaBytes(1024, 1024) : 0),
                "Unexpected kitchen mip work " + mip);
            var gpuDepth = ByteBuffer.allocate(frame.depth().length * Float.BYTES);
            for (float depth : frame.depth()) gpuDepth.putFloat(depth);
            view.pinCompletedGpuFrame(frame);
            draw(view, map);
            ImageIO.write(view.image(), "png", output.resolve("kitchen-opengl.png").toFile());
            System.out.println("OPENGL_DEPTH " + digest(gpuDepth.array()));
            System.out.println("OPENGL_MIPS " + chains + " " + bytes + " " + gpu.rendererDescription());
        } finally {
            stop.invoke(null);
        }
    }
}
