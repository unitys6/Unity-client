package unity.world.bases;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Collection;

/**
 * The outside of any number of whole blocks: blocks that touch melt into one shape, with lines only where it has an
 * edge. All coordinates are relative to a corner of your choosing.
 *
 * @param lines six numbers for each edge: from, to
 * @param faces six numbers for each rectangle: its low and its high corner, the same along the axis it faces
 */
public record Outline(int[] lines, int[] faces) {
    /** Up to a million blocks along each axis, from -half to half. */
    private static final int BITS = 21, HALF = 1 << BITS - 1, MASK = (1 << BITS) - 1;

    /** @param cells the low corner of each block as {x, y, z} */
    public static Outline of(Collection<int[]> cells) {
        LongOpenHashSet set = new LongOpenHashSet(cells.size());
        for (int[] c : cells) set.add(key(c[0], c[1], c[2]));
        IntArrayList lines = new IntArrayList(), faces = new IntArrayList();
        for (int axis = 0; axis < 3; axis++) {
            lines(set, axis, lines);
            faces(set, axis, faces);
        }
        return new Outline(lines.toIntArray(), faces.toIntArray());
    }

    private static long key(int x, int y, int z) {
        return (long) (x + HALF) << BITS * 2 | (long) (y + HALF) << BITS | z + HALF;
    }

    private static int part(long key, int axis) {
        return (int) (key >> BITS * (2 - axis) & MASK) - HALF;
    }

    /** One block further along an axis. */
    private static long step(int axis) {
        return 1L << BITS * (2 - axis);
    }

    private static void lines(LongOpenHashSet set, int axis, IntArrayList out) {
        long along = step(axis), u = step((axis + 1) % 3), v = step((axis + 2) % 3);
        // Which of the four blocks around each piece of an edge are there.
        Long2ByteOpenHashMap around = new Long2ByteOpenHashMap(set.size() * 4);
        for (long c : set) for (int i = 0; i < 4; i++) {
            long at = c + ((i & 1) == 0 ? 0 : u) + ((i & 2) == 0 ? 0 : v);
            around.put(at, (byte) (around.get(at) | 1 << i));
        }
        for (long at : around.keySet()) {
            if (!edge(around.get(at)) || edge(around.get(at - along))) continue;
            long end = at + along;
            while (edge(around.get(end))) end += along;
            add(out, at, end);
        }
    }

    /** Whether the surface bends here: not where it runs on flat, and not inside. */
    private static boolean edge(byte around) {
        int n = Integer.bitCount(around);
        return n == 1 || n == 3 || around == 0b0110 || around == 0b1001;
    }

    private static void faces(LongOpenHashSet set, int axis, IntArrayList out) {
        long out1 = step(axis), along = step((axis + 1) % 3), across = step((axis + 2) % 3);
        for (long c : set) for (int side = 0; side < 2; side++) {
            long beyond = side == 0 ? -out1 : out1;
            if (set.contains(c + beyond) || open(set, c - along, beyond)) continue;
            long end = c + along;
            while (open(set, end, beyond)) end += along;
            long lift = side == 0 ? 0 : out1;
            add(out, c + lift, end + across + lift);
        }
    }

    /** Whether a block is there and shows this side. */
    private static boolean open(LongOpenHashSet set, long cell, long beyond) {
        return set.contains(cell) && !set.contains(cell + beyond);
    }

    private static void add(IntArrayList out, long from, long to) {
        for (int axis = 0; axis < 3; axis++) out.add(part(from, axis));
        for (int axis = 0; axis < 3; axis++) out.add(part(to, axis));
    }
}
