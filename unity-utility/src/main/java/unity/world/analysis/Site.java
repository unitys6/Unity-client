package unity.world.analysis;

import java.util.List;

/**
 * A place where somebody seems to have been at work: one chunk, or several close together.
 *
 * @param tags       what was found there, a word or two each, most telling first
 * @param score      0 to 100
 * @param x          the spot that says the most, for a label
 * @param box        world bounds, both ends included
 * @param time       when it was last looked at, in milliseconds
 * @param why        one or two plain sentences
 */
public record Site(Kind kind, String title, List<String> tags, int score, int x, int y, int z, int[] box, int chunks, long time, String why) {
    public enum Kind {
        BASE("Base", 0xFFFF6FA5), CAVE("Dug cave", 0xFFFF9A3D), AREA("Suspicious area", 0xFFF5B83D), CHANGED("Changed place", 0xFF8FB4FF);

        public final String label;
        public final int color;

        Kind(String label, int color) {
            this.label = label;
            this.color = color;
        }
    }

    /** The same place on the next look, though it may have grown a little. */
    public String id() {
        return (x >> 5) + "/" + (z >> 5);
    }
}
