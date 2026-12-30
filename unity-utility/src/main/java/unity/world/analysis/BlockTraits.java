package unity.world.analysis;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a block id says about where the block came from. World generation places a known set of blocks;
 * the rest were placed by somebody or came with a structure. Kept deliberately cautious: a block that
 * generation sometimes makes gets a low {@code placed} value.
 */
public final class BlockTraits {
    public enum Space { OPEN, FLUID, SOLID }

    /**
     * @param space  whether you could stand in it
     * @param ore    the ore's name ("diamond"), or null
     * @param placed how strongly one such block suggests a player, 0 to 1
     * @param host   rock and soil that make up the ground
     */
    public record Traits(Space space, String ore, float placed, boolean host) {}

    private static final Map<String, Traits> CACHE = new ConcurrentHashMap<>();

    private static final Set<String> HOST = Set.of("stone", "granite", "diorite", "andesite", "deepslate", "tuff", "calcite", "dirt", "grass_block",
        "coarse_dirt", "podzol", "mycelium", "rooted_dirt", "mud", "clay", "sand", "red_sand", "sandstone", "red_sandstone", "gravel", "bedrock", "terracotta",
        "white_terracotta", "orange_terracotta", "yellow_terracotta", "brown_terracotta", "red_terracotta", "light_gray_terracotta", "netherrack", "basalt",
        "blackstone", "soul_sand", "soul_soil", "end_stone", "snow_block", "dripstone_block", "smooth_basalt", "moss_block", "magma_block");
    /** Solid things generation makes that aren't ground. */
    private static final Set<String> NATURAL_SOLID = Set.of("ice", "packed_ice", "blue_ice", "powder_snow", "nether_wart_block", "warped_wart_block", "crimson_nylium", "warped_nylium",
        "shroomlight", "glowstone", "chorus_plant", "chorus_flower", "sculk", "sculk_catalyst", "sculk_sensor", "sculk_shrieker", "amethyst_block", "budding_amethyst",
        "brown_mushroom_block", "red_mushroom_block", "mushroom_stem", "bee_nest", "pumpkin", "melon", "cactus", "suspicious_sand", "suspicious_gravel",
        "pale_moss_block", "muddy_mangrove_roots", "mangrove_roots", "creaking_heart", "gilded_blackstone", "frosted_ice", "spawner", "bamboo", "sponge", "wet_sponge",
        "bone_block", "vault", "trial_spawner", "reinforced_deepslate", "end_portal_frame", "end_portal", "end_gateway", "cherry_leaves", "crimson_stem", "warped_stem", "azalea", "flowering_azalea", "sniffer_egg", "turtle_egg", "sea_pickle");
    private static final Set<String> OPEN = Set.of("air", "cave_air", "void_air", "torch", "wall_torch", "soul_torch", "soul_wall_torch", "redstone_torch",
        "redstone_wall_torch", "copper_torch", "copper_wall_torch", "rail", "powered_rail", "detector_rail", "activator_rail", "cobweb", "vine", "glow_lichen",
        "ladder", "tripwire", "tripwire_hook", "redstone_wire", "snow", "fire", "soul_fire", "lever", "scaffolding", "light", "structure_void", "string", "resin_clump");
    /** Never made by generation, or so rarely that it doesn't matter. */
    private static final Set<String> CERTAIN = Set.of("beacon", "conduit", "enchanting_table", "ender_chest", "hopper", "observer", "comparator", "redstone_lamp",
        "scaffolding", "slime_block", "honey_block", "crafter", "netherite_block", "diamond_block", "emerald_block", "lodestone", "dropper",
        "note_block", "jukebox", "daylight_detector", "target", "dried_kelp_block", "nether_portal", "chipped_anvil", "damaged_anvil", "anvil", "beehive",
        "honeycomb_block", "lightning_rod", "armor_stand", "tinted_glass", "bookshelf", "chiseled_bookshelf", "iron_block", "redstone_block", "coal_block", "end_rod");
    private static final Set<String> LAMPS = Set.of("torch", "wall_torch", "soul_torch", "soul_wall_torch", "copper_torch", "copper_wall_torch", "redstone_torch", "redstone_wall_torch",
        "lantern", "soul_lantern", "campfire", "soul_campfire", "jack_o_lantern", "redstone_lamp", "sea_lantern", "end_rod", "beacon", "conduit");
    /** Player blocks that villages, mineshafts and the like also bring. */
    private static final Set<String> COMMON = Set.of("crafting_table", "furnace", "blast_furnace", "smoker", "chest", "trapped_chest", "barrel", "torch", "wall_torch",
        "soul_torch", "soul_wall_torch", "ladder", "rail", "powered_rail", "detector_rail", "activator_rail", "redstone_wire", "repeater", "piston", "sticky_piston",
        "dispenser", "lever", "tnt", "farmland", "dirt_path", "glass", "glass_pane", "bricks", "smooth_stone", "stone_bricks", "polished_andesite", "polished_diorite",
        "polished_granite", "iron_bars", "iron_chain", "chain", "lantern", "soul_lantern", "campfire", "composter", "lectern", "loom", "grindstone", "stonecutter", "cartography_table",
        "smithing_table", "fletching_table", "brewing_stand", "cauldron", "water_cauldron", "hay_block", "gold_block", "copper_block", "lapis_block", "redstone_torch",
        "redstone_wall_torch", "flower_pot", "white_wool", "decorated_pot", "bell",
        // People fight with these and leave them wherever they stood.
        "respawn_anchor");

    private BlockTraits() {}

    public static Traits of(String id) {
        return CACHE.computeIfAbsent(id, BlockTraits::derive);
    }

