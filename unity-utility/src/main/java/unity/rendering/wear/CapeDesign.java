package unity.rendering.wear;

import static unity.rendering.pictures.Paint.*;

/** How a cape is painted: its pattern in two colours, its emblem, its trim and how it's cut below. */
public final class CapeDesign {
    public enum Pattern { FADE, PLAIN, NIGHT_SKY, NEBULA, STRIPES, CHEVRONS, CHECKERS, SCALES, FLAMES, WAVES, YOUR_PICTURE }

    public enum Cut { STRAIGHT, SWALLOWTAIL, ROUND, RAGGED }

    /** Somebody's own picture, as 0xAARRGGBB. */
    public record Picture(String name, int width, int height, int[] argb) {}

    public record Wish(Pattern pattern, int first, int second, Emblem emblem, int sign, boolean trim, Cut cut, Picture picture) {}

    /** The outer side on the left, the lining on the right. Each is as wide as ten to sixteen of its height. */
    public static final int SIDE = 320, HEIGHT = 512, WIDTH = SIDE * 2;

    private CapeDesign() {}

    public static int[] paint(Wish w) {
        int[] out = new int[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < SIDE; x++) {
            float u = (x + 0.5f) / SIDE, v = (y + 0.5f) / HEIGHT, edge = edge(u, v, w.cut);
            int alpha = edge > 0 ? 0xFF000000 : 0;
            out[y * WIDTH + x] = alpha | outer(u, v, edge, w);
            // From within it's seen the other way round.
            out[y * WIDTH + WIDTH - 1 - x] = alpha | lining(u, v, edge, w);
        }
        return out;
    }

    /** Only the emblem, for it to glow in the dark. */
    public static int[] glow(Wish w) {
        int[] out = new int[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < SIDE; x++) {
            float in = emblem((x + 0.5f) / SIDE, (y + 0.5f) / HEIGHT, w), near = smooth(-0.30f, 0, in);
            out[y * WIDTH + x] = Math.round(255 * Math.max(smooth(-0.012f, 0.012f, in), 0.35f * near * near)) << 24 | w.sign & 0xFFFFFF;
        }
        return out;
    }

    /** How far from the edge, in parts of the width; below 0 there's no cloth. */
    private static float edge(float u, float v, Cut cut) {
        float down = 1.6f, x = Math.abs(u - 0.5f), y = v * down, side = 0.5f - x, end = switch (cut) {
            case STRAIGHT -> down;
            case SWALLOWTAIL -> down - 0.30f * (1 - 2 * x);
            case ROUND -> down - 0.36f + 0.36f * (float) Math.sqrt(Math.max(0, 1 - 4 * x * x));
            case RAGGED -> down - 0.30f * Math.abs(fract(u * 4.5f + 0.35f * noise(u * 7, 1, 41)) * 2 - 1) * (0.45f + 0.55f * noise(u * 5, 9, 42)) - 0.05f * noise(u * 40, 3, 43);
        };
        return Math.min(side, (end - y) * (cut == Cut.STRAIGHT || cut == Cut.ROUND ? 1 : 0.85f));
    }

    private static float emblem(float u, float v, Wish w) {
        // As wide as half of the cape, a little above its middle.
        return w.emblem.inside((u - 0.5f) / 0.31f, (v * 1.6f - 0.66f) / 0.31f);
    }

    private static int outer(float u, float v, float edge, Wish w) {
        int c = pattern(u, v, w);
        float in = emblem(u, v, w);
        if (in > -0.2f) {
            c = light(c, 1 - 0.45f * smooth(-0.16f, 0.02f, in));
            // Embroidered: raised, with threads across it.
            float thread = 0.92f + 0.12f * (float) Math.sin((u * 1.0f + v * 1.6f) * 420), raised = 0.80f + 0.28f * smooth(0, 0.07f, in);
            c = mix(c, light(w.sign & 0xFFFFFF, thread * raised), smooth(-0.012f, 0.012f, in));
        }
        if (w.trim) {
            float band = smooth(0.052f, 0.046f, edge), stitch = smooth(0.006f, 0.003f, Math.abs(edge - 0.062f)) * (Math.sin((u + v * 1.6f) * 150) > -0.2 ? 1 : 0);
            int trim = light(w.sign & 0xFFFFFF, 0.74f + 0.30f * smooth(0, 0.026f, edge) * smooth(0.052f, 0.026f, edge) + 0.05f * (float) Math.sin((u - v * 1.6f) * 500));
            c = mix(mix(c, trim, band), trim, 0.7f * stitch);
        }
        return cloth(c, u, v);
    }

    private static int lining(float u, float v, float edge, Wish w) {
        int c = light(mix(w.first & 0xFFFFFF, w.second & 0xFFFFFF, 0.18f), 0.62f);
        if (w.trim) c = mix(c, light(w.sign & 0xFFFFFF, 0.55f), smooth(0.052f, 0.046f, edge));
        return cloth(c, u, v);
    }

    /** Threads up and down and across, and folds that are a little darker. */
    private static int cloth(int c, float u, float v) {
        float weave = 0.5f + 0.25f * (float) Math.sin(u * 900) + 0.25f * (float) Math.sin(v * 1440), folds = fractal(u * 5, v * 1.6f, 3, 17);
        return light(c, 0.90f + 0.06f * weave + 0.12f * folds);
    }

