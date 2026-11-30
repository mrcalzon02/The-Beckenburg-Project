package org.beckenburg;

import java.io.IOException;
import javax.imageio.ImageIO;
import org.beckenburg.GlbProps.Triangle;
import org.beckenburg.GlbProps.Vertex;
import org.beckenburg.editor.EditorGlbReader.Document;

/** Binds unique room atlases to the measured walking faces of their source exports. */
final class BakedLevelFloor {
    private static final BakedLevelFloor MORROW = new BakedLevelFloor(
        "beckenburg.review.morrowEntranceFinish", "Morrow antique brass optical housing",
        "Floor foyer", "morrow_keeper_entrance_albedo.png", "Morrow Point Keeper entrance floor",
        768, 1152, 24, 42, 32, 54);
    private static final BakedLevelFloor BLACKTHORN = new BakedLevelFloor(
        "beckenburg.review.blackthornKitchenFinish", "Blackthorn Manor exterior masonry",
        "Floor kitchen", "blackthorn_kitchen_albedo.png", "Blackthorn Manor kitchen floor",
        1024, 1024, 28, 20, 36, 28);

    private final String property, sourceMaterial, node, texture, materialName;
    private final int width, height;
    private final double x0, z0, x1, z1;
    private volatile int material = -1;

    private BakedLevelFloor(String property, String sourceMaterial, String node, String texture,
                            String materialName, int width, int height, double x0, double z0, double x1, double z1) {
        this.property = property;
        this.sourceMaterial = sourceMaterial;
        this.node = node;
        this.texture = texture;
        this.materialName = materialName;
        this.width = width;
        this.height = height;
        this.x0 = x0;
        this.z0 = z0;
        this.x1 = x1;
        this.z1 = z1;
    }

    static BakedLevelFloor active(Document source) {
        if (MORROW.enabled(source)) return MORROW;
        return BLACKTHORN.enabled(source) ? BLACKTHORN : null;
    }

    private boolean enabled(Document source) {
        return Boolean.getBoolean(property)
            && source.materials().stream().anyMatch(m -> m.name().equals(sourceMaterial));
    }

    boolean usesNode(String name) {
        return node.equals(name);
    }

    static boolean ownsMaterial(int id) {
        return id >= 0 && (id == MORROW.material || id == BLACKTHORN.material);
    }

    static boolean ownsMorrowMaterial(int id) {
        return id >= 0 && id == MORROW.material;
    }

    Triangle apply(Triangle triangle) throws IOException {
        var a = triangle.a();
        var b = triangle.b();
        var c = triangle.c();
        double up = (b.z() - a.z()) * (c.x() - a.x()) - (b.x() - a.x()) * (c.z() - a.z());
        if (up <= 1e-8 || !onFinishedFloor(a) || !onFinishedFloor(b) || !onFinishedFloor(c)) return triangle;
        if (material < 0) {
            try (var stream = BakedLevelFloor.class.getResourceAsStream("/org/beckenburg/level-textures/" + texture)) {
                if (stream == null) throw new IOException("Missing floor bake " + texture);
                var image = ImageIO.read(stream);
                if (image == null || image.getWidth() != width || image.getHeight() != height)
                    throw new IOException("Invalid floor bake " + texture);
                material = GlbProps.bakedLevelMaterial(materialName, image);
            }
        }
        return new Triangle(project(a), project(b), project(c), material);
    }

    private boolean onFinishedFloor(Vertex vertex) {
        double margin = .0001;
        return Math.abs(vertex.y()) < margin && vertex.x() >= x0 - margin && vertex.x() <= x1 + margin
            && vertex.z() >= z0 - margin && vertex.z() <= z1 + margin;
    }

    private Vertex project(Vertex vertex) {
        return new Vertex(vertex.x(), vertex.y(), vertex.z(), (vertex.x() - x0) / (x1 - x0),
            (z1 - vertex.z()) / (z1 - z0), vertex.nx(), vertex.ny(), vertex.nz());
    }
}
