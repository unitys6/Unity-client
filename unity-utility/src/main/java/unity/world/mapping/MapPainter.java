package unity.world.mapping;

import java.util.BitSet;
import unity.world.chunks.BlockVolume;
import unity.world.underground.LitSpace;

/** Turns a {@link ChunkMap} into 16 x 16 ARGB pixels. */
public final class MapPainter {
    /** What a map shows. */
    public enum Mode { SURFACE, CAVES, HEIGHT, CHANGES }

    /** Columns where something was dug out since the last visit, filled in, or both. */
    public static final int DUG = 0xFFF5B83D, FILLED = 0xFF45B6FF, BOTH = 0xFFF1F5FC;
    /** The heights the height map's colours run between. */
    public static final int WATER = 0xFF1E6FD0, LOW = 32, HIGH = 192;
    /** What somebody's light turns a cave's floor into, what lava and the like do, and the ground the server kept to itself. */
    public static final int LIT = 0xFFFFC04D, GLOW = 0xFF2FD9D0, HELD = 0xFF17140F;
    private static final int ROCK = 0xFF0C0D16, UNKNOWN = 0;

    private MapPainter() {}

    /**
     * @param before   the same chunk on the last visit, if anything changed
     * @param compared whether there was a last visit to compare with
     * @param floor    lowest world height of the cave layer
     * @param depth    how many blocks the layer is tall
     * @param deep     colour of the cave layer's lowest floors, {@code shallow} of its highest
     */
    public static int[] paint(ChunkMap map, ChunkMap before, boolean compared, Mode mode, int floor, int depth, int deep, int shallow) {
        return paint(map, before, compared, mode, floor, depth, deep, shallow, null, null);
    }

