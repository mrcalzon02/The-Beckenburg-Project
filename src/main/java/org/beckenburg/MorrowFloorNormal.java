package org.beckenburg;

import java.io.IOException;
import javax.imageio.ImageIO;

/** Tangent normals for the single metre-projected Keeper entrance atlas. */
public final class MorrowFloorNormal {
    public static final String OPT_IN_PROPERTY = "beckenburg.experimental.morrowEntranceNormal";
    public static final int WIDTH = 768, HEIGHT = 1152;
    public static final float WEST = 24, SOUTH = 54, SPAN_X = 8, SPAN_Z = 12;

    private MorrowFloorNormal() {}

    public static boolean enabled() {
        return Boolean.getBoolean(OPT_IN_PROPERTY);
    }

    private static final class Atlas {
        private static final int[] PIXELS = read();

        private static int[] read() {
            try (var stream = MorrowFloorNormal.class.getResourceAsStream(
                    "/org/beckenburg/level-textures/morrow_keeper_entrance_normal.png")) {
                if (stream == null) throw new IOException("Missing Morrow Point entrance normals");
                var image = ImageIO.read(stream);
                if (image == null || image.getWidth() != WIDTH || image.getHeight() != HEIGHT)
                    throw new IOException("Invalid Morrow Point entrance normals");
                return image.getRGB(0, 0, WIDTH, HEIGHT, null, 0, WIDTH);
            } catch (IOException invalid) {
                throw new IllegalStateException("Cannot read the Morrow Point normal atlas", invalid);
            }
        }
    }

    /** Upload row zero corresponds to v=0, matching the baked diffuse sampler. */
    public static int uploadRgb(int column, int row) {
        return Atlas.PIXELS[(HEIGHT - 1 - row) * WIDTH + column] & 0xffffff;
    }

    static double lampFactor(double u, double v, double eyeX, double eyeY, double eyeZ) {
        int column = Math.max(0, Math.min(WIDTH - 1, (int) (u * WIDTH)));
        int row = GlbProps.imageRow(v, HEIGHT, false, 33071);
        int rgb = Atlas.PIXELS[row * WIDTH + column];
        int nx = ((rgb >>> 16) & 255) - 128;
        int ny = ((rgb >>> 8) & 255) - 128;
        int nz = (rgb & 255) - 128;
        if (nx == 0 && ny == 0) return 1;

        // U points east, V points north, and the floor's geometric normal is up.
        double lx = eyeX - (WEST + u * SPAN_X);
        double ly = (SOUTH - v * SPAN_Z) - eyeZ;
        double lz = eyeY;
        double lightLength = Math.sqrt(lx * lx + ly * ly + lz * lz);
        if (lightLength == 0) return 1;
        double normalLength = Math.sqrt(nx * nx + ny * ny + nz * nz);
        double mapped = Math.max(0, (nx * lx + ny * ly + nz * lz) / (normalLength * lightLength));
        double flat = Math.max(0, lz / lightLength);
        return 1 + mapped - flat;
    }
}
