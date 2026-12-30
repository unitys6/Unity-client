package unity.rendering;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import unity.gui.themes.Theme;

/** Shapes in the world made of {@link WorldCanvas} faces: flat rings and discs on any plane, solid sticks and diamonds, lights that face the viewer. */
public final class WorldShapes {
    private static final double TAU = Math.PI * 2;
    /** Where the light on solid shapes comes from. */
    private static final double LX = 0.36, LY = 0.86, LZ = 0.36;

    private WorldShapes() {}

    /** A point and two directions at right angles: a plane to draw on. */
    public record Plane(Vec3 at, Vec3 u, Vec3 v) {
        public static Plane ground(double x, double y, double z) {
            return new Plane(new Vec3(x, y, z), new Vec3(1, 0, 0), new Vec3(0, 0, 1));
        }

        /** The plane of a block's face. */
        public static Plane face(Vec3 at, Direction side) {
            return switch (side.getAxis()) {
                case X -> new Plane(at, new Vec3(0, 0, 1), new Vec3(0, 1, 0));
                case Y -> new Plane(at, new Vec3(1, 0, 0), new Vec3(0, 0, 1));
                case Z -> new Plane(at, new Vec3(1, 0, 0), new Vec3(0, 1, 0));
            };
        }

        double x(double a, double b) {
            return at.x + u.x * a + v.x * b;
        }

        double y(double a, double b) {
            return at.y + u.y * a + v.y * b;
        }

        double z(double a, double b) {
            return at.z + u.z * a + v.z * b;
        }
    }

    public static void quad(WorldCanvas c, Plane p, double a0, double b0, int c0, double a1, double b1, int c1, double a2, double b2, int c2, double a3, double b3, int c3) {
        c.quad(p.x(a0, b0), p.y(a0, b0), p.z(a0, b0), c0, p.x(a1, b1), p.y(a1, b1), p.z(a1, b1), c1, p.x(a2, b2), p.y(a2, b2), p.z(a2, b2), c2, p.x(a3, b3), p.y(a3, b3), p.z(a3, b3), c3);
    }

    private static int clear(int color) {
        return color & 0xFFFFFF;
    }

    /** Part of a ring lying in a plane, with soft edges. Angles in radians; {@code width} in blocks, at least a pixel on screen. */
    public static void arc(WorldCanvas c, Plane p, double radius, double width, double from, double sweep, int start, int end) {
        if ((start | end) >>> 24 == 0 || radius <= 0 || sweep == 0) return;
        double px = c.pixelAt(p.at.x, p.at.y, p.at.z), half = Math.max(width, px * 1.2) / 2, soft = px * 1.1;
        int n = Math.max(2, (int) Math.ceil(Math.abs(sweep) / TAU * 60));
        double[] r = {Math.max(0, radius - half - soft), Math.max(0, radius - half), radius + half, radius + half + soft};
        double cos = Math.cos(from), sin = Math.sin(from);
        int color = start;
        for (int i = 1; i <= n; i++) {
            double a = from + sweep * i / n, nextCos = Math.cos(a), nextSin = Math.sin(a);
            int next = start == end ? start : Theme.mix(start, end, (float) i / n);
            quad(c, p, cos * r[0], sin * r[0], clear(color), cos * r[1], sin * r[1], color, nextCos * r[1], nextSin * r[1], next, nextCos * r[0], nextSin * r[0], clear(next));
            quad(c, p, cos * r[1], sin * r[1], color, cos * r[2], sin * r[2], color, nextCos * r[2], nextSin * r[2], next, nextCos * r[1], nextSin * r[1], next);
            quad(c, p, cos * r[2], sin * r[2], color, cos * r[3], sin * r[3], clear(color), nextCos * r[3], nextSin * r[3], clear(next), nextCos * r[2], nextSin * r[2], next);
            cos = nextCos;
            sin = nextSin;
            color = next;
        }
    }

    public static void ring(WorldCanvas c, Plane p, double radius, double width, int color) {
        arc(c, p, radius, width, 0, TAU, color, color);
    }

    /** {@code count} equal arcs around a circle, {@code share} of it drawn. */
    public static void arcs(WorldCanvas c, Plane p, double radius, double width, int count, double share, double turn, int color) {
        for (int i = 0; i < count; i++) arc(c, p, radius, width, turn + i * TAU / count, TAU / count * share, color, color);
    }

