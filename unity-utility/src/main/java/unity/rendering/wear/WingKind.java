package unity.rendering.wear;

import static unity.rendering.pictures.Paint.*;
import static unity.rendering.wear.Shapes.*;

/**
 * Kinds of wings. Each is painted as the left one, spread out flat: its root is at the left edge and its tip at the
 * right, x and y from 0 to 1. The right one is its mirror image.
 */
public enum WingKind {
    ANGEL(0xF6F8FF, 0xB9C8EA, 27, 25, false, 1.0f, 0.42f) {
        @Override
        int at(float x, float y, int first, int second) {
            // Rows of feathers, the short ones over the long ones.
            for (float[][] row : FEATHERS) for (float[] f : row) {
                int c = feather(x, y, f, first, second);
                if (c != 0) return c;
            }
            return 0;
        }
    },
    DRAGON(0x7E1420, 0x2B0E14, 29, 25, false, 0.8f, 0.44f) {
        @Override
        int at(float x, float y, int first, int second) {
            float claw = polygon(x, y, CLAW);
            if (claw > 0) return 0xFF000000 | light(0xD8CDB8, 0.6f + claw * 28);
            float[] t = {0};
            for (int i = 0; i < BONES.length; i++) {
                float thick = i == 0 ? 0.030f : 0.021f, d = line(x, y, BONES[i], t), r = thick * (i == 0 ? 1.1f - 0.3f * t[0] : 1 - 0.75f * t[0]);
                if (d >= r) continue;
                // Round, with rings where it bends.
                float round = (float) Math.sqrt(1 - d * d / (r * r)), ring = 0.90f + 0.10f * (float) Math.sin(t[0] * 60);
                return 0xFF000000 | light(mix(second, first, 0.35f), (0.45f + 1.0f * round) * ring);
            }
            float skin = polygon(x, y, MEMBRANE);
            if (skin <= 0) return 0;
            float near = 9;
            for (float[] bone : BONES) near = Math.min(near, line(x, y, bone, t));
            float vein = smooth(0.90f, 0.985f, ridge(x * 9 + 2 * noise(x * 5, y * 5, 61), y * 9, 62)), leather = fractal(x * 14, y * 14, 4, 63);
            int c = mix(mix(second, first, 0.25f), first, smooth(0.01f, 0.13f, near));
            c = mix(c, light(second, 0.8f), 0.55f * vein);
            c = light(c, (0.72f + 0.5f * leather) * (0.62f + 0.38f * smooth(0, 0.035f, near)));
            return 0xFF000000 | mix(light(second, 0.7f), c, smooth(0, 0.012f, skin));
        }
    },
    BUTTERFLY(0x3A8CFF, 0x0A0E1C, 24, 28, false, 1.5f, 0.52f) {
        @Override
        int at(float x, float y, int first, int second) {
            float above = polygon(x, y, UPPER), below = polygon(x, y, LOWER), in = Math.max(above, below);
            if (in <= 0) return 0;
            boolean over = above > 0;
            in = over ? above : below;
            float dx = x + 0.02f, dy = y - 0.50f, r = length(dx, dy), turn = (float) Math.atan2(dy, dx);
            // Dark at the rim and along the veins, which run from the root.
            float rim = smooth(0.075f, 0.050f, in), veins = Math.abs(fract(turn * 3.6f + 0.18f * (float) Math.sin(r * 7)) - 0.5f) * r / 3.6f * 1.9f;
            int c = mix(mix(first, 0xFFFFFF, 0.72f), first, smooth(0.05f, 0.42f, r));
            c = mix(c, mix(first, second, 0.35f), smooth(0.45f, 0.95f, r));
            c = light(c, 0.86f + 0.22f * noise(turn * 60, r * 5, 71));
            c = mix(c, second, Math.max(rim, smooth(0.011f, 0.005f, veins) * smooth(0.06f, 0.16f, r)));
            // Pale spots in the rim, and an eye on the lower one.
            float along = turn * 9.5f, spot = length((fract(along) - 0.5f) * r / 9.5f * 1.0f, in - 0.030f);
            c = mix(c, 0xF4F8FF, smooth(0.0135f, 0.0095f, spot) * smooth(0.30f, 0.42f, r));
            if (!over) {
                float eye = length(x - 0.45f, y - 0.76f);
                c = mix(c, second, smooth(0.075f, 0.068f, eye));
                c = mix(c, mix(first, 0xFFFFFF, 0.6f), smooth(0.050f, 0.043f, eye));
                c = mix(c, second, smooth(0.024f, 0.018f, eye));
            }
            return 0xFF000000 | c;
        }
    },
    FAIRY(0x8FE9FF, 0xE9A8FF, 25, 24, true, 2.6f, 0.52f) {
        @Override
        int at(float x, float y, int first, int second) {
            int out = 0;
            for (float[] lobe : LOBES) {
                float in = polygon(x, y, lobe);
                if (in <= 0) continue;
                // A net of veins in a skin like a soap bubble.
                float[] net = cells(x * 15 + 0.6f * noise(x * 6, y * 6, 81), y * 15, 82);
                float vein = smooth(0.10f, 0.03f, net[1] - net[0]), rim = smooth(0.016f, 0.004f, in), film = noise(x * 3.2f, y * 4.1f, 83) + 0.35f * x;
                int c = mix(mix(first, second, smooth(0.25f, 0.85f, film)), 0xFFFFFF, 0.25f + 0.5f * Math.max(vein, rim));
                int alpha = Math.round(255 * Math.clamp(0.30f + 0.18f * film + 0.45f * vein + 0.6f * rim, 0, 0.95f));
                if (alpha > out >>> 24) out = alpha << 24 | c;
            }
            return out;
        }
    },
    ENERGY(0x2589FF, 0xA9DBFF, 27, 26, true, 1.0f, 0.46f) {
        @Override
        int at(float x, float y, int first, int second) {
            float light = 0, core = 0;
            float[] t = {0};
            for (float[] blade : BLADES) {
                float d = line(x, y, blade, t), wide = 0.034f * (float) Math.sqrt(Math.max(0, t[0] * 5) < 1 ? t[0] * 5 : 1) * (1 - 0.92f * t[0]) + 0.002f;
                core = Math.max(core, smooth(wide, wide * 0.35f, d));
                float far = d / (0.030f + 0.030f * (1 - t[0]));
                light = Math.max(light, (float) Math.exp(-far * far) * 0.55f);
            }
            float alpha = Math.max(core, light);
            return alpha < 0.012f ? 0 : Math.round(255 * Math.min(alpha, 0.96f)) << 24 | mix(first, mix(second, 0xFFFFFF, 0.45f), core);
        }
    },
    /** Not painted but made of floating shards, see {@link WearLayer}. */
    CRYSTAL(0x4FB4FF, 0xC79BFF, 25, 24, true, 0.8f, 0.46f) {
        @Override
        int at(float x, float y, int first, int second) {
            // What a shard's faces look like: bright edges and streaks across.
            float edge = Math.min(Math.min(x, 1 - x), Math.min(y, 1 - y)), streak = noise((x + y) * 9, (x - y) * 2, 91);
            int c = mix(mix(first, second, y), 0xFFFFFF, Math.max(smooth(0.07f, 0.02f, edge), 0.45f * smooth(0.62f, 0.85f, streak)));
            return Math.round(255 * Math.clamp(0.62f + 0.3f * smooth(0.10f, 0.02f, edge) + 0.15f * streak, 0, 1)) << 24 | c;
        }
    };

