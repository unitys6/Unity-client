package unity.rendering.pictures;

/** Colours as 0xRRGGBB, and the noise that knives, capes and wings are painted with. */
public final class Paint {
    private Paint() {}

    public static int rgb(float r, float g, float b) {
        return byteOf(r) << 16 | byteOf(g) << 8 | byteOf(b);
    }

    public static int byteOf(float v) {
        return Math.clamp(Math.round(v * 255), 0, 255);
    }

    public static int light(int c, float k) {
        return rgb((c >> 16 & 255) / 255f * k, (c >> 8 & 255) / 255f * k, (c & 255) / 255f * k);
    }

    public static int mix(int a, int b, float t) {
        t = Math.clamp(t, 0, 1);
        int r = Math.round((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t), g = Math.round((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t), l = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | l;
    }

    public static int gradient(float t, int... stops) {
        float at = Math.clamp(t, 0, 1) * (stops.length - 1);
        int i = Math.min((int) at, stops.length - 2);
        return mix(stops[i], stops[i + 1], at - i);
    }

    public static float smooth(float from, float to, float v) {
        float t = Math.clamp((v - from) / (to - from), 0, 1);
        return t * t * (3 - 2 * t);
    }

    public static float fract(float v) {
        return v - (float) Math.floor(v);
    }

    public static float hash(int x, int y, int seed) {
        int h = x * 374761393 + y * 668265263 + seed * 1274126177;
        h = (h ^ h >>> 13) * 1103515245;
        return ((h ^ h >>> 16) & 0xFFFF) / 65535f;
    }

    public static float noise(float x, float y, int seed) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        float fx = x - ix, fy = y - iy, sx = fx * fx * (3 - 2 * fx), sy = fy * fy * (3 - 2 * fy);
        float a = hash(ix, iy, seed), b = hash(ix + 1, iy, seed), c = hash(ix, iy + 1, seed), d = hash(ix + 1, iy + 1, seed);
        return a + (b - a) * sx + (c - a) * sy + (a - b - c + d) * sx * sy;
    }

    public static float fractal(float x, float y, int layers, int seed) {
        float sum = 0, size = 0.5f, all = 0;
        for (int i = 0; i < layers; i++, size /= 2, x *= 2.03f, y *= 2.03f) {
            sum += size * noise(x, y, seed + i * 7);
            all += size;
        }
        return sum / all;
    }

    /** 1 on thin winding lines. */
    public static float ridge(float x, float y, int seed) {
        return 1 - Math.abs(2 * noise(x, y, seed) - 1);
    }

    /** The distances to the nearest and the second nearest of points strewn about. */
    public static float[] cells(float x, float y, int seed) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        float first = 9, second = 9;
        for (int a = ix - 1; a <= ix + 1; a++) {
            for (int b = iy - 1; b <= iy + 1; b++) {
                float d = (float) Math.hypot(a + hash(a, b, seed) - x, b + hash(a, b, seed + 1) - y);
                if (d < first) {
                    second = first;
                    first = d;
                } else if (d < second) second = d;
            }
        }
        return new float[] {first, second};
    }

    public static float stars(float x, float y, int seed) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        if (hash(ix, iy, seed + 5) > 0.17f) return 0;
        float dx = x - ix - 0.25f - 0.5f * hash(ix, iy, seed + 6), dy = y - iy - 0.25f - 0.5f * hash(ix, iy, seed + 7), r = 0.08f + 0.17f * hash(ix, iy, seed + 8);
        return smooth(r, r * 0.35f, (float) Math.hypot(dx, dy));
    }
}
