package unity.world.analysis;

/**
 * Where a changed block starts to say something about players: below the height servers hide, where nobody sees what's
 * going on. Above it, villagers, animals, other players passing by and nature change things all day.
 */
public final class Depth {
    /** Changes at this height and above don't count. Set by the Sus Chunk module. */
    public static volatile int line = 0;

    private Depth() {}

    /** @param minY the bottom of the world: one without negative heights, like the Nether, has no such line */
    public static boolean counts(int y, int minY) {
        return minY >= 0 || y < line;
    }
}
