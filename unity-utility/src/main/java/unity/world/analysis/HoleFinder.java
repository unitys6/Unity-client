package unity.world.analysis;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds holes that go straight down: closed on all four sides, and the same shape from top to bottom. Works across
 * the borders of chunks. Where a wall isn't known, because the chunk beside hasn't been sent, nothing is claimed.
 */
public final class HoleFinder {
    /** What's in a cell. CAVE is the air that generation leaves in its own corridors. */
    public static final byte OPEN = 0, CAVE = 1, FLUID = 2, SOLID = 3, UNKNOWN = 4;
    /** The shallowest that's looked for, and the widest either way. */
    public static final int LEAST = 5, WIDEST = 4;

    /** Cells of a chunk and up to {@link #WIDEST} blocks around it. x and z count from the chunk's corner, y from the bottom of the world. */
    public interface Cells {
        byte at(int x, int y, int z);
    }

    /**
     * All counted like {@link Cells}, both ends included.
     *
     * @param covered whether there's a block on all of it
     * @param flooded whether it's mostly water or lava
     */
    public record Hole(int x0, int y0, int z0, int x1, int y1, int z1, boolean covered, boolean flooded) {
        public int depth() {
            return y1 - y0 + 1;
        }

        public int wide() {
            return Math.max(x1 - x0, z1 - z0) + 1;
        }

        /** "1×1", the longer side last. */
        public String size() {
            int a = x1 - x0 + 1, b = z1 - z0 + 1;
            return Math.min(a, b) + "\u00d7" + Math.max(a, b);
        }
    }

    private HoleFinder() {}

    /** Holes whose north-west corner is in the chunk. */
    public static List<Hole> find(Cells c, int height) {
        List<Hole> out = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        // One this deep passes through at least one of these layers.
        for (int y = LEAST; y < height - 1; y += LEAST) {
            for (int i = 0; i < 256; i++) {
                int x = i & 15, z = i >> 4, shape = shape(c, x, y, z);
                if (shape == 0) continue;
                int y0 = y, y1 = y;
                while (y0 > 1 && shape(c, x, y0 - 1, z) == shape) y0--;
                while (y1 < height - 2 && shape(c, x, y1 + 1, z) == shape) y1++;
                if (y1 - y0 + 1 < LEAST || !seen.add(y0 << 8 | i)) continue;
                int x1 = x + (shape >> 4) - 1, z1 = z + (shape & 15) - 1, cave = 0, fluid = 0, all = 0;
                boolean covered = true;
                for (int cx = x; cx <= x1; cx++) for (int cz = z; cz <= z1; cz++) {
                    covered &= c.at(cx, y1 + 1, cz) == SOLID;
                    for (int cy = y0; cy <= y1; cy++, all++) {
                        byte b = c.at(cx, cy, cz);
                        if (b == CAVE) cave++;
                        else if (b == FLUID) fluid++;
                    }
                }
                // Generation's own shafts.
                if (cave * 2 > all) continue;
                out.add(new Hole(x, y0, z, x1, y1, z1, covered, fluid * 2 > all));
            }
        }
        return out;
    }

    /** The closed rectangle, seen from above, whose north-west corner is here: its width times 16 plus its depth, or 0. */
    private static int shape(Cells c, int x, int y, int z) {
        if (c.at(x, y, z) >= SOLID || c.at(x - 1, y, z) != SOLID || c.at(x, y, z - 1) != SOLID) return 0;
        int w = 1, d = 1;
        while (w <= WIDEST && c.at(x + w, y, z) < SOLID) w++;
        while (d <= WIDEST && c.at(x, y, z + d) < SOLID) d++;
        if (w > WIDEST || d > WIDEST) return 0;
        for (int i = 0; i < w; i++) {
            if (c.at(x + i, y, z - 1) != SOLID || c.at(x + i, y, z + d) != SOLID) return 0;
            for (int k = 0; k < d; k++) if (c.at(x + i, y, z + k) >= SOLID) return 0;
        }
        for (int k = 0; k < d; k++) if (c.at(x - 1, y, z + k) != SOLID || c.at(x + w, y, z + k) != SOLID) return 0;
        return w << 4 | d;
    }
}
