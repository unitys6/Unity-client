package unity.world.analysis;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Finds holes that somebody dug and filled in again: a post of blocks that don't belong there, the same shape from top
 * to bottom, with untouched ground on all four sides. Cobble in stone, stone in deepslate, a stack of dirt. Veins and
 * blobs bulge, so nature doesn't make posts. Where a side isn't known, nothing is claimed.
 */
public final class FillFinder {
    /** The shallowest that's looked for, and the widest either way. */
    public static final int LEAST = 5, WIDEST = 4;
    /** Of one kind of natural rock or soil, a shorter one may be the tail of a vein. */
    private static final int LEAST_NATURAL = 8;
    /** So many single blocks of one kind in a chunk aren't anybody's. */
    private static final int STREWN = 40;

    /** What a block is to a post: whether somebody made it, and whether it can be the ground around one. */
    public record Kind(String block, boolean made, boolean ground) {
        private static final Map<String, Kind> ALL = new ConcurrentHashMap<>();
        /** Beyond the edge of what's looked at. */
        public static final Kind EDGE = new Kind("", false, true);
        /** Rock of which nobody knows the kind. */
        public static final Kind ROCK = new Kind("rock", false, true);

        /** For an id with or without its namespace, or null for what's neither. */
        public static Kind of(String id) {
            Kind k = ALL.computeIfAbsent(id.startsWith("minecraft:") ? id.substring(10) : id, Kind::derive);
            return k.made || k.ground ? k : null;
        }

        private static Kind derive(String n) {
            BlockTraits.Traits t = BlockTraits.of("minecraft:" + n);
            // What stands in the way of nobody, holds things or lights up is told about elsewhere.
            boolean made = !n.contains(":") && t.space() == BlockTraits.Space.SOLID && !t.host() && t.placed() > 0 && !BlockTraits.container(n) && !BlockTraits.lamp(n) && !NEVER.contains(n)
                && !n.endsWith("_fence") && !n.endsWith("_fence_gate") && !n.endsWith("_wall") && !n.endsWith("_bars") && !n.endsWith("chain") && !n.endsWith("_trapdoor") && !n.endsWith("_bed") && !n.endsWith("_head") && !n.endsWith("_skull");
            return new Kind(n, made, t.host());
        }

        /** Whether it doesn't belong at a height by itself. Stone turns into deepslate from 8 down to 0. */
        boolean strange(int y) {
            return made || switch (block) {
                case "stone" -> y < -2;
                case "deepslate" -> y > 10;
                case "", "rock", "bedrock", "netherrack", "end_stone", "infested_stone", "infested_deepslate" -> false;
                // The shell of a geode has posts of these at its corners.
                case "smooth_basalt", "calcite" -> false;
                default -> ground && !block.endsWith("_ore") && !block.equals("ancient_debris");
            };
        }
    }

    /** What a machine is made of, or grows by itself. */
    private static final Set<String> NEVER = Set.of("piston", "sticky_piston", "piston_head", "moving_piston", "observer", "dispenser", "dropper", "scaffolding", "decorated_pot", "composter", "bell", "flower_pot", "cauldron", "water_cauldron");

    /** Cells of a chunk and up to {@link #WIDEST} blocks around it. x and z count from the chunk's corner, y from the bottom. Null where it's open, wet or not known. */
    public interface Cells {
        Kind at(int x, int y, int z);
    }

    /**
     * All counted like {@link Cells}, both ends included.
     *
     * @param block what most of it is
     * @param made  whether that's something nature doesn't make
     * @param edge  whether a side of it lies beyond what was looked at
     */
    public record Fill(int x0, int y0, int z0, int x1, int y1, int z1, String block, boolean made, boolean edge) {
        public int depth() {
            return y1 - y0 + 1;
        }

        /** "1×2", the longer side last. */
        public String size() {
            int a = x1 - x0 + 1, b = z1 - z0 + 1;
            return Math.min(a, b) + "\u00d7" + Math.max(a, b);
        }

        public String words() {
            return block.replace('_', ' ');
        }

        /** "1×1 of cobblestone, 40 deep, from Y 30 down to Y -10, into the deepslate", for one counted like the world. */
        public String detail() {
            return size() + " of " + words() + ", " + depth() + " deep, from Y " + y1 + " down to Y " + y0 + (y0 < 0 ? ", into the deepslate" : "");
        }
    }

    private FillFinder() {}

