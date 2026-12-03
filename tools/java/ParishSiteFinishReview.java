package org.beckenburg;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

final class ParishSiteFinishReview {
    private static final int WIDTH = 880, HEIGHT = 580;
    private static final String PREFIX = "Beckenburg site finish / Parish / ";
    private static final List<Pose> POSES = List.of(
        new Pose("nave", new Vec(22,0,22.8), new Vec(22,2.93,9), true),
        new Pose("nave-vault", new Vec(22,0,24.25), new Vec(22,6.15,13.0), true),
        new Pose("chancel-candles", new Vec(22,0,11.6), new Vec(22,2.19,6.0), false),
        new Pose("chancel-blackout", new Vec(22,0,11.6), new Vec(22,2.19,6.0), false),
        new Pose("chapel", new Vec(28.6,0,24.35), new Vec(31.5,3.82,15.4), true),
        new Pose("chapel-glass", new Vec(28.5,0,20.1), new Vec(34,2.35,20), true),
        new Pose("garden-facade", new Vec(38.35,0,17.6), new Vec(34,2.35,17.5), true),
        new Pose("office", new Vec(13.45,0,28.85), new Vec(12.01,.95,27), true),
        new Pose("consultation", new Vec(13.10,0,24.04), new Vec(11.23,.90,24), true),
        new Pose("vestry-wash", new Vec(31.56,0,7.95), new Vec(33.4,.90,8), true),
        new Pose("crypt", new Vec(16,-3,30), new Vec(20,-1.58,28), true),
        new Pose("roof-survey", new Vec(28.4,10.5,24), new Vec(23.5,7.55,20), true)
    );

    private record Pose(String id, Vec eye, Vec target, boolean lamp) {}
    private record Frame(double ms, int[] color, ByteBuffer depth, GpuWorldRenderer.Result gpu) {}

    private final HouseMap map;
    private final SceneRenderer renderer = new SceneRenderer();
    private final boolean gpu;
    private final Path output;
    private final int warmSamples;
    private final StringBuilder receipt = new StringBuilder("pose,color_sha256,depth_sha256,color_classes\n");
    private final StringBuilder times = new StringBuilder("phase,ms\n");

    private ParishSiteFinishReview(Path output, boolean fitted, boolean gpu, int samples) {
        this.output = output;
        this.gpu = gpu;
        warmSamples = samples;
        if (!Boolean.getBoolean("beckenburg.review.parishSiteFinishes")) {
            System.setProperty("beckenburg.review.parishServiceFurnishings", "true");
        }
        map = new HouseMap(HouseMap.Site.CHURCH);
        var scene = map.nativeInvestigation();
        ensure(scene != null && map.valid() && RitualSites.valid(map), "Missing measured Parish");
        ensure(scene.physics().sha256().equals("a46897c7e71dda5331e8878d80a33e3cbd6fe166ca866ea085bfb81e09c98e44"),
            "The paired arms must retain the same exact HCS2");
        long geometry = scene.model().triangles().size();
        long siteMaterials = scene.model().triangles().stream().filter(t -> GlbProps.materialName(t.material()).startsWith(PREFIX)).count();
        ensure(geometry == 38325 && siteMaterials == (fitted ? 12146 : 0),
            "Unexpected scene counts " + geometry + " / " + siteMaterials);
        map.toggleDoor(1508,System.nanoTime()-2_000_000_000L);
        renderer.setRenderSize(WIDTH,HEIGHT);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.roomLights = new RoomLighting();
        renderer.setLampHardware(EquipmentTiers.Tier.III,false);
        renderer.environmentLight = 1.35;
        System.out.println(map.level().revision()+" model triangles "+geometry+" authored "+siteMaterials);
    }

    private void point(Pose pose) {
        Vec start = pose.eye();
        renderer.x = start.x();
        renderer.z = start.z();
        if (pose.id().equals("roof-survey")) {
            renderer.eyeHeight = start.y();
        } else {
            var support = map.nativeInvestigation().physics().support(start.x(),start.z(),start.y(),.22);
            ensure(support != null && map.traversable(start.x(),support.y(),start.z()), "Unsupported viewpoint " + pose.id());
            renderer.eyeHeight = support.y()+HunterPosture.STANDING_EYE;
        }
        renderer.pitch = Math.atan2(pose.target().y()-renderer.eyeHeight, Math.hypot(pose.target().x()-start.x(),pose.target().z()-start.z()));
        renderer.yaw = Math.atan2(pose.target().x()-start.x(),pose.target().z()-start.z());
        renderer.lamp = pose.lamp();
        renderer.roomLights.setBreaker(!pose.id().equals("chancel-blackout"));
        renderer.environmentPowerOn = renderer.roomLights.supplied();
    }

