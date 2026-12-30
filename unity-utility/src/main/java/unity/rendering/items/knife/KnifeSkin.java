package unity.rendering.items.knife;

import static unity.rendering.pictures.Paint.*;

/** What a knife is painted with. Every picture is worked out here; nothing is taken from a game. */
public enum KnifeSkin {
    MIDNIGHT(0x141A2E, 0x8FA6D8), FADE(0x1B1B20, 0xE9C46A), NEBULA(0x15121F, 0xA58CD9), TIGER(0x17130D, 0xD9A441), DAMASCUS(0x3A2A1E, 0xB9BEC6), WEB(0x1A0E10, 0xB8BCC4),
    MARBLE(0x16161B, 0xD0D4DC), FORGED(0x4A3222, 0xC9A35B), EMERALD(0x0F1F1A, 0x9FE3C0), GOLD(0x2A1C0C, 0xF2CB62), STEEL(0x24262B, 0xC3C8D0), BY_ITEM(0x22242A, 0xB9BEC6), YOUR_PICTURE(0x1B1C21, 0xC3C8D0);

    public static final int SIZE = 512;
    private static final int HALF = SIZE / 2, QUARTER = SIZE / 4;
    /** How many times longer than wide a blade is, so that patterns aren't stretched. */
    private static final float LONG = 5.6f;
    /** The bits of the digits 0 to 9, three wide and five high, from the top left. */
    private static final int[] DIGITS = {0b111_101_101_101_111, 0b010_110_010_010_111, 0b111_001_111_100_111, 0b111_001_111_001_111, 0b101_101_111_001_001, 0b111_100_111_001_111, 0b111_100_111_101_111,
            0b111_001_010_010_010, 0b111_101_111_101_111, 0b111_101_111_001_111};

    final int grip, metal;

    KnifeSkin(int grip, int metal) {
        this.grip = grip;
        this.metal = metal;
    }

    /** What the picture depends on. {@code wear} from 0 to 1; {@code item} colours the blade for {@link #BY_ITEM}. */
    public record Wish(KnifeSkin skin, KnifeShape shape, float wear, int item, Picture picture) {}

    /** Somebody's own picture, as 0xAARRGGBB. */
    public record Picture(String name, int width, int height, int[] argb) {}

    /** {@link #SIZE} times {@link #SIZE} colours as 0xAARRGGBB: the blade above; grip, metal and the case of the counter below. */
    public static int[] paint(Wish w) {
        int[] out = new int[SIZE * SIZE];
        blade(out, w);
        grip(out, w);
        metal(out, w);
        casing(out);
        return out;
    }

    // ---- The blade ----

    private static void blade(int[] out, Wish w) {
        for (int y = 0; y < HALF; y++) {
            float v = (y + 0.5f) / HALF;
            for (int x = 0; x < SIZE; x++) {
                float u = (x + 0.5f) / SIZE, px = u * LONG, py = v;
                int c = w.skin.colour(u, v, px, py, w);
                float brushed = noise(px * 1.4f, py * 85, 71) * 0.6f + noise(px * 6, py * 170, 72) * 0.4f;
                c = light(c, 0.93f + 0.14f * brushed);
                // The ground edge is bare steel, and so is what the wear takes off: first at the edge and the spine.
                float steel = 0.70f + 0.18f * noise(px * 2, py * 60, 73);
                int bare = rgb(steel * 0.95f, steel * 0.97f, steel);
                float edge = smooth(0.845f, 0.875f, v);
                if (w.skin != YOUR_PICTURE || w.wear > 0) c = mix(c, light(bare, 1.12f), edge * 0.92f);
                if (w.wear > 0.001f) {
                    float rim = Math.max(1 - v * 7, (v - 0.72f) * 5), tip = (u - 0.86f) * 5;
                    float worn = fractal(px * 3.1f, py * 5.5f, 5, 91) + 0.32f * Math.max(0, Math.max(rim, tip)) + 0.10f * noise(px * 26, py * 40, 92);
                    float limit = 1.02f - 0.62f * w.wear;
                    float off = smooth(limit, limit + 0.045f, worn);
                    float scratch = ridge(px * 1.1f + py * 0.35f, py * 26 + px * 2.4f, 93);
                    off = Math.max(off, smooth(0.985f - 0.05f * w.wear, 1, scratch) * w.wear);
                    c = mix(c, light(bare, 0.86f), off * 0.94f);
                }
                // A line where the grinding starts, and darker towards the spine.
                float bevel = Math.abs(v - 0.425f);
                c = light(c, 1 - 0.16f * smooth(0.012f, 0.004f, bevel));
                c = light(c, 0.90f + 0.10f * smooth(0, 0.10f, v));
                out[y * SIZE + x] = 0xFF000000 | c;
            }
        }
    }

