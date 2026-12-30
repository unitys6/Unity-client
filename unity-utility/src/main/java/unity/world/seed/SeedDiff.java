package unity.world.seed;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.*;
import unity.world.analysis.BlockTraits;
import unity.world.analysis.BlockTraits.Space;
import unity.world.analysis.ChunkComparison;
import unity.world.analysis.Masking;
import unity.world.analysis.Nature;
import unity.world.chunks.BlockVolume;

/**
 * What's different in a chunk from the way the seed makes it: ground that's gone, and blocks that weren't made with the
 * land. Leaves out what the world does by itself, and what the server didn't really send. Plain data in and out.
 */
public final class SeedDiff {
    /**
     * Changes that touch each other.
     *
     * @param x0    in the world, like the rest; both ends included
     * @param gone  blocks of the ground that aren't there any more
     * @param built blocks that weren't made with the land
     * @param deep  whether all of it lies well below the ground as the seed makes it
     * @param made  the built ones by name, the most common first
     * @param cells which ones, counted like {@link BlockVolume#index}
     */
    public record Spot(int x0, int y0, int z0, int x1, int y1, int z1, int gone, int built, boolean deep, Map<String, Integer> made, int[] cells) {
        public int size() {
            return gone + built;
        }

        /** "24 blocks dug, 3 placed". */
        public String words() {
            String dug = gone == 0 ? "" : gone + (gone == 1 ? " block dug" : " blocks dug");
            return built == 0 ? dug : dug + (gone == 0 ? "" : ", ") + built + (gone == 0 ? built == 1 ? " block placed" : " blocks placed" : " placed");
        }

        /** "3 oak planks, 1 chest", or "". */
        public String what(int most) {
            List<String> out = new ArrayList<>();
            for (Map.Entry<String, Integer> e : made.entrySet()) if (out.size() < most) out.add(e.getValue() + " " + e.getKey().replace('_', ' '));
            return String.join(", ", out) + (made.size() > most ? " and " + (made.size() - most) + " more kinds" : "");
        }
    }

    /**
     * @param spots   the largest first
     * @param foreign whether the land itself is another one: made by an older version, with other settings or from another seed
     * @param off     how many cells of rock and air aren't what the seed says
     * @param changed every cell that takes somebody to be what it is, also those that are too few to say much
     * @param kept    where the seed puts chests, spawners and other things that hold data, by cell
     */
    public record Result(List<Spot> spots, boolean foreign, int off, BitSet changed, Map<Integer, String> kept) {
        /** Whether a cell is as the seed made it, as far as anybody can tell. */
        public boolean natural(int cell) {
            return !foreign && !changed.get(cell);
        }

        /** Whether the seed puts something here that a server lists under this name. */
        public boolean brings(int cell, String type) {
            String there = kept.get(cell);
            if (foreign || there == null) return false;
            return switch (type) {
                case "mob_spawner" -> there.equals("spawner");
                case "brushable_block" -> there.startsWith("suspicious_");
                case "sign", "hanging_sign", "banner", "bed", "skull" -> there.endsWith(type) || type.equals("skull") && there.endsWith("head");
                default -> there.equals(type);
            };
        }

