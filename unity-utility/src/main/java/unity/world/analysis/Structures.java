package unity.world.analysis;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Generated structures that leave player-like blocks. When a chunk holds the signs of one, or one that reaches this
 * far stands nearby, blocks from its palette are taken to be the structure's and not somebody's.
 *
 * <p>A structure is known by a block that hardly anything else has, or by several kinds that seldom come together:
 * a mineshaft is mostly planks, fences and rails, and only here and there a cobweb.
 */
public enum Structures {
    TRIAL_CHAMBER("a trial chamber", 5, false, "trial_spawner|vault|heavy_core", 1, "(polished|chiseled)_tuff.*|tuff_brick.*|waxed_.*copper.*", 2,
        "tuff_.*|polished_tuff.*|chiseled_tuff.*|.*copper.*|.*concrete|chest|barrel|hopper|dispenser|decorated_pot|.*candle|.*_wool|.*_bed|stone.*|ladder|cobblestone.*|.*iron.*|redstone.*|.*button|white_.*|tripwire.*|smooth_.*|.*glazed_terracotta|bone_block|cobweb|.*oak_.*|.*stained_glass|mossy_cobblestone|cobbled_deepslate.*|flower_pot|potted_.*|crafting_table|polished_.*|damaged_anvil|deepslate_.*"),
    ANCIENT_CITY("an ancient city", 5, false, "reinforced_deepslate", 1, "cracked_deepslate.*|deepslate_(tile|brick).*|chiseled_deepslate|gray_wool|blue_wool|sculk_shrieker", 3,
        "deepslate_.*|polished_deepslate.*|chiseled_deepslate.*|cobbled_deepslate.*|cracked_.*|.*candle|soul_.*|.*wool|.*carpet|.*chain|chest|dark_oak_.*|ladder|redstone.*|.*_lantern|.*piston|target|note_block|observer|comparator|repeater|dropper|cauldron|composter|iron_.*|lectern|smooth_basalt|stone_.*|.*_skull|.*_door|glass|glass_pane|reinforced_deepslate"),
    STRONGHOLD("a stronghold", 4, false, "end_portal_frame|infested_.*bricks", 1, "(cracked_|mossy_)?stone_bricks|stone_brick_(stairs|slab)|iron_bars|iron_door", 4,
        ".*stone_brick.*|iron_.*|bookshelf|.*oak_.*|torch|wall_torch|chest|cobblestone.*|ladder|smooth_stone.*|stone_button|cobweb"),
    MINESHAFT("a mineshaft", 3, false, "cobweb", 3, null, 0, ".*(oak)_(planks|fence|log)|(powered_|detector_|activator_)?rail|torch|wall_torch|.*chain|chest|cobweb"),
    DUNGEON("a monster room", 1, false, "spawner|mossy_cobblestone", 5, null, 0, "(mossy_)?cobblestone|chest"),
    FORTRESS("a nether fortress", 4, false, "nether_brick_fence|nether_brick_stairs|nether_bricks", 1, null, 0, ".*nether_brick.*|nether_wart|chest|soul_sand|lava"),
    BASTION("a bastion remnant", 3, false, "gilded_blackstone|(cracked_|chiseled_)?polished_blackstone.*", 2, null, 0, ".*blackstone.*|.*basalt.*|gold_block|chest|lantern|.*chain|lodestone|crying_obsidian|quartz.*|smooth_quartz.*|glowstone|soul_.*|obsidian"),
    MONUMENT("an ocean monument", 3, false, "dark_prismarine|prismarine_bricks", 1, null, 0, ".*prismarine.*|sea_lantern|gold_block|.*sponge"),
    END_CITY("an end city", 2, false, "purpur_block|purpur_pillar", 1, null, 0, "purpur.*|end_.*|.*stained_glass|chest|ender_chest|magenta_.*|brewing_stand|obsidian|ladder|dragon_(wall_)?head"),
    /** Known by where it is: see {@link #placed}. */
    DRAGON_ISLAND("the dragon's island", 0, false, "\u0000", 1, null, 0, "obsidian|iron_bars|bedrock|end_.*|dragon_egg|(wall_)?torch|fire"),
    PYRAMID("a desert pyramid", 1, false, "chiseled_sandstone", 2, null, 0, ".*sandstone.*|orange_terracotta|blue_terracotta|tnt|stone_pressure_plate|chest"),
    VILLAGE("a village", 3, true, "bell|hay_block|dirt_path", 1, null, 0, ".*(oak|spruce|acacia|birch|jungle)_.*|.*cobblestone.*|glass_pane|.*_bed|dirt_path|farmland|torch|wall_torch|hay_block|composter|barrel|smoker|blast_furnace|furnace|crafting_table|lectern|loom|grindstone|stonecutter|cartography_table|smithing_table|fletching_table|brewing_stand|.*cauldron|bookshelf|.*_wool|.*_carpet|bell|lantern|campfire|chest|wheat|carrots|potatoes|beetroots|.*terracotta|.*sandstone.*|smooth_stone.*|stone_.*|bricks|polished_.*|white_.*|yellow_.*|flower_pot|potted_.*|iron_bars|ladder|.*melon.*|.*pumpkin.*|cobweb"),
    RUINED_PORTAL("a ruined portal", 1, false, "crying_obsidian", 2, "obsidian|crying_obsidian|gold_block|magma_block|(cracked_|mossy_)?stone_bricks|(cracked_)?polished_blackstone_bricks", 4, "obsidian|crying_obsidian|gold_block|netherrack|magma_block|.*stone_brick.*|.*blackstone.*|iron_bars|chest|lava"),
    OCEAN_RUIN("sunken ruins", 1, false, "suspicious_gravel|suspicious_sand", 1, null, 0, ".*sandstone.*|.*stone.*|.*(planks|stairs|slab|fence|trapdoor|door)|polished_.*|chest|bricks|.*terracotta|dark_prismarine|purpur_block|.*brick.*|.*_wool|obsidian|mud.*|.*candle|.*glass.*|decorated_pot|prismarine"),
    TRAIL_RUIN("trail ruins", 2, false, "suspicious_gravel", 3, "mud_brick.*|packed_mud|bricks|brick_(stairs|slab|wall)|.*glazed_terracotta|cracked_stone_bricks|.*stained_glass", 4, ".*mud.*|.*brick.*|.*terracotta|.*concrete.*|.*stained_glass.*|.*cobblestone.*|.*stone.*|.*(planks|stairs|slab|fence|trapdoor|door|sign|hanging_sign)|coal_block|ladder|blast_furnace|.*cauldron|crafting_table|.*candle|.*_wool|polished_.*|lead|bell"),
    MANSION("a woodland mansion or an outpost", 2, true, "ominous_banner", 1, "dark_oak_(planks|stairs|slab|fence|log)|birch_planks|cobblestone_(stairs|slab|wall)|polished_andesite|red_carpet|white_wall_banner|glass_pane", 6, ".*oak_.*|birch_.*|spruce_.*|jungle_.*|.*cobblestone.*|.*carpet|.*_wool|bookshelf|glass|glass_pane|polished_.*|potted_.*|flower_pot|torch|wall_torch|chest|trapped_chest|lever|redstone.*|tnt|lapis_block|diamond_block|obsidian|.*banner|cobweb|ladder|iron_.*|rail|loom|crafting_table|cartography_table|.*pumpkin.*|.*melon.*|farmland|wheat|cake|.*anvil|.*_skull|.*_head|jack_o_lantern|stone_.*|.*terracotta|brick.*|.*_bed|nether_portal|fire"),
    SHIPWRECK("a shipwreck", 1, false, "\u0000", 1, null, 0, ".*_(planks|stairs|slab|fence|trapdoor|door|log)|chest"),
    HUT("a swamp hut", 1, true, "potted_red_mushroom", 1, null, 0, "spruce_.*|oak_.*|.*cauldron|crafting_table|potted_.*"),
    IGLOO("an igloo", 1, false, "\u0000", 1, "snow_block|light_gray_carpet|white_carpet|furnace|crafting_table|redstone_torch|red_bed|ice", 5, ".*carpet|furnace|crafting_table|redstone_.*|.*_bed|.*oak_.*|ladder|brewing_stand|.*cauldron|iron_bars|.*stone.*|chest|spruce_.*|.*cobweb|potted_.*|.*_sign|.*torch"),
    JUNGLE_TEMPLE("a jungle temple", 1, false, "\u0000", 1, "mossy_cobblestone|cobblestone_stairs|sticky_piston|tripwire|tripwire_hook|lever|chiseled_stone_bricks|dispenser|repeater|redstone_wire", 4, ".*cobblestone.*|.*piston.*|tripwire.*|lever|dispenser|repeater|redstone_.*|chest|chiseled_stone_bricks"),
    CAMP("a camp of tents", 1, true, "\u0000", 1, null, 0, ".*_wool|.*_carpet|.*_fence|.*_log|crafting_table|(soul_)?campfire|hay_block|(carved_)?pumpkin|jack_o_lantern|(soul_)?lantern|barrel|chest|.*_bed|(wall_)?torch");

