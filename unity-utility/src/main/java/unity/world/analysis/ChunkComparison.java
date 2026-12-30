package unity.world.analysis;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import unity.world.analysis.BlockTraits.Space;
import unity.world.chunks.BlockVolume;

/** Compares a chunk with its past self, or with another chunk. */
public final class ChunkComparison {
    private ChunkComparison() {}

    /**
     * Block-by-block difference between two snapshots of the same chunk. Water, lava, plants and leaves
     * come and go by themselves, so they're ignored. Null when the snapshots don't cover the same heights.
     */
    public static ChunkReport.Changes changes(int cx, int cz, long since, BlockVolume before, BlockVolume after) {
        return changes(cx, cz, since, before, Masking.of(before), after, Masking.of(after), after.height);
    }

    /** @param below only layers under this one are compared, counted from the bottom of the world */
    public static ChunkReport.Changes changes(int cx, int cz, long since, BlockVolume before, Masking then, BlockVolume after, Masking now, int below) {
        if (before.minY != after.minY || before.height != after.height) return null;
        // Blocks are compared by meaning, so each snapshot keeping its own palette order doesn't matter.
        String[] was = meaning(before.palette()), is = meaning(after.palette());
        boolean[] wet = new boolean[is.length], cools = new boolean[is.length];
        for (int i = 0; i < is.length; i++) {
            wet[i] = BlockTraits.of(after.palette()[i]).space() == Space.FLUID;
            cools[i] = cooled(after.palette()[i]);
        }
        short[] a = before.cells(), b = after.cells();
        int[] sections = new int[after.height / 16];
        String[] ore = new String[was.length];
        for (int i = 0; i < ore.length; i++) ore[i] = BlockTraits.of(before.palette()[i]).ore();
        Map<String, Integer> mined = new TreeMap<>();
        int placed = 0, removed = 0, replaced = 0, deep = 0;
        // Where the server hides ground, it shows more or less of it each time. Such differences are its own doing.
        boolean telling = then.summary.filler() == Masking.Filler.NONE && now.summary.filler() == Masking.Filler.NONE && !then.faked() && !now.faked();
        int[] ground = ground(before);
        // Sand that fell is gone in one place and there in another, all in one column.
        int[][] fell = new int[2][256];
        boolean[] looseWas = loose(before.palette()), looseIs = loose(after.palette());
        for (int i = Math.max(then.held, now.held) * 256, end = Math.min(below * 256, a.length); i < end; i++) {
            if (looseWas[a[i]] && is[b[i]].isEmpty()) fell[0][i & 255]++;
            else if (looseIs[b[i]] && was[a[i]].isEmpty()) fell[1][i & 255]++;
        }
        for (int c = 0; c < 256; c++) fell[0][c] = fell[1][c] = Math.min(fell[0][c], fell[1][c]);
        int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        // A part that was held back in either of them can't be compared.
        for (int i = Math.max(then.held, now.held) * 256, end = Math.min(below * 256, a.length); i < end; i++) {
            String x = then.notOpen(i) ? "?" : was[a[i]], y = now.notOpen(i) ? "?" : is[b[i]];
            boolean sure = !then.swapped(i);
            int y0 = before.minY + (i >> 8);
            if (then.summary.covers(y0) || now.summary.covers(y0)) {
                // Only shapes were sent, and water, moss and torches look like rock in them. What's open space now is gone,
                // unless it's just that it was known by its shape and may have been any of those.
                if (!now.summary.covers(y0) || !y.isEmpty()) continue;
            }
            // What a made-up block was isn't known, only that something solid was there.
            if (!x.isEmpty() && !y.isEmpty() && (!sure || now.swapped(i))) continue;
            // Small gaps come and go with the air that's made up.
            if ((then.summary.air() || now.summary.air()) && (!sure || now.swapped(i))) continue;
            if (x.equals(y) || x.isEmpty() && cools[b[i]] && touches(b, wet, i)) continue;
            // Sand hanging over a hole comes down as soon as anything touches it, and so does what lies on it.
            if (looseWas[a[i]] && y.isEmpty() && hangs(a, looseWas, was, i)) continue;
            // Lava was there, and met water.
            if (cools[b[i]] && BlockTraits.of(before.palette()[a[i]]).space() == Space.FLUID) continue;
            if (looseWas[a[i]] && y.isEmpty() && fell[0][i & 255]-- > 0 || looseIs[b[i]] && x.isEmpty() && fell[1][i & 255]-- > 0) continue;
            if (x.isEmpty()) placed++;
            else if (y.isEmpty()) removed++;
            else replaced++;
            sections[i >> 12]++;
            if (telling && (i >> 8) < ground[i & 255] - 4 && Depth.counts((i >> 8) + before.minY, before.minY)) deep++;
            if (sure && ore[a[i]] != null && BlockTraits.of(after.palette()[b[i]]).ore() == null) mined.merge(ore[a[i]], 1, Integer::sum);
            int[] p = {cx * 16 + (i & 15), before.minY + (i >> 8), cz * 16 + (i >> 4 & 15)};
            for (int k = 0; k < 3; k++) {
                box[k] = Math.min(box[k], p[k]);
                box[k + 3] = Math.max(box[k + 3], p[k]);
            }
        }
        return new ChunkReport.Changes(since, placed, removed, replaced, placed + removed + replaced == 0 ? null : box, sections, mined, deep);
    }