    private int colour(float u, float v, float px, float py, Wish w) {
        return switch (this) {
            case MIDNIGHT -> {
                float cloud = fractal(px * 0.9f + 3, py * 1.6f, 4, 11);
                int c = gradient(u * 0.75f + cloud * 0.35f, 0x060914, 0x0D1A3C, 0x1B3C86, 0x3F7BE0, 0x9CC6FF);
                // Stars, and a crescent near the grip.
                float s = stars(px * 15, py * 15, 12);
                c = mix(c, 0xF4F8FF, s);
                float mx = px - 0.95f, my = py - 0.40f, a = (float) Math.hypot(mx, my), b = (float) Math.hypot(mx - 0.095f, my + 0.045f);
                yield mix(c, 0xF2F6FF, smooth(0.200f, 0.188f, a) * smooth(0.158f, 0.170f, b));
            }
            case FADE -> gradient(u * 1.02f + (v - 0.5f) * 0.16f, 0xF7D774, 0xF4A259, 0xEE5D8A, 0xA64AC9, 0x4B5BE0, 0x36B5E8);
            case NEBULA -> {
                float wx = fractal(px * 1.1f, py * 1.3f, 4, 21), wy = fractal(px * 1.1f + 9, py * 1.3f + 4, 4, 22);
                float n = fractal(px * 0.9f + 2.6f * wx, py * 1.1f + 2.6f * wy, 5, 23);
                int c = gradient(n * 1.35f - 0.14f, 0x0A0714, 0x241057, 0x5B1FA8, 0xC0369B, 0xFF7FB0, 0x2E63E8);
                yield mix(c, 0xFFFFFF, 0.8f * stars(px * 11, py * 11, 24));
            }
            case TIGER -> {
                float bend = fractal(px * 1.2f, py * 1.5f, 3, 31), wave = px * 5.2f + (py - 0.5f) * 2.2f + bend * 3.4f, thick = 0.12f + 0.55f * fractal(px * 1.6f, py * 2.4f, 3, 32);
                float stripe = smooth(thick - 0.05f, thick + 0.05f, Math.abs((float) Math.sin(wave)));
                yield mix(0x22140A, gradient(0.25f + 0.6f * noise(px * 2, py * 3, 33) + 0.25f * (0.5f - v), 0xA85E12, 0xE59A24, 0xFFD36B), stripe);
            }
            case DAMASCUS -> {
                float n = fractal(px * 0.8f, py * 1.5f, 4, 41) * 7 + px * 0.7f + py * 2.2f, f = 0.5f + 0.5f * (float) Math.sin(n * 7.5);
                yield gradient(0.12f + 0.80f * f * f * (3 - 2 * f), 0x34383F, 0x6D747E, 0xB9C0C9, 0xE3E8EE);
            }
            case WEB -> {
                float[] cell = cells(px * 2.6f + 0.35f * fractal(px * 2, py * 2, 3, 51), py * 2.6f, 52);
                float line = smooth(0.075f, 0.035f, cell[1] - cell[0]);
                // Threads between the spokes.
                float thread = smooth(0.80f, 0.97f, (float) Math.cos(cell[0] * 24)) * smooth(0.9f, 0.5f, cell[1]) * 0.75f;
                yield mix(gradient(0.2f + 0.7f * fractal(px * 1.5f, py * 2, 4, 53), 0x4C0710, 0x9B1220, 0xD42A35), 0x120305, Math.max(line, thread));
            }
            case MARBLE -> {
                float wx = fractal(px * 0.7f, py * 1.0f, 4, 61), n = fractal(px * 0.7f + 3 * wx, py * 0.9f + 2 * wx, 4, 62);
                float vein = smooth(0.93f, 1, ridge(px * 0.8f + 2 * wx, py * 1.2f + n, 63));
                yield mix(gradient(n * 1.7f - 0.32f, 0x0E2A9E, 0x2D7BF2, 0x101226, 0xD9202C, 0xFF7A1F, 0xFFD23F), 0xFFF3D6, vein * 0.35f);
            }
            case FORGED -> {
                float n = fractal(px * 1.1f + 5, py * 1.5f, 5, 81), m = fractal(px * 2.3f, py * 2.6f + 7, 4, 82);
                yield gradient(n * 1.25f + m * 0.35f - 0.32f, 0x2A5BC4, 0x5AA9E6, 0x5A4AA8, 0x9B5FA5, 0xC79A4B, 0xE8C877, 0x8C8F98);
            }
            case EMERALD -> {
                float[] cell = cells(px * 1.7f, py * 2.1f, 86);
                float n = fractal(px * 1.3f, py * 1.7f, 4, 85);
                yield gradient(0.15f + 0.45f * cell[0] + 0.5f * n * smooth(0, 0.12f, cell[1] - cell[0]), 0x03150F, 0x0B5A3C, 0x18B374, 0x7CF5B5, 0xE6FFF1);
            }
            case GOLD -> gradient(0.25f + 0.55f * fractal(px * 1.2f, py * 9, 4, 87) + 0.18f * (0.5f - v), 0x8C5A12, 0xD69A25, 0xF7CB58, 0xFFEFAE);
            case STEEL -> gradient(0.35f + 0.35f * fractal(px, py * 8, 3, 88), 0x7E858F, 0xB2B9C2, 0xDDE2E8);
            case BY_ITEM -> gradient(0.18f + 0.62f * fractal(px * 1.1f, py * 5, 4, 89) + 0.15f * (0.5f - v), light(w.item, 0.45f), w.item, mix(w.item, 0xFFFFFF, 0.45f));
            case YOUR_PICTURE -> {
                Picture p = w.picture;
                if (p == null || p.width < 1 || p.height < 1) yield STEEL.colour(u, v, px, py, w);
                // The whole blade is covered: the picture's middle, cut to the blade's proportions.
                float ratio = p.width / (float) p.height, ku = ratio > LONG ? LONG / ratio : 1, kv = ratio > LONG ? 1 : ratio / LONG;
                int c = p.argb[Math.clamp((int) ((0.5f + (v - 0.5f) * kv) * p.height), 0, p.height - 1) * p.width + Math.clamp((int) ((0.5f + (u - 0.5f) * ku) * p.width), 0, p.width - 1)];
                yield mix(0xB2B9C2, c & 0xFFFFFF, (c >>> 24) / 255f);
            }
        };
    }

