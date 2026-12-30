package unity.world.analysis;

/**
 * One reason a chunk stands out.
 *
 * @param weight     how much it says about player activity, 0 (nothing: context only) to 1
 * @param confidence how sure the detector is of what it saw, 0 to 1
 * @param box        world bounds {x0, y0, z0, x1, y1, z1}, both ends included, or null
 */
public record Evidence(Kind kind, String title, String detail, float weight, float confidence, int[] box) {
    public enum Kind {
        PLACED_BLOCKS("Placed blocks"), TUNNEL("Tunnel"), STAIRS("Staircase"), SHAFT("Shaft"), ROOM("Dug-out room"), PATTERN("Repeating pattern"),
        FLATTENED("Flattened ground"), SURFACE_CUT("Straight cut"), HISTORY("Changed since last visit"), ACTIVITY("Live activity"),
        GROWTH("Kept loaded"), TENDED("Tended plants"), SEED("Not from the seed"), TERRAIN("Unusual terrain"), STRUCTURE("Generated structure"), OBFUSCATED("Hidden ores"), REGION("Modified area"), FILLED("Filled-in hole"), TURNED("Deepslate on its side"), FOREIGN("Rock from elsewhere");

        public final String label;

        Kind(String label) {
            this.label = label;
        }
    }

    float strength() {
        return weight * confidence;
    }
}
