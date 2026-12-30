package unity.rendering.items.knife;

import java.util.List;
import unity.rendering.items.knife.Mesh.Skin;
import unity.rendering.items.knife.Mesh.Station;

/**
 * The knives, all drawn for Unity. The blade points along +x with its edge down, the origin is where the hand holds it,
 * and one unit is a block.
 */
public enum KnifeShape {
    KARAMBIT, BUTTERFLY, BAYONET, MINECRAFT_KARAMBIT, MINECRAFT_BUTTERFLY, MINECRAFT_KNIFE;

    /** Pieces that move by themselves: what's held, and for the butterfly the blade and the other half of the handle. */
    public final List<Mesh> parts;
    /** The part the counter sits on, the case of the counter, and its display on both sides. */
    public final int counterOn;
    public final Mesh counter, display;
    private float[] across;

    KnifeShape() {
        parts = switch (ordinal()) {
            case 0 -> List.of(karambit());
            case 1 -> List.of(half(true), butterfly(), half(false));
            case 2 -> List.of(bayonet());
            case 3 -> Blocky.claw();
            case 4 -> Blocky.butterfly();
            default -> Blocky.knife();
        };
        counterOn = ordinal() % 3 == 1 ? 1 : 0;
        // Where on the blade, how it's turned, and how thick the blade is there.
        float[] at = switch (ordinal()) {
            case 0 -> new float[] {0.150f, 0.0225f, 3, 0.0190f};
            case 1 -> new float[] {0.112f, 0.0030f, 0, 0.0146f};
            case 2 -> new float[] {0.128f, 0.0040f, 0, 0.0172f};
            case 3 -> new float[] {0.150f, 0.0330f, -8, 0.0200f};
            case 4 -> new float[] {0.140f, 0.0000f, 0, 0.0200f};
            default -> new float[] {0.170f, 0.0000f, 0, 0.0200f};
        };
        counter = box(at, 0.056f, 0.0205f, at[3]);
        display = new Mesh();
        for (int side = -1; side <= 1; side += 2) display.quad(corners(at, 0.050f * side, 0.0165f), side * (at[3] + 0.0006f), Section.DISPLAY);
    }

    /** Whether it's made of squares like Minecraft's own items. */
    public boolean blocky() {
        return ordinal() >= 3;
    }

    /** The first three are held, drawn and thrown in ways of their own; the others like the one of these they look like. */
    public KnifeShape like() {
        return values()[ordinal() % 3];
    }

    /** How far it's turned in the picture of the inventory, in degrees. */
    static final float ACROSS = 45;

    /** The least and the greatest x and y once it's turned by {@link #ACROSS}. */
    float[] across() {
        if (across == null) {
            float[] box = {9, 9, -9, -9};
            float s = (float) Math.sin(Math.toRadians(ACROSS)), c = (float) Math.cos(Math.toRadians(ACROSS));
            for (Mesh m : parts) for (int f = 0; f < m.faces(); f++) for (int k = 0; k < 4; k++) {
                float x = m.at(f, k, 0) * c - m.at(f, k, 1) * s, y = m.at(f, k, 0) * s + m.at(f, k, 1) * c;
                box[0] = Math.min(box[0], x);
                box[1] = Math.min(box[1], y);
                box[2] = Math.max(box[2], x);
                box[3] = Math.max(box[3], y);
            }
            across = box;
        }
        return across;
    }

    private interface At {
        Station at(float t);
    }

    private static Station[] line(int steps, At at) {
        Station[] out = new Station[steps + 1];
        for (int i = 0; i <= steps; i++) out[i] = at.at(i / (float) steps);
        return out;
    }

    private static float[][] round(int corners) {
        float[][] out = new float[corners][];
        for (int i = 0; i < corners; i++) out[i] = new float[] {(float) Math.cos(i * 2 * Math.PI / corners), (float) Math.sin(i * 2 * Math.PI / corners)};
        return out;
    }