    /** The highest rock or soil in each column, counted from the bottom of the world. */
    private static int[] ground(BlockVolume v) {
        boolean[] host = new boolean[v.palette().length];
        for (int i = 0; i < host.length; i++) host[i] = BlockTraits.of(v.palette()[i]).host();
        int[] out = new int[256];
        for (int c = 0; c < 256; c++) {
            int y = v.height - 1;
            while (y > 0 && !host[v.cells()[y << 8 | c]]) y--;
            out[c] = y;
        }
        return out;
    }

    /** Whether there's nothing under the stack of sand a cell belongs to. */
    private static boolean hangs(short[] cells, boolean[] loose, String[] meaning, int i) {
        while (i >= 256 && loose[cells[i]]) i -= 256;
        return meaning[cells[i]].isEmpty();
    }

    private static boolean[] loose(String[] palette) {
        boolean[] out = new boolean[palette.length];
        for (int i = 0; i < out.length; i++) out[i] = Nature.falls(palette[i]);
        return out;
    }

    /** What lava turns into when it meets water. */
    public static boolean cooled(String id) {
        return COOLED.contains(id);
    }

    private static final java.util.Set<String> COOLED = java.util.Set.of("minecraft:cobblestone", "minecraft:stone", "minecraft:obsidian", "minecraft:basalt");

    /** Whether a block has one of the marked kind on any side. */
    private static boolean touches(short[] cells, boolean[] marked, int i) {
        int x = i & 15, z = i >> 4 & 15;
        return x > 0 && marked[cells[i - 1]] || x < 15 && marked[cells[i + 1]] || z > 0 && marked[cells[i - 16]] || z < 15 && marked[cells[i + 16]]
            || i >= 256 && marked[cells[i - 256]] || i + 256 < cells.length && marked[cells[i + 256]];
    }

    /** The block ids, with everything that changes by itself folded into "nothing here". */
    private static String[] meaning(String[] palette) {
        String[] out = new String[palette.length];
        for (int i = 0; i < palette.length; i++) out[i] = meaning(palette[i]);
        return out;
    }

