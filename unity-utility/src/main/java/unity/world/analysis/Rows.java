package unity.world.analysis;

import java.util.BitSet;

/** The lower layers of a chunk as rows of 16 cells in bits: along z at [0], along x at [1], found at {@code y << 4 | across}. */
record Rows(int layers, int[][] open, int[][] solid) {
    /**
     * @param space     what each cell is, as {@link DigFinder} has it
     * @param generated cells of cave air, which only world generation places: they're neither
     */
    static Rows of(byte[] space, BitSet generated, int layers) {
        Rows r = new Rows(layers, new int[2][layers * 16], new int[2][layers * 16]);
        for (int i = 0; i < layers << 8; i++) {
            int x = i & 15, z = i >> 4 & 15, layer = i >> 8 << 4;
            int[][] into = space[i] == DigFinder.SOLID ? r.solid : space[i] == DigFinder.OPEN && !generated.get(i) ? r.open : null;
            if (into == null) continue;
            into[1][layer | z] |= 1 << x;
            into[0][layer | x] |= 1 << z;
        }
        return r;
    }
}
