package unity.rendering.items;

/** A set of colours that totems and pearls come in, and how light leaves them. */
public enum Tone {
    FROST(0x0B2A4A, 0x2F7FC0, 0x7CC9F2, 0xF4FCFF, 0x12E0FF, 0xBFF2FF, Shape.STAR, 0.25, -0.35, false),
    EMBER(0x2A0705, 0x9C1F0C, 0xF5711C, 0xFFD97A, 0xFFF3C0, 0xFF8A2A, Shape.GLOW, 0.4, 1.1, false),
    VOID(0x07030F, 0x2F1160, 0x7A34D6, 0xE3C4FF, 0xFF4DF0, 0xA05CFF, Shape.DIAMOND, 0.2, 0.0, true),
    BLOSSOM(0x4A1230, 0xC74A86, 0xF79CC3, 0xFFF0F6, 0xFFFFFF, 0xFFB4D6, Shape.PETAL, 1.2, -0.45, false),
    ANGEL(0x6B5A2A, 0xD9B75A, 0xF7EAC0, 0xFFFFFF, 0x7FD8FF, 0xFFF3C8, Shape.STAR, 0.3, 0.7, false),
    TOXIC(0x07230B, 0x1F7A24, 0x74DB3A, 0xF1FFB8, 0xFF3FA0, 0x9BFF3C, Shape.GLOW, 0.5, 0.5, false),
    MIDNIGHT(0x05070F, 0x16306B, 0x3F7BFF, 0xE6F0FF, 0xFFFFFF, 0x55DCF5, Shape.STAR, 0.35, 0.1, false);

    /** What flies out of it. */
    public enum Shape { STAR, GLOW, DIAMOND, PETAL }

    private final int[] steps;
    /** Of the totem's eyes, and of its light. */
    public final int eyes, light;
    public final Shape shape;
    /** How much the sparks sway, how fast they rise in blocks a second, and whether they're drawn in first. */
    public final double sway, rise;
    public final boolean inwards;

    Tone(int darkest, int dark, int bright, int brightest, int eyes, int light, Shape shape, double sway, double rise, boolean inwards) {
        steps = new int[] {darkest, dark, bright, brightest};
        this.eyes = eyes;
        this.light = 0xFF000000 | light;
        this.shape = shape;
        this.sway = sway;
        this.rise = rise;
        this.inwards = inwards;
    }

    /** The colour that stands for a brightness from 0 to 1, as 0xRRGGBB. */
    public int at(double bright) {
        double t = Math.clamp(bright, 0, 1) * (steps.length - 1);
        int i = Math.min(steps.length - 2, (int) t), a = steps[i], b = steps[i + 1];
        double k = t - i;
        return mix(a >> 16, b >> 16, k) << 16 | mix(a >> 8, b >> 8, k) << 8 | mix(a, b, k);
    }

    private static int mix(int a, int b, double k) {
        return (int) Math.round((a & 255) + ((b & 255) - (a & 255)) * k);
    }

    /**
     * A picture in these colours: what was bright stays bright.
     *
     * @param argb the picture, line by line
     * @param eyes whether bright green in it gets the colour of the eyes
     */
    public int[] paint(int[] argb, boolean eyes) {
        double least = 1, most = 0;
        for (int p : argb) if (p >>> 24 > 127) {
            least = Math.min(least, bright(p));
            most = Math.max(most, bright(p));
        }
        double span = Math.max(0.05, most - least);
        int[] out = new int[argb.length];
        for (int i = 0; i < argb.length; i++) {
            int p = argb[i];
            boolean eye = eyes && (p >> 8 & 255) > (p >> 16 & 255) * 1.25 && (p >> 8 & 255) > (p & 255) * 1.15;
            double bright = (bright(p) - least) / span;
            // The palest shade is for the highlights only, or a pearl would be white all over.
            out[i] = p & 0xFF000000 | (eye ? shade(this.eyes, 0.55 + 0.45 * bright) : at(Math.pow(bright, 1.45)));
        }
        return out;
    }

    private static int shade(int rgb, double k) {
        return (int) ((rgb >> 16 & 255) * k) << 16 | (int) ((rgb >> 8 & 255) * k) << 8 | (int) ((rgb & 255) * k);
    }

    private static double bright(int p) {
        return ((p >> 16 & 255) * 0.30 + (p >> 8 & 255) * 0.59 + (p & 255) * 0.11) / 255;
    }
}