    /** A disc or the area between two circles, shaded from the inner to the outer one. */
    public static void disc(WorldCanvas c, Plane p, double inner, double outer, int middle, int edge) {
        final int n = 48;
        for (int i = 0; i < n; i++) {
            double a = i * TAU / n, b = (i + 1) * TAU / n;
            quad(c, p, Math.cos(a) * inner, Math.sin(a) * inner, middle, Math.cos(a) * outer, Math.sin(a) * outer, edge, Math.cos(b) * outer, Math.sin(b) * outer, edge, Math.cos(b) * inner, Math.sin(b) * inner, middle);
        }
    }

    /** Short lines pointing outwards, evenly around a circle. */
    public static void ticks(WorldCanvas c, Plane p, double from, double to, double width, int count, double turn, int color) {
        for (int i = 0; i < count; i++) {
            double a = turn + i * TAU / count, x = Math.cos(a), y = Math.sin(a);
            bar(c, p, x * from, y * from, x * to, y * to, width, color);
        }
    }

    /** A straight line in a plane, {@code width} blocks wide, with soft edges. */
    public static void bar(WorldCanvas c, Plane p, double ax, double ay, double bx, double by, double width, int color) {
        double dx = bx - ax, dy = by - ay, length = Math.sqrt(dx * dx + dy * dy);
        if (length < 1e-6) return;
        double px = c.pixelAt(p.at.x, p.at.y, p.at.z), half = Math.max(width, px * 1.2) / 2, soft = half + px * 1.1, nx = -dy / length, ny = dx / length;
        quad(c, p, ax + nx * half, ay + ny * half, color, bx + nx * half, by + ny * half, color, bx - nx * half, by - ny * half, color, ax - nx * half, ay - ny * half, color);
        quad(c, p, ax + nx * half, ay + ny * half, color, bx + nx * half, by + ny * half, color, bx + nx * soft, by + ny * soft, clear(color), ax + nx * soft, ay + ny * soft, clear(color));
        quad(c, p, ax - nx * half, ay - ny * half, color, bx - nx * half, by - ny * half, color, bx - nx * soft, by - ny * soft, clear(color), ax - nx * soft, ay - ny * soft, clear(color));
    }

    /** The outline of a square, turned by {@code turn}. */
    public static void square(WorldCanvas c, Plane p, double radius, double width, double turn, int color) {
        for (int i = 0; i < 4; i++) {
            double a = turn + i * TAU / 4 + TAU / 8, b = a + TAU / 4;
            bar(c, p, Math.cos(a) * radius, Math.sin(a) * radius, Math.cos(b) * radius, Math.sin(b) * radius, width, color);
        }
    }

    /** Unity's moon, lying in a plane: a disc less another one a little to its side. */
    public static void moon(WorldCanvas c, Plane p, double radius, double turn, int color) {
        final double offset = 0.62, bite = 1.04;
        // Where the two circles cross, as seen from the middle of each.
        double x = (offset * offset + 1 - bite * bite) / (2 * offset), own = Math.acos(x), other = Math.acos((x - offset) / bite);
        double cos = Math.cos(turn) * radius, sin = Math.sin(turn) * radius;
        final int n = 28;
        double px = 0, py = 0, qx = 0, qy = 0;
        for (int i = 0; i <= n; i++) {
            double t = (double) i / n, a = own + (TAU - 2 * own) * t, b = other + (TAU - 2 * other) * t;
            double ox = Math.cos(a), oy = Math.sin(a), ix = offset + Math.cos(b) * bite, iy = Math.sin(b) * bite;
            double ax = ox * cos - oy * sin, ay = ox * sin + oy * cos, bx = ix * cos - iy * sin, by = ix * sin + iy * cos;
            if (i > 0) quad(c, p, px, py, color, ax, ay, color, bx, by, color, qx, qy, color);
            px = ax;
            py = ay;
            qx = bx;
            qy = by;
        }
    }

