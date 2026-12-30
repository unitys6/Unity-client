package unity.builder;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What to build: a box of blocks, nothing else. It never changes, so any thread may read it.
 *
 * @param cells an index into {@code palette} for each block, x first, then z, then y; 0 is always air
 */
public record Design(String name, String author, int wide, int high, int deep, BlockState[] palette, short[] cells) {
    /** More than this isn't built by one person anyway, and would take a lot of memory. */
    public static final int LARGEST = 6_000_000;

    public BlockState at(int x, int y, int z) {
        return x < 0 || y < 0 || z < 0 || x >= wide || y >= high || z >= deep ? palette[0] : palette[cells[index(x, y, z)] & 0xFFFF];
    }

    public int index(int x, int y, int z) {
        return (y * deep + z) * wide + x;
    }

    /** Blocks that aren't air. */
    public int blocks() {
        int n = 0;
        for (short c : cells) if (c != 0) n++;
        return n;
    }

    /** Puts one together, block by block. */
    public static final class Maker {
        private final int wide, high, deep;
        private final short[] cells;
        private final List<BlockState> palette = new ArrayList<>(List.of(Blocks.AIR.defaultBlockState()));
        private final java.util.Map<BlockState, Integer> known = new java.util.IdentityHashMap<>();

        public Maker(int wide, int high, int deep) {
            if (wide < 1 || high < 1 || deep < 1 || (long) wide * high * deep > LARGEST) throw new IllegalArgumentException("It's " + wide + " × " + high + " × " + deep + " blocks. That's too large");
            this.wide = wide;
            this.high = high;
            this.deep = deep;
            cells = new short[wide * high * deep];
        }

        public void set(int x, int y, int z, BlockState state) {
            if (x < 0 || y < 0 || z < 0 || x >= wide || y >= high || z >= deep) return;
            int id = 0;
            if (!state.isAir() && !state.is(Blocks.STRUCTURE_VOID)) {
                Integer has = known.get(state);
                if (has == null) {
                    if (palette.size() > 0xFFFF) throw new IllegalArgumentException("It has too many different blocks");
                    known.put(state, has = palette.size());
                    palette.add(state);
                }
                id = has;
            }
            cells[(y * deep + z) * wide + x] = (short) id;
        }

        public void fill(int x0, int y0, int z0, int x1, int y1, int z1, BlockState state) {
            for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) set(x, y, z, state);
        }

        /** The finished design, without the empty space around it. */
        public Design make(String name, String author) {
            int x0 = wide, y0 = high, z0 = deep, x1 = -1, y1 = -1, z1 = -1;
            for (int y = 0, i = 0; y < high; y++) for (int z = 0; z < deep; z++) for (int x = 0; x < wide; x++, i++) {
                if (cells[i] == 0) continue;
                x0 = Math.min(x0, x);
                y0 = Math.min(y0, y);
                z0 = Math.min(z0, z);
                x1 = Math.max(x1, x);
                y1 = Math.max(y1, y);
                z1 = Math.max(z1, z);
            }
            if (x1 < 0) throw new IllegalArgumentException("There are no blocks in it");
            int w = x1 - x0 + 1, h = y1 - y0 + 1, d = z1 - z0 + 1;
            short[] out = new short[w * h * d];
            for (int y = 0, i = 0; y < h; y++) for (int z = 0; z < d; z++) for (int x = 0; x < w; x++, i++) out[i] = cells[((y + y0) * deep + z + z0) * wide + x + x0];
            return new Design(name, author, w, h, d, palette.toArray(BlockState[]::new), out);
        }
    }
}
