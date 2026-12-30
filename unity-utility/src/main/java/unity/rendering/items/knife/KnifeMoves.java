package unity.rendering.items.knife;

import org.joml.Matrix4f;

/** How a knife is held, drawn, turned, thrown and used. Everything is in blocks, degrees and seconds, for the right hand. */
public final class KnifeMoves {
    private static final int PARTS = 11;

    private KnifeMoves() {}

    /**
     * How it's held at one moment, as a difference to how it's held at rest.
     *
     * @param yaw around the upright axis
     * @param pitch the tip upwards
     * @param roll around its own length
     * @param spin around its middle, or with {@code out} around the ring of the karambit, the pins of the butterfly or the guard of the bayonet
     * @param blade how far the butterfly's blade is folded
     * @param handle how far the other half of its handle is folded
     * @param lift how high it is above the hand, in the air
     * @param out from 0 in the fist to 1 at the fingertips, where it can turn around */
    public record Frame(float x, float y, float z, float yaw, float pitch, float roll, float spin, float blade, float handle, float lift, float out) {
        public static final Frame REST = new Frame(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);

        float[] all() {
            return new float[] {x, y, z, yaw, pitch, roll, spin, blade, handle, lift, out};
        }

        static Frame of(float[] a) {
            return new Frame(a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[8], a[9], a[10]);
        }

        /** Partly back to rest, the short way round. */
        public Frame weakened(float left) {
            float[] a = all();
            for (int i = 0; i < a.length; i++) {
                if (i >= 3 && i <= 8) a[i] -= 360 * Math.round(a[i] / 360);
                a[i] *= left;
            }
            return of(a);
        }

        public Frame plus(Frame o) {
            float[] a = all(), b = o.all();
            for (int i = 0; i < a.length; i++) a[i] += b[i];
            return of(a);
        }
    }

    /** A movement as moments it passes through. It starts and ends without speed, and turns that are whole look like none. */
    public static final class Move {
        private final float[] times;
        private final float[][] at;
        private final float[][] speed;

        /** @param rows a time in seconds, followed by the numbers of a {@link Frame} */
        Move(float[]... rows) {
            int n = rows.length;
            times = new float[n];
            at = new float[n][PARTS];
            speed = new float[n][PARTS];
            for (int i = 0; i < n; i++) {
                times[i] = rows[i][0];
                System.arraycopy(rows[i], 1, at[i], 0, rows[i].length - 1);
            }
            for (int i = 1; i + 1 < n; i++) {
                for (int k = 0; k < PARTS; k++) {
                    float before = (at[i][k] - at[i - 1][k]) / (times[i] - times[i - 1]), after = (at[i + 1][k] - at[i][k]) / (times[i + 1] - times[i]);
                    // No faster than what's next to it allows, so that it never swings past where it should stop.
                    speed[i][k] = before * after <= 0 ? 0 : 3 * before * after / (Math.max(Math.abs(before), Math.abs(after)) + 2 * Math.min(Math.abs(before), Math.abs(after))) * Math.signum(before);
                }
            }
        }

        public float length() {
            return times[times.length - 1];
        }

        public Frame at(float t) {
            int n = times.length;
            if (t <= times[0]) return Frame.of(at[0].clone());
            if (t >= times[n - 1]) return Frame.of(at[n - 1].clone());
            int i = 0;
            while (t > times[i + 1]) i++;
            float h = times[i + 1] - times[i], s = (t - times[i]) / h, s2 = s * s, s3 = s2 * s;
            float[] out = new float[PARTS];
            for (int k = 0; k < PARTS; k++) {
                out[k] = (2 * s3 - 3 * s2 + 1) * at[i][k] + (s3 - 2 * s2 + s) * h * speed[i][k] + (3 * s2 - 2 * s3) * at[i + 1][k] + (s3 - s2) * h * speed[i + 1][k];
            }
            return Frame.of(out);
        }
    }

    /** What to do with the knife while looking at it. */
    public enum Inspect { TURN, TOSS, FLOURISH }

    private static float[] k(float... all) {
        return all;
    }

    public static Move draw(KnifeShape shape) {
        return DRAW[shape.like().ordinal()];
    }

    public static Move inspect(KnifeShape shape, Inspect what) {
        return switch (what) {
            case TURN -> TURN[shape.like().ordinal()];
            case TOSS -> TOSS[shape.like().ordinal()];
            case FLOURISH -> FLOURISH[shape.like().ordinal()];
        };
    }

