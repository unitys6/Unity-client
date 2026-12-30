package unity.world.mapping;

import unity.world.analysis.BlockTraits;
import unity.world.analysis.BlockTraits.Space;
import unity.world.analysis.Masking;
import unity.world.chunks.BlockVolume;

/** What the maps need of a chunk, packed small enough to keep thousands: open and flooded cells as bits, and the surface. */
public final class ChunkMap {
    public final int x, z, minY, height;
    /** Whether this came from an earlier visit's snapshot rather than the loaded world. */
    public final boolean historical;
    /** A bit per cell, x fastest, then z, then y: one layer is four words. */
    final long[] open;
    final long[] fluid;
    /** Highest solid or liquid block per column (counted from the bottom of the world), and its colour. */
    private final short[] top = new short[256];
    private final int[] topColor = new int[256];
    /** Highest rock or soil per column: trees, roofs and bridges aren't ground. */
    private final short[] ground = new short[256];

    /** @param colors map colour (RGB) of each palette entry */
    public ChunkMap(int x, int z, BlockVolume v, int[] colors, boolean historical) {
        this(x, z, v, colors, historical, null);
    }

    /** @param masking tells made-up air from real, or null to take everything as it was sent */
    public ChunkMap(int x, int z, BlockVolume v, int[] colors, boolean historical, Masking masking) {
        boolean crumbs = masking != null && masking.summary.air();
        this.x = x;
        this.z = z;
        this.historical = historical;
        minY = v.minY;
        height = v.height;
        short[] cells = v.cells();
        open = new long[(cells.length + 63) >> 6];
        fluid = new long[open.length];
        String[] palette = v.palette();
        Space[] spaces = new Space[palette.length];
        boolean[] host = new boolean[palette.length];
        for (int i = 0; i < palette.length; i++) {
            spaces[i] = BlockTraits.of(palette[i]).space();
            host[i] = BlockTraits.of(palette[i]).host();
        }
        for (int i = 0; i < cells.length; i++) {
            if (spaces[cells[i]] == Space.OPEN) {
                if (!crumbs || i < masking.held << 8 || !masking.notOpen(i)) open[i >> 6] |= 1L << i;
            }
            else if (spaces[cells[i]] == Space.FLUID) fluid[i >> 6] |= 1L << i;
        }
        for (int c = 0; c < 256; c++) {
            int y = height - 1;
            while (y > 0 && spaces[cells[y << 8 | c]] == Space.OPEN) y--;
            top[c] = (short) y;
            int g = y;
            while (g > 0 && !host[cells[g << 8 | c]]) g--;
            ground[c] = (short) g;
            // Snow lies on top of what it covers.
            boolean snowy = y + 1 < height && palette[cells[y + 1 << 8 | c]].equals("minecraft:snow");
            topColor[c] = colors[cells[(snowy ? y + 1 : y) << 8 | c]];
        }
    }

    public boolean open(int x, int y, int z) {
        int i = BlockVolume.index(x, y, z);
        return (open[i >> 6] >>> i & 1) != 0;
    }

    public boolean fluid(int x, int y, int z) {
        int i = BlockVolume.index(x, y, z);
        return (fluid[i >> 6] >>> i & 1) != 0;
    }

    /** How many layers from the bottom of the world up came as nothing but air. */
    public int blank() {
        int word = 0;
        while (word < open.length && open[word] == -1L) word++;
        return word / 4;
    }

    /** What was dug out and what was filled in since {@code before}, per column: {@code dug << 16 | filled}. Water doesn't count. */
    public int[] changes(ChunkMap before) {
        int[] out = new int[256];
        if (before.open.length != open.length || before.minY != minY) return out;
        for (int i = 0; i < open.length; i++) {
            long dug = ~(before.open[i] | before.fluid[i]) & open[i], filled = before.open[i] & ~(open[i] | fluid[i]);
            // A word holds four rows of sixteen, all at one height.
            for (long bits = dug; bits != 0; bits &= bits - 1) out[(i & 3) << 6 | Long.numberOfTrailingZeros(bits)] += 1 << 16;
            for (long bits = filled; bits != 0; bits &= bits - 1) out[(i & 3) << 6 | Long.numberOfTrailingZeros(bits)]++;
        }
        return out;
    }

    /** World height of the top block. */
    public int top(int x, int z) {
        return top[z << 4 | x] + minY;
    }

    /** World height of the highest rock or soil. */
    public int ground(int x, int z) {
        return ground[z << 4 | x] + minY;
    }

    public int topColor(int x, int z) {
        return topColor[z << 4 | x];
    }
}
