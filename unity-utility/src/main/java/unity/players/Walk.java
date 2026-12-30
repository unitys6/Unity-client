package unity.players;

/**
 * Where somebody has got to since they left your view. People keep their heading for a while and then
 * forget it, so the best guess moves on more and more slowly, and what's possible spreads around it.
 *
 * @param ahead  blocks in the direction they were going
 * @param radius blocks around that point that hold them four times out of five, if they kept going as they do
 */
public record Walk(double ahead, double radius) {
    /** Seconds after which a heading says little: on foot, and when flying or in a boat. */
    private static final double FOOT = 20, FAST = 75;
    /** Even somebody standing still moves about. */
    private static final double SLOWEST = 1.2;

    /** @param pace blocks a second over the ground when last seen */
    public static Walk after(double seconds, double pace) {
        double keeps = pace > 12 ? FAST : FOOT, v = Math.max(SLOWEST, pace), faded = keeps * (1 - Math.exp(-seconds / keeps));
        double ahead = pace < 0.5 ? 0 : v * faded;
        double spread = 2 * v * v * keeps * (seconds - faded) - ahead * ahead;
        return new Walk(ahead, 4 + 1.27 * Math.sqrt(Math.max(0, spread)));
    }
}
