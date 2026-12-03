package org.beckenburg;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** Separates archive reads, native collision indexing, and visual decoding in a fresh JVM. */
public final class FarmhouseLoadPhaseReview {
    private static final String ROOT = "/org/beckenburg/sites/farmhouse/";

    private static InputStream resource(String name) {
        var stream = FarmhouseLoadPhaseReview.class.getResourceAsStream(ROOT + name);
        if (stream == null) throw new IllegalArgumentException("Missing packaged Farm resource " + name);
        return stream;
    }

    private static double milliseconds(long start, long end) {
        return (end - start) / 1e6;
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 1 || !List.of("prior", "fitted").contains(args[0]))
            throw new IllegalArgumentException("Usage: FarmhouseLoadPhaseReview prior|fitted");
        String directory = args[0].equals("fitted") ? "domestic/" : "";
        try (var rows = resource("runtime-input.tsv");
             var manifest = resource(directory + "source-hashes.tsv");
             var model = resource(directory + "measured-architecture.glb");
             var collision = resource(directory + "measured-architecture.hcs2")) {
            var stairs = new String(rows.readAllBytes(), StandardCharsets.UTF_8).lines()
                .filter(row -> row.startsWith("STEP\t")).map(row -> row.substring(5)).collect(Collectors.toSet());
            var hashes = new String(manifest.readAllBytes(), StandardCharsets.UTF_8).lines()
                .map(row -> row.split("\t")).collect(Collectors.toMap(row -> row[0], row -> row[1]));
            long start = System.nanoTime();
            byte[] bytes = model.readAllBytes();
            long loaded = System.nanoTime();
            var physics = AuthoredSitePhysics.read(collision, hashes.get("measured-architecture.hcs2"), List.of(), stairs);
            long indexed = System.nanoTime();
            var visual = GlbProps.decodeLevel(bytes);
            long decoded = System.nanoTime();
            System.out.printf(Locale.ROOT, "%s,%d,%d,%d,%.4f,%.4f,%.4f%n", args[0], bytes.length,
                physics.triangleCount(), visual.triangles().size(), milliseconds(start, loaded),
                milliseconds(loaded, indexed), milliseconds(indexed, decoded));
        }
    }
}