    /** The timber of a mineshaft. Which of them a chunk has depends on where its corridors run. */
    private static final Pattern TIMBER = Pattern.compile("(dark_)?oak_(planks|fence)|(powered_|detector_)?rail|cobweb|(iron_)?chain");

    private static final Pattern STORAGE = Pattern.compile("chest|trapped_chest|barrel|(blast_)?furnace|smoker|hopper|dispenser");
    private static final int HOARD = 12;
    private static final Pattern WRECKAGE = Pattern.compile(".*_(planks|stairs|slab|fence|trapdoor)");

    private static final Pattern RUBBLE = Pattern.compile("(mossy_|cracked_|chiseled_)?stone_bricks");

    public final String label;
    /** How many chunks away from its signs it may still reach. */
    public final int reach;
    /** It stands on the ground, so nothing deep down is its. */
    public final boolean surface;
    /** It has corridors, rooms or stairwells below ground. */
    public final boolean halls;
    /** It never shows above the ground. */
    public final boolean buried;
    private final Pattern signature, trace, palette;
    private final int needed, kinds;

    /**
     * @param signature blocks that give it away, {@code needed} of one kind
     * @param trace     blocks that do when {@code kinds} different ones come together, or null
     * @param palette   everything it's built of
     */
    Structures(String label, int reach, boolean surface, String signature, int needed, String trace, int kinds, String palette) {
        this.label = label;
        this.reach = reach;
        this.surface = surface;
        this.signature = Pattern.compile(signature);
        this.needed = needed;
        this.trace = trace == null ? null : Pattern.compile(trace);
        this.kinds = kinds;
        this.palette = Pattern.compile(palette);
        buried = Set.of("a stronghold", "a trial chamber", "an ancient city").contains(label);
        halls = !surface && !Set.of("a mineshaft", "a ruined portal", "a shipwreck", "sunken ruins", "a monster room", "the dragon's island").contains(label);
    }

