package unity.rendering.items.knife;

import java.util.Arrays;

/** A solid thing made by leading a cross-section along a line. Four corners to a face, with normals and places on a texture. */
public final class Mesh {
    /** x, y, z, the normal, u and v of each corner. */
    public static final int STRIDE = 8;

    /**
     * A place on the line.
     *
     * @param up the direction, in the plane of the knife, that the cross-section stands in
     * @param above how far it reaches that way, below the other way, thick to both sides */
    public record Station(float x, float y, float upX, float upY, float above, float below, float thick, float u) {}

    /** The part of the texture that's used, and how much it shines. */
    public record Skin(float u0, float v0, float u1, float v1, float shine) {}

    private float[] data = new float[STRIDE * 4 * 64];
    private float[] shine = new float[64], light = new float[64];
    private int faces;

    public int faces() {
        return faces;
    }

    public float at(int face, int corner, int what) {
        return data[(face * 4 + corner) * STRIDE + what];
    }

    /** From 0 for wood to 1 for polished steel. */
    public float shine(int face) {
        return shine[face];
    }

    /** What its colour is multiplied by, from 0 to 1. */
    public float light(int face) {
        return light[face];
    }

    /**
     * A small block of one colour, standing on its corner as squares of a picture that lies from corner to corner do.
     *
     * @param half half the length of a side, and {@code thick} how far it reaches to the front and to the back
     * @param open which sides are seen: upper left, upper right, lower right and lower left once the blade points along +x
     * @param u    the place on the skin its colour comes from
     */
    Mesh block(float x, float y, float half, float thick, boolean[] open, Skin skin, float u, float v, float lit) {
        float far = half * (float) Math.sqrt(2);
        // Its four corners: up, right, down, left of the picture's own squares are across the corners here.
        float[][] at = {{x, y + far}, {x + far, y}, {x, y - far}, {x - far, y}};
        float tu = skin.u0 + (skin.u1 - skin.u0) * u, tv = skin.v0 + (skin.v1 - skin.v0) * v;
        for (int side = -1; side <= 1; side += 2) {
            int f = add(0);
            light[f] = lit;
            for (int i = 0; i < 4; i++) put(f, i, at[i][0], at[i][1], side * thick, 0, 0, side, tu, tv);
        }
        // From one corner to the next: the picture's upper, right, lower and left side.
        for (int i = 0; i < 4; i++) {
            if (!open[i]) continue;
            float[] a = at[i], b = at[(i + 1) % 4];
            float nx = (a[0] + b[0]) / 2 - x, ny = (a[1] + b[1]) / 2 - y, n = (float) Math.hypot(nx, ny);
            int f = add(0);
            light[f] = lit * 0.86f;
            put(f, 0, a[0], a[1], thick, nx / n, ny / n, 0, tu, tv);
            put(f, 1, a[0], a[1], -thick, nx / n, ny / n, 0, tu, tv);
            put(f, 2, b[0], b[1], -thick, nx / n, ny / n, 0, tu, tv);
            put(f, 3, b[0], b[1], thick, nx / n, ny / n, 0, tu, tv);
        }
        return this;
    }

    private void put(int face, int corner, float... all) {
        System.arraycopy(all, 0, data, (face * 4 + corner) * STRIDE, STRIDE);
    }

    /** @param section corners of the cross-section as {across, thickness}, both from -1 to 1, going round */
    public Mesh loft(Station[] line, float[][] section, boolean closed, Skin skin) {
        int n = line.length, m = section.length, spans = closed ? n : n - 1;
        for (int k = 0; k < m; k++) {
            float[] p = section[k], q = section[(k + 1) % m];
            float[][] normals = new float[spans][];
            for (int i = 0; i < spans; i++) normals[i] = normal(line[i], line[(i + 1) % n], p, q);
            for (int i = 0; i < spans; i++) {
                int next = (i + 1) % n;
                float[] here = normals[i];
                if (here == null) continue;
                float[] before = i > 0 ? normals[i - 1] : closed ? normals[spans - 1] : null, after = i + 1 < spans ? normals[i + 1] : closed ? normals[0] : null;
                float[] first = blend(here, before), second = blend(here, after);
                float ua = line[i].u, ub = closed && next == 0 ? 1 : line[next].u;
                int f = add(skin.shine);
                corner(f, 0, line[i], p, first, ua, skin);
                corner(f, 1, line[i], q, first, ua, skin);
                corner(f, 2, line[next], q, second, ub, skin);
                corner(f, 3, line[next], p, second, ub, skin);
            }
        }
        if (!closed) {
            cap(line[0], section, line[1], skin);
            cap(line[n - 1], section, line[n - 2], skin);
        }
        return this;
    }

