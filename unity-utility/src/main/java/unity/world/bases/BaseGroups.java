package unity.world.bases;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Puts single base blocks together into bases. */
public final class BaseGroups {
    /** Blocks are sorted into cubes this wide. What's in the same or in touching cubes belongs together. */
    private static final int CELL = 8;
    private static final int KINDS = 3;

    /**
     * @param theirs whether a village, a trial chamber or the like accounts for it
     * @param hidden whether the server only listed it, without sending the block
     */
    public record Item(int x, int y, int z, String name, BaseKind kind, boolean theirs, boolean hidden) {}

    /** @param box world bounds, both ends included @param own how many blocks nothing but a player accounts for */
    public record Group(List<Item> items, int[] box, int own) {
        /** "64 chest, 20 hopper", the most first. */
        public String words(int most) {
            Map<String, Integer> kinds = new TreeMap<>();
            for (Item i : items) kinds.merge(i.name.endsWith("shulker_box") ? "shulker box" : i.name.replace('_', ' '), 1, Integer::sum);
            return String.join(", ", kinds.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(most).map(e -> e.getValue() + " " + e.getKey()).toList());
        }
    }

    private BaseGroups() {}

    /**
     * @param least so many blocks that tell make a base. Three of different kinds always do.
     * @return bases, the largest first
     */
    public static List<Group> of(List<Item> items, int least) {
        Map<Long, List<Item>> telling = new HashMap<>(), rest = new HashMap<>();
        for (Item i : items) (BaseKind.tells(i.kind, i.name) ? telling : rest).computeIfAbsent(cell(i.x, i.y, i.z), k -> new ArrayList<>()).add(i);
        List<Group> out = new ArrayList<>();
        while (!telling.isEmpty()) {
            long start = telling.keySet().iterator().next();
            List<Item> all = new ArrayList<>(telling.remove(start));
            List<Long> cells = new ArrayList<>(List.of(start));
            Deque<Long> queue = new ArrayDeque<>(cells);
            while (!queue.isEmpty()) {
                for (long next : around(queue.poll())) {
                    List<Item> there = telling.remove(next);
                    if (there == null) continue;
                    all.addAll(there);
                    cells.add(next);
                    queue.add(next);
                }
            }
            List<Item> own = all.stream().filter(i -> !i.theirs).toList();
            if (own.size() < least && (own.size() < KINDS || own.stream().map(Item::name).distinct().count() < KINDS)) continue;
            // Lamps, redstone and fields beside it are part of it. A lit tunnel that leads away isn't.
            for (long c : cells) for (long next : around(c)) if (rest.remove(next) instanceof List<Item> there) all.addAll(there);
            out.add(new Group(List.copyOf(all), bounds(all), own.size()));
        }
        out.sort((a, b) -> Integer.compare(b.items.size(), a.items.size()));
        return out;
    }

    private static int[] bounds(List<Item> items) {
        int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (Item i : items) {
            b[0] = Math.min(b[0], i.x);
            b[1] = Math.min(b[1], i.y);
            b[2] = Math.min(b[2], i.z);
            b[3] = Math.max(b[3], i.x);
            b[4] = Math.max(b[4], i.y);
            b[5] = Math.max(b[5], i.z);
        }
        return b;
    }

    private static long cell(int x, int y, int z) {
        return key(Math.floorDiv(x, CELL), Math.floorDiv(y, CELL), Math.floorDiv(z, CELL));
    }

    private static long key(long x, long y, long z) {
        return (x & 0x3FFFFFF) << 38 | (z & 0x3FFFFFF) << 12 | y & 0xFFF;
    }

    /** A cube and the 26 around it. */
    private static long[] around(long cell) {
        long x = cell >> 38, z = cell << 26 >> 38, y = cell << 52 >> 52;
        long[] out = new long[27];
        int n = 0;
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) for (int k = -1; k <= 1; k++) out[n++] = key(x + i, y + j, z + k);
        return out;
    }
}
