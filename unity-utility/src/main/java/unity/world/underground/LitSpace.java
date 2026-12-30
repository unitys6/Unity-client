package unity.world.underground;

import java.util.Arrays;
import java.util.BitSet;
import unity.world.chunks.BlockVolume;

/**
 * The light the server sent for one chunk. Light only gets through open space, so where it is there's a cave, a
 * tunnel or a room, also where the blocks themselves weren't sent. Where it's dark, nothing is known. Immutable.
 */
public final class LitSpace {
    public final int x, z, minY;
    /** The highest y whose blocks were held back, or below the world when all of them came. */
    public final int top;
    /** Two levels a byte for each section, x fastest, then z, then y. Null where no light data arrived, empty where all is dark. */
    private final byte[][] block, sky;

    private LitSpace(int x, int z, int minY, int top, byte[][] block, byte[][] sky) {
        this.x = x;
        this.z = z;
        this.minY = minY;
        this.top = top;
        this.block = block;
        this.sky = sky;
    }

    /**
     * @param block light of torches, lava and the like
     * @param sky   daylight. Only kept where the blocks were held back: elsewhere everybody can see how it falls in
     * @param top   the highest y that was held back
     * @param first what the last look at this chunk gave, or null. After any change Minecraft works light out again,
     *              right through ground it was never sent, so below {@code top} the earlier light is the true one
     * @param relit sections whose light the server has sent anew since then, counted from the one below the world;
     *              {@code daybreak} the same for daylight
     * @return {@code first} itself when nothing is different
     */
    public static LitSpace of(int x, int z, int minY, byte[][] block, byte[][] sky, int top, LitSpace first, BitSet relit, BitSet daybreak) {
        byte[][] lamps = new byte[block.length][], day = new byte[block.length][];
        for (int s = 0; s < block.length; s++) {
            boolean held = minY + s * 16 <= top, known = first != null && held && minY + s * 16 <= first.top;
            // What wasn't known the first time may have come since: light can be later than its blocks.
            lamps[s] = known && !relit.get(s + 1) && first.block[s] != null ? first.block[s] : block[s];
            day[s] = !held ? null : known && !daybreak.get(s + 1) && first.sky[s] != null ? first.sky[s] : sky[s];
        }
        if (first != null && first.top == top && Arrays.deepEquals(first.block, lamps) && Arrays.deepEquals(first.sky, day)) return first;
        return new LitSpace(x, z, minY, top, lamps, day);
    }

    public int height() {
        return block.length * 16;
    }

    /** Whether there's anything lit in a section. */
    public boolean any(int section) {
        return block[section] != null && block[section].length > 0 || sky[section] != null && sky[section].length > 0;
    }

    /** Light from blocks throughout a section, in Minecraft's layout: empty when it's dark, null when nothing is known. */
    public byte[] lamps(int section) {
        return block[section];
    }

    /** Light from blocks, 0 to 15, or -1 where nothing is known. Coordinates within the chunk, y from the bottom of the world. */
    public int lamp(int x, int y, int z) {
        return at(block, x, y, z);
    }

    /** Daylight, 0 to 15, or -1 where it isn't known. */
    public int day(int x, int y, int z) {
        return at(sky, x, y, z);
    }

    /** The brighter of the two, 0 where it's dark or not known. */
    public int level(int x, int y, int z) {
        return Math.max(0, Math.max(lamp(x, y, z), day(x, y, z)));
    }

    /** Whether the block at this height was held back. Counted from the bottom of the world. */
    public boolean held(int y) {
        return y + minY <= top;
    }

    private static int at(byte[][] light, int x, int y, int z) {
        if (y < 0 || y >> 4 >= light.length) return -1;
        byte[] section = light[y >> 4];
        if (section == null) return -1;
        if (section.length == 0) return 0;
        int i = BlockVolume.index(x, y & 15, z);
        return section[i >> 1] >> ((i & 1) << 2) & 15;
    }
}
