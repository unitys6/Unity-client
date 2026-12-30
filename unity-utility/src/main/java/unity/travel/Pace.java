package unity.travel;

/** How readily an autopilot spends rockets. */
public enum Pace {
    /** Keeps going as fast as rockets push. */
    FAST(1.45),
    NORMAL(1.05),
    /** Glides until it's slow. */
    SAVE_ROCKETS(0.75),
    /** Dives for speed and climbs with it, over and over, as an elytra can without any. */
    NO_ROCKETS(0);

    /** Blocks a tick below which it uses another one. */
    final double least;

    Pace(double least) {
        this.least = least;
    }
}