    /**
     * @param light     brightens the caves it reaches, and draws those in ground that wasn't sent. Null to leave that out
     * @param somebodys the cells lit by what's likely somebody's, or null
     */
    public static int[] paint(ChunkMap map, ChunkMap before, boolean compared, Mode mode, int floor, int depth, int deep, int shallow, LitSpace light, BitSet somebodys) {
        int[] out = new int[256], changes = mode == Mode.CHANGES && before != null ? map.changes(before) : null;
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int i = z << 4 | x;
                out[i] = switch (mode) {
                    case SURFACE -> surface(map, x, z);
                    case CAVES -> cave(map, x, z, floor, depth, deep, shallow, light, somebodys);
                    case HEIGHT -> height(map, x, z);
                    case CHANGES -> {
                        int n = changes == null ? 0 : changes[i], dug = n >>> 16, filled = n & 0xFFFF;
                        yield n == 0 ? mix(0xFF0A0F18, surface(map, x, z), compared ? 0.42f : 0.14f) : dug == 0 ? FILLED : filled == 0 ? DUG : BOTH;
                    }
                };
            }
        }
        return out;
    }

    /** Darker to lighter with the height of the ground, with a line every 16 blocks. */
    private static int height(ChunkMap map, int x, int z) {
        int y = map.top(x, z);
        if (map.fluid(x, y - map.minY, z)) return shade(0xFF14304F, 1, map.historical);
        int color = ramp(y);
        boolean line = x > 0 && Math.floorDiv(map.top(x - 1, z), 16) != Math.floorDiv(y, 16) || z > 0 && Math.floorDiv(map.top(x, z - 1), 16) != Math.floorDiv(y, 16);
        return shade(line ? mix(color, 0xFF080B12, 0.45f) : color, 1, map.historical);
    }

    /** The height map's colour for a height. */
    public static int ramp(int y) {
        float t = Math.max(0, Math.min(1, (y - LOW) / (float) (HIGH - LOW)));
        return t < 0.5f ? mix(0xFF1D3A5F, 0xFF2F8CF5, t * 2) : mix(0xFF2F8CF5, 0xFFE6F1FF, t * 2 - 1);
    }

    private static int surface(ChunkMap map, int x, int z) {
        int color = map.topColor(x, z);
        // Lit from the north-west, like Minecraft's own maps.
        int step = map.top(x, z) - map.top(x, Math.max(0, z - 1)) + map.top(x, z) - map.top(Math.max(0, x - 1), z);
        return shade(color, 0.86f + Math.max(-0.28f, Math.min(0.28f, step * 0.07f)), map.historical);
    }

    /** Looking down into the layer: open space is lit by how high its floor is, with a rim where it meets rock. */
    private static int cave(ChunkMap map, int x, int z, int floor, int depth, int deep, int shallow, LitSpace light, BitSet somebodys) {
        int low = Math.max(0, floor - map.minY), high = Math.min(map.height - 1, floor - map.minY + depth - 1);
        if (low > high) return UNKNOWN;
        // Open sky isn't a cave.
        int under = map.top(x, z) - map.minY;
        for (int y = Math.min(high, under - 1); y >= low; y--) {
            // From here down only the light is known.
            if (light != null && light.held(y)) return lit(light, somebodys, x, z, low, y);
            if (map.fluid(x, y, z)) return shade(WATER, 0.7f + 0.5f * (y - low + 1) / depth, map.historical);
            if (!map.open(x, y, z)) continue;
            int bottom = y;
            while (bottom > low && map.open(x, bottom - 1, z)) bottom--;
            float t = (float) (bottom - low) / Math.max(1, depth - 1);
            boolean rim = x > 0 && !openAt(map, x - 1, z, low, high) || x < 15 && !openAt(map, x + 1, z, low, high)
                || z > 0 && !openAt(map, x, z - 1, low, high) || z < 15 && !openAt(map, x, z + 1, low, high);
            int color = mix(deep, shallow, t);
            if (light != null) color = mix(color, somebodys != null && somebodys.get(BlockVolume.index(x, bottom, z)) ? LIT : GLOW, Math.max(0, light.lamp(x, bottom, z)) / 15f * 0.7f);
            return shade(rim ? mix(color, 0xFFFFFFFF, 0.25f) : color, 1, map.historical);
        }
        return shade(ROCK, 1, false);
    }

    /** Ground that wasn't sent: the shape of what's lit in it, brighter where the light is. */
    private static int lit(LitSpace light, BitSet somebodys, int x, int z, int low, int high) {
        int best = brightest(light, x, z, low, high);
        if (best == 0) return HELD;
        boolean rim = x > 0 && brightest(light, x - 1, z, low, high) == 0 || x < 15 && brightest(light, x + 1, z, low, high) == 0
            || z > 0 && brightest(light, x, z - 1, low, high) == 0 || z < 15 && brightest(light, x, z + 1, low, high) == 0;
        boolean own = false;
        for (int y = low; y <= high && somebodys != null; y++) own |= somebodys.get(BlockVolume.index(x, y, z));
        int color = own ? mix(0xFF5A3A14, LIT, best / 15f) : mix(0xFF0E2B33, GLOW, best / 15f * 0.75f);
        return rim ? mix(color, 0xFFFFFFFF, 0.25f) : color;
    }

    private static int brightest(LitSpace light, int x, int z, int low, int high) {
        int best = 0;
        for (int y = low; y <= high; y++) best = Math.max(best, light.level(x, y, z));
        return best;
    }

    private static boolean openAt(ChunkMap map, int x, int z, int low, int high) {
        for (int y = low; y <= high; y++) if (map.open(x, y, z)) return true;
        return false;
    }

    /** Chunks remembered from earlier visits are drawn muted. */
    private static int shade(int color, float by, boolean historical) {
        float r = (color >> 16 & 255) * by, g = (color >> 8 & 255) * by, b = (color & 255) * by;
        if (historical) {
            float grey = (r + g + b) / 3;
            r = (r + grey) * 0.32f;
            g = (g + grey) * 0.32f;
            b = (b + grey) * 0.36f;
        }
        return 0xFF000000 | clamp(r) << 16 | clamp(g) << 8 | clamp(b);
    }

    private static int clamp(float v) {
        return Math.max(0, Math.min(255, Math.round(v)));
    }

    private static int mix(int a, int b, float t) {
        int out = 0xFF000000;
        for (int s = 0; s < 24; s += 8) out |= Math.round((a >> s & 255) + ((b >> s & 255) - (a >> s & 255)) * t) << s;
        return out;
    }
}
