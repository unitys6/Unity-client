package unity.world.underground;

import java.util.BitSet;
import java.util.Iterator;
import java.util.List;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import unity.events.Events;

/**
 * Which light of a loaded chunk came from the server, and how it was before Minecraft touched it. With every block
 * that changes Minecraft works the light around out again, and where the blocks were held back it takes the rock
 * for air. So for sections that came empty what was sent is kept: most chunks have none, or a few. Client thread.
 */
final class SentLight {
    private static final byte[] DARK = new byte[0];
    /** Sections counted from the one below the world. */
    final BitSet block = new BitSet(), sky = new BitSet();
    /** Whose daylight was sent anew since the last look. */
    final BitSet anew = new BitSet();
    /** Sections counted from the bottom of the world. Null where nothing is kept. */
    private byte[][] lamps, day;

    /** @param chunk the blocks as they've come, or null if they haven't */
    void add(LevelChunk chunk, Events.LightArrived e) {
        block.or(e.block());
        sky.or(e.sky());
        if (chunk == null) return;
        int count = chunk.getSectionsCount();
        if (lamps == null) {
            lamps = new byte[count][];
            day = new byte[count][];
        }
        int top = ground(chunk);
        keep(chunk, top, lamps, e.data().getBlockYMask(), e.data().getEmptyBlockYMask(), e.data().getBlockUpdates());
        keep(chunk, top, day, e.data().getSkyYMask(), e.data().getEmptySkyYMask(), e.data().getSkyUpdates());
    }

    private static void keep(LevelChunk chunk, int top, byte[][] into, BitSet lit, BitSet dark, List<byte[]> data) {
        Iterator<byte[]> next = data.iterator();
        for (int i = -1; i <= into.length; i++) {
            byte[] levels = lit.get(i + 1) ? next.next() : dark.get(i + 1) ? DARK : null;
            if (levels != null && i >= 0 && i < into.length && chunk.getSectionYFromSectionIndex(i) * 16 <= top && blank(chunk, i)) into[i] = levels;
        }
    }

    /** The highest ground, as the server says. Above it there's only sky. */
    private static int ground(LevelChunk chunk) {
        if (!chunk.hasPrimedHeightmap(Heightmap.Types.WORLD_SURFACE)) return Integer.MAX_VALUE;
        int top = Integer.MIN_VALUE;
        for (int i = 0; i < 256; i++) top = Math.max(top, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, i & 15, i >> 4));
        return top;
    }

    /** Whether a section came empty, or lies right on top of one that did and so can be empty in its lower part. */
    private static boolean blank(LevelChunk chunk, int i) {
        LevelChunkSection[] sections = chunk.getSections();
        return sections[i].hasOnlyAir() || i > 0 && sections[i - 1].hasOnlyAir();
    }

    /** What was sent for the sections that are still blank, null for the others. */
    byte[][] lamps(LevelChunk chunk) {
        return blank(chunk, lamps);
    }

    byte[][] day(LevelChunk chunk) {
        return blank(chunk, day);
    }

    private static byte[][] blank(LevelChunk chunk, byte[][] kept) {
        byte[][] out = new byte[chunk.getSectionsCount()][];
        for (int i = 0; kept != null && i < out.length; i++) if (kept[i] != null && blank(chunk, i)) out[i] = kept[i];
        return out;
    }
}
