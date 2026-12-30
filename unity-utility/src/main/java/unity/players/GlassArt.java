package unity.players;

import unity.gui.themes.Theme;
import unity.rendering.pictures.Painted.Pixels;

/** Paints a player's skin, or a piece of armour, as if it were made of glass: clear, with bright edges and shine across it. */
final class GlassArt {
    /** Dots for each of the skin's own. */
    private static final int FINE = 8, SKIN = 64;
    /** Under this Minecraft leaves a dot out altogether. */
    private static final double LEAST = 0.115;
    /** Where each part begins on the skin, and how wide, high and deep it is. Arms are 3 wide on slim figures. */
    private static final int[][] PARTS = {{0, 0, 8, 8, 8}, {16, 16, 8, 12, 4}, {40, 16, 4, 12, 4}, {32, 48, 4, 12, 4}, {0, 16, 4, 12, 4}, {16, 48, 4, 12, 4}};

    private GlassArt() {}

    /** @param clear 0 to 1: how little of the glass itself is seen @param shine 0 to 1: of its edges and reflections */
    static Pixels skin(boolean slim, int tint, double clear, double shine) {
        int size = SKIN * FINE;
        int[] out = new int[size * size];
        for (int i = 0; i < PARTS.length; i++) {
            int[] p = PARTS[i];
            int u = p[0], v = p[1], w = slim && (i == 2 || i == 3) ? 3 : p[2], h = p[3], d = p[4];
            int[][] faces = {{u + d, v, w, d}, {u + d + w, v, w, d}, {u, v + d, d, h}, {u + d, v + d, w, h}, {u + d + w, v + d, d, h}, {u + d + w + d, v + d, w, h}};
            for (int[] f : faces) face(out, size, f, tint, clear, shine);
        }
        return new Pixels(size, size, out);
    }

    private static void face(int[] out, int size, int[] f, int tint, double clear, double shine) {
        for (int y = 0; y < f[3] * FINE; y++) for (int x = 0; x < f[2] * FINE; x++) {
            double a = (x + 0.5) / FINE, b = (y + 0.5) / FINE, edge = Math.min(Math.min(a, f[2] - a), Math.min(b, f[3] - b));
            double rim = Math.exp(-edge * 4.2), inner = 0.35 * Math.exp(-Math.pow((edge - 0.95) * 5, 2));
            // Two bands of light from corner to corner, and a sheen that's stronger towards the top.
            double across = a * 0.9 + b * 0.55, bands = band(across, f[2] * 0.55, 0.55) + 0.55 * band(across, f[2] * 0.55 + 1.7, 0.22), sheen = 0.25 * (1 - b / f[3]);
            double light = Math.min(1, rim + inner + shine * (0.75 * bands + 0.35 * sheen));
            double solid = 0.12 + 0.30 * (1 - clear) + shine * (0.80 * rim + 0.30 * inner + 0.42 * bands + 0.10 * sheen);
            out[((f[1] * FINE) + y) * size + f[0] * FINE + x] = dot(tint, light, solid);
        }
    }

    private static double band(double at, double middle, double wide) {
        double t = (at - middle) / wide;
        return Math.exp(-t * t);
    }

    private static int dot(int tint, double light, double solid) {
        int alpha = (int) Math.round(Math.clamp(solid, LEAST, 0.97) * 255);
        return alpha << 24 | Theme.mix(0xFF000000 | tint, 0xFFFFFFFF, (float) Math.clamp(light, 0, 1)) & 0xFFFFFF;
    }

    /** A picture of armour as glass: as clear as the skin, with an edge wherever it ends or its shade jumps. */
    static Pixels armor(int w, int h, int[] argb, int tint, double clear, double shine) {
        int k = Math.max(1, 256 / w);
        int[] out = new int[w * k * h * k];
        for (int y = 0; y < h * k; y++) for (int x = 0; x < w * k; x++) {
            int sx = x / k, sy = y / k, own = argb[sy * w + sx];
            if (own >>> 24 < 26) continue;
            double a = (x % k + 0.5) / k, b = (y % k + 0.5) / k, edge = 1;
            for (int side = 0; side < 4; side++) {
                int nx = sx + (side == 0 ? -1 : side == 1 ? 1 : 0), ny = sy + (side == 2 ? -1 : side == 3 ? 1 : 0);
                boolean ends = nx < 0 || ny < 0 || nx >= w || ny >= h || argb[ny * w + nx] >>> 24 < 26;
                double away = side == 0 ? a : side == 1 ? 1 - a : side == 2 ? b : 1 - b;
                if (ends) edge = Math.min(edge, away);
                else if (Math.abs(bright(argb[ny * w + nx]) - bright(own)) > 0.16) edge = Math.min(edge, away + 0.35);
            }
            double rim = Math.exp(-edge * 4), shade = bright(own), sheen = band((sx + a) * 0.9 + (sy + b) * 0.55 - Math.floor(((sx + a) * 0.9 + (sy + b) * 0.55) / 9) * 9, 4, 0.9);
            // Its own colour stays a little, so that diamond still looks different from gold.
            int color = Theme.mix(0xFF000000 | tint, 0xFF000000 | own & 0xFFFFFF, 0.55f);
            out[y * w * k + x] = dot(color, rim * 0.9 + shine * 0.7 * sheen + 0.25 * shade, 0.16 + 0.30 * (1 - clear) + 0.12 * shade + shine * (0.65 * rim + 0.35 * sheen));
        }
        return new Pixels(w * k, h * k, out);
    }

    private static double bright(int p) {
        return ((p >> 16 & 255) * 0.30 + (p >> 8 & 255) * 0.59 + (p & 255) * 0.11) / 255;
    }
}
