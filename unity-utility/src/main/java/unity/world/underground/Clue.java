package unity.world.underground;

import unity.gui.themes.Theme;

/**
 * Something the server sent that may come from a player nobody can see. A clue is where something happened,
 * never where a player is.
 *
 * @param time  when it was last noticed, in milliseconds
 * @param count how often it happened there in a row
 */
public record Clue(Kind kind, long time, String dimension, int x, int y, int z, float confidence, int count, String detail) {
    public enum Kind {
        /** Sent only while a player (or a zombie at a door) is mining. */
        BREAKING("Block being mined", "pickaxe", 0.95f, 10, true, 0xFFF2555A),
        BROKEN("Block broken", "pickaxe", 0.5f, 30, true, 0xFFF5803D),
        CHANGED("Block changed", "box", 0.35f, 30, true, 0xFFF5B83D),
        USED("Block used", "package", 0.6f, 20, true, 0xFFF5B83D),
        SOUND("Sound", "volume-2", 0.55f, 15, true, 0xFFB49CFF),
        ITEM("Loose object", "package", 0.45f, 10, false, 0xFF6EE7C8),
        LIGHT("Light without a source", "zap", 0.45f, 0, false, 0xFFFFE08A),
        HIDDEN("Block data without its block", "gem", 0.6f, 0, false, 0xFF45B6FF),
        TERRAIN("Shape of the terrain", "mountain", 0.4f, 0, false, 0xFF2589FF),
        AWAY("Changed since last visit", "history", 0.45f, 60 * 24 * 3, false, 0xFF8FB4FF);

        public final String label, icon;
        /** How much one such clue, seen for certain, says about somebody being or having been there. */
        public final float weight;
        /** Minutes until it counts half as much; 0 when it describes how things are and not an event. */
        public final int halfLife;
        /** Something that happens while a player is there, as opposed to what's left behind. */
        public final boolean live;
        public final int color;

        Kind(String label, String icon, float weight, int halfLife, boolean live, int color) {
            this.label = label;
            this.icon = icon;
            this.weight = weight;
            this.halfLife = halfLife;
            this.live = live;
            this.color = color;
        }

        public int faded(float by) {
            return Theme.fade(color, by);
        }
    }

    /** What it adds to the suspicion at a time, 0 to 1. */
    public double strength(long now) {
        double age = kind.halfLife == 0 ? 1 : Math.pow(0.5, Math.max(0, now - time) / 60_000.0 / kind.halfLife);
        return kind.weight * confidence * age * Math.min(1.3, 0.95 + count * 0.05);
    }

    Clue again(long now, float surer, String latest) {
        return new Clue(kind, now, dimension, x, y, z, Math.max(confidence, surer), count + 1, latest);
    }
}