    /**
     * What a chest, vault or spawner that's only listed, without its block, says about where it stands. Where a server
     * holds the ground back these are all there is to know a structure by.
     */
    static Structures listed(String type) {
        return switch (type) {
            case "trial_spawner", "vault", "decorated_pot" -> TRIAL_CHAMBER;
            case "mob_spawner" -> DUNGEON;
            case "sculk_shrieker", "sculk_sensor", "sculk_catalyst" -> ANCIENT_CITY;
            default -> null;
        };
    }

    /** Whether light at a height can be this structure's own. Mineshafts and the like have torches, others copper bulbs, lanterns or end rods. */
    public boolean lights(int y) {
        return this == TRIAL_CHAMBER ? y <= 20 : this == ANCIENT_CITY ? y <= 0 : this == STRONGHOLD || this == MINESHAFT || this == END_CITY || this == DRAGON_ISLAND;
    }

    /** How far from the middle of the End its towers and gateways stand, in chunks. */
    private static final int ISLAND = 8;

    /** What the game puts at one and the same place in every world, or null. */
    public static Structures placed(String dimension, int cx, int cz) {
        return dimension.equals("minecraft:the_end") && cx >= -ISLAND && cx < ISLAND && cz >= -ISLAND && cz < ISLAND ? DRAGON_ISLAND : null;
    }

    /** Whether a box in the world is the space over the obsidian you arrive on in the End, which is cut out of whatever is there. */
    static boolean arrival(int[] b) {
        return b[0] >= 98 && b[3] <= 102 && b[1] >= 48 && b[4] <= 52 && b[2] >= -2 && b[5] <= 2;
    }

    public boolean explains(String name) {
        return palette.matcher(name).matches();
    }

    /** Whether so many of them in one chunk can be its own. Only mansions come with a storage room. */
    public boolean explains(String name, int count) {
        return explains(name) && (count <= HOARD || this == MANSION || !STORAGE.matcher(name).matches());
    }

    /** The same for something that's listed under the name of its block entity, which leaves out its colour or kind. */
    public boolean accounts(String type, int count) {
        return explains(switch (type) {
            case "bed" -> "white_bed";
            case "banner" -> "white_banner";
            case "skull" -> "skeleton_skull";
            case "sign" -> "oak_sign";
            default -> type;
        }, count) || this == ANCIENT_CITY && type.equals("campfire");
    }