    /** Solid things that grow, spread or fall off by themselves. */
    private static final java.util.Set<String> GROWS = java.util.Set.of("minecraft:melon", "minecraft:pumpkin", "minecraft:cactus", "minecraft:bamboo", "minecraft:chorus_plant", "minecraft:chorus_flower", "minecraft:sculk",
        "minecraft:sculk_catalyst", "minecraft:turtle_egg", "minecraft:sniffer_egg", "minecraft:sea_pickle", "minecraft:powder_snow", "minecraft:resin_clump", "minecraft:wheat", "minecraft:carrots", "minecraft:potatoes", "minecraft:beetroots");
    private static final java.util.regex.Pattern AGED = java.util.regex.Pattern.compile("(exposed|weathered|oxidized)_");

    /** The parts of a piston on its way out or in, and whatever it's just carrying. */
    public static boolean moves(String id) {
        return id.equals("minecraft:moving_piston") || id.equals("minecraft:piston_head");
    }

    private static String meaning(String id) {
        BlockTraits.Traits t = BlockTraits.of(id);
        // Pistons push and pull for as long as a machine runs, whoever built it and however long ago.
        boolean restless = t.space() == Space.FLUID || t.space() == Space.OPEN && t.placed() < 0.3f || id.endsWith("_leaves") || id.endsWith("ice") || GROWS.contains(id) || moves(id);
        if (restless) return "";
        // Nylium dies back to netherrack under whatever covers it, all over a new part of the Nether.
        if (id.endsWith("_nylium")) return "minecraft:netherrack";
        // Grass spreads and dies back, fields dry out, copper ages and coral dies.
        if (id.equals("minecraft:grass_block") || id.equals("minecraft:farmland") || id.equals("minecraft:mycelium")) return "minecraft:dirt";
        return id.contains("copper") ? AGED.matcher(id).replaceAll("").replace("copper_block", "copper") : id.contains("coral") ? id.replace(":dead_", ":") : id;
    }

    /** Whether one block turning into another is more than nature going about its business. */
    public static boolean matters(String before, String after) {
        return !meaning(before).equals(meaning(after));
    }

    /** One line of a side-by-side comparison. */
    public record Row(String label, String left, String right, double difference) {}

    /** How two chunks differ, biggest differences first; and how alike their blocks are, 0 to 1. */
    public record Side(List<Row> rows, double similarity) {}

    public static Side compare(ChunkReport a, ChunkReport b) {
        List<Row> rows = new ArrayList<>();
        row(rows, "Average ground height", a.surface.mean(), b.surface.mean(), 40, "%.1f");
        row(rows, "Roughness", a.surface.roughness(), b.surface.roughness(), 2, "%.2f");
        row(rows, "Open underground", a.caves * 100, b.caves * 100, 20, "%.1f%%");
        row(rows, "Suspicion", a.score, b.score, 50, "%.0f");
        TreeSet<String> ores = new TreeSet<>(a.ores.keySet());
        ores.addAll(b.ores.keySet());
        for (String ore : ores) row(rows, Character.toUpperCase(ore.charAt(0)) + ore.substring(1) + " ore", a.ore(ore), b.ore(ore), 30 + Math.max(a.ore(ore), b.ore(ore)), "%.0f");
        rows.sort(Comparator.comparingDouble(r -> -r.difference()));
        // Shared share of blocks, leaving out air, which would make every pair look alike.
        double shared = 0, totalA = 0, totalB = 0;
        for (var e : a.blocks.entrySet()) if (!e.getKey().endsWith("air")) totalA += e.getValue();
        for (var e : b.blocks.entrySet()) if (!e.getKey().endsWith("air")) totalB += e.getValue();
        for (var e : a.blocks.entrySet()) {
            if (!e.getKey().endsWith("air")) shared += Math.min(e.getValue() / Math.max(1, totalA), b.blocks.getOrDefault(e.getKey(), 0) / Math.max(1, totalB));
        }
        return new Side(rows, shared);
    }

    private static void row(List<Row> rows, String label, double a, double b, double scale, String format) {
        rows.add(new Row(label, String.format(java.util.Locale.ROOT, format, a), String.format(java.util.Locale.ROOT, format, b), Math.abs(a - b) / scale));
    }
}
