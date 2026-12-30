package unity.world.bases;

import java.util.Set;
import unity.world.analysis.BlockTraits;

/** What a block is there for in somebody's base. */
public enum BaseKind {
    STORAGE("Storage", true, 0xFFF5B83D),
    MACHINES("Machines", true, 0xFF8FB4FF),
    STATIONS("Work blocks", true, 0xFF6EE7C8),
    BEDS("Beds and portals", true, 0xFFFF6FA5),
    VALUABLES("Beacons and ore blocks", true, 0xFF55DCF5),
    REDSTONE("Redstone", false, 0xFFF2555A),
    FARMS("Farmland", false, 0xFF3DD68C),
    LAMPS("Lamps", false, 0xFFFFE08A),
    BUILT("Building blocks", false, 0xFFB49CFF);

    private static final Set<String> MACHINE = Set.of("furnace", "blast_furnace", "smoker", "dispenser", "dropper", "crafter", "brewing_stand", "composter", "beehive", "spawner");
    private static final Set<String> STATION = Set.of("crafting_table", "enchanting_table", "anvil", "chipped_anvil", "damaged_anvil", "grindstone", "smithing_table", "stonecutter", "loom",
        "cartography_table", "fletching_table", "lectern", "jukebox", "bookshelf", "chiseled_bookshelf");
    private static final Set<String> VALUABLE = Set.of("beacon", "conduit", "netherite_block", "diamond_block", "emerald_block", "gold_block", "iron_block", "lapis_block", "coal_block");
    private static final Set<String> CIRCUIT = Set.of("piston", "sticky_piston", "observer", "repeater", "comparator", "redstone_lamp", "redstone_block", "redstone_torch", "redstone_wall_torch", "redstone_wire",
        "lever", "target", "daylight_detector", "note_block", "slime_block", "honey_block", "tnt", "lightning_rod", "tripwire_hook", "calibrated_sculk_sensor");
    private static final Set<String> FIELD = Set.of("farmland", "hay_block", "wheat", "carrots", "potatoes", "beetroots", "melon_stem", "pumpkin_stem", "attached_melon_stem", "attached_pumpkin_stem");

    public final String label;
    /** Whether a few of them make a place somebody's. The others only belong to one that's known by something else. */
    public final boolean tells;
    public final int color;

    BaseKind(String label, boolean tells, int color) {
        this.label = label;
        this.tells = tells;
        this.color = color;
    }

    /** @param name a block's id without its namespace @return null for what isn't part of a base */
    public static BaseKind of(String name) {
        if (name.endsWith("chest") || name.equals("barrel") || name.equals("hopper") || name.endsWith("shulker_box") || name.endsWith("_shelf")) return STORAGE;
        if (MACHINE.contains(name) || name.equals("cauldron") || name.endsWith("_cauldron")) return MACHINES;
        if (STATION.contains(name)) return STATIONS;
        if (name.endsWith("_bed") || name.equals("respawn_anchor") || name.equals("lodestone") || name.equals("nether_portal")) return BEDS;
        if (VALUABLE.contains(name)) return VALUABLES;
        if (CIRCUIT.contains(name) || name.equals("rail") || name.endsWith("_rail")) return REDSTONE;
        if (FIELD.contains(name)) return FARMS;
        if (BlockTraits.lamp(name)) return LAMPS;
        return BlockTraits.of("minecraft:" + name).placed() >= 0.3f ? BUILT : null;
    }

    /** The same for something that was only listed, under the name of its block entity. */
    public static BaseKind listed(String type) {
        return switch (type) {
            case "bed" -> BEDS;
            case "mob_spawner" -> MACHINES;
            case "chest", "trapped_chest", "ender_chest", "barrel", "hopper", "shulker_box", "shelf", "furnace", "blast_furnace", "smoker", "dispenser", "dropper", "crafter", "brewing_stand",
                "enchanting_table", "lectern", "jukebox", "chiseled_bookshelf", "beacon", "conduit", "comparator", "daylight_detector" -> of(type);
            default -> null;
        };
    }

    /** Whether one block says that somebody lives here. People leave portals and respawn anchors wherever they went. */
    static boolean tells(BaseKind kind, String name) {
        return kind.tells && !name.equals("nether_portal") && !name.equals("respawn_anchor");
    }
}
