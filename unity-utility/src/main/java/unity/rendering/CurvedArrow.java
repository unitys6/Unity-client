package unity.rendering;

import unity.gui.themes.Theme;

/** A curved, glowing arrow that grows out of the middle of the screen, as thin as a hair where it starts. */
public final class CurvedArrow {
    private static final int POINTS = 26;
    private final float[] x = new float[POINTS], y = new float[POINTS], wide = new float[POINTS], thin = new float[POINTS], soft = new float[POINTS];
    private final int[] body = new int[POINTS], light = new int[POINTS], glow = new int[POINTS];

    /**
     * @param dx    where it points, with dy of length one
     * @param from  how far from the middle it starts
     * @param to    how far from the middle its tip is
     * @param bend  how far round the middle it starts, in radians: 0 is a straight one
     * @param size  1 is the usual one
     * @param glows 0 to 1
     * @param pulse where along it a light runs, 0 to 1, or less than nothing for none
     */
    public void draw(Canvas c, float cx, float cy, float dx, float dy, float from, float to, float bend, float size, float glows, float pulse, int color) {
        float head = Math.min(9.5f * size, (to - from) * 0.45f), end = to - head * 0.72f, long_ = end - from;
        if (long_ < 2) return;
        // It starts off to the side and is straight on course once it gets to the tip.
        float s = (float) Math.sin(bend), k = (float) Math.cos(bend);
        float ax = cx + (dx * k - dy * s) * from, ay = cy + (dx * s + dy * k) * from;
        float mx = cx + dx * (from + long_ * 0.42f), my = cy + dy * (from + long_ * 0.42f), ex = cx + dx * end, ey = cy + dy * end;
        int bright = Theme.mix(color, 0xFFFFFFFF, 0.62f);
        for (int i = 0; i < POINTS; i++) {
            float t = i / (POINTS - 1f), u = 1 - t, there = pulse < 0 ? 0 : (float) Math.exp(-(t - pulse) * (t - pulse) * 90);
            x[i] = u * u * ax + 2 * u * t * mx + t * t * ex;
            y[i] = u * u * ay + 2 * u * t * my + t * t * ey;
            wide[i] = (0.5f + 2.9f * t) * size;
            thin[i] = (0.1f + 0.9f * t) * size * (1 + there * 0.8f);
            soft[i] = wide[i] * 0.4f;
            float in = Math.min(1, t * 2.6f);
            body[i] = Theme.fade(color, in);
            light[i] = Theme.fade(bright, in * (0.55f + 0.45f * there));
            glow[i] = Theme.fade(color, in * glows * (0.34f + 0.3f * there));
        }
        float pixel = c.pixel(), tx = cx + dx * to, ty = cy + dy * to, half = head * 0.56f, bx = tx - dx * head, by = ty - dy * head;
        if (glows > 0) {
            c.ribbon(x, y, soft, glow, 6.5f * size);
            c.glow(tx - dx * head * 0.5f, ty - dy * head * 0.5f, head * 2.1f, Theme.fade(color, 0.42f * glows));
        }
        c.ribbon(x, y, wide, body, pixel);
        // Two halves that meet in the middle, with barbs that sweep back.
        c.wedge(tx, ty, bx - dy * half - dx * head * 0.12f, by + dx * half - dy * head * 0.12f, ex, ey, pixel, color);
        c.wedge(tx, ty, bx + dy * half - dx * head * 0.12f, by - dx * half - dy * head * 0.12f, ex, ey, pixel, color);
        c.ribbon(x, y, thin, light, pixel);
    }
}