    /** One flat face. {@code corners} are x and y of each, going round, with u from {@code 0} to {@code 1} and v downwards in that order: left top, left bottom, right bottom, right top. */
    public Mesh quad(float[][] corners, float z, Skin skin) {
        float[] n = {0, 0, Math.signum(z)};
        int f = add(skin.shine);
        for (int i = 0; i < 4; i++) {
            Station s = new Station(corners[i][0], corners[i][1], 0, 1, 0, 0, 1, 0);
            corner(f, i, s, new float[] {i == 0 || i == 3 ? 1 : -1, z}, n, i < 2 ? 0 : 1, skin);
        }
        return this;
    }

    /** Another one's faces, moved. */
    public Mesh add(Mesh other, float dx, float dy, float dz) {
        for (int i = 0; i < other.faces; i++) {
            int f = add(other.shine[i]);
            light[f] = other.light[i];
            System.arraycopy(other.data, i * 4 * STRIDE, data, f * 4 * STRIDE, 4 * STRIDE);
            for (int c = 0; c < 4; c++) {
                int at = (f * 4 + c) * STRIDE;
                data[at] += dx;
                data[at + 1] += dy;
                data[at + 2] += dz;
            }
        }
        return this;
    }

    private static float[] point(Station s, float[] c) {
        float h = c[0] >= 0 ? c[0] * s.above : c[0] * s.below;
        return new float[] {s.x + s.upX * h, s.y + s.upY * h, c[1] * s.thick};
    }

    /** Pointing away from the inside, or null for a face without a size. */
    private static float[] normal(Station a, Station b, float[] p, float[] q) {
        float[] ap = point(a, p), aq = point(a, q), bp = point(b, p), bq = point(b, q);
        float[] n = cross(sub(bq, ap), sub(bp, aq));
        if (!unit(n)) return null;
        float mx = (a.x + b.x) / 2, my = (a.y + b.y) / 2;
        float out = n[0] * ((ap[0] + aq[0] + bp[0] + bq[0]) / 4 - mx) + n[1] * ((ap[1] + aq[1] + bp[1] + bq[1]) / 4 - my) + n[2] * (ap[2] + aq[2] + bp[2] + bq[2]) / 4;
        if (out < 0) for (int i = 0; i < 3; i++) n[i] = -n[i];
        return n;
    }

    /** Round where the line bends a little, and with an edge where it bends much. */
    private static float[] blend(float[] a, float[] b) {
        if (b == null || a[0] * b[0] + a[1] * b[1] + a[2] * b[2] < 0.72f) return a;
        float[] n = {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
        return unit(n) ? n : a;
    }

    private void cap(Station s, float[][] section, Station inward, Skin skin) {
        if (s.above + s.below < 1e-4f || s.thick < 1e-4f) return;
        float[] n = {s.x - inward.x, s.y - inward.y, 0};
        if (!unit(n)) return;
        int m = section.length;
        for (int k = 1; k + 1 < m; k += 2) {
            int f = add(skin.shine);
            corner(f, 0, s, section[0], n, s.u, skin);
            corner(f, 1, s, section[k], n, s.u, skin);
            corner(f, 2, s, section[k + 1], n, s.u, skin);
            corner(f, 3, s, section[(k + 2) % m], n, s.u, skin);
        }
    }

    private int add(float shines) {
        if ((faces + 1) * STRIDE * 4 > data.length) {
            data = Arrays.copyOf(data, data.length * 2);
            shine = Arrays.copyOf(shine, shine.length * 2);
            light = Arrays.copyOf(light, light.length * 2);
        }
        shine[faces] = shines;
        light[faces] = 1;
        return faces++;
    }

    private void corner(int face, int corner, Station s, float[] c, float[] n, float u, Skin skin) {
        int at = (face * 4 + corner) * STRIDE;
        float[] p = point(s, c);
        data[at] = p[0];
        data[at + 1] = p[1];
        data[at + 2] = p[2];
        data[at + 3] = n[0];
        data[at + 4] = n[1];
        data[at + 5] = n[2];
        data[at + 6] = skin.u0 + (skin.u1 - skin.u0) * Math.clamp(u, 0, 1);
        data[at + 7] = skin.v0 + (skin.v1 - skin.v0) * (1 - c[0]) / 2;
    }

    private static float[] sub(float[] a, float[] b) {
        return new float[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static float[] cross(float[] a, float[] b) {
        return new float[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static boolean unit(float[] v) {
        float l = (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (l < 1e-9f) return false;
        for (int i = 0; i < 3; i++) v[i] /= l;
        return true;
    }
}
