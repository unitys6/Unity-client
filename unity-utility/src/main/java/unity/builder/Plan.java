package unity.builder;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What may be done now: from the ground up, whole blocks before what hangs on them, and the doors last so that there's
 * a way in and out all the time. It also remembers what went wrong, so the same thing isn't tried over and over.
 */
final class Plan {
    /** So many layers are worked on at once: as high as a wall goes that you build from where you stand. */
    private static final int LAYERS = 2;
    /** So often a place may go wrong. After each time it's left alone a little longer. */
    private static final int TRIES = 5, REST = 30;

    /** Reasons to have been at a place, besides placing from there: 0, or placing from so many helpers up. */
    static final int TIDYING = -1, DIGGING = -2;

    private record Failed(int times, int until) {}

    private final Site site;
    private final Progress progress;
    private final Map<Integer, Failed> failed = new HashMap<>();
    /** Places to stand from which nothing came of it, since something was last placed. */
    private final Set<Long> stale = new HashSet<>();
    /** Only to be closed from outside: it was opened to get out. */
    final Set<BlockPos> outside = new HashSet<>();
    /** The order no longer counts, because nothing else is left to do. */
    boolean anyOrder;
    /** What's in the way is taken out first, so nothing goes far above it before that. */
    boolean clears;
    /** What couldn't be begun for lack of blocks, since this was last emptied. */
    final Set<Item> lacking = new HashSet<>();
    /** What you carry of each, asked once a tick. */
    private final Map<Item, Integer> carried = new HashMap<>();
    private int clock;

    Plan(Site site, Progress progress) {
        this.site = site;
        this.progress = progress;
    }

    void tick() {
        clock++;
        carried.clear();
    }

    int carried(Item item) {
        return carried.computeIfAbsent(item, Satchel::count);
    }

    /** Whether a place is next in order, whether or not you've got what it takes. */
    boolean next(int i) {
        if (progress.is(i) != Progress.MISSING) return false;
        if (clears && !anyOrder && buries(i)) return false;
        return switch (site.piece(i).kind()) {
            // It can only be placed once what it hangs on is there.
            case DECOR -> true;
            case DOOR -> anyOrder || progress.onlyDoors();
            case SOLID -> anyOrder || site.layer(i) <= lowest() + LAYERS && !covers(i);
            default -> false;
        };
    }

    /** Whether something below it has to come out first. With a chest or half a bed on top, nobody gets there any more. */
    private boolean buries(int i) {
        int layer = site.wide * site.deep;
        if (progress.bars(i - layer)) return true;
        BlockState want = site.piece(i).want();
        if (!(want.getBlock() instanceof BedBlock)) return false;
        int other = site.index(site.pos(i).relative(BedBlock.getConnectedDirection(want)));
        return other >= 0 && progress.bars(other - layer);
    }

    /** The lowest layer that isn't finished yet. */
    private int lowest() {
        return clears ? Math.min(progress.lowest(), progress.barred()) : progress.lowest();
    }

    /** Whether something is still missing below it that couldn't be reached any more afterwards. */
    private boolean covers(int i) {
        int layer = site.wide * site.deep, below = i - layer;
        if (below < 0) return false;
        int x = i % site.wide, z = i / site.wide % site.deep;
        return solid(below) || x > 0 && solid(below - 1) || x < site.wide - 1 && solid(below + 1) || z > 0 && solid(below - site.wide) || z < site.deep - 1 && solid(below + site.wide);
    }

    private boolean solid(int i) {
        return progress.is(i) == Progress.MISSING && site.piece(i).kind() == Piece.Kind.SOLID;
    }

    /** Whether it can be tried now, with what you carry. */
    boolean open(int i) {
        if (!next(i)) return false;
        Failed f = failed.get(i);
        if (f != null && clock < f.until) return false;
        Item item = site.piece(i).item();
        if (carried(item) > 0) return true;
        lacking.add(item);
        return false;
    }

    /** Whether something is only waiting for its next try. */
    boolean resting() {
        for (var e : failed.entrySet()) if (clock < e.getValue().until && progress.is(e.getKey()) == Progress.MISSING) return true;
        return false;
    }

    /** @return whether it's been tried often enough now */
    boolean fail(int i) {
        Failed f = failed.get(i);
        int times = f == null ? 1 : f.times + 1;
        failed.put(i, new Failed(times, clock + REST * times));
        if (times < TRIES) return false;
        progress.leave(i);
        failed.remove(i);
        return true;
    }

    void placed(int i) {
        failed.remove(i);
        stale.clear();
    }

    void forget() {
        failed.clear();
        stale.clear();
        outside.clear();
        lacking.clear();
        anyOrder = false;
    }

    private static long key(BlockPos cell, int lift) {
        return cell.asLong() * 31 + lift;
    }

    void stale(BlockPos cell, int lift) {
        stale.add(key(cell, lift));
    }

    boolean isStale(BlockPos cell, int lift) {
        return stale.contains(key(cell, lift));
    }

    /** The items it will need next, the nearest layers first. */
    java.util.List<Item> soon(int most) {
        java.util.List<Item> out = new java.util.ArrayList<>();
        int layer = site.wide * site.deep, from = Math.min(progress.lowest(), site.high - 1) * layer;
        for (int i = Math.max(0, from), looked = 0; i < site.size() && out.size() < most && looked < 60000; i++, looked++) {
            if (progress.is(i) != Progress.MISSING) continue;
            Item item = site.piece(i).item();
            if (!out.contains(item) && carried(item) > 0) out.add(item);
        }
        return out;
    }
}
