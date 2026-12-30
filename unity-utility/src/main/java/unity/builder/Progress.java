package unity.builder;

import java.util.Arrays;
import java.util.BitSet;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What of a design stands. It's read from the world, never from what was clicked: a block counts once it's there and the
 * server has confirmed it. A large one is looked through little by little; what changes nearby is looked at right away.
 */
public final class Progress {
    /** Too far away to be known. */
    static final byte UNKNOWN = 0;
    /** Nothing to do there: air, or something nobody can place. */
    static final byte NOTHING = 1;
    static final byte MISSING = 2;
    /** It's there, but the server hasn't answered yet. */
    static final byte HELD = 3;
    static final byte DONE = 4;
    /** Another block is in its place. */
    static final byte WRONG = 5;
    /** It should be empty there, and isn't. */
    static final byte FILLED = 6;
    /** Tried too often, or there's no way to do it. */
    static final byte LEFT = 7;

    private static final Minecraft mc = Minecraft.getInstance();
    private final Site site;
    private final Waiting waiting;
    private final byte[] is;
    private final int[] count = new int[8];
    /** Blocks still missing: whole ones by layer, and small ones altogether. */
    private final int[] solids;
    /** What's in the way and could be taken out: which places, and how many by layer. */
    private final BitSet bars = new BitSet();
    private final int[] barred;
    private int small, cursor, all, yours;
    private boolean seen;

    Progress(Site site, Waiting waiting) {
        this.site = site;
        this.waiting = waiting;
        is = new byte[site.size()];
        solids = new int[site.high];
        barred = new int[site.high];
        count[UNKNOWN] = is.length;
        for (int i = 0; i < is.length; i++) {
            Piece p = site.piece(i);
            if (p.placed()) all++;
            else if (p.kind() == Piece.Kind.NEVER) yours++;
        }
    }

    /** Looks at one place again. */
    void look(int i) {
        byte before = is[i], now = read(i);
        if (before == LEFT && now == MISSING || before == now) return;
        set(i, now);
    }

    void look(BlockPos p) {
        int i = site.index(p);
        if (i >= 0) look(i);
    }

    private void set(int i, byte now) {
        tally(i, -1);
        is[i] = now;
        tally(i, 1);
        boolean bar = false;
        if (now == WRONG || now == FILLED) {
            BlockPos p = site.pos(i);
            bar = mc.level.getBlockState(p).getDestroySpeed(mc.level, p) >= 0;
        }
        if (bar == bars.get(i)) return;
        bars.set(i, bar);
        barred[site.layer(i)] += bar ? 1 : -1;
    }

    private void tally(int i, int by) {
        count[is[i]] += by;
        if (is[i] != MISSING) return;
        Piece.Kind kind = site.piece(i).kind();
        if (kind == Piece.Kind.SOLID) solids[site.layer(i)] += by;
        else if (kind == Piece.Kind.DECOR) small += by;
    }

    private byte read(int i) {
        Piece piece = site.piece(i);
        if (piece.kind() == Piece.Kind.NEVER || piece.kind() == Piece.Kind.ITSELF) return NOTHING;
        BlockPos p = site.pos(i);
        if (!mc.level.hasChunkAt(p)) return UNKNOWN;
        BlockState there = mc.level.getBlockState(p);
        if (piece.kind() == Piece.Kind.AIR) return there.canBeReplaced() ? NOTHING : FILLED;
        return switch (Match.of(there, piece.want())) {
            case SAME -> waiting.on(p) ? HELD : DONE;
            case FREE, PART -> waiting.on(p) ? HELD : MISSING;
            case OTHER -> WRONG;
        };
    }

    /** Looks through it for so long, and begins again at the end. */
    void sweep(long nanos) {
        long until = System.nanoTime() + nanos;
        for (int n = 0; n < is.length; n++) {
            look(cursor);
            if (++cursor == is.length) {
                cursor = 0;
                seen = true;
            }
            if ((n & 255) == 255 && System.nanoTime() > until) return;
        }
    }

    /** It can't be done, so it's no longer waited for. */
    void leave(int i) {
        if (is[i] == MISSING) set(i, LEFT);
    }

    /** Has another go at everything it had left. */
    void again() {
        for (int i = 0; i < is.length; i++) if (is[i] == LEFT) set(i, read(i));
    }

    /** Whether all of it has been looked at once. */
    public boolean seen() {
        return seen;
    }

    byte is(int i) {
        return is[i];
    }

    int count(byte what) {
        return count[what];
    }

    /** The lowest layer where a whole block is missing. */
    int lowest() {
        for (int y = 0; y < solids.length; y++) if (solids[y] > 0) return y;
        return solids.length;
    }

    /** Every place where something is in the way. */
    void eachBar(java.util.function.IntConsumer to) {
        bars.stream().forEach(to);
    }

    /** Whether something is in the way there that could be taken out. */
    boolean bars(int i) {
        return i >= 0 && bars.get(i);
    }

    /** The lowest layer where something is in the way. */
    int barred() {
        for (int y = 0; y < barred.length; y++) if (barred[y] > 0) return y;
        return barred.length;
    }

    /** Whether only the doors are left. */
    boolean onlyDoors() {
        return small == 0 && lowest() == solids.length;
    }

    // ------------------------------------------------------------ for showing

    /** Blocks there are to place. */
    public int all() {
        return all;
    }

    /** Blocks that stand and are confirmed. */
    public int done() {
        return count[DONE];
    }

    public int remaining() {
        return Math.max(0, all - done());
    }

    /** Blocks it couldn't place. */
    public int left() {
        return count[LEFT];
    }

    /** Places with another block in the way. */
    public int wrong() {
        return count[WRONG];
    }

    /** Water, fire and such things: nobody can place them with a block in the hand. */
    public int yours() {
        return yours;
    }

    public float part() {
        return all == 0 ? 1 : done() / (float) all;
    }

    /** Whether a place is finished, by its number. */
    public boolean finished(int i) {
        return is[i] == DONE;
    }

    /** Whether something still has to go there. */
    public boolean missing(int i) {
        return is[i] == MISSING || is[i] == HELD || is[i] == LEFT;
    }

    void forget() {
        Arrays.fill(count, 0);
        Arrays.fill(solids, 0);
        Arrays.fill(is, UNKNOWN);
        Arrays.fill(barred, 0);
        bars.clear();
        count[UNKNOWN] = is.length;
        small = cursor = 0;
        seen = false;
    }
}
