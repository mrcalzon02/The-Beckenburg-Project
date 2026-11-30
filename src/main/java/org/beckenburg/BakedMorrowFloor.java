package org.beckenburg;

import java.io.IOException;
import javax.imageio.ImageIO;
import org.beckenburg.GlbProps.Triangle;
import org.beckenburg.GlbProps.Vertex;
import org.beckenburg.editor.EditorGlbReader.Document;

/** The measured Keeper entrance uses a unique, non-repeating finish in review. */
final class BakedMorrowFloor {
    private static volatile int material = -1;

    private BakedMorrowFloor() {}

    static boolean enabled(Document source) {
        return Boolean.getBoolean("beckenburg.review.morrowEntranceFinish")
            && source.materials().stream().anyMatch(m -> m.name().equals("Morrow antique brass optical housing"));
    }

    static boolean ownsMaterial(int id) {
        return id >= 0 && id == material;
    }

    static Triangle apply(Triangle triangle) throws IOException {
        var a = triangle.a();
        var b = triangle.b();
        var c = triangle.c();
        double up = (b.z() - a.z()) * (c.x() - a.x()) - (b.x() - a.x()) * (c.z() - a.z());
        if (up <= 1e-8 || !onFinishedFloor(a) || !onFinishedFloor(b) || !onFinishedFloor(c)) return triangle;
        if (material < 0) {
            try (var stream = BakedMorrowFloor.class.getResourceAsStream(
                    "/org/beckenburg/level-textures/morrow_keeper_entrance_albedo.png")) {
                if (stream == null) throw new IOException("Missing Morrow Point entrance floor bake");
                var image = ImageIO.read(stream);
                if (image == null || image.getWidth() != 768 || image.getHeight() != 1152)
                    throw new IOException("Invalid Morrow Point entrance floor bake");
                material = GlbProps.bakedLevelMaterial("Morrow Point Keeper entrance floor", image);
            }
        }
        return new Triangle(project(a), project(b), project(c), material);
    }

    private static boolean onFinishedFloor(Vertex vertex) {
        return Math.abs(vertex.y()) < .0001 && vertex.x() >= 23.9999 && vertex.x() <= 32.0001
            && vertex.z() >= 41.9999 && vertex.z() <= 54.0001;
    }

    private static Vertex project(Vertex vertex) {
        return new Vertex(vertex.x(), vertex.y(), vertex.z(), (vertex.x() - 24) / 8,
            (54 - vertex.z()) / 12, vertex.nx(), vertex.ny(), vertex.nz());
    }
}
