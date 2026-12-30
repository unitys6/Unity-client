package unity.rendering;

import java.util.ArrayDeque;
import java.util.Iterator;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import unity.gui.themes.Theme;

/**
 * The way ahead of somebody flying: a ribbon of light under them that bends the way they're going to turn, with marks that
 * lie still in the air while they pass over them, and an arrow at its end. Behind them a fine ribbon from each wing tip.
 */
public final class FlightRibbon extends FlightPath {
    private static final double UNDER = 1.5, MARKS = 7, WING = 1.05;
    private static final float LASTS = 1.4f;

    private record Tips(Vec3 left, Vec3 right, long at) {}

    private final ArrayDeque<Tips> tips = new ArrayDeque<>();
    private float bank;

    @Override
    public void clear() {
        super.clear();
        tips.clear();
    }

    /**
     * @param me    where you are in this frame
     * @param yaw   which way you face
     * @param wings whether the wing tips draw ribbons too
     * @param width of the ribbon, in blocks
     */
    public void draw(WorldCanvas c, Vec3 me, float yaw, boolean gliding, boolean wings, double width, int color, float dt) {
        step(me, dt);
        if (wings) wings(c, me, yaw, gliding, color);
        else tips.clear();
        if (there > 0.02f) ahead(c, me, width, color);
    }

    private void ahead(WorldCanvas c, Vec3 me, double width, int color) {
        c.throughWalls(false);
        double[] a = new double[9], b = new double[9];
        // It leans into its bends as you do.
        double turn = Math.atan2(now[14][0], now[14][2]) - Math.atan2(now[4][0], now[4][2]);
        bank += (float) ((Math.clamp(Math.atan2(Math.sin(turn), Math.cos(turn)) * 1.4, -0.7, 0.7) - bank) * 0.1);
        int light = Theme.mix(color, 0xFFFFFFFF, 0.45f);
        cross(me, 1, width, a);
        for (int i = 1; i < POINTS - 1; i++) {
            cross(me, i + 1, width, b);
            float near = strength(i), far = strength(i + 1);
            int f0 = Theme.fade(color, 0.26f * near), f1 = Theme.fade(color, 0.26f * far), clear = Theme.fade(color, 0);
            c.quad(a[0], a[1], a[2], f0, a[3], a[4], a[5], Theme.fade(f0, 0.35f), b[3], b[4], b[5], Theme.fade(f1, 0.35f), b[0], b[1], b[2], f1);
            c.quad(a[3], a[4], a[5], Theme.fade(f0, 0.35f), a[6], a[7], a[8], f0, b[6], b[7], b[8], f1, b[3], b[4], b[5], Theme.fade(f1, 0.35f));
            // Bright borders that fade inwards and outwards.
            for (int side = 0; side <= 6; side += 6) {
                int e0 = Theme.fade(light, 0.95f * near), e1 = Theme.fade(light, 0.95f * far);
                for (double by : new double[] {0.16, -0.14}) c.quad(a[side], a[side + 1], a[side + 2], e0, in(a, side, by), in(a, side + 1, by), in(a, side + 2, by), clear, in(b, side, by), in(b, side + 1, by), in(b, side + 2, by), clear, b[side], b[side + 1], b[side + 2], e1);
            }
            double[] swap = a;
            a = b;
            b = swap;
        }
        for (double at = MARKS - flown % MARKS + 2; at < (POINTS - 3) * APART; at += MARKS) mark(c, me, at, width, light);
        arrow(c, me, width, color, light);
    }

    /** A chevron lying on the ribbon, that far along it. */
    private void mark(WorldCanvas c, Vec3 me, double at, double width, int color) {
        double[] tip = new double[9], back = new double[9], under = new double[9], low = new double[9];
        cross(me, at / APART, width * 0.66, tip);
        cross(me, (at - 1.1) / APART, width * 0.66, back);
        cross(me, (at - 0.55) / APART, width * 0.66, under);
        cross(me, (at - 1.65) / APART, width * 0.66, low);
        float s = strength(at / APART);
        int bright = Theme.fade(color, 0.85f * s), dim = Theme.fade(color, 0.1f * s);
        for (int side = 0; side <= 6; side += 6) c.quad(tip[3], tip[4], tip[5], bright, back[side], back[side + 1], back[side + 2], bright, low[side], low[side + 1], low[side + 2], dim, under[3], under[4], under[5], dim);
    }

