package unity.rendering.wear;

/** Distances to simple shapes, for painting with smooth edges. Positive inside. */
final class Shapes {
    private Shapes() {}

    static float length(float x, float y) {
        return (float) Math.sqrt(x * x + y * y);
    }

    /** How far a place is from a line through points, x and y one after the other. {@code at[0]} says where on it that is, from 0 to 1. */
    static float line(float x, float y, float[] p, float[] at) {
        float nearest = 99;
        int parts = p.length / 2 - 1;
        for (int i = 0; i < parts; i++) {
            float ax = p[i * 2], ay = p[i * 2 + 1], ex = p[i * 2 + 2] - ax, ey = p[i * 2 + 3] - ay;
            if (ex == 0 && ey == 0) continue;
            float t = Math.clamp(((x - ax) * ex + (y - ay) * ey) / (ex * ex + ey * ey), 0, 1);
            float d = length(x - ax - ex * t, y - ay - ey * t);
            if (d < nearest) {
                nearest = d;
                at[0] = (i + t) / parts;
            }
        }
        return nearest;
    }

    /** A bow from one point to another, pulled towards a third. */
    static float[] bow(float ax, float ay, float cx, float cy, float bx, float by) {
        int n = 10;
        float[] out = new float[(n + 1) * 2];
        for (int i = 0; i <= n; i++) {
            float t = i / (float) n, u = 1 - t;
            out[i * 2] = u * u * ax + 2 * u * t * cx + t * t * bx;
            out[i * 2 + 1] = u * u * ay + 2 * u * t * cy + t * t * by;
        }
        return out;
    }

    /** Rounds off the corners between points that go round. */
    static float[] curve(float... p) {
        int n = p.length / 2, parts = 6;
        float[] out = new float[p.length * parts];
        for (int i = 0; i < n; i++) for (int k = 0; k < parts; k++) for (int c = 0; c < 2; c++) {
            float a = p[Math.floorMod(i - 1, n) * 2 + c], b = p[i * 2 + c], d = p[(i + 1) % n * 2 + c], e = p[(i + 2) % n * 2 + c], t = k / (float) parts;
            out[(i * parts + k) * 2 + c] = 0.5f * (2 * b + (d - a) * t + (2 * a - 5 * b + 4 * d - e) * t * t + (3 * b - a - 3 * d + e) * t * t * t);
        }
        return out;
    }

    /** The distance to the nearest edge. Corners as x and y one after the other. */
    static float polygon(float x, float y, float[] p) {
        float nearest = 9;
        boolean in = false;
        for (int i = 0, j = p.length - 2; i < p.length; j = i, i += 2) {
            float ax = p[i], ay = p[i + 1], bx = p[j], by = p[j + 1], ex = bx - ax, ey = by - ay;
            if (ex == 0 && ey == 0) continue;
            float t = Math.clamp(((x - ax) * ex + (y - ay) * ey) / (ex * ex + ey * ey), 0, 1);
            nearest = Math.min(nearest, length(x - ax - ex * t, y - ay - ey * t));
            if (ay > y != by > y && x < ex * (y - ay) / ey + ax) in = !in;
        }
        return in ? nearest : -nearest;
    }
}
