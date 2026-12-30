package unity.gui.menu;

import java.util.Random;
import unity.gui.themes.Theme;
import unity.rendering.Canvas;

/** A sky at midnight: stars that drift and twinkle, a moon, now and then a shooting star, and hills of blocks. */
final class NightSky {
    private static final int MOST = 420;

    /** What's shown, each from 0 to 1 or on and off. */
    record Look(float stars, float speed, boolean moon, boolean shooting, boolean hills) {}

    private final float[] x = new float[MOST], y = new float[MOST], size = new float[MOST], depth = new float[MOST], phase = new float[MOST];
    private final int[] tint = new int[MOST];
    private final Random random = new Random();
    private double time, next = 4;
    private float fromX, fromY, wayX, wayY, flown = 2;
    /** Where the mouse is, following it slowly, from -1 to 1. */
    private float leanX, leanY;

    NightSky() {
        Random r = new Random(20250101);
        for (int i = 0; i < MOST; i++) {
            x[i] = r.nextFloat();
            // Fewer towards the horizon.
            y[i] = (float) Math.pow(r.nextFloat(), 1.25);
            depth[i] = 0.25f + 0.75f * r.nextFloat() * r.nextFloat();
            size[i] = 0.35f + 0.75f * depth[i] + (r.nextInt(14) == 0 ? 0.6f : 0);
            phase[i] = r.nextFloat() * 6.283f;
            tint[i] = r.nextInt(5) == 0 ? 0xFFFFE9C9 : r.nextInt(3) == 0 ? 0xFFBFD9FF : 0xFFFFFFFF;
        }
    }

    /** @param mouseX and mouseY from -1 to 1 */
    void draw(Canvas c, float w, float h, float dt, float mouseX, float mouseY, Look look) {
        time += dt * look.speed;
        float ease = 1 - (float) Math.exp(-dt * 2.5f);
        leanX += (mouseX - leanX) * ease;
        leanY += (mouseY - leanY) * ease;
        int top = Theme.mix(0xFF03050C, Theme.background(), 0.5f), low = Theme.mix(Theme.mix(Theme.background2(), Theme.accent(), 0.20f), 0xFF0B1B3A, 0.35f);
        c.gradientV(0, 0, w, h * 0.62f, 0, top, Theme.mix(top, low, 0.62f));
        c.gradientV(0, h * 0.62f, w, h * 0.38f + 1, 0, Theme.mix(top, low, 0.62f), low);
        // The Milky Way, a band of faint light from the lower left to the upper right.
        for (int i = 0; i < 9; i++) {
            float t = i / 8f, wobble = (float) Math.sin(time * 0.05 + i * 1.7) * 0.02f;
            int paint = Theme.fade(i % 3 == 0 ? Theme.accent() : i % 3 == 1 ? Theme.partner() : Theme.accent2(), 0.055f + 0.02f * (float) Math.sin(i * 2.1));
            c.glow(w * (0.02f + t * 0.95f) - leanX * 5, h * (0.74f - t * 0.66f + wobble) - leanY * 4, h * (0.27f + 0.08f * (float) Math.sin(i * 1.3)), paint);
        }
        stars(c, w, h, look.stars);
        // On the left, clear of the logo, with the character on the right.
        if (look.moon) moon(c, Math.max(w * 0.115f, h * 0.09f) - leanX * 9, h * 0.21f - leanY * 6, h * 0.062f);
        if (look.shooting) shooting(c, w, h, dt);
        c.glow(w * 0.5f, h * 1.02f, h * 0.55f, Theme.fade(Theme.accent(), 0.16f));
        if (look.hills) {
            hills(c, w, h, 0.80f, 0.13f, 5, Theme.mix(low, 0xFF05070E, 0.45f), 3, 1);
            hills(c, w, h, 0.87f, 0.09f, 6, Theme.mix(low, 0xFF05070E, 0.70f), 6, 2);
            hills(c, w, h, 0.93f, 0.05f, 8, Theme.mix(low, 0xFF04060B, 0.90f), 10, 3);
        }
    }

    private void stars(Canvas c, float w, float h, float share) {
        float px = c.pixel();
        for (int i = 0; i < MOST * share; i++) {
            float at = (float) ((x[i] + time * 0.0016 * depth[i]) % 1), sx = at * (w + 20) - 10 - leanX * 14 * depth[i], sy = y[i] * h * 0.9f - leanY * 9 * depth[i];
            float bright = (0.30f + 0.70f * depth[i]) * (0.72f + 0.28f * (float) Math.sin(time * (0.7 + depth[i] * 1.6) + phase[i]));
            // They fade out into the haze over the horizon, and near the edge where they come in again.
            bright *= Math.min(1, (1 - sy / (h * 0.92f)) * 2.4f) * Math.min(1, Math.min(at, 1 - at) * 40);
            if (bright <= 0.02f) continue;
            int paint = Theme.fade(tint[i], bright);
            float r = Math.max(px * 0.75f, size[i]);
            if (size[i] > 1.35f) {
                c.glow(sx, sy, r * 6, Theme.fade(paint, 0.35f));
                // Rays, on the brightest only.
                c.line(sx - r * 2.6f, sy, sx, sy, px, Theme.fade(paint, 0), paint);
                c.line(sx + r * 2.6f, sy, sx, sy, px, Theme.fade(paint, 0), paint);
                c.line(sx, sy - r * 2.6f, sx, sy, px, Theme.fade(paint, 0), paint);
                c.line(sx, sy + r * 2.6f, sx, sy, px, Theme.fade(paint, 0), paint);
            }
            c.circle(sx, sy, r * 0.75f, paint);
        }
    }