    private boolean shows(Map<String, Integer> blocks) {
        int traces = 0;
        for (Map.Entry<String, Integer> e : blocks.entrySet()) {
            // A couple of cobwebs or one block of crying obsidian could be anyone's; a structure leaves several.
            // The spawner itself is enough: only the rest of its room may lie in another chunk.
            if (e.getValue() >= (this == DUNGEON && e.getKey().equals("spawner") ? 1 : needed) && signature.matcher(e.getKey()).matches()) return true;
            if (trace != null && trace.matcher(e.getKey()).matches()) traces++;
        }
        return trace != null && traces >= kinds;
    }

    /** Structures with signs of their own among a chunk's blocks (ids without a namespace, with their counts). */
    public static List<Structures> in(Map<String, Integer> blocks) {
        return in(blocks, Set.of());
    }

    /** @param near structures that reach into this chunk from others, so that what's theirs doesn't count against a mineshaft */
    static List<Structures> in(Map<String, Integer> blocks, Collection<Structures> near) {
        List<Structures> found = new ArrayList<>();
        for (Structures s : values()) if (s.shows(blocks)) found.add(s);
        if (!found.contains(OCEAN_RUIN) && sunken(blocks, found, near)) found.add(OCEAN_RUIN);
        if (wrecked(blocks, found, near)) found.add(SHIPWRECK);
        if (tents(blocks, found, near)) found.add(CAMP);
        if (!found.contains(MINESHAFT) && timbered(blocks, found, near)) found.add(MINESHAFT);
        return found;
    }

    /** Two of planks, fences, rails and chains, and hardly anything else that somebody would have brought. */
    private static boolean timbered(Map<String, Integer> blocks, List<Structures> found, Collection<Structures> near) {
        return blocks.keySet().stream().filter(name -> TIMBER.matcher(name).matches()).count() >= 2 && others(MINESHAFT, blocks, found, near) <= 1;
    }

    /** Four shapes of timber by the water, and nothing that anybody would live with. */
    private static boolean wrecked(Map<String, Integer> blocks, List<Structures> found, Collection<Structures> near) {
        return blocks.getOrDefault("water", 0) >= 64 && blocks.keySet().stream().filter(name -> WRECKAGE.matcher(name).matches()).count() >= 4 && others(SHIPWRECK, blocks, found, near) == 0;
    }

    /** Three states of stone brick under water, and nothing else. The gravel that gives a ruin away may lie in a chunk that hasn't come. */
    private static boolean sunken(Map<String, Integer> blocks, List<Structures> found, Collection<Structures> near) {
        return blocks.getOrDefault("water", 0) >= 256 && blocks.keySet().stream().filter(name -> RUBBLE.matcher(name).matches()).count() >= 3 && others(OCEAN_RUIN, blocks, found, near) == 0;
    }

    /** Cloth on fence posts, and nothing that anybody would live with. */
    private static boolean tents(Map<String, Integer> blocks, List<Structures> found, Collection<Structures> near) {
        return blocks.entrySet().stream().filter(e -> e.getKey().endsWith("_wool")).mapToInt(Map.Entry::getValue).sum() >= 6 && blocks.keySet().stream().anyMatch(n -> n.endsWith("_fence") || n.endsWith("_log")) && others(CAMP, blocks, found, near) == 0;
    }

    /** Kinds of placed blocks that neither {@code s} nor anything else known to be here accounts for. */
    private static long others(Structures s, Map<String, Integer> blocks, List<Structures> found, Collection<Structures> near) {
        return blocks.keySet().stream().filter(name -> BlockTraits.of("minecraft:" + name).placed() >= 0.3f && !s.explains(name)
            && found.stream().noneMatch(f -> f.explains(name)) && near.stream().noneMatch(n -> n.explains(name))).count();
    }

    /** Everything that reaches into a chunk from the ones around it. */
    public interface Signs {
        /** What the chunk at an offset showed signs of, or null when it hasn't been looked at. */
        Collection<Structures> at(int dx, int dz);
    }

    static final int FURTHEST = 5;

    public static Set<Structures> around(Signs signs) {
        Set<Structures> near = EnumSet.noneOf(Structures.class);
        for (int dx = -FURTHEST; dx <= FURTHEST; dx++) {
            for (int dz = -FURTHEST; dz <= FURTHEST; dz++) {
                Collection<Structures> there = dx == 0 && dz == 0 ? null : signs.at(dx, dz);
                if (there != null) for (Structures s : there) if (Math.max(Math.abs(dx), Math.abs(dz)) <= s.reach) near.add(s);
            }
        }
        return near;
    }
}
