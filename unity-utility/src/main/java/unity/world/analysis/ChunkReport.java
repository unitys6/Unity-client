package unity.world.analysis;

import java.util.List;
import java.util.Map;
import unity.world.growth.Exposure;
import unity.world.seed.SeedDiff;

/** Everything learned from one look at a chunk. Immutable. */
public final class ChunkReport {
    /** Height of one bin of {@link #ores}. */
    public static final int BIN = 8;

    /** Ground heights over the chunk's 256 columns. */
    public record Surface(int min, int max, double mean, double roughness) {}

    /**
     * What changed between two snapshots.
     *
     * @param since    the older one's time
     * @param sections how many blocks changed per 16 blocks of height
     * @param mined    ores that are gone, by name
     * @param deep     how many of them are underground. What happens on the surface is villagers, animals and weather as well
     */
    public record Changes(long since, int placed, int removed, int replaced, int[] box, int[] sections, Map<String, Integer> mined, int deep) {
        public int total() {
            return placed + removed + replaced;
        }

        /** With what turned up in another part of the same chunk. The time stays that of the last visit. */
        public Changes plus(Changes more) {
            if (more.total() == 0) return this;
            if (total() == 0) return new Changes(since, more.placed, more.removed, more.replaced, more.box, more.sections, more.mined, more.deep);
            int[] both = new int[6], each = sections.clone();
            for (int i = 0; i < 6; i++) both[i] = i < 3 ? Math.min(box[i], more.box[i]) : Math.max(box[i], more.box[i]);
            for (int i = 0; i < each.length; i++) each[i] += more.sections[i];
            Map<String, Integer> gone = new java.util.TreeMap<>(mined);
            more.mined.forEach((ore, n) -> gone.merge(ore, n, Integer::sum));
            return new Changes(since, placed + more.placed, removed + more.removed, replaced + more.replaced, both, each, gone, deep + more.deep);
        }
    }

    /** What a 16-block-high layer of the chunk is made of. In this order in {@link #layers}. */
    public enum Part {
        ROCK("Rock and soil", 0xFF55657F), ORE("Ore", 0xFFC98500), FLUID("Water and lava", 0xFF3987E5), BUILT("Placed blocks", 0xFFD55181), OTHER("Everything else", 0xFF8C9AB0), OPEN("Open", 0);

        public static final Part[] ALL = values();
        public final String label;
        public final int color;

        Part(String label, int color) {
            this.label = label;
            this.color = color;
        }
    }

    /** A block only players place, and where it is. */
    public record Spot(int x, int y, int z, String block) {}

    public final int x, z;
    public final long time;
    public final int minY, height;
    public final Surface surface;
    /** Share of the space underground that's open or flooded. */
    public final double caves;
    /** Cells below the surface, and how many of those are rock or soil. */
    public final int underground, host;
    /** Block ids (without "minecraft:") by count, most common first. */
    public final Map<String, Integer> blocks;
    /** Ore counts by name, in {@link #BIN}-block layers from the bottom of the world. */
    public final Map<String, int[]> ores;
    /** How many of each ore touch open space, where they show in the wall of a cave or tunnel. */
    public final Map<String, Integer> showing;
    /** Cells of each {@link Part} per 16 blocks of height, from the bottom of the world: {@code layers[section][part]}. */
    public final short[][] layers;
    /** The server swaps buried blocks for others, so nothing about ores can be trusted. Open space and its walls can. */
    public final boolean obfuscated;
    /** Null when there was nothing older to compare with. */
    public final Changes changes;
    /** Block changes the server has sent for this chunk while watching. */
    public final int activity;
    public final List<Evidence> evidence;
    /** Every tunnel, staircase, shaft and room that was dug here, largest first. */
    public final List<Dig> digs;
    /** Flat pieces of wall, looked for only where nothing but shapes was sent. */
    public final List<Wall> walls;
    /** Where ceilings meet walls, for the same. */
    public final List<Edge> edges;
    /** Some of the blocks here that only players place. */
    public final List<Spot> spots;
    /** Some of the lights below the ground that no structure explains. */
    public final List<Spot> lights;
    /** Generated structures that reach into this chunk, and those of them that show here on their own. */
    public final List<Structures> structures, signs;
    /** Everything known to reach into this chunk, whether or not anything of it shows. */
    public final List<Structures> around;
    /** How long the chunk was kept loaded before you came, going by what grew. */
    public final Exposure exposure;
    /** What of the ground the server held back or made up. */
    public final Masking.Summary masked;
    /** What isn't as the world's seed makes it, or null while that hasn't been worked out. */
    public final SeedDiff.Result land;
    /** 0 to 100. */
    public final int score;
    public final Classification classification;
    public final String explanation;