        /** How many changed cells lie in a box, both ends included, {@code y} counted from the bottom of the world and the others within the chunk. */
        public int within(int x0, int y0, int z0, int x1, int y1, int z1) {
            int n = 0;
            for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) if (((x | z) & ~15) == 0 && y >= 0 && changed.get(y << 8 | z << 4 | x)) n++;
            return n;
        }
    }

    /** So many cells of rock and air that differ are no longer somebody's work, but another land. Out of 98,304. */
    static final int FOREIGN = 9000;
    /** From this much of {@link BlockTraits.Traits#placed} a block counts as built. */
    private static final float PLACED = 0.3f;
    /** Blocks below the ground where grazing, explosions and roots no longer reach. */
    private static final int DEEP = 4;
    private static final byte ROCK = 0, LOOSE = 1, OPEN = 2, FLUID = 3, MADE = 4, MADE_OPEN = 5, COOLED = 6, OTHER = 7;

    private SeedDiff() {}

    /**
     * @param cx   the chunk's place, only for where the spots are
     * @param land what the seed makes
     * @param now  what the server sent
     * @param mask which cells of that aren't real
     */
    public static Result compare(int cx, int cz, BlockVolume land, BlockVolume now, Masking mask) {
        byte[] was = kinds(land), is = kinds(now);
        String[] before = land.palette(), after = now.palette();
        int n = Math.min(land.height, now.height) * 256, off = 0;
        BitSet changed = new BitSet(n), built = new BitSet(n);
        int[] top = new int[256];
        Map<Integer, String> kept = new HashMap<>();
        boolean[] keeps = new boolean[before.length];
        for (int i = 0; i < before.length; i++) keeps[i] = keeps(name(before[i]));
        for (int i = 0; i < n; i++) {
            int a = land.cells()[i], b = now.cells()[i];
            byte s = was[a], t = is[b];
            if (s <= LOOSE) top[i & 255] = i >> 8;
            if (keeps[a]) kept.put(i, name(before[a]));
            // Rock for rock says nothing, and that's nearly all of it.
            if (s == t && s <= OPEN || mask.swapped(i) || mask.summary.hides(land.minY + (i >> 8))) continue;
            boolean open = t == OPEN || t == MADE_OPEN;
            if (s <= LOOSE && open || s == OPEN && t <= LOOSE) off++;
            if (t == MADE || t == MADE_OPEN) {
                if (before[a].equals(after[b])) continue;
                changed.set(i);
                built.set(i);
            } else if (s == ROCK && open && !mask.notOpen(i) && !grows(after[b])) changed.set(i);
            else if (t == COOLED && s != FLUID && s != COOLED && !wet(land, was, i, n) && !wet(now, is, i, n)) {
                changed.set(i);
                built.set(i);
            }
        }
        if (off > FOREIGN) return new Result(List.of(), true, off, new BitSet(), Map.of());
        return new Result(spots(cx, cz, changed, built, now, top, n, shafts(land)), false, off, changed, Map.copyOf(kept));
    }

    /** Plants that come with their own patch of ground: whichever of two patches was made first decides where they stand. */
    private static boolean grows(String id) {
        String n = name(id);
        return n.contains("dripleaf") || n.startsWith("cave_vines") || n.equals("spore_blossom") || n.equals("hanging_roots") || n.equals("moss_carpet") || n.endsWith("azalea") || n.endsWith("short_grass") || n.endsWith("tall_grass") || n.equals("glow_lichen") || n.equals("pointed_dripstone");
    }

    private static final Set<String> DUNGEON = Set.of("cobblestone", "mossy_cobblestone", "spawner", "chest");

    /**
     * Whether it's one of the world's own dungeons. The land makes a try at one in every chunk, and what stood there first
     * decides whether it fits, so now and then there's one more than the seed says. Nobody builds like them: the moss is
     * all in the floor, and most of the floor is moss.
     */
    private static boolean dungeon(Map<String, Integer> made, IntArrayList cells, BitSet built, BlockVolume now, int y0, int y1) {
        if (y1 - y0 > 6 || !made.containsKey("mossy_cobblestone") || !DUNGEON.containsAll(made.keySet())) return false;
        int floor = 0, moss = 0;
        for (int k = 0; k < cells.size(); k++) {
            int i = cells.getInt(k);
            if (i >> 8 != y0) continue;
            if (!built.get(i)) return false;
            floor++;
            if (name(now.palette()[now.cells()[i]]).equals("mossy_cobblestone")) moss++;
        }
        return moss == made.get("mossy_cobblestone") && moss * 2 >= floor;
    }

    private static final Set<String> SHAFT = Set.of("rail", "cobweb", "oak_planks", "dark_oak_planks", "oak_fence", "dark_oak_fence", "wall_torch", "chain", "iron_chain");

    /**
     * Whether it's what mineshafts are strewn with. Dice decide where along a corridor each rail and cobweb goes, and what
     * was there first changes how often they're thrown. So a few that are missing in one place and lie in another are no
     * more than that, as long as the seed has as many of them in the chunk.
     */
    private static boolean strewn(Map<String, Integer> made, int dug, Map<String, Integer> seeded) {
        int all = dug;
        for (int n : made.values()) all += n;
        return all <= 8 && !made.isEmpty() && SHAFT.containsAll(made.keySet()) && made.entrySet().stream().allMatch(e -> seeded.getOrDefault(e.getKey(), 0) >= e.getValue());
    }

    /** How often the seed has each of the blocks that mineshafts are strewn with. */
    private static Map<String, Integer> shafts(BlockVolume land) {
        Map<String, Integer> out = new HashMap<>();
        String[] names = new String[land.palette().length];
        boolean any = false;
        for (int i = 0; i < names.length; i++) {
            String n = name(land.palette()[i]);
            if (SHAFT.contains(n)) names[i] = n;
            any |= names[i] != null;
        }
        if (any) for (int c : land.cells()) if (names[c] != null) out.merge(names[c], 1, Integer::sum);
        return out;
    }

    private static byte[] kinds(BlockVolume v) {
        byte[] out = new byte[v.palette().length];
        for (int i = 0; i < out.length; i++) out[i] = kind(v.palette()[i]);
        return out;
    }

    private static byte kind(String id) {
        BlockTraits.Traits t = BlockTraits.of(id);
        String n = name(id);
        if (n.equals("air") || n.equals("cave_air") || n.equals("void_air")) return OPEN;
        if (t.space() == Space.FLUID) return FLUID;
        // Lava that ran into water leaves these behind, and that goes on for hours after the land was made.
        if (n.equals("cobblestone") || n.equals("cobbled_deepslate")) return COOLED;
        // The pools and moss of lush caves reach a block further or less, depending on which was made first.
        if (Nature.falls(id) || n.equals("clay") || n.equals("moss_block") || n.equals("rooted_dirt")) return LOOSE;
        if (t.host()) return ROCK;
        // Pistons and what they carry, and what villagers do to the ground.
        if (ChunkComparison.moves(id) || n.equals("farmland") || n.equals("dirt_path")) return OTHER;
        if (t.placed() >= PLACED || BlockTraits.lamp(n) || n.endsWith("rail") || n.equals("ladder")) return t.space() == Space.OPEN ? MADE_OPEN : MADE;
        return OTHER;
    }

    /** Blocks that servers list apart from the rest, because there's more to them than a block. */
    private static boolean keeps(String n) {
        return BlockTraits.container(n) || n.endsWith("spawner") || n.startsWith("suspicious_") || n.endsWith("_sign") || n.endsWith("_banner") || n.endsWith("_bed") || n.endsWith("head") || n.endsWith("skull")
            || Set.of("vault", "decorated_pot", "dispenser", "dropper", "brewing_stand", "bell", "campfire", "soul_campfire", "beehive", "bee_nest", "lectern", "enchanting_table", "ender_chest", "end_portal", "end_gateway",
                "sculk_sensor", "calibrated_sculk_sensor", "sculk_catalyst", "sculk_shrieker", "comparator", "daylight_detector", "jukebox", "chiseled_bookshelf", "creaking_heart", "crafter", "beacon", "conduit").contains(n);
    }

    /** Whether water or lava touches a cell, or could from the next chunk. */
    private static boolean wet(BlockVolume v, byte[] kinds, int i, int n) {
        int x = i & 15, z = i >> 4 & 15;
        return x == 0 || x == 15 || z == 0 || z == 15 || fluid(v, kinds, i - 1) || fluid(v, kinds, i + 1) || fluid(v, kinds, i - 16) || fluid(v, kinds, i + 16)
            || i >= 256 && fluid(v, kinds, i - 256) || i + 256 < n && fluid(v, kinds, i + 256);
    }

    private static boolean fluid(BlockVolume v, byte[] kinds, int i) {
        return kinds[v.cells()[i]] == FLUID;
    }

    /** Puts together what touches, also over an edge or a corner. */
    private static List<Spot> spots(int cx, int cz, BitSet changed, BitSet built, BlockVolume now, int[] top, int n, Map<String, Integer> seeded) {
        List<Spot> out = new ArrayList<>();
        BitSet left = (BitSet) changed.clone();
        IntArrayList queue = new IntArrayList();
        for (int from = left.nextSetBit(0); from >= 0; from = left.nextSetBit(from + 1)) {
            queue.clear();
            queue.add(from);
            left.clear(from);
            int x0 = 15, z0 = 15, x1 = 0, z1 = 0, y0 = from >> 8, y1 = y0, more = 0;
            boolean deep = true;
            Map<String, Integer> made = new HashMap<>();
            for (int k = 0; k < queue.size(); k++) {
                int i = queue.getInt(k), x = i & 15, z = i >> 4 & 15, y = i >> 8;
                x0 = Math.min(x0, x);
                x1 = Math.max(x1, x);
                z0 = Math.min(z0, z);
                z1 = Math.max(z1, z);
                y0 = Math.min(y0, y);
                y1 = Math.max(y1, y);
                deep &= y < top[i & 255] - DEEP;
                if (built.get(i)) {
                    more++;
                    made.merge(name(now.palette()[now.cells()[i]]), 1, Integer::sum);
                }
                for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                    if (x + dx < 0 || x + dx > 15 || z + dz < 0 || z + dz > 15 || y + dy < 0) continue;
                    int o = i + dx + dz * 16 + dy * 256;
                    if (o >= n || !left.get(o)) continue;
                    left.clear(o);
                    queue.add(o);
                }
            }
            if (dungeon(made, queue, built, now, y0, y1) || strewn(made, queue.size() - more, seeded)) {
                for (int k = 0; k < queue.size(); k++) changed.clear(queue.getInt(k));
                continue;
            }
            Map<String, Integer> sorted = new LinkedHashMap<>();
            made.entrySet().stream().sorted(Comparator.comparingInt((Map.Entry<String, Integer> e) -> -e.getValue()).thenComparing(Map.Entry::getKey)).forEach(e -> sorted.put(e.getKey(), e.getValue()));
            int wx = cx * 16, wz = cz * 16;
            out.add(new Spot(wx + x0, now.minY + y0, wz + z0, wx + x1, now.minY + y1, wz + z1, queue.size() - more, more, deep, sorted, queue.toIntArray()));
        }
        out.sort(Comparator.comparingInt(s -> -s.size()));
        return out;
    }

    private static String name(String id) {
        return id.substring(id.indexOf(':') + 1);
    }
}