    private static float smooth(float t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static Station ringAt(float x, float y, float r, float wide, float thick, float t) {
        double a = t * 2 * Math.PI;
        float ux = (float) Math.cos(a), uy = (float) Math.sin(a);
        return new Station(x + ux * r, y + uy * r, ux, uy, wide, wide, thick, t);
    }

    private static void ring(Mesh m, float x, float y, float r, float wide, float thick, Skin skin) {
        Station[] around = new Station[22];
        for (int i = 0; i < around.length; i++) around[i] = ringAt(x, y, r, wide, thick, i / (float) around.length);
        m.loft(around, Section.ROUNDED, true, skin);
    }

    /** A rectangle on the blade, turned with it: left top, left bottom, right bottom, right top as seen from its side. */
    private static float[][] corners(float[] at, float halfLong, float halfHigh) {
        float c = (float) Math.cos(Math.toRadians(at[2])), s = (float) Math.sin(Math.toRadians(at[2]));
        float[][] out = new float[4][];
        for (int i = 0; i < 4; i++) {
            float x = i < 2 ? -halfLong : halfLong, y = i == 0 || i == 3 ? halfHigh : -halfHigh;
            out[i] = new float[] {at[0] + x * c - y * s, at[1] + x * s + y * c};
        }
        return out;
    }

    private static Mesh box(float[] at, float halfLong, float halfHigh, float thick) {
        float c = (float) Math.cos(Math.toRadians(at[2])), s = (float) Math.sin(Math.toRadians(at[2]));
        return new Mesh().loft(line(1, t -> new Station(at[0] + (2 * t - 1) * halfLong * c, at[1] + (2 * t - 1) * halfLong * s, -s, c, halfHigh, halfHigh, thick, t)), Section.FLAT, false, Section.CASE);
    }

    private static Mesh karambit() {
        Mesh m = new Mesh();
        // The claw: a quarter of a circle that gets narrower towards the tip.
        float r = 0.265f, cx = 0.155f, cy = -0.245f;
        m.loft(line(26, t -> {
            double a = Math.toRadians(108 - 104 * t);
            float ux = (float) Math.cos(a), uy = (float) Math.sin(a), left = (float) Math.pow(1 - t, 0.72);
            float wide = 0.062f * left + 0.004f * (1 - t);
            return new Station(cx + ux * r, cy + uy * r, ux, uy, wide * 1.05f, wide * 0.95f, 0.0165f * (0.25f + 0.75f * left) * (t > 0.999f ? 0 : 1), t);
        }), Section.CLAW, false, Section.BLADE);
        // Where the blade goes into the grip.
        m.loft(line(3, t -> new Station(0.03f + 0.052f * t, 0.004f + 0.006f * t, -0.28f, 0.96f, 0.064f, 0.062f, 0.0215f, t)), Section.FLAT, false, Section.METAL);
        // The grip, with a swelling for each finger.
        m.loft(line(22, t -> {
            float x = 0.045f - 0.33f * t, y = 0.002f - 0.055f * (float) Math.sin(t * 1.9) - 0.02f * t, bump = (float) Math.sin(t * Math.PI * 5.2 + 0.6) * 0.0065f;
            double slope = Math.atan2(0.055 * 1.9 * Math.cos(t * 1.9) + 0.02, 0.33);
            return new Station(x, y, (float) -Math.sin(slope), (float) Math.cos(slope), 0.050f - 0.010f * t, 0.050f - 0.012f * t + bump, 0.026f - 0.002f * t, t);
        }), Section.ROUNDED, false, Section.GRIP);
        ring(m, -0.345f, -0.087f, 0.056f, 0.0155f, 0.019f, Section.METAL);
        return m;
    }

    private static Mesh butterfly() {
        Mesh m = new Mesh();
        m.loft(line(26, t -> {
            float x = 0.035f + 0.47f * t, above = 0.040f - 0.034f * smooth((t - 0.52f) / 0.48f), below = 0.040f * (float) Math.sqrt(Math.max(0, 1 - Math.pow(Math.max(0, (t - 0.60f) / 0.40f), 2.2)));
            return new Station(x, 0, 0, 1, t > 0.999f ? 0.002f : above, t > 0.999f ? 0 : below, 0.0135f * (1 - 0.55f * smooth((t - 0.5f) * 2)), t);
        }), Section.GROUND, false, Section.BLADE);
        // The part between the two pins.
        m.loft(line(2, t -> new Station(-0.022f + 0.062f * t, 0, 0, 1, 0.043f, 0.043f, 0.0145f, t)), Section.FLAT, false, Section.METAL);
        for (int side = -1; side <= 1; side += 2) pin(m, 0, side * 0.0235f, 0.0095f, 0.0265f);
        return m;
    }

    private static void pin(Mesh m, float x, float y, float r, float thick) {
        m.loft(line(2, t -> {
            float s = 2 * t - 1;
            return new Station(x + s * r, y, 0, 1, r * (Math.abs(s) > 0.5f ? 0.42f : 1), r * (Math.abs(s) > 0.5f ? 0.42f : 1), thick, 0.5f);
        }), new float[][] {{1, 1}, {-1, 1}, {-1, -1}, {1, -1}}, false, Section.METAL);
    }

    /** Half of the butterfly's handle, from its pin at the origin along -x. The one that's held has the latch. */
    private static Mesh half(boolean held) {
        Mesh m = new Mesh();
        for (int side = -1; side <= 1; side += 2) {
            // Two cheeks with a slot between them, where the blade goes.
            float z = side * 0.0195f;
            Mesh cheek = new Mesh().loft(line(18, t -> new Station(0.026f - 0.475f * t, 0, 0, 1, 0.0215f - 0.0025f * (float) Math.sin(t * Math.PI), 0.0215f - 0.0025f * (float) Math.sin(t * Math.PI), 0.0052f, t)), Section.FLAT, false, Section.GRIP);
            m.add(cheek, 0, 0, z);
        }
        // The bridge that joins them at the far end.
        m.loft(line(2, t -> new Station(-0.395f - 0.045f * t, 0, 0, 1, 0.017f, 0.017f, 0.0145f, t)), Section.FLAT, false, Section.METAL);
        if (held) m.loft(line(3, t -> new Station(-0.448f - 0.052f * t, -0.004f * t, 0, 1, 0.0095f, 0.0095f, 0.0075f, t)), Section.ROUNDED, false, Section.METAL);
        return m;
    }

    private static Mesh bayonet() {
        Mesh m = new Mesh();
        m.loft(line(32, t -> {
            float x = 0.055f + 0.56f * t, clip = Math.max(0, (t - 0.66f) / 0.34f), belly = Math.max(0, (t - 0.80f) / 0.20f);
            float above = 0.043f - 0.038f * (float) Math.sqrt(clip) * (clip > 0 ? 1 : 0), below = 0.041f * (float) Math.sqrt(Math.max(0, 1 - belly * belly));
            return new Station(x, 0, 0, 1, t > 0.999f ? 0.004f : above, t > 0.999f ? -0.004f : below, 0.0150f * (1 - 0.6f * clip), t);
        }), Section.GROUND, false, Section.BLADE);
        // The guard, longer below, with the ring that goes over a barrel above.
        m.loft(line(6, t -> new Station(0.046f, 0.052f - 0.128f * t, 1, 0, 0.0135f, 0.0135f, 0.0235f - 0.006f * Math.abs(2 * t - 1), t)), Section.ROUNDED, false, Section.METAL);
        ring(m, 0.046f, 0.089f, 0.031f, 0.0085f, 0.0135f, Section.METAL);
        // The grip, with grooves all along it.
        m.loft(line(44, t -> {
            float swell = 0.0385f + 0.0035f * (float) Math.sin(t * Math.PI), groove = (int) (t * 44) % 4 == 0 ? 0.0032f : 0;
            return new Station(0.036f - 0.262f * t, 0, 0, 1, swell - groove, swell - groove, 0.0275f - groove, t);
        }), round(12), false, Section.GRIP);
        m.loft(line(5, t -> {
            float s = (float) Math.sqrt(Math.max(0.12f, 1 - Math.pow(Math.max(0, t - 0.35f) / 0.65f, 2)));
            return new Station(-0.224f - 0.052f * t, 0, 0, 1, 0.0425f * s, 0.0425f * s, 0.0315f * s, t);
        }), round(12), false, Section.METAL);
        return m;
    }

    /** Kept apart, as the shapes above are made before anything else in this class. */
    static final class Section {
        private Section() {}

        enum Part {
            BLADE, GRIP, METAL;

            Skin skin() {
                return this == BLADE ? Section.BLADE : this == GRIP ? Section.GRIP : Section.METAL;
            }
        }

        /** Places on the picture from {@link KnifeSkin}: the blade above, grip, metal and the case of the counter below. The display has a picture of its own. */
        static final Skin BLADE = new Skin(0, 0, 1, 0.5f, 1), GRIP = new Skin(0, 0.5f, 0.5f, 0.75f, 0.25f), METAL = new Skin(0.5f, 0.5f, 1, 0.75f, 0.75f),
                CASE = new Skin(0.5f, 0.75f, 1, 1, 0.35f), DISPLAY = new Skin(0, 0, 1, 1, 0);

        /** A blade: flat above, ground to an edge below. */
        static final float[][] GROUND = {{1, 0.75f}, {0.15f, 1}, {-1, 0}, {0.15f, -1}, {1, -0.75f}};
        /** A blade that's sharp on its inside only a little further up. */
        static final float[][] CLAW = {{1, 0.35f}, {0.45f, 1}, {-0.1f, 1}, {-1, 0}, {-0.1f, -1}, {0.45f, -1}, {1, -0.35f}};
        static final float[][] ROUNDED = {{1, 0.45f}, {0.55f, 1}, {-0.55f, 1}, {-1, 0.45f}, {-1, -0.45f}, {-0.55f, -1}, {0.55f, -1}, {1, -0.45f}};
        static final float[][] FLAT = {{1, 0.8f}, {0.88f, 1}, {-0.88f, 1}, {-1, 0.8f}, {-1, -0.8f}, {-0.88f, -1}, {0.88f, -1}, {1, -0.8f}};
    }
}