    // ---- The other parts ----

    private static void grip(int[] out, Wish w) {
        int base = w.skin.grip;
        for (int y = 0; y < QUARTER; y++) {
            for (int x = 0; x < HALF; x++) {
                float u = (x + 0.5f) / HALF, v = (y + 0.5f) / QUARTER, px = u * 7, py = v;
                int c = light(base, 0.90f + 0.30f * fractal(px * 3, py * 4, 3, 101));
                // Squares have dark ones around them; so dark a grip would be a hole.
                if (w.shape.blocky()) c = mix(light(base, 1.5f), light(w.skin.metal, 0.55f), 0.35f + 0.25f * noise(px * 9, py * 9, 103));
                int alpha = 255;
                if (!w.shape.blocky()) switch (w.shape.like()) {
                    case KARAMBIT -> {
                        // Crossed grooves, and three screws.
                        float a = Math.abs(fract(px * 1.9f + py * 1.9f) - 0.5f), b = Math.abs(fract(px * 1.9f - py * 1.9f) - 0.5f);
                        if (v > 0.16f && v < 0.84f) c = light(c, 1 + 0.55f * smooth(0.13f, 0.30f, Math.min(a, b)) - 0.35f * smooth(0.10f, 0.04f, Math.min(a, b)));
                        for (float at : new float[] {0.12f, 0.50f, 0.86f}) c = screw(c, w.skin.metal, (u - at) * 7, v - 0.5f, 0.105f);
                    }
                    case BUTTERFLY -> {
                        // The colour of the skin along the handle, with holes going through.
                        int skin = w.skin.colour(u, 0.15f + 0.5f * v, px * 0.8f, py * 0.6f, w);
                        c = mix(light(w.skin.metal, 0.62f + 0.22f * noise(px * 2, py * 40, 102)), skin, w.skin == STEEL || w.skin == DAMASCUS ? 0.2f : 0.55f);
                        float rim = Math.max(smooth(0.14f, 0.05f, v), smooth(0.86f, 0.95f, v));
                        c = mix(c, w.skin.metal, rim * 0.7f);
                        for (int i = 0; i < 6; i++) {
                            float d = (float) Math.hypot((u - (0.17f + i * 0.122f)) * 10.6f, v - 0.5f), r = i % 2 == 0 ? 0.27f : 0.19f;
                            c = mix(c, light(w.skin.metal, 1.15f), smooth(r + 0.085f, r + 0.05f, d) * 0.85f);
                            if (d < r) alpha = 0;
                        }
                    }
                    default -> c = light(c, 0.72f + 0.55f * (float) Math.pow(Math.abs(Math.sin(u * 11 * Math.PI)), 0.5));
                }
                out[(HALF + y) * SIZE + x] = alpha << 24 | c;
            }
        }
    }