    private static int pattern(float u, float v, Wish w) {
        int a = w.first & 0xFFFFFF, b = w.second & 0xFFFFFF;
        float x = u - 0.5f, y = v * 1.6f;
        return switch (w.pattern) {
            case PLAIN -> a;
            case FADE -> mix(a, b, smooth(0.30f, 1.05f, v + 0.05f * (noise(u * 6, v * 9, 3) - 0.5f)));
            case NIGHT_SKY -> {
                int c = mix(light(a, 0.55f), mix(a, b, 0.55f), smooth(0.2f, 1.1f, v + 0.10f * fractal(u * 4, y * 4, 3, 5)));
                float far = stars(u * 26, y * 26, 7), near = stars(u * 11 + 3, y * 11, 8);
                yield mix(mix(c, 0xC9DBFF, 0.7f * far), 0xFFFFFF, near);
            }
            case NEBULA -> {
                float warp = fractal(u * 3, y * 3, 4, 11), cloud = fractal(u * 2.4f + warp * 1.8f, y * 2.4f - warp * 1.4f, 5, 12), light = smooth(0.42f, 0.78f, cloud), lane = smooth(0.80f, 0.97f, ridge(u * 3 + warp * 2, y * 3, 13));
                int c = mix(light(a, 0.40f), b, light);
                c = mix(c, mix(a, 0xFFFFFF, 0.55f), 0.55f * smooth(0.60f, 0.85f, cloud));
                yield mix(light(c, 1 - 0.35f * lane), 0xFFFFFF, Math.max(stars(u * 22, y * 22, 14), 0.8f * stars(u * 40, y * 40, 15)));
            }
            case STRIPES -> mix(a, b, smooth(-0.02f, 0.02f, Math.abs(fract((u + y) * 2.5f) - 0.5f) - 0.25f));
            case CHEVRONS -> mix(a, b, smooth(-0.02f, 0.02f, Math.abs(fract((y - Math.abs(x) * 0.9f) * 2.6f) - 0.5f) - 0.25f));
            case CHECKERS -> mix(a, b, (Math.floorMod((int) Math.floor(u * 5), 2) == Math.floorMod((int) Math.floor(y * 5), 2)) ? 0 : 1);
            case SCALES -> {
                // Rows of scales from below upwards: each covers the ones under it.
                float size = 9, best = 0;
                int row = (int) Math.floor(y * size * 1.5f);
                float shade = 0.5f, which = 0;
                for (int r = row + 1; r >= row - 2; r--) {
                    float cx = (Math.floorMod(r, 2) == 0 ? 0 : 0.5f), sx = u * size - cx, fx = sx - (float) Math.floor(sx) - 0.5f, fy = y * size * 1.5f - r;
                    float d = (float) Math.hypot(fx * 2, Math.max(0, fy) / 1.5f * 1.35f);
                    if (fy >= 0 && d < 1 || fy < 0 && fy > -1.2f && Math.abs(fx) < 0.5f && r > row) {
                        if (fy < 0) continue;
                        shade = 1 - d * d;
                        which = hash((int) Math.floor(sx), r, 23);
                        best = 1;
                        break;
                    }
                }
                int c = mix(a, b, 0.15f + 0.45f * smooth(0.1f, 1, v) + 0.35f * (which - 0.5f));
                yield light(c, best == 0 ? 0.5f : 0.62f + 0.55f * (float) Math.sqrt(shade));
            }
            case FLAMES -> {
                // From below, in tongues that end in points.
                float tongue = 0.55f + 0.42f * noise(u * 5, 2, 31) + 0.20f * noise(u * 13 + y, y * 2, 32), high = (1 - v) / tongue + 0.16f * (fractal(u * 7, y * 5 + 3, 4, 33) - 0.5f);
                int c = a;
                c = mix(c, mix(b, light(a, 0.8f), 0.35f), smooth(1.00f, 0.94f, high));
                c = mix(c, b, smooth(0.72f, 0.60f, high));
                yield mix(c, mix(b, 0xFFF3C0, 0.75f), smooth(0.42f, 0.18f, high));
            }
            case WAVES -> {
                float bent = y * 6 + 0.45f * (float) Math.sin(u * 9 + 1.4f * (float) Math.floor(y * 6)) + 0.3f * noise(u * 4, y * 3, 35), in = fract(bent);
                int c = mix(a, b, 0.5f + 0.5f * (float) Math.sin(Math.floor(bent) * 1.7f));
                yield mix(light(c, 0.75f + 0.35f * in), 0xFFFFFF, 0.55f * smooth(0.10f, 0.02f, Math.abs(in - 0.94f)));
            }
            case YOUR_PICTURE -> w.picture == null ? a : picture(u, v, w.picture, a);
        };
    }

    /** A picture that's cut to fit. One laid out like Minecraft's capes, twice as wide as high, gives its outer side. */
    private static int picture(float u, float v, Picture p, int under) {
        float x, y;
        if (p.width == p.height * 2 && p.width % 64 == 0) {
            x = (1 + u * 10) / 64 * p.width;
            y = (1 + v * 16) / 32 * p.height;
        } else {
            float wide = p.width / (float) p.height, k = Math.min(1, 0.625f / wide), l = Math.min(1, wide / 0.625f);
            x = (0.5f + (u - 0.5f) * k) * p.width;
            y = (0.5f + (v - 0.5f) * l) * p.height;
        }
        int c = p.argb[Math.clamp((int) y, 0, p.height - 1) * p.width + Math.clamp((int) x, 0, p.width - 1)];
        return mix(under, c & 0xFFFFFF, (c >>> 24) / 255f);
    }
}
