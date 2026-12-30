package unity.world.sound;

import java.util.regex.Pattern;

/** What makes a sound, going by its name and the kind of source the server gives it. */
public enum SoundKind {
    PLAYER("Players", 0xFFFF5C7A),
    BUILD("Building", 0xFFF5B83D),
    USE("Chests and doors", 0xFF55DCF5),
    MACHINE("Machines", 0xFF8FB4FF),
    MOB("Mobs", 0xFF6FD49A),
    WORLD("Everything else", 0xFF9AA8BF);

    /** Thrown, shot or put up by hand, though the server files most of them under mobs or surroundings. */
    private static final Pattern HAND = Pattern.compile("entity\\.(player|ender_pearl|firework_rocket|fishing_bobber|experience_bottle|splash_potion|lingering_potion|tnt|item_frame|glow_item_frame|armor_stand|painting|leash_knot|lead|boat|minecart|end_crystal|ender_eye|snowball|egg)\\..*");
    private static final Pattern MACHINES = Pattern.compile("block\\.(piston|dispenser|crafter|note_block|beacon|conduit|comparator|redstone_torch|bell|furnace|blastfurnace|smoker|copper_bulb|dried_ghast|creaking_heart)\\..*");
    private static final Pattern USED = Pattern.compile("block\\.([a-z_]*(chest|barrel|shulker_box|door|trapdoor|gate|button|lever|pressure_plate|shelf|bookshelf|cauldron|candle|sign|cake|campfire)|anvil|smithing_table|grindstone|enchantment_table|respawn_anchor|cartography_table|stonecutter|loom|brewing_stand|composter|lectern|tripwire|end_portal_frame|end_portal|decorated_pot|jukebox|lodestone|iron_golem_statue|copper_golem_statue)\\..*");

    public final String label;
    public final int color;

    SoundKind(String label, int color) {
        this.label = label;
        this.color = color;
    }

    /**
     * @param id     without "minecraft:", such as block.chest.open
     * @param source as the server names it: player, block, hostile, neutral, record, weather, ambient, voice, ui, master or music
     */
    public static SoundKind of(String id, String source) {
        if (source.equals("weather")) return WORLD;
        String act = id.substring(id.lastIndexOf('.') + 1);
        if (id.startsWith("block.")) {
            // Machines and stations have sounds like these for being placed too.
            if (act.equals("break") || act.equals("place") || act.equals("hit") || act.equals("place_in_water")) return BUILD;
            if (act.equals("step") || act.equals("fall")) return source.equals("player") ? PLAYER : source.equals("block") ? WORLD : MOB;
            if (MACHINES.matcher(id).matches()) return MACHINE;
            if (USED.matcher(id).matches()) return USE;
            return source.equals("player") ? PLAYER : source.equals("hostile") || source.equals("neutral") ? MOB : WORLD;
        }
        if (id.contains("explode")) return BUILD;
        if (source.equals("player") || HAND.matcher(id).matches()) return PLAYER;
        if (source.equals("hostile") || id.startsWith("entity.") && !id.startsWith("entity.lightning_bolt.")) return MOB;
        if (id.startsWith("item.")) return PLAYER;
        return id.startsWith("ui.") || source.equals("record") || id.startsWith("music_disc.") ? USE : WORLD;
    }
}