    private static int screw(int c, int metal, float x, float y, float r) {
        float d = (float) Math.hypot(x, y);
        c = mix(c, light(metal, 0.85f), smooth(r, r - 0.02f, d));
        return mix(c, 0x101014, Math.max(smooth(0.016f, 0.008f, Math.abs(d - r)) * 0.7f, smooth(0.028f, 0.014f, Math.abs(x - y)) * smooth(r * 0.75f, r * 0.6f, d)));
    }

    private static void metal(int[] out, Wish w) {
        for (int y = 0; y < QUARTER; y++) {
            for (int x = 0; x < HALF; x++) {
                float u = (x + 0.5f) / HALF, v = (y + 0.5f) / QUARTER;
                int c = light(w.skin.metal, 0.66f + 0.20f * noise(u * 3, v * 46, 111) + 0.10f * fractal(u * 9, v * 9, 3, 112));
                out[(HALF + y) * SIZE + HALF + x] = 0xFF000000 | c;
            }
        }
    }

    private static void casing(int[] out) {
        for (int y = HALF + QUARTER; y < SIZE; y++) for (int x = HALF; x < SIZE; x++) out[y * SIZE + x] = 0xFF000000 | light(0x2A2E37, 0.8f + 0.3f * noise(x * 0.04f, y * 0.9f, 121));
    }

    /** How large the picture of the counter's display is. */
    public static final int DISPLAY_WIDTH = 256, DISPLAY_HEIGHT = 84;

    /** The number of kills, in small lit squares on a dark display. */
    public static int[] display(int kills, int accent) {
        int[] out = new int[DISPLAY_WIDTH * DISPLAY_HEIGHT];
        String digits = String.format(java.util.Locale.ROOT, "%05d", Math.clamp(kills, 0, 99999));
        int dot = 12, left = (DISPLAY_WIDTH - (digits.length() * 4 - 1) * dot) / 2, top = (DISPLAY_HEIGHT - 5 * dot) / 2;
        for (int y = 0; y < DISPLAY_HEIGHT; y++) {
            for (int x = 0; x < DISPLAY_WIDTH; x++) {
                int c = 0x080B12, col = Math.floorDiv(x - left, dot), row = Math.floorDiv(y - top, dot);
                int inX = Math.floorMod(x - left, dot), inY = Math.floorMod(y - top, dot);
                if (row >= 0 && row < 5 && col >= 0 && col < digits.length() * 4 && col % 4 < 3 && inX > 0 && inY > 0) {
                    boolean lit = (DIGITS[digits.charAt(col / 4) - '0'] >> (4 - row) * 3 + 2 - col % 4 & 1) != 0;
                    // Zeros in front stay dim.
                    boolean leading = col / 4 < digits.length() - 1 && digits.substring(0, col / 4 + 1).chars().allMatch(d -> d == '0');
                    c = lit ? leading ? mix(0x080B12, accent, 0.28f) : mix(accent, 0xFFFFFF, 0.25f) : 0x0E131E;
                }
                out[y * DISPLAY_WIDTH + x] = 0xFF000000 | c;
            }
        }
        return out;
    }

    /** What polished metal reflects, by the direction it faces: white with how strong as its alpha. */
    public static int[] reflection(int size) {
        int[] out = new int[size * size];
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float nx = (x + 0.5f) / size * 2 - 1, ny = 1 - (y + 0.5f) / size * 2, r = (float) Math.sqrt(nx * nx + ny * ny), up = 0;
                // A wide lamp above, a narrow one to the left, and a rim all around.
                up += 0.62f * smooth(0.18f, 0.55f, ny) * smooth(1.0f, 0.70f, ny) * smooth(0.95f, 0.45f, Math.abs(nx - 0.05f));
                up += 0.42f * smooth(0.10f, 0.03f, Math.abs(nx + 0.52f - 0.12f * ny)) * smooth(0.9f, 0.5f, Math.abs(ny));
                up += 0.20f * smooth(0.13f, 0.02f, Math.abs(nx - 0.46f)) * smooth(0.8f, 0.4f, Math.abs(ny + 0.1f));
                up += 0.30f * smooth(0.80f, 1.0f, r);
                out[y * size + x] = (int) (255 * Math.clamp(up, 0, 0.85f)) << 24 | 0xF4F8FF;
            }
        }
        return out;
    }
}