    private void moon(Canvas c, float x, float y, float r) {
        float breath = 1 + 0.03f * (float) Math.sin(time * 0.6);
        c.glow(x, y, r * 6.5f * breath, Theme.fade(Theme.accent2(), 0.16f));
        c.glow(x, y, r * 3.2f * breath, Theme.fade(Theme.mix(Theme.accent2(), 0xFFFFFFFF, 0.5f), 0.26f));
        c.circle(x, y, r, 0x40101A30);
        c.moon(x, y, r, 0.22f, 0xFFF3F7FF);
    }

    private void shooting(Canvas c, float w, float h, float dt) {
        if (flown > 1.4f) {
            next -= dt;
            if (next > 0) return;
            next = 5 + random.nextDouble() * 9;
            flown = 0;
            fromX = w * (0.15f + 0.7f * random.nextFloat());
            fromY = h * (0.04f + 0.25f * random.nextFloat());
            double angle = Math.toRadians(18 + random.nextInt(26));
            float way = h * (0.35f + 0.25f * random.nextFloat());
            wayX = (float) Math.cos(angle) * way * (random.nextBoolean() ? 1 : -1);
            wayY = (float) Math.sin(angle) * way;
        }
        flown += dt * 1.25f;
        float head = Math.min(1, flown), tail = Math.max(0, flown - 0.35f), light = Math.min(1, flown * 6) * Math.max(0, 1 - Math.max(0, flown - 0.8f) / 0.5f);
        if (light <= 0) return;
        float hx = fromX + wayX * head, hy = fromY + wayY * head;
        c.line(fromX + wayX * tail, fromY + wayY * tail, hx, hy, 1.4f, 0x00FFFFFF, Theme.fade(0xFFFFFFFF, light));
        c.glow(hx, hy, 9, Theme.fade(Theme.accent2(), 0.7f * light));
        c.circle(hx, hy, 1.1f, Theme.fade(0xFFFFFFFF, light));
    }

    /** A row of hills with steps like the ones in the game, and some trees. */
    private void hills(Canvas c, float w, float h, float level, float high, float block, int paint, float lean, int seed) {
        float px = c.pixel(), b = Math.max(px, Math.round(block / px) * px), shift = Math.round((leanX * lean + 14) / px) * px;
        int count = (int) (w / b) + 6 + (int) (28 / b);
        for (int i = 0; i < count; i++) {
            float up = steps(i, seed, h * high / b), at = Math.round((h * level) / px) * px - up * b, left = i * b - shift;
            c.rect(left, at, b, h - at + 4, 0, paint);
            // A tree: a trunk, and leaves in two steps.
            if (hash(i * 31 + seed * 977) % 9 == 0 && steps(i - 1, seed, h * high / b) == up && steps(i + 1, seed, h * high / b) == up) {
                c.rect(left + b * 0.25f, at - b * 2, b * 0.5f, b * 2, 0, paint);
                c.rect(left - b, at - b * 3.4f, b * 3, b * 1.7f, 0, paint);
                c.rect(left - b * 0.5f, at - b * 4.4f, b * 2, b * 1.1f, 0, paint);
            }
        }
    }

    /** What the character stands on: a mound of the same blocks as the nearest hills, lit along its top. */
    void mound(Canvas c, float x, float y, float wide, float w, float h) {
        float px = c.pixel(), b = Math.max(px, Math.round(8 / px) * px);
        int low = Theme.mix(Theme.mix(Theme.mix(Theme.background2(), Theme.accent(), 0.20f), 0xFF0B1B3A, 0.35f), 0xFF04060B, 0.86f), blocks = Math.max(2, Math.round(wide / 2 / b));
        y = Math.round(y / px) * px;
        c.glow(x, y, wide * 0.8f, Theme.fade(Theme.accent(), 0.20f));
        for (int step = 0; y + step * b < h; step++) {
            int half = blocks + step + step * step / 3;
            float left = Math.round((x - half * b) / px) * px, top = y + step * b;
            c.rect(left, top, half * 2 * b, b + 1, 0, low);
            // The light only falls on what sticks out from under the step above.
            int above = step == 0 ? 0 : blocks + step - 1 + (step - 1) * (step - 1) / 3;
            int light = Theme.fade(Theme.mix(Theme.accent2(), low, 0.35f), Math.max(0, 0.75f - step * 0.22f));
            if (step < 4) {
                c.rect(left, top, (half - above) * b, px, 0, light);
                c.rect(x + above * b, top, (half - above) * b, px, 0, light);
            }
        }
    }

    private static float steps(int i, int seed, float high) {
        double v = Math.sin(i * 0.071 + seed * 2.4) * 0.5 + Math.sin(i * 0.173 + seed * 5.1) * 0.28 + Math.sin(i * 0.39 + seed) * 0.12;
        return Math.round((v * 0.5 + 0.5) * high);
    }

    private static int hash(int n) {
        n = (n ^ 61) ^ (n >>> 16);
        n *= 9;
        n ^= n >>> 4;
        n *= 0x27d4eb2d;
        return (n ^ (n >>> 15)) & 0x7fffffff;
    }
}