    /**
     * What a server strews through the rock to hide its ores, going by how much of it lies there all by itself. A post
     * of that says nothing. The chunk's edge is left out.
     *
     * @param top how many layers from the bottom up are like that
     */
    public static Set<Kind> strewn(Cells c, int bottom, int top) {
        Map<Kind, Integer> alone = new HashMap<>();
        for (int y = 1; y < top - 1; y++) for (int x = 1; x < 15; x++) for (int z = 1; z < 15; z++) {
            Kind k = c.at(x, y, z);
            if (k == null || !k.strange(y + bottom)) continue;
            if (c.at(x - 1, y, z) != k && c.at(x + 1, y, z) != k && c.at(x, y, z - 1) != k && c.at(x, y, z + 1) != k && c.at(x, y - 1, z) != k && c.at(x, y + 1, z) != k) alone.merge(k, 1, Integer::sum);
        }
        Set<Kind> out = new HashSet<>();
        alone.forEach((k, n) -> {
            if (n >= STREWN) out.add(k);
        });
        return out;
    }

    /** The same cells, with what's strewn through them taken for the rock it stands in for. */
    public static Cells without(Cells c, Set<Kind> strewn) {
        return strewn.isEmpty() ? c : (x, y, z) -> {
            Kind k = c.at(x, y, z);
            return k != null && strewn.contains(k) ? Kind.ROCK : k;
        };
    }

    /** Posts whose north-west corner is in the chunk. @param bottom the world's lowest layer */
    public static List<Fill> find(Cells c, int bottom, int height) {
        List<Fill> out = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        // One this deep passes through at least one of these layers.
        for (int y = LEAST; y < height - 1; y += LEAST) {
            for (int i = 0; i < 256; i++) {
                int x = i & 15, z = i >> 4, shape = shape(c, x, y, z, bottom);
                if (shape == 0) continue;
                int y0 = y, y1 = y;
                while (y0 > 1 && shape(c, x, y0 - 1, z, bottom) == shape) y0--;
                while (y1 < height - 2 && shape(c, x, y1 + 1, z, bottom) == shape) y1++;
                if (y1 - y0 + 1 < LEAST || !seen.add(y0 << 8 | i)) continue;
                Fill f = fill(c, x, y0, z, x + (shape >> 4) - 1, y1, z + (shape & 15) - 1);
                if (f != null) out.add(f);
            }
        }
        return out;
    }

    private static Fill fill(Cells c, int x0, int y0, int z0, int x1, int y1, int z1) {
        Map<String, Integer> blocks = new HashMap<>();
        int made = 0, all = 0;
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++, all++) {
            Kind k = c.at(x, y, z);
            blocks.merge(k.block, 1, Integer::sum);
            if (k.made) made++;
        }
        boolean mostly = made * 2 >= all;
        // What nature has as well has to be one kind all the way.
        if (!mostly && (blocks.size() > 1 || y1 - y0 + 1 < LEAST_NATURAL)) return null;
        boolean edge = false;
        for (int x = x0; x <= x1; x++) edge |= c.at(x, y0, z0 - 1) == Kind.EDGE || c.at(x, y0, z1 + 1) == Kind.EDGE;
        for (int z = z0; z <= z1; z++) edge |= c.at(x0 - 1, y0, z) == Kind.EDGE || c.at(x1 + 1, y0, z) == Kind.EDGE;
        String most = blocks.entrySet().stream().max(Map.Entry.<String, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey())).orElseThrow().getKey();
        return new Fill(x0, y0, z0, x1, y1, z1, most, mostly, edge);
    }

    /** The closed rectangle, seen from above, whose north-west corner is here: its width times 16 plus its depth, or 0. */
    private static int shape(Cells c, int x, int y, int z, int bottom) {
        Kind own = c.at(x, y, z);
        if (own == null || !own.strange(y + bottom) || !around(c.at(x - 1, y, z), own) || !around(c.at(x, y, z - 1), own)) return 0;
        int w = 1, d = 1;
        while (w <= WIDEST && same(c.at(x + w, y, z), own)) w++;
        while (d <= WIDEST && same(c.at(x, y, z + d), own)) d++;
        if (w > WIDEST || d > WIDEST) return 0;
        for (int i = 0; i < w; i++) {
            if (!around(c.at(x + i, y, z - 1), own) || !around(c.at(x + i, y, z + d), own)) return 0;
            for (int k = 0; k < d; k++) if (!same(c.at(x + i, y, z + k), own)) return 0;
        }
        for (int k = 0; k < d; k++) if (!around(c.at(x - 1, y, z + k), own) || !around(c.at(x + w, y, z + k), own)) return 0;
        return w << 4 | d;
    }

    private static boolean same(Kind k, Kind own) {
        return k == own || k != null && k.made && own.made;
    }

    private static boolean around(Kind k, Kind own) {
        return k != null && k.ground && k != own;
    }
}