    /** A solid, square stick. Faces turned away from the viewer aren't drawn. */
    public static void stick(WorldCanvas c, Vec3 a, Vec3 b, double thickness, int color) {
        Vec3 along = b.subtract(a);
        double length = along.length();
        if (length < 1e-6) return;
        along = along.scale(1 / length);
        Vec3 u = (Math.abs(along.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).cross(along).normalize().scale(thickness / 2), v = along.cross(u).normalize().scale(thickness / 2);
        Vec3[] near = {a.add(u).add(v), a.add(u).subtract(v), a.subtract(u).subtract(v), a.subtract(u).add(v)}, far = new Vec3[4];
        for (int i = 0; i < 4; i++) far[i] = near[i].add(along.scale(length));
        Vec3[] normals = {u, v.scale(-1), u.scale(-1), v};
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            face(c, near[i], near[j], far[j], far[i], normals[i], color);
        }
        face(c, near[0], near[1], near[2], near[3], along.scale(-1), color);
        face(c, far[0], far[1], far[2], far[3], along, color);
    }

    /** A solid octahedron. */
    public static void diamond(WorldCanvas c, Vec3 at, double radius, int color) {
        Vec3[] tips = {at.add(radius, 0, 0), at.add(0, 0, radius), at.add(-radius, 0, 0), at.add(0, 0, -radius)};
        for (int side = -1; side <= 1; side += 2) {
            Vec3 tip = at.add(0, side * radius * 1.25, 0);
            for (int i = 0; i < 4; i++) {
                Vec3 a = tips[i], b = tips[(i + 1) % 4], out = a.add(b).add(tip).scale(1 / 3.0).subtract(at);
                face(c, a, b, tip, tip, out, color);
            }
        }
    }

    private static void face(WorldCanvas c, Vec3 p, Vec3 q, Vec3 r, Vec3 s, Vec3 normal, int color) {
        Vec3 eye = c.camera();
        if ((eye.x - p.x) * normal.x + (eye.y - p.y) * normal.y + (eye.z - p.z) * normal.z <= 0) return;
        double lit = (normal.x * LX + normal.y * LY + normal.z * LZ) / Math.max(1e-6, normal.length());
        int shaded = Theme.mix(color, color & 0xFF000000 | 0x101625, (float) (0.24 - 0.24 * lit));
        c.quad(p.x, p.y, p.z, shaded, q.x, q.y, q.z, shaded, r.x, r.y, r.z, shaded, s.x, s.y, s.z, shaded);
    }

    /** A plane facing the viewer. */
    public static Plane facing(WorldCanvas c, double x, double y, double z) {
        Vector3f left = c.left(), up = c.up();
        return new Plane(new Vec3(x, y, z), new Vec3(-left.x, -left.y, -left.z), new Vec3(up.x, up.y, up.z));
    }

    /** A soft light. */
    public static void glow(WorldCanvas c, double x, double y, double z, double radius, int color) {
        Plane p = facing(c, x, y, z);
        final int n = 16;
        int half = Theme.fade(color, 0.32f);
        for (int i = 0; i < n; i++) {
            double a = i * TAU / n, b = (i + 1) * TAU / n, ax = Math.cos(a) * radius, ay = Math.sin(a) * radius, bx = Math.cos(b) * radius, by = Math.sin(b) * radius;
            quad(c, p, 0, 0, color, ax * 0.4, ay * 0.4, half, bx * 0.4, by * 0.4, half, 0, 0, color);
            quad(c, p, ax * 0.4, ay * 0.4, half, ax, ay, clear(color), bx, by, clear(color), bx * 0.4, by * 0.4, half);
        }
    }

    /** A star with four points in a soft light. */
    public static void sparkle(WorldCanvas c, double x, double y, double z, double radius, double turn, int color) {
        glow(c, x, y, z, radius * 0.75, Theme.fade(color, 0.45f));
        Plane p = facing(c, x, y, z);
        double cos = Math.cos(turn), sin = Math.sin(turn), thin = radius * 0.13;
        for (int i = 0; i < 4; i++) {
            double tx = cos * radius, ty = sin * radius, nx = -sin * thin + cos * thin, ny = cos * thin + sin * thin, mx = sin * thin + cos * thin, my = -cos * thin + sin * thin;
            quad(c, p, 0, 0, color, nx, ny, color, tx, ty, color, mx, my, color);
            double k = cos;
            cos = -sin;
            sin = k;
        }
    }
}