    //                             time     x      y      z     yaw  pitch  roll   spin  blade  handle lift out
    private static final Move[] DRAW = {
        new Move(k(0.00f, 0.10f, -0.42f, 0.10f, 20, -30, 0, -720, 0, 0, 0, 1), k(0.24f, -0.06f, 0.06f, 0.00f, 16, 4, 0, -500, 0, 0, 0, 1), k(0.58f, -0.07f, 0.07f, 0, 12, 2, 0, -90, 0, 0, 0, 1), k(0.76f, -0.02f, 0.03f, 0, 4, 2, 0, 0, 0, 0, 0, 0.2f), k(0.95f, 0, 0, 0, 0, 0, 0, 0)),
        new Move(k(0.00f, 0.10f, -0.45f, 0.10f, 10, -30, 0, 0, -180, 180), k(0.20f, -0.03f, 0.05f, 0, 10, 12, 0, 0, -165, 150), k(0.42f, -0.07f, 0.11f, 0, 14, 20, 20, 0, -40, -60), k(0.70f, -0.04f, 0.06f, 0, 6, 6, 10, 0, 0, -330), k(0.95f, 0, 0, 0, 0, 0, 0, 0, 0, -360)),
        new Move(k(0.00f, 0.16f, -0.46f, 0.12f, 50, -60, 180), k(0.28f, 0.00f, 0.05f, 0, 10, 10, 120), k(0.60f, -0.03f, 0.04f, 0, -4, 5, 10), k(0.85f, 0, 0, 0, 0, 0, 0)),
    };

    private static final Move[] TURN = {
        new Move(k(0), k(0.45f, -0.30f, 0.20f, 0.02f, 52, -26, 0), k(1.25f, -0.31f, 0.21f, 0.02f, 60, -22, 12), k(1.75f, -0.31f, 0.22f, 0.02f, 48, -18, 180), k(2.60f, -0.30f, 0.21f, 0.02f, 60, -24, 192), k(3.10f, -0.20f, 0.14f, 0.01f, 30, -12, 340), k(3.45f, 0, 0, 0, 0, 0, 360)),
        new Move(k(0), k(0.45f, -0.30f, 0.19f, 0.00f, 50, -30, 0), k(1.25f, -0.31f, 0.20f, 0.00f, 58, -26, 12), k(1.75f, -0.31f, 0.21f, 0.00f, 46, -22, 180), k(2.60f, -0.30f, 0.20f, 0.00f, 58, -28, 192), k(3.10f, -0.20f, 0.13f, 0.00f, 30, -12, 340), k(3.45f, 0, 0, 0, 0, 0, 360)),
        new Move(k(0), k(0.45f, -0.32f, 0.19f, -0.04f, 50, -32, 0), k(1.25f, -0.33f, 0.20f, -0.04f, 58, -28, 12), k(1.75f, -0.33f, 0.21f, -0.04f, 46, -24, 180), k(2.60f, -0.32f, 0.20f, -0.04f, 58, -30, 192), k(3.10f, -0.20f, 0.13f, -0.02f, 30, -12, 340), k(3.45f, 0, 0, 0, 0, 0, 360)),
    };

    private static final Move[] TOSS = new Move[3];
    static {
        for (int i = 0; i < 3; i++) {
            float turns = i == 0 ? -720 : i == 1 ? -360 : 720;
            TOSS[i] = new Move(k(0), k(0.32f, -0.12f, -0.04f, 0, 30, -20, 0, 0, 0, 0, 0), k(0.46f, -0.18f, 0.12f, -0.02f, 38, -16, 0, turns * 0.05f, 0, 0, 0.02f), k(0.86f, -0.18f, 0.05f, -0.02f, 42, -10, 0, turns * 0.5f, 0, 0, 0.34f),
                    k(1.26f, -0.18f, 0.12f, -0.02f, 38, -16, 0, turns * 0.95f, 0, 0, 0.02f), k(1.40f, -0.12f, -0.05f, 0, 30, -20, 0, turns), k(1.68f, -0.04f, 0.03f, 0, 10, -4, 0, turns), k(1.95f, 0, 0, 0, 0, 0, 0, turns));
        }
    }