    /** It always faces you, and points along the way as you see it. */
    private void arrow(WorldCanvas c, Vec3 me, double width, int color, int light) {
        c.throughWalls(true);
        int n = POINTS - 1;
        Vec3 at = me.add(now[n][0], now[n][1] - UNDER * 0.4, now[n][2]), look = at.subtract(c.camera()).normalize();
        Vec3 along = new Vec3(now[n][0] - now[n - 3][0], now[n][1] - now[n - 3][1], now[n][2] - now[n - 3][2]);
        if (along.lengthSqr() < 1e-6) return;
        // What of the direction can be seen; straight away from you that's nothing, and then it points up the ribbon.
        Vector3f up = c.up();
        Vec3 head = along.normalize(), flat = head.subtract(look.scale(head.dot(look))).add(new Vec3(up.x(), up.y(), up.z()).scale(0.35));
        flat = flat.subtract(look.scale(flat.dot(look)));
        if (flat.lengthSqr() < 1e-6) return;
        flat = flat.normalize();
        Vec3 side = look.cross(flat).normalize();
        double far = at.distanceTo(c.camera()), s = Math.clamp(far * 0.032, 0.5, 6) * (0.8 + width * 0.2);
        s *= 1 + 0.05 * Math.sin(flown * 0.35);
        head(c, at, flat, side, s * 1.5, Theme.fade(color, 0.22f * there), Theme.fade(color, 0.22f * there));
        head(c, at, flat, side, s * 1.12, Theme.fade(0xFF05070D, 0.75f * there), Theme.fade(0xFF05070D, 0.75f * there));
        head(c, at, flat, side, s, Theme.fade(light, there), Theme.fade(color, there));
    }

    private static void head(WorldCanvas c, Vec3 at, Vec3 up, Vec3 side, double s, int left, int right) {
        Vec3 tip = at.add(up.scale(s * 1.15)), notch = at.subtract(up.scale(s * 0.3)), a = at.subtract(up.scale(s * 0.85)).subtract(side.scale(s * 0.9)), b = at.subtract(up.scale(s * 0.85)).add(side.scale(s * 0.9));
        c.quad(tip.x, tip.y, tip.z, left, a.x, a.y, a.z, left, notch.x, notch.y, notch.z, left, notch.x, notch.y, notch.z, left);
        c.quad(tip.x, tip.y, tip.z, right, notch.x, notch.y, notch.z, right, b.x, b.y, b.z, right, b.x, b.y, b.z, right);
    }

    private void wings(WorldCanvas c, Vec3 me, float yaw, boolean gliding, int color) {
        long time = System.nanoTime();
        double turn = Math.toRadians(yaw), x = Math.cos(turn) * WING, z = Math.sin(turn) * WING;
        if (gliding && (tips.isEmpty() || tips.getFirst().left.distanceToSqr(me.x + x, me.y + 0.25, me.z + z) > 0.04)) tips.addFirst(new Tips(me.add(x, 0.25, z), me.add(-x, 0.25, -z), time));
        while (!tips.isEmpty() && time - tips.getLast().at > LASTS * 1e9) tips.removeLast();
        if (tips.size() < 2) return;
        c.throughWalls(false);
        Iterator<Tips> all = tips.iterator();
        Tips from = all.next();
        while (all.hasNext()) {
            Tips to = all.next();
            // Teleported in between.
            if (from.left.distanceToSqr(to.left) < 400) {
                int a = Theme.fade(color, 0.6f * age(from, time)), b = Theme.fade(color, 0.6f * age(to, time));
                c.line(from.left.x, from.left.y, from.left.z, to.left.x, to.left.y, to.left.z, 2.5f, a, b);
                c.line(from.right.x, from.right.y, from.right.z, to.right.x, to.right.y, to.right.z, 2.5f, a, b);
            }
            from = to;
        }
    }

    private static float age(Tips t, long time) {
        float left = 1 - (time - t.at) / 1e9f / LASTS;
        return Math.max(0, left * left);
    }

    /** Starts softly in front of you and gets a little fainter towards its end. */
    private float strength(double i) {
        double at = i * APART;
        return (float) (there * Math.clamp((at - 2) / 7, 0, 1) * (1 - 0.45 * at / (POINTS * APART)));
    }

    /** Left border, middle and right border of the ribbon at a point of it, into nine numbers. */
    private void cross(Vec3 me, double i, double width, double[] out) {
        double x = at(i, 0), y = at(i, 1), z = at(i, 2), dx = at(i + 1, 0) - at(i - 1, 0), dy = at(i + 1, 1) - at(i - 1, 1), dz = at(i + 1, 2) - at(i - 1, 2);
        double flat = Math.hypot(dx, dz), all = Math.sqrt(flat * flat + dy * dy);
        // Across it, and up from it, both of length 1.
        double sx = flat < 1e-6 ? 1 : -dz / flat, sz = flat < 1e-6 ? 0 : dx / flat, ux = all < 1e-6 ? 0 : -dy / all * sz, uy = all < 1e-6 ? 1 : flat / all, uz = all < 1e-6 ? 0 : dy / all * sx;
        double lean = Math.sin(bank) * width / 2, wide = Math.cos(bank) * width / 2;
        x += me.x - ux * UNDER;
        y += me.y - uy * UNDER;
        z += me.z - uz * UNDER;
        for (int side = -1; side <= 1; side++) {
            int k = (side + 1) * 3;
            out[k] = x + (sx * wide + ux * lean) * side;
            out[k + 1] = y + uy * lean * side;
            out[k + 2] = z + (sz * wide + uz * lean) * side;
        }
    }

    /** A point of the cross section moved in from its border by a part of the half width. */
    private static double in(double[] p, int k, double by) {
        return p[k] + (p[3 + k % 3] - p[k]) * by;
    }
}