    public static final int SIZE = 512;

    /** Their own colours. */
    public final int first, second;
    /** How long and how high they are, in sixteenths of a block. */
    public final float span, chord;
    /** Whether they're lit from within, and let what's behind them shine through. */
    public final boolean glows;
    /** How quickly they beat. */
    public final float beat;
    /** How far down on the picture the root is. */
    public final float root;

    WingKind(int first, int second, float span, float chord, boolean glows, float beat, float root) {
        this.first = first;
        this.second = second;
        this.span = span;
        this.chord = chord;
        this.glows = glows;
        this.beat = beat;
        this.root = root;
    }

    abstract int at(float x, float y, int first, int second);

    /** {@link #SIZE} times {@link #SIZE} colours as 0xAARRGGBB. */
    public int[] paint(int first, int second) {
        int[] out = new int[SIZE * SIZE];
        for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++) {
            int c = at((x + 0.5f) / SIZE, (y + 0.5f) / SIZE, first & 0xFFFFFF, second & 0xFFFFFF);
            // What's clear still has a colour, which edges are blended with.
            out[y * SIZE + x] = c >>> 24 == 0 ? second & 0xFFFFFF : c;
        }
        return out;
    }

    // ---- Shapes ----

    /** Where each feather starts, which way it points, how long and how wide it is, and how bright. The row on top comes first. */
    private static final float[][][] FEATHERS = feathers();
    private static final float[][] BONES = {
        bow(0.0f, 0.46f, 0.10f, 0.16f, 0.32f, 0.12f), bow(0.32f, 0.12f, 0.70f, 0.02f, 0.985f, 0.20f), bow(0.32f, 0.12f, 0.70f, 0.24f, 0.90f, 0.62f), bow(0.32f, 0.12f, 0.54f, 0.42f, 0.64f, 0.90f), bow(0.32f, 0.12f, 0.36f, 0.48f, 0.33f, 0.95f)};
    private static final float[] CLAW = curve(0.29f, 0.12f, 0.27f, 0.05f, 0.31f, 0.0f, 0.315f, 0.05f, 0.35f, 0.10f);
    private static final float[] MEMBRANE = membrane();
    private static final float[] UPPER = curve(0.0f, 0.50f, 0.10f, 0.32f, 0.34f, 0.12f, 0.66f, 0.03f, 0.92f, 0.06f, 0.965f, 0.19f, 0.86f, 0.38f, 0.66f, 0.54f, 0.40f, 0.58f, 0.14f, 0.55f);
    private static final float[] LOWER = curve(0.0f, 0.51f, 0.20f, 0.53f, 0.46f, 0.57f, 0.64f, 0.66f, 0.66f, 0.80f, 0.56f, 0.91f, 0.50f, 0.985f, 0.43f, 0.93f, 0.28f, 0.88f, 0.12f, 0.72f);
    private static final float[][] LOBES = {
        curve(0.0f, 0.52f, 0.20f, 0.36f, 0.50f, 0.14f, 0.82f, 0.03f, 0.965f, 0.09f, 0.90f, 0.25f, 0.62f, 0.42f, 0.28f, 0.52f), curve(0.0f, 0.53f, 0.26f, 0.52f, 0.60f, 0.53f, 0.86f, 0.62f, 0.90f, 0.73f, 0.72f, 0.76f, 0.40f, 0.68f, 0.14f, 0.58f),
        curve(0.0f, 0.54f, 0.16f, 0.62f, 0.34f, 0.76f, 0.44f, 0.90f, 0.38f, 0.965f, 0.24f, 0.88f, 0.10f, 0.70f)};
    private static final float[][] BLADES = {
        bow(0.09f, 0.45f, 0.30f, 0.06f, 0.92f, 0.09f), bow(0.10f, 0.46f, 0.38f, 0.17f, 0.90f, 0.29f), bow(0.11f, 0.47f, 0.40f, 0.29f, 0.81f, 0.49f), bow(0.11f, 0.485f, 0.37f, 0.42f, 0.67f, 0.68f), bow(0.10f, 0.50f, 0.28f, 0.53f, 0.49f, 0.82f), bow(0.09f, 0.51f, 0.18f, 0.61f, 0.29f, 0.90f)};

    private static float[][][] feathers() {
        // The arm goes up from the root and out to the tip; everything hangs on it.
        float[] arm = arm();
        float[][] tiny = row(arm, 17, 0.02f, 0.90f, 0.15f, 0.085f, 0.036f, 0.060f, 1.06f), small = row(arm, 15, 0.02f, 0.94f, 0.12f, 0.17f, 0.043f, 0.12f, 1.0f);
        float[][] middle = row(arm, 14, 0.03f, 0.97f, 0.08f, 0.31f, 0.046f, 0.26f, 0.94f), large = row(arm, 16, 0.04f, 1.0f, 0.02f, 0.44f, 0.042f, 0.47f, 0.88f);
        return new float[][][] {tiny, small, middle, large};
    }

    private static float[] arm() {
        float[] a = bow(0.03f, 0.46f, 0.06f, 0.14f, 0.33f, 0.11f), b = bow(0.33f, 0.11f, 0.50f, 0.07f, 0.64f, 0.13f), all = new float[a.length + b.length - 2];
        System.arraycopy(a, 0, all, 0, a.length);
        System.arraycopy(b, 2, all, a.length, b.length - 2);
        return all;
    }

    /** Feathers side by side, from the tip inwards so that the outer ones lie on top. */
    private static float[][] row(float[] arm, int n, float from, float to, float above, float shortest, float wide, float longest, float bright) {
        float[][] out = new float[n][];
        for (int i = 0; i < n; i++) {
            float t = to + (from - to) * i / (n - 1), at = t * (arm.length / 2 - 1);
            int k = Math.min((int) at, arm.length / 2 - 2);
            float x = arm[k * 2] + (arm[k * 2 + 2] - arm[k * 2]) * (at - k), y = arm[k * 2 + 1] + (arm[k * 2 + 3] - arm[k * 2 + 1]) * (at - k);
            // Down near the body, outwards at the tip.
            double turn = Math.toRadians(98 - 92 * Math.pow(t, 2.1));
            float length = (shortest + (longest - shortest) * (float) Math.pow(t, 1.4)) * (1 - 0.32f * (float) Math.pow(t, 5));
            out[i] = new float[] {x, y - above * 0.10f, (float) Math.cos(turn), (float) Math.sin(turn), length * (0.96f + 0.08f * hash(i, n, 51)), wide * (0.9f + 0.35f * t), bright * (0.97f + 0.06f * hash(i, n, 52))};
        }
        return out;
    }

    private static int feather(float x, float y, float[] f, int first, int second) {
        float dx = x - f[0], dy = y - f[1], along = (dx * f[2] + dy * f[3]) / f[4], across = (dy * f[2] - dx * f[3]) / f[5];
        if (along < -0.06f || along > 1 || Math.abs(across) > 1) return 0;
        // A little bent, round at the end.
        across += 0.35f * along * along;
        float end = along < 0.72f ? 1 : (float) Math.sqrt(Math.max(0, 1 - Math.pow((along - 0.72f) / 0.28f, 2))), wide = end * smooth(-0.06f, 0.10f, along);
        float in = wide - Math.abs(across);
        if (in <= 0) return 0;
        float shaft = smooth(0.10f, 0.04f, Math.abs(across)) * (1 - along), barbs = 0.97f + 0.045f * (float) Math.sin((along * 5 - Math.abs(across) * 0.8f) * 6.3f * f[4] * 9);
        float shade = (0.80f + 0.24f * smooth(0, 0.45f, along)) * (0.76f + 0.24f * smooth(0, 0.30f, in)) * barbs * f[6];
        return 0xFF000000 | light(mix(mix(first, second, 0.75f * smooth(0.45f, 0, along) + 0.25f * smooth(0.6f, 0, in)), 0xFFFFFF, 0.35f * shaft), shade);
    }

    private static float[] membrane() {
        // From the root along the arm to the tips, and back below in bows.
        float[][] parts = {BONES[0], BONES[1], bow(0.985f, 0.20f, 0.80f, 0.36f, 0.90f, 0.62f), bow(0.90f, 0.62f, 0.68f, 0.62f, 0.64f, 0.90f), bow(0.64f, 0.90f, 0.47f, 0.74f, 0.33f, 0.95f), bow(0.33f, 0.95f, 0.22f, 0.72f, 0.0f, 0.78f)};
        int n = 0;
        for (float[] p : parts) n += p.length;
        float[] all = new float[n];
        n = 0;
        for (float[] p : parts) {
            System.arraycopy(p, 0, all, n, p.length);
            n += p.length;
        }
        return all;
    }
}