    private static final Move[] FLOURISH = {
        // Round the finger, faster and faster, over to the other side and back.
        new Move(k(0), k(0.32f, -0.20f, 0.10f, 0, 30, -8, 0, 0, 0, 0, 0, 0.6f), k(0.50f, -0.22f, 0.12f, 0, 36, -8, 0, -90, 0, 0, 0, 1), k(1.10f, -0.24f, 0.14f, 0, 44, -8, 0, -990, 0, 0, 0, 1), k(1.50f, -0.25f, 0.15f, 0, 46, -4, 90, -1440, 0, 0, 0, 1), k(1.90f, -0.24f, 0.14f, 0, 44, -6, 180, -1890, 0, 0, 0, 1),
                 k(2.45f, -0.22f, 0.13f, 0, 38, -8, 180, -2610, 0, 0, 0, 1), k(2.85f, -0.12f, 0.08f, 0, 18, -4, 320, -2860, 0, 0, 0, 0.8f), k(3.20f, 0, 0, 0, 0, 0, 360, -2880)),
        // Shut, open, over the back of the hand, and open again.
        new Move(k(0), k(0.25f, -0.16f, 0.10f, 0, 34, -8, 0, 0, 0, 0), k(0.55f, -0.20f, 0.13f, 0, 40, 8, 40, 0, -180, 180), k(0.80f, -0.22f, 0.16f, 0, 44, -6, 60, -60, -180, 180), k(1.10f, -0.24f, 0.18f, 0, 46, 10, 90, -180, -180, 0),
                 k(1.45f, -0.24f, 0.18f, 0, 46, -4, 140, -360, -180, -180), k(1.80f, -0.22f, 0.16f, 0, 44, 8, 180, -360, -360, 0), k(2.15f, -0.20f, 0.14f, 0, 38, -6, 220, -360, -540, 180), k(2.50f, -0.16f, 0.10f, 0, 28, 6, 300, -360, -720, 0), k(2.90f, 0, 0, 0, 0, 0, 360, -360, -720, 0)),
        // Round the fingers, twice one way and once the other.
        new Move(k(0), k(0.32f, -0.20f, 0.10f, -0.02f, 38, -10, 0, 0, 0, 0, 0, 0.5f), k(0.80f, -0.25f, 0.14f, -0.03f, 48, -6, 60, 360, 0, 0, 0, 1), k(1.25f, -0.26f, 0.13f, -0.03f, 50, -14, 180, 720, 0, 0, 0, 1), k(1.70f, -0.25f, 0.15f, -0.03f, 48, -6, 270, 360, 0, 0, 0, 1),
                 k(2.15f, -0.20f, 0.12f, -0.02f, 38, -12, 360, 0, 0, 0, 0, 0.6f), k(2.60f, 0, 0, 0, 0, 0, 360, 0)),
    };

    /** A cut from right to left, or back again; {@code t} from 0 to 1. */
    public static Frame cut(float t, boolean back) {
        if (t <= 0 || t >= 1) return Frame.REST;
        float s = (float) Math.sin(Math.sqrt(t) * Math.PI), early = (float) Math.sin(Math.min(1, t * 2.2f) * Math.PI);
        return back ? new Frame(-0.36f * s + 0.10f * early, 0.14f * s, -0.16f * s, 66 * s, -30 * s, -120 * s, 0, 0, 0, 0, 0) : new Frame(-0.42f * s + 0.12f * early, 0.07f * s + 0.09f * early, -0.18f * s, 74 * s, -14 * s, 62 * s, 0, 0, 0, 0, 0);
    }

    /** Where it's held at rest, from the place Minecraft holds items at: x, y, z, yaw, pitch, roll and size. */
    private static final float[][] HELD = {{-0.10f, 0.20f, -0.02f, 126, 30, 12, 1.02f}, {-0.09f, 0.19f, -0.02f, 122, 36, 10, 0.98f}, {-0.09f, 0.18f, -0.02f, 118, 34, 10, 0.96f}};
    /** What it's spun around in the air, and at the fingertips. */
    private static final float[][] MIDDLE = {{-0.02f, 0}, {0, 0}, {0.03f, 0}};
    private static final float[][] AXIS = {{-0.345f, -0.087f}, {-0.02f, 0}, {0.02f, 0}};
    /** The middle of the grip, which the hand is around. */
    private static final float[][] GRIP = {{-0.135f, -0.035f}, {-0.19f, 0}, {-0.10f, 0}};
    private static final float LONG = 1.4f;
    /** Half the distance between the butterfly's pins. */
    private static final float PIN = 0.0235f;