    private static Traits derive(String id) {
        String n = id.substring(id.indexOf(':') + 1);
        if (n.equals("water") || n.equals("lava") || n.equals("bubble_column") || n.equals("kelp") || n.equals("kelp_plant") || n.contains("seagrass")) return new Traits(Space.FLUID, null, 0, false);
        Space space = OPEN.contains(n) || plant(n) || attached(n) ? Space.OPEN : Space.SOLID;
        String ore = ore(n);
        if (ore != null) return new Traits(Space.SOLID, ore, 0, true);
        if (HOST.contains(n) || n.startsWith("infested_")) return new Traits(Space.SOLID, null, 0, true);
        return new Traits(space, null, placed(n, space), false);
    }

    /** Blocks that mark a base: nobody carries these around for nothing. */
    public static boolean base(String n) {
        return CERTAIN.contains(n) && !n.equals("nether_portal") && !n.equals("scaffolding") || n.endsWith("shulker_box");
    }

    /** The same as {@link Traits#placed} for something that was listed under the name of its block entity. */
    public static float listed(String type) {
        // A piston on the move is listed like this by any machine, and wild bees live in the same thing as kept ones.
        if (type.equals("piston") || type.equals("beehive") || type.startsWith("end_") || type.startsWith("sculk_") || Set.of("mob_spawner", "trial_spawner", "vault", "brushable_block", "decorated_pot", "creaking_heart").contains(type)) return 0;
        return of("minecraft:" + type).placed();
    }

    /** Whether things are kept in it. A few of them can be anything's, a dozen are somebody's. */
    public static boolean container(String n) {
        return n.endsWith("chest") || n.equals("barrel") || n.endsWith("shulker_box") || n.equals("hopper") || n.endsWith("furnace") || n.equals("smoker");
    }

    /** Light sources that somebody has to bring. Lava, lichen, fire and the like are left out, and so is what only some structure has. */
    public static boolean lamp(String n) {
        return LAMPS.contains(n) || n.endsWith("copper_lantern") || n.endsWith("copper_bulb") || n.endsWith("froglight") || n.endsWith("candle");
    }

    private static String ore(String n) {
        if (n.equals("ancient_debris")) return "ancient debris";
        if (!n.endsWith("_ore")) return null;
        String name = n.substring(0, n.length() - 4);
        if (name.startsWith("deepslate_")) name = name.substring(10);
        return name.startsWith("nether_") ? "nether " + name.substring(7) : name;
    }

    private static boolean plant(String n) {
        return n.endsWith("_sapling") || n.endsWith("_flower") || n.endsWith("_tulip") || n.endsWith("grass") || n.endsWith("fern") || n.endsWith("bush") || n.endsWith("_roots") && !n.contains("mangrove")
            || n.endsWith("_vines") || n.endsWith("_vines_plant") || n.endsWith("_petals") || n.endsWith("_mushroom") || n.endsWith("_fungus") || n.endsWith("_coral") || n.endsWith("_coral_fan")
            || n.endsWith("_wall_fan") || n.endsWith("_bud") || n.endsWith("_cluster") || n.endsWith("dripleaf") || n.endsWith("dripleaf_stem") || n.endsWith("moss_carpet") || n.endsWith("_moss")
            || n.endsWith("eyeblossom") || n.endsWith("_dry_grass") || n.endsWith("_litter") || n.endsWith("wildflowers")
            || Set.of("dandelion", "poppy", "blue_orchid", "allium", "azure_bluet", "oxeye_daisy", "cornflower", "lily_of_the_valley", "sunflower", "lilac", "peony",
                "sugar_cane", "lily_pad", "spore_blossom", "hanging_roots", "nether_sprouts", "wither_rose", "pointed_dripstone", "sculk_vein", "torchflower",
                "bamboo_sapling", "cave_vines", "sweet_berry_bush", "wheat", "carrots", "potatoes", "beetroots", "pumpkin_stem", "melon_stem", "nether_wart", "cocoa").contains(n);
    }

    private static boolean attached(String n) {
        return n.endsWith("_button") || n.endsWith("_sign") || n.endsWith("_pressure_plate") || n.endsWith("_carpet") || n.endsWith("_banner") || n.endsWith("candle") || n.endsWith("_door");
    }

    private static float placed(String n, Space space) {
        if (CERTAIN.contains(n) || n.endsWith("shulker_box") || n.endsWith("concrete") || n.endsWith("concrete_powder") || n.endsWith("stained_glass") || n.endsWith("stained_glass_pane")
            || n.startsWith("smooth_quartz") || n.startsWith("quartz_") && !n.endsWith("_ore")) return 1;
        if (n.endsWith("wheat") || n.equals("carrots") || n.equals("potatoes") || n.equals("beetroots")) return 0.4f;
        if (COMMON.contains(n)) return 0.35f;
        if (NATURAL_SOLID.contains(n) || n.endsWith("_leaves") || n.startsWith("raw_") || n.contains("coral") || n.contains("copper") && n.contains("ore")) return 0;
        if (n.endsWith("_log") || n.endsWith("_wood") || n.endsWith("_hyphae")) return n.startsWith("stripped_") ? 0.45f : 0;
        if (space == Space.OPEN && (OPEN.contains(n) || plant(n))) return 0;
        // Water meeting lava makes these too.
        if (n.equals("cobblestone") || n.equals("obsidian") || n.equals("crying_obsidian") || n.equals("cobbled_deepslate")) return 0.08f;
        // Planks, stairs, slabs, bricks, wool, beds, doors...: built by somebody, or by a structure.
        return 0.35f;
    }
}
