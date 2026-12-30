package unity.rendering;

import java.util.Arrays;
import java.util.Comparator;
import net.minecraft.util.Mth;
import unity.gui.themes.Theme;

/** A bunny out of plain boxes, as big as you like. It hops, looks at you and wiggles its ears. */
public final class Bunny {
    private static final int FUR = 0, LIGHT = 1, PINK = 2, EYE = 3, SHINE = 4;

    /**
     * One box, in sixteenths of a bunny: its middle, its size, and what it's made of. The nose points to +z and the feet stand at 0.
     *
     * @param ear -1 or 1 for the left and right ear, 0 for everything that's no ear
     */
    private record Part(float x, float y, float z, float w, float h, float d, int stuff, int ear) {}

    private static final Part[] PARTS = {
        new Part(0, 4.5f, -1.5f, 7, 6, 9, FUR, 0), new Part(0, 3.6f, -1.4f, 5.6f, 4.6f, 9.2f, LIGHT, 0), new Part(0, 5.2f, -6.8f, 3, 3, 2.4f, LIGHT, 0),
        new Part(-2.7f, 0.8f, 0, 2, 1.6f, 6, FUR, 0), new Part(2.7f, 0.8f, 0, 2, 1.6f, 6, FUR, 0), new Part(-1.7f, 1.2f, 3.6f, 1.7f, 2.6f, 2, LIGHT, 0), new Part(1.7f, 1.2f, 3.6f, 1.7f, 2.6f, 2, LIGHT, 0),
        new Part(0, 9, 3.6f, 6, 5.4f, 5.4f, FUR, 0), new Part(0, 7.8f, 6.5f, 3.2f, 2, 0.8f, LIGHT, 0), new Part(0, 8.7f, 6.95f, 1.1f, 0.8f, 0.5f, PINK, 0), new Part(0, 6.7f, 6.6f, 1.2f, 0.9f, 0.5f, SHINE, 0),
        new Part(-2.1f, 9.9f, 6.35f, 1.2f, 1.6f, 0.4f, EYE, 0), new Part(2.1f, 9.9f, 6.35f, 1.2f, 1.6f, 0.4f, EYE, 0), new Part(-1.85f, 10.3f, 6.6f, 0.45f, 0.5f, 0.2f, SHINE, 0), new Part(2.35f, 10.3f, 6.6f, 0.45f, 0.5f, 0.2f, SHINE, 0),
        new Part(-1.7f, 15, 2.8f, 1.9f, 7, 1.1f, FUR, -1), new Part(1.7f, 15, 2.8f, 1.9f, 7, 1.1f, FUR, 1), new Part(-1.7f, 15, 3.45f, 1, 5.4f, 0.3f, PINK, -1), new Part(1.7f, 15, 3.45f, 1, 5.4f, 0.3f, PINK, 1)};
    /** The corners of each face, counter-clockwise from outside, as signs along x, y and z, and how much light it gets. */
    private static final int[][][] FACES = {
        {{-1, 1, 1}, {1, 1, 1}, {1, 1, -1}, {-1, 1, -1}}, {{-1, -1, -1}, {1, -1, -1}, {1, -1, 1}, {-1, -1, 1}},
        {{-1, -1, 1}, {1, -1, 1}, {1, 1, 1}, {-1, 1, 1}}, {{1, -1, -1}, {-1, -1, -1}, {-1, 1, -1}, {1, 1, -1}},
        {{1, -1, 1}, {1, -1, -1}, {1, 1, -1}, {1, 1, 1}}, {{-1, -1, -1}, {-1, -1, 1}, {-1, 1, 1}, {-1, 1, -1}}};
    private static final float[] LIT = {1, 0.55f, 0.86f, 0.86f, 0.72f, 0.72f};
    /** How high its ears stand, in bunnies. */
    public static final double TALL = 18.5 / 16;

    private static final float[] far = new float[PARTS.length];
    private static final Integer[] order = new Integer[PARTS.length];
    private static final double[] corner = new double[12];

    private Bunny() {}

    /** How far off the ground it is at a moment, 0 to 1. It hops twice and sits still for a while. */
    public static float hop(double seconds) {
        double t = seconds % 2.4;
        return t >= 1.2 ? 0 : (float) Math.abs(Math.sin(t / 0.6 * Math.PI));
    }