    ChunkReport(int x, int z, long time, int minY, int height, Surface surface, double caves, int underground, int host, Map<String, Integer> blocks,
                Map<String, int[]> ores, Map<String, Integer> showing, short[][] layers, boolean obfuscated, Changes changes, int activity, List<Evidence> evidence, List<Dig> digs, List<Wall> walls, List<Edge> edges, List<Spot> spots, List<Spot> lights, List<Structures> structures, List<Structures> signs, List<Structures> around, Exposure exposure, Masking.Summary masked, SeedDiff.Result land) {
        this.x = x;
        this.z = z;
        this.time = time;
        this.minY = minY;
        this.height = height;
        this.surface = surface;
        this.caves = caves;
        this.underground = underground;
        this.host = host;
        this.blocks = blocks;
        this.ores = ores;
        this.showing = showing;
        this.layers = layers;
        this.obfuscated = obfuscated;
        this.changes = changes;
        this.activity = activity;
        this.evidence = List.copyOf(evidence);
        this.digs = digs;
        this.walls = walls;
        this.edges = edges;
        this.spots = spots;
        this.lights = lights;
        this.structures = structures;
        this.signs = signs;
        this.around = around;
        this.exposure = exposure;
        this.masked = masked;
        this.land = land;
        Classifier.Verdict verdict = Classifier.classify(this.evidence, obfuscated, activity);
        score = verdict.score();
        classification = verdict.classification();
        explanation = verdict.explanation();
    }

    /** The same chunk with nothing in it that points to players, because you said it isn't a base. */
    public ChunkReport quiet() {
        List<Evidence> left = new java.util.ArrayList<>(evidence.stream().filter(e -> e.weight() <= 0).toList());
        left.addFirst(new Evidence(Evidence.Kind.STRUCTURE, "Not a base", "You said so in Base Debug, so nothing here counts.", 0, 1, null));
        return new ChunkReport(x, z, time, minY, height, surface, caves, underground, host, blocks, ores, showing, layers, obfuscated, null, 0, left, List.of(), List.of(), List.of(), List.of(), List.of(), structures, signs, around, exposure, masked, land);
    }

    public int oreTotal() {
        int total = 0;
        for (int[] bins : ores.values()) for (int n : bins) total += n;
        return total;
    }

    public int ore(String name) {
        int total = 0;
        for (int n : ores.getOrDefault(name, new int[0])) total += n;
        return total;
    }

    /** How many there are between two heights, both included, as far as {@link #BIN} tells them apart. */
    public int ore(String name, int bottom, int top) {
        int[] bins = ores.get(name);
        if (bins == null) return 0;
        int total = 0;
        for (int i = Math.max(0, Math.floorDiv(bottom - minY, BIN)); i <= Math.min(bins.length - 1, Math.floorDiv(top - minY, BIN)); i++) total += bins[i];
        return total;
    }

    /** Whether something here that looks placed would be explained by a structure nearby. */
    public boolean puzzling(Structures structure) {
        if (!has(Evidence.Kind.PLACED_BLOCKS) && !has(Evidence.Kind.PATTERN) && spots.isEmpty() && lights.isEmpty() && digs.isEmpty()) return false;
        return blocks.keySet().stream().anyMatch(b -> BlockTraits.of("minecraft:" + b).placed() > 0 && structure.explains(b));
    }

    /** Whether a structure with halls and corridors is here, whose shapes can't be told from somebody's digging. */
    public boolean halls() {
        return structures.stream().anyMatch(s -> s.halls);
    }

    /** Whether something the server listed without its block belongs to a structure here. */
    public boolean explains(String type, int count) {
        return around.stream().anyMatch(s -> s.accounts(type, count));
    }

    /** Whether light starting at a height can come from a structure here. */
    public boolean lit(int y) {
        return around.stream().anyMatch(s -> s.lights(y));
    }

    public boolean has(Evidence.Kind kind) {
        return evidence.stream().anyMatch(e -> e.kind() == kind);
    }

    public static long key(int x, int z) {
        return x & 0xFFFFFFFFL | (z & 0xFFFFFFFFL) << 32;
    }

    public static int keyX(long key) {
        return (int) key;
    }

    public static int keyZ(long key) {
        return (int) (key >> 32);
    }

    /** Whether the seed itself puts something here that the server listed without its block. Null when that isn't known. */
    public Boolean brings(int x, int y, int z, String type) {
        return land == null || land.foreign() ? null : Boolean.valueOf(land.brings((y - minY) << 8 | (z & 15) << 4 | x & 15, type));
    }

    public long key() {
        return key(x, z);
    }
}