    private Frame frame(boolean collect) throws Exception {
        long start = System.nanoTime();
        renderer.drawNetwork(map,List.of(),-1,2.5);
        if (!gpu) {
            double time = (System.nanoTime()-start)/1e6;
            if (!collect) return new Frame(time,null,null,null);
            var samples = renderer.depths();
            var depth = ByteBuffer.allocate(samples.length * Long.BYTES);
            for (double value : samples) depth.putLong(Double.doubleToRawLongBits(value));
            return new Frame(time,renderer.image().getRGB(0,0,WIDTH,HEIGHT,null,0,WIDTH),depth,null);
        }
        var backend = GpuWorldRenderer.active();
        long id = renderer.submittedGpuFrameId();
        var completed = backend.latest();
        while (completed == null || completed.frameId() != id) {
            if (System.nanoTime()-start > 30_000_000_000L) throw new AssertionError("Waiting for actual GPU frame "+id);
            Thread.sleep(1);
            completed = backend.latest();
        }
        double time = (System.nanoTime()-start)/1e6;
        if (!collect) return new Frame(time,null,null,null);
        var depth = ByteBuffer.allocate(completed.depth().length * Integer.BYTES);
        for (float value : completed.depth()) depth.putInt(Float.floatToRawIntBits(value));
        return new Frame(time,completed.argb(),depth,completed);
    }

    private void archive(Pose pose, Frame frame) throws Exception {
        var colors = ByteBuffer.allocate(frame.color().length * Integer.BYTES);
        for (int color : frame.color()) colors.putInt(color);
        long classes = java.util.Arrays.stream(frame.color()).distinct().count();
        receipt.append(pose.id()).append(',').append(sha(colors)).append(',').append(sha(frame.depth())).append(',').append(classes).append('\n');
        if (gpu) {
            renderer.pinCompletedGpuFrame(frame.gpu());
            renderer.drawNetwork(map,List.of(),-1,2.5);
        }
        ensure(ImageIO.write(renderer.image(),"png",output.resolve(pose.id()+".png").toFile()), "PNG encoder missing");
    }

    private void textureReceipt() throws Exception {
        var driver = GpuWorldRenderer.active();
        var textures = driver.getClass().getMethod("textureStats").invoke(driver);
        var mips = driver.getClass().getMethod("mipStats").invoke(driver);
        var text = driver.rendererDescription()+"\nbase_upload_bytes="+textures.getClass().getMethod("uploadedBytes").invoke(textures)
            +"\nmip_chains="+mips.getClass().getMethod("builtChains").invoke(mips)
            +"\nmip_added_rgba_bytes="+mips.getClass().getMethod("extraRgbaBytesEstimate").invoke(mips)+"\n";
        Files.writeString(output.resolve("gpu.txt"),text);
    }

    private void run() throws Exception {
        Pose first = POSES.get(0);
        point(first);
        Frame cold = frame(true);
        if (gpu) textureReceipt();
        times.append(String.format(Locale.ROOT,"cold,%.6f%n",cold.ms()));
        archive(first,cold);
        for (int i=0;i<10;i++) frame(false);
        for (int i=0;i<warmSamples;i++) times.append(String.format(Locale.ROOT,"warm,%.6f%n",frame(false).ms()));
        for (Pose pose : POSES.subList(1,POSES.size())) {
            point(pose);
            archive(pose,frame(true));
        }
        Files.writeString(output.resolve("frames.csv"),times);
        Files.writeString(output.resolve("capture-hashes.csv"),receipt);
        System.out.println("PASS visual and depth receipt for "+POSES.size()+" Parish viewpoints");
    }

    private static String sha(ByteBuffer source) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(source.array()));
    }

    private static void ensure(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 4 || !List.of("software","gpu").contains(args[1]))
            throw new IllegalArgumentException("ParishSiteFinishReview FITTED (software|gpu) OUTPUT WARM_SAMPLES");
        boolean fit = Boolean.parseBoolean(args[0]), gpu = args[1].equals("gpu");
        Path out = Files.createDirectories(Path.of(args[2]));
        int samples = Integer.parseInt(args[3]);
        if (!gpu) {
            new ParishSiteFinishReview(out,fit,false,samples).run();
        } else {
            var controller = Class.forName("org.beckenburg.gpu.GpuDesktop");
            var start = controller.getDeclaredMethod("startGpu");
            var stop = controller.getDeclaredMethod("stopReviewGpu");
            start.setAccessible(true);
            stop.setAccessible(true);
            start.invoke(null);
            try {
                new ParishSiteFinishReview(out,fit,true,samples).run();
            } finally {
                stop.invoke(null);
            }
        }
    }
}