    /**
     * @param size how long it is, in blocks
     * @param yaw where its nose points, in radians: 0 is south
     * @param fur its colour. How opaque that is goes for all of it.
     */
    public static void draw(WorldCanvas c, double x, double y, double z, double size, double yaw, double seconds, int fur) {
        float up = hop(seconds), before = hop(seconds - 0.08), unit = (float) (size / 16);
        // It squashes a little when it lands and stretches in the air.
        double tall = unit * (1 + 0.1 * up - (up == 0 ? 0 : 0.06 * (1 - up))), wide = unit * (1 - 0.05 * up);
        double cos = Math.cos(yaw), sin = Math.sin(yaw), ground = y + up * size * 0.45;
        var eye = c.eyes();
        for (int i = 0; i < PARTS.length; i++) {
            Part p = PARTS[i];
            order[i] = i;
            far[i] = (float) eye.distanceToSqr(x + (p.x * cos + p.z * sin) * wide, ground + p.y * tall, z + (p.z * cos - p.x * sin) * wide);
        }
        // Seen through walls there's nothing to tell what's in front, so the farthest box goes first.
        Arrays.sort(order, Comparator.comparingDouble(i -> -far[i]));
        // Ears lag behind the hop, and one twitches now and then.
        float back = (before - up) * 0.5f - 0.12f, twitch = (float) (Math.max(0, Math.sin(seconds * 1.7)) * Math.sin(seconds * 23) * 0.06);
        for (int i : order) {
            Part p = PARTS[i];
            int own = switch (p.stuff) {
                case LIGHT -> Theme.mix(fur, fur | 0xFFFFFF, 0.55f);
                case PINK -> fur & 0xFF000000 | 0xFF8FB4;
                case EYE -> fur & 0xFF000000 | 0x1A1016;
                case SHINE -> fur | 0xFFFFFF;
                default -> fur;
            };
            double tilt = p.ear * 0.14 + (p.ear > 0 ? twitch : 0), lean = p.ear == 0 ? 0 : back;
            for (int f = 0; f < 6; f++) {
                for (int k = 0; k < 4; k++) {
                    int[] s = FACES[f][k];
                    double px = p.x + s[0] * p.w / 2, py = p.y + s[1] * p.h / 2, pz = p.z + s[2] * p.d / 2;
                    if (p.ear != 0) {
                        // Ears turn about where they grow out of the head.
                        double ex = px - p.ear * 1.7, ey = py - 11.5, ez = pz - 2.8;
                        px = p.ear * 1.7 + ex + ey * Math.sin(tilt);
                        pz = 2.8 + ez + ey * Math.sin(lean);
                        py = 11.5 + ey * Math.cos(tilt) * Math.cos(lean);
                    }
                    corner[k * 3] = x + (px * cos + pz * sin) * wide;
                    corner[k * 3 + 1] = ground + py * tall;
                    corner[k * 3 + 2] = z + (pz * cos - px * sin) * wide;
                }
                if (away(eye.x, eye.y, eye.z)) continue;
                int lit = shade(own, LIT[f]);
                c.quad(corner[0], corner[1], corner[2], lit, corner[3], corner[4], corner[5], lit, corner[6], corner[7], corner[8], lit, corner[9], corner[10], corner[11], lit);
            }
        }
    }

    /** Whether the face in {@link #corner} looks away from there. */
    private static boolean away(double ex, double ey, double ez) {
        double ax = corner[3] - corner[0], ay = corner[4] - corner[1], az = corner[5] - corner[2], bx = corner[9] - corner[0], by = corner[10] - corner[1], bz = corner[11] - corner[2];
        return (ay * bz - az * by) * (ex - corner[0]) + (az * bx - ax * bz) * (ey - corner[1]) + (ax * by - ay * bx) * (ez - corner[2]) <= 0;
    }

    private static int shade(int color, float light) {
        return color & 0xFF000000 | Mth.floor((color >> 16 & 255) * light) << 16 | Mth.floor((color >> 8 & 255) * light) << 8 | Mth.floor((color & 255) * light);
    }
}
