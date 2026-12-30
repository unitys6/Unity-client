package unity.world.sound;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import unity.utils.Format;

/** Says what a sound was in a few words. */
public final class SoundNames {
    private static final Pattern BLOCK = Pattern.compile("block\\.([a-z_0-9]+)\\.(break|place|place_in_water|step|fall|hit)");

    private SoundNames() {}

    /**
     * @param subtitle Minecraft's own words for it, or null. Those for blocks don't say which block it was
     * @param block    the block's name if the server said it, or null: many blocks share their sounds
     */
    public static String of(String id, String subtitle, String block) {
        Matcher m = BLOCK.matcher(id);
        if (m.matches()) {
            String what = block == null ? Format.block(m.group(1)) : block, on = what.toLowerCase(java.util.Locale.ROOT);
            return switch (m.group(2)) {
                case "break" -> what + " broken";
                case "step" -> "Steps on " + on;
                case "fall" -> "Landed on " + on;
                case "hit" -> "Hitting " + on;
                default -> what + " placed";
            };
        }
        if (subtitle != null && !subtitle.isBlank() && !subtitle.startsWith("subtitles.")) return subtitle;
        // block.chest.open: "Chest open"
        String rest = id.substring(id.indexOf('.') + 1).replace('.', ' ');
        return Format.block(rest);
    }
}
