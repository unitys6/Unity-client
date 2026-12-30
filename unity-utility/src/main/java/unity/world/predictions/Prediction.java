package unity.world.predictions;

import java.util.List;

/**
 * A guess about where somebody is, lives or often comes. Never a sighting: it always says how sure it is,
 * what it rests on, how old that is, and how far off it could be.
 *
 * @param id         stays the same while it's about the same thing
 * @param subject    the player it's about, or null when nobody knows who
 * @param note       a few words for a label, such as "at least 54 min", or null
 * @param confidence 0 to 1: the chance that the place within {@code radius} is right
 * @param time       when the newest thing it rests on happened or was seen, in milliseconds
 * @param y          NaN when the height isn't known
 * @param radius     how far from the point they could be, in blocks
 */
public record Prediction(Kind kind, String id, String subject, String title, String note, String summary, double confidence, List<Basis> basis, long time, String dimension, double x, double y, double z, double radius) {
    public enum Kind {
        GONE("Players who left your view", "footprints", 0xFFF5B83D),
        STAYS("Where somebody stays", "house", 0xFF3DD68C),
        BASE("Likely bases", "box", 0xFFFF6FA5),
        BELOW("Somebody underground", "pickaxe", 0xFFFF9A3D),
        OFTEN("Where players keep coming back", "history", 0xFFB49CFF);

        public final String label, icon;
        public final int color;

        Kind(String label, String icon, int color) {
            this.label = label;
            this.icon = icon;
            this.color = color;
        }
    }

    /**
     * One thing a prediction rests on.
     *
     * @param share how much it says by itself, 0 to 1
     */
    public record Basis(String source, String detail, double share) {}

    public boolean heightKnown() {
        return !Double.isNaN(y);
    }

    /** "84% sure, within 40 m". */
    public String words() {
        return Math.round(confidence * 100) + "% sure, within " + unity.utils.Format.distance(radius);
    }

    /** How sure two independent hints at one place make it together. */
    static double both(double a, double b) {
        return 1 - (1 - a) * (1 - b);
    }
}