    /** From the knife's own space to the hand's, before {@link #part}. */
    public static Matrix4f held(Matrix4f m, KnifeShape shape, Frame f, float size, boolean left) {
        float[] h = HELD[shape.like().ordinal()], grip = GRIP[shape.like().ordinal()];
        float side = left ? -1 : 1, yaw = h[3] + f.yaw;
        // The fingertips are above the fist and nearer.
        m.translate(side * (h[0] + f.x - 0.045f * f.out), h[1] + f.y + f.lift + 0.075f * f.out, h[2] + f.z + 0.075f * f.out);
        m.rotateY(rad(left ? 180 - yaw : yaw)).rotateZ(rad(h[4] + f.pitch)).rotateX(rad(side * (h[5] + f.roll)));
        m.scale(h[6] * size).translate(-lerp(grip[0], AXIS[shape.like().ordinal()][0], f.out), -lerp(grip[1], AXIS[shape.like().ordinal()][1], f.out), 0);
        return spun(m, shape, f);
    }

    /** From an arm of Minecraft's player model to the hand's space, with the fist around the grip. */
    public static Matrix4f arm(Matrix4f m, KnifeShape shape, Frame f, boolean left) {
        float[] h = HELD[shape.like().ordinal()];
        float side = left ? -1 : 1;
        m.translate(side * (h[0] + f.x), h[1] + f.y, h[2] + f.z);
        // The arm comes from the lower corner; the wrist follows the knife a little.
        m.rotateY(rad(side * (32 + 0.18f * wrist(f.yaw)))).rotateX(rad(-52 + 0.10f * wrist(f.pitch))).rotateY(rad(side * (18 + 0.22f * wrist(f.roll))));
        // The hand is at the model's +y end; the grip goes through it a little before that end. Longer than the model's, so that its other end stays out of sight.
        return m.scale(0.66f, 0.66f * LONG, 0.66f).translate(side / 16f, (-10 + 1.4f / LONG) / 16, -0.6f / 16);
    }

    /** Whole turns are the knife's, not the wrist's. */
    private static float wrist(float degrees) {
        return (float) (Math.sin(Math.toRadians(degrees)) * 60);
    }

    /** Around its ring, pin or middle. */
    public static Matrix4f spun(Matrix4f m, KnifeShape shape, Frame f) {
        if (f.spin == 0) return m;
        float[] a = MIDDLE[shape.like().ordinal()], b = AXIS[shape.like().ordinal()];
        float x = lerp(a[0], b[0], f.out), y = lerp(a[1], b[1], f.out);
        return m.translate(x, y, 0).rotateZ(rad(f.spin)).translate(-x, -y, 0);
    }

    /** From a part's own space to the knife's. */
    public static Matrix4f part(Matrix4f m, KnifeShape shape, int part, Frame f) {
        if (shape.like() != KnifeShape.BUTTERFLY) return m;
        // The half that's held has its pin above; the blade turns around that one, and the other half around the blade's second pin.
        if (part == 0) return m.translate(0, PIN, 0);
        m.translate(0, PIN, 0).rotateZ(rad(f.blade)).translate(0, -PIN, 0);
        return part == 1 ? m : m.translate(0, -PIN, 0).rotateZ(rad(f.handle));
    }

    /** Where it's seen by itself, in the cube of one block that Minecraft gives an item. */
    public enum Place { ICON, GROUND, FRAME, HEAD, THIRD }

    /** From the knife's space to that cube. */
    public static Matrix4f placed(Matrix4f m, KnifeShape shape, Place place, boolean left) {
        m.translate(0.5f, 0.5f, 0.5f);
        if (place == Place.THIRD) {
            // The hand of a player, whose arm is along this z.
            m.translate(0, 0.06f, 0.02f).rotateY(rad(left ? 90 : -90)).rotateZ(rad(left ? 80 : 100)).scale(0.95f);
            float[] grip = GRIP[shape.like().ordinal()];
            return m.translate(-grip[0], -grip[1], 0);
        }
        if (place == Place.FRAME || place == Place.HEAD) m.rotateY((float) Math.PI);
        if (place == Place.GROUND) m.translate(0, 0.08f, 0).scale(0.55f);
        // Lies across from corner to corner and fills the square.
        float[] box = shape.across();
        float fit = 0.97f / Math.max(box[2] - box[0], box[3] - box[1]);
        return m.scale(fit).translate(-(box[0] + box[2]) / 2, -(box[1] + box[3]) / 2, 0).rotateZ(rad(KnifeShape.ACROSS));
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float rad(float degrees) {
        return (float) Math.toRadians(degrees);
    }
}
