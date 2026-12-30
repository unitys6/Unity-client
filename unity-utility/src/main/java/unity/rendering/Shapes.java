package unity.rendering;

import net.minecraft.world.phys.Vec3;
import unity.gui.themes.Theme;

/** Round things made of light, lying in any plane: {@code a} and {@code b} are two directions of length one across it. */
public final class Shapes {
    private static final double TURN = Math.PI * 2;

    private Shapes() {}

    /** A ring with soft edges, or a part of one: it starts at a turn {@code from} and goes on for {@code span} turns. */
    public static void ring(WorldCanvas c, Vec3 at, Vec3 a, Vec3 b, double radius, double width, double soft, int color, double from, double span) {
        int n = Math.max(3, (int) Math.ceil(48 * Math.abs(span)));
        for (int i = 0; i < n; i++) {
            double t0 = TURN * (from + span * i / n), t1 = TURN * (from + span * (i + 1) / n);
            Vec3 p = a.scale(Math.cos(t0)).add(b.scale(Math.sin(t0))), q = a.scale(Math.cos(t1)).add(b.scale(Math.sin(t1)));
            double in = radius - width / 2, out = radius + width / 2;
            band(c, at, p, q, in, out, color, color);
            if (soft <= 0) continue;
            band(c, at, p, q, Math.max(0, in - soft), in, color & 0xFFFFFF, color);
            band(c, at, p, q, out, out + soft, color, color & 0xFFFFFF);
        }
    }

    public static void ring(WorldCanvas c, Vec3 at, Vec3 a, Vec3 b, double radius, double width, double soft, int color) {
        ring(c, at, a, b, radius, width, soft, color, 0, 1);
    }

    /** A round patch, from one colour in its middle to another at its rim. */
    public static void disc(WorldCanvas c, Vec3 at, Vec3 a, Vec3 b, double radius, int middle, int rim) {
        final int n = 32;
        for (int i = 0; i < n; i++) {
            double t0 = TURN * i / n, t1 = TURN * (i + 1) / n;
            band(c, at, a.scale(Math.cos(t0)).add(b.scale(Math.sin(t0))), a.scale(Math.cos(t1)).add(b.scale(Math.sin(t1))), 0, radius, middle, rim);
        }
    }

    private static void band(WorldCanvas c, Vec3 at, Vec3 p, Vec3 q, double in, double out, int inner, int outer) {
        c.quad(at.x + p.x * in, at.y + p.y * in, at.z + p.z * in, inner, at.x + p.x * out, at.y + p.y * out, at.z + p.z * out, outer,
            at.x + q.x * out, at.y + q.y * out, at.z + q.z * out, outer, at.x + q.x * in, at.y + q.y * in, at.z + q.z * in, inner);
    }

    /** A line that glows: bright in the middle, with light around it. */
    public static void glow(WorldCanvas c, Vec3 a, Vec3 b, float width, int core, int light, float from, float to) {
        c.line(a.x, a.y, a.z, b.x, b.y, b.z, width * 5, Theme.fade(light, 0.10f * from), Theme.fade(light, 0.10f * to));
        c.line(a.x, a.y, a.z, b.x, b.y, b.z, width * 2.6f, Theme.fade(light, 0.28f * from), Theme.fade(light, 0.28f * to));
        c.line(a.x, a.y, a.z, b.x, b.y, b.z, width, Theme.fade(core, from), Theme.fade(core, to));
    }

    /** A gem with four sides, standing on its point. */
    public static void gem(WorldCanvas c, Vec3 at, double wide, double tall, double turn, int bright, int dark) {
        Vec3 top = at.add(0, tall, 0), low = at.add(0, -tall, 0);
        for (int i = 0; i < 4; i++) {
            double t0 = turn + TURN * i / 4, t1 = turn + TURN * (i + 1) / 4;
            Vec3 p = at.add(Math.cos(t0) * wide, 0, Math.sin(t0) * wide), q = at.add(Math.cos(t1) * wide, 0, Math.sin(t1) * wide);
            int side = Theme.mix(dark, bright, 0.5f + 0.5f * (float) Math.sin((t0 + t1) / 2));
            c.quad(top.x, top.y, top.z, bright, p.x, p.y, p.z, side, q.x, q.y, q.z, side, q.x, q.y, q.z, side);
            c.quad(low.x, low.y, low.z, dark, p.x, p.y, p.z, side, q.x, q.y, q.z, side, q.x, q.y, q.z, side);
        }
    }
}
