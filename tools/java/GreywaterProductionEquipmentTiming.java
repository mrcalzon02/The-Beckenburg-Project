package org.beckenburg;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Small matched headless software sample. The driver runs in a fresh JVM each time. */
public final class GreywaterProductionEquipmentTiming {
    private static double ms(long nanos) {
        return nanos / 1_000_000.0;
    }

    public static void main(String[] args) {
        if (args.length != 1 || !List.of("locked", "overlay", "packaged").contains(args[0])) {
            throw new IllegalArgumentException("GreywaterProductionEquipmentTiming <locked|overlay|packaged>");
        }
        String production = "beckenburg.review.greywaterProductionEquipment";
        if (args[0].equals("packaged")) System.setProperty(production, "true");
        else System.clearProperty(production);
        System.setProperty("beckenburg.review.greywaterSiteFinishes", "true");
        long start = System.nanoTime();
        var map = new HouseMap(HouseMap.Site.GREYWATER);
        double load = ms(System.nanoTime() - start);
        if (!map.valid()) throw new IllegalStateException("Invalid exact Greywater map");
        for (var door : map.nativeInvestigation().doors()) {
            map.toggleDoor(door.spec().portal().id(), System.nanoTime() - 2_000_000_000L);
        }
        var renderer = new SceneRenderer();
        renderer.setRenderSize(880, 552);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.setLampHardware(EquipmentTiers.Tier.III, false);
        renderer.roomLights = new RoomLighting();
        renderer.environmentLight = 1.12;
        renderer.lamp = true;
        renderer.eyeHeight = 1.62;
        double[] samples = new double[24];
        double cold = 0;
        for (int i = 0; i < 30; i++) {
            double angle = i * .25;
            renderer.x = 37.6 + .18 * Math.sin(angle);
            renderer.z = 43.9 + .20 * Math.cos(angle);
            renderer.yaw = Math.atan2(42.2 - renderer.x, 43.9 - renderer.z);
            renderer.pitch = Math.atan2(.99 - renderer.eyeHeight,
                Math.hypot(42.2 - renderer.x, 43.9 - renderer.z));
            start = System.nanoTime();
            renderer.drawNetwork(map, List.of(), -1, 2.5);
            double elapsed = ms(System.nanoTime() - start);
            if (i == 0) cold = elapsed;
            if (i >= 6) samples[i - 6] = elapsed;
        }
        Arrays.sort(samples);
        System.out.printf(Locale.ROOT, "RESULT\t%s\t%.3f\t%.3f\t%.3f\t%.3f%n",
            map.level().revision(), load, cold, (samples[11] + samples[12]) / 2, samples[21]);
    }
}
