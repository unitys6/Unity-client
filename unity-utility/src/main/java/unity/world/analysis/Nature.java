package unity.world.analysis;

import java.util.Set;
import java.util.function.BooleanSupplier;
import unity.world.analysis.BlockTraits.Space;

/** Tells what the world does by itself from what takes a hand. */
public final class Nature {
    private Nature() {}

    /**
     * Whether one block turning into another can happen by itself: plants growing, gravel falling, water flowing,
     * lava turning to stone, machines running.
     *
     * @param unknown whether what was there before was held back, so that {@code before} means nothing
     * @param wet     whether water or lava touches the place. Lava that cools as it flows never shows as lava first
     */
    public static boolean change(String before, String after, boolean unknown, BooleanSupplier wet) {
        // A big machine changes thousands of blocks a second, over and over the same few into each other.
        return switch (KNOWN.computeIfAbsent(new Pair(before, after, unknown), Nature::judge)) {
            case ITSELF -> true;
            case SOMEBODY -> false;
            case IF_WET -> wet.getAsBoolean();
        };
    }

    private enum Verdict { ITSELF, SOMEBODY, IF_WET }

    private record Pair(String before, String after, boolean unknown) {}

    private static final java.util.Map<Pair, Verdict> KNOWN = new java.util.concurrent.ConcurrentHashMap<>();

    private static Verdict judge(Pair p) {
        boolean dry = itself(p.before, p.after, p.unknown, false);
        return dry ? Verdict.ITSELF : itself(p.before, p.after, p.unknown, true) ? Verdict.IF_WET : Verdict.SOMEBODY;
    }

    private static boolean itself(String before, String after, boolean unknown, boolean wet) {
        if (before.equals(after) || !ChunkComparison.matters(before, after) || falls(before) || falls(after)) return true;
        // Gateways and the way home from the End come and go with the dragon. Nobody places or breaks these.
        if (fixed(before) || fixed(after)) return true;
        // Whatever a piston carries turns into a moving piston first, and out of one at the other end.
        if (ChunkComparison.moves(before) || ChunkComparison.moves(after)) return true;
        BlockTraits.Traits was = BlockTraits.of(before), is = BlockTraits.of(after);
        // Water and lava that run through ground that was held back show up in what was sent as rock, and so does what they make of each other.
        if (unknown && (is.space() == Space.FLUID || ChunkComparison.cooled(after))) return true;
        // Whoever mines rock leaves air first. Rock that's water, lava or cobblestone from one moment to the next was
        // never there: the server had only sent some in its place.
        if (was.host() && was.space() == Space.SOLID && (is.space() == Space.FLUID || ChunkComparison.cooled(after))) return true;
        // What was there before wasn't sent, so it may have been the same thing in another state.
        if (unknown && ages(after)) return true;
        // Water washes plants and torches away.
        if (is.space() == Space.FLUID && !was.host() && was.placed() < 0.3f) return true;
        return ChunkComparison.cooled(after) && (was.space() == Space.FLUID || was.space() == Space.OPEN && (unknown || wet));
    }

    /**
     * What other blocks become with nobody there: grass dies under stone, copper ages, coral dries out, sculk hears
     * bats, and redstone ore lights up under a zombie's feet.
     */
    private static boolean ages(String id) {
        String name = id.substring(id.indexOf(':') + 1);
        return TIRED.contains(name) || name.startsWith("sculk") || name.startsWith("dead_") || name.endsWith("redstone_ore") || name.matches("(exposed|weathered|oxidized)_.*");
    }

    private static final Set<String> TIRED = Set.of("dirt", "grass_block", "farmland", "mycelium", "podzol");

    /** What animals and monsters leave when they die or just walk about, and what falls off plants. */
    private static final Set<String> DROPPED = Set.of("rotten_flesh", "bone", "arrow", "string", "spider_eye", "gunpowder", "slime_ball", "magma_cream", "ender_pearl", "ink_sac", "glow_ink_sac",
        "egg", "blue_egg", "brown_egg", "feather", "leather", "rabbit_hide", "beef", "porkchop", "chicken", "mutton", "rabbit", "cod", "salmon", "tropical_fish", "pufferfish", "armadillo_scute", "turtle_scute",
        "stick", "apple", "glow_berries", "sweet_berries", "wheat", "resin_clump", "phantom_membrane", "seagrass", "kelp", "white_wool",
        "bamboo", "sugar_cane", "cactus", "snowball", "azalea", "flowering_azalea", "sea_pickle", "chorus_fruit");

    /** Whether an item may be lying about without anybody having dropped or mined it. */
    public static boolean litter(String id) {
        String name = id.substring(id.indexOf(':') + 1);
        if (falls(id) || DROPPED.contains(name) || name.endsWith("_seeds") || name.endsWith("_sapling")) return true;
        // Flowing water takes plants along: moss carpets, dripleaves, flowers.
        BlockTraits.Traits t = BlockTraits.of(id);
        return t.space() == Space.OPEN && t.placed() < 0.3f;
    }

    /** Whether it's only a piston at work. */
    public static boolean machine(String before, String after) {
        return ChunkComparison.moves(before) || ChunkComparison.moves(after);
    }

    private static boolean fixed(String id) {
        return id.equals("minecraft:bedrock") || id.equals("minecraft:end_gateway") || id.equals("minecraft:end_portal");
    }

    /** Sand, gravel and the like. */
    public static boolean falls(String id) {
        return id.endsWith(":gravel") || id.endsWith("sand") || id.endsWith("dripstone");
    }
}
