package unity.world.growth;

/**
 * Whether a chunk was made just now or was there before, going by what the server sends anyway. An estimate:
 * most chunks show neither, and those stay unknown.
 */
public final class Freshness {
    public enum State { NEW, OLD, UNKNOWN }

    /** Water and lava start running in a chunk the moment it's made. So many places at least, or it could be somebody's bucket. */
    static final int RUNNING = 3;
    /** Blocks of flowing water or lava a chunk came with. New land only has sources. */
    static final int SETTLED = 4;
    /** Seconds of growth that no chunk has from the start. */
    static final double GROWN = 300;

    /**
     * How a chunk's blocks are listed. The server keeps a list of the kinds of blocks in each layer. As land is made that
     * list begins with air, whatever ends up there; once a layer was saved and read again it begins with its first block.
     *
     * @param made  layers listed like land that was made since the server started and never left its memory
     * @param saved layers listed like land that came from disk
     */
    public record Listing(int made, int saved) {
        public static final Listing NONE = new Listing(0, 0);

        /** Where the layers agree. What reaches over from a chunk beside can make a layer of its own in an old one. */
        State says() {
            return saved > made * 3 ? State.OLD : made > saved * 3 ? State.NEW : State.UNKNOWN;
        }
    }

    private Freshness() {}

    /**
     * @param running how many blocks water or lava ran into right after the chunk came
     * @param settled how many blocks of flowing water or lava it came with
     * @param listing what the order of its blocks says
     * @param players whether something in it can only be a player's
     */
    public static State judge(int running, int settled, Listing listing, boolean players, Exposure exposure) {
        if (players || exposure.atLeast() >= GROWN || exposure.own() != 0 || exposure.since() != null) return State.OLD;
        // Nothing runs any more, and what's there took its time.
        if (settled >= SETTLED && running == 0) return State.OLD;
        State listed = listing.says();
        if (listed != State.UNKNOWN) return listed;
        // One that comes with some of it done and the rest still running was left halfway.
        return running >= RUNNING && settled == 0 ? State.NEW : State.UNKNOWN;
    }
}
