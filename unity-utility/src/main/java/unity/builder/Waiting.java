package unity.builder;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import unity.mixin.PredictedBlocksAccessor;
import unity.mixin.PredictionsAccessor;

/**
 * Clicks the server hasn't answered yet. Minecraft shows a block at once and takes it back if the server says no; until
 * then nobody can know, so nothing here counts as placed before the answer.
 */
final class Waiting {
    /** So long without any answer means the connection hangs. */
    private static final int HANGS = 60, MOST = 6;
    private static final Minecraft mc = Minecraft.getInstance();

    /** @param before what was there */
    private record Click(Shot shot, BlockState before, int[] age) {}

    /** What came of a click. */
    record Answer(Shot shot, boolean placed) {}

    private final Map<BlockPos, Click> clicks = new LinkedHashMap<>();
    /** How long answers take at the moment, in ticks. */
    private float delay = 1;

    void add(Shot shot) {
        clicks.put(shot.at(), new Click(shot, mc.level.getBlockState(shot.at()), new int[1]));
    }

    /** Whether Minecraft itself is still waiting for an answer about a place. */
    static boolean predicted(BlockPos p) {
        return ((PredictedBlocksAccessor) ((PredictionsAccessor) mc.level).unity$predictions()).unity$waiting().containsKey(p.asLong());
    }

    /** Whether a place isn't settled: just clicked, or not answered. */
    boolean on(BlockPos p) {
        return clicks.containsKey(p) || predicted(p);
    }

    /** What has been answered since the last tick. */
    List<Answer> tick() {
        if (clicks.isEmpty()) return List.of();
        List<Answer> out = new ArrayList<>();
        for (Iterator<Click> i = clicks.values().iterator(); i.hasNext();) {
            Click c = i.next();
            // The press is handled on Minecraft's next tick, so there's nothing to see before that.
            if (++c.age[0] < 2 || predicted(c.shot.at())) continue;
            i.remove();
            boolean placed = Match.helps(c.before, mc.level.getBlockState(c.shot.at()), c.shot.piece().want());
            if (placed) delay += (c.age[0] - 1 - delay) * 0.2f;
            out.add(new Answer(c.shot, placed));
        }
        return out;
    }

    /** Whether to hold back: too much is open already, or no answer has come for a while. */
    boolean full() {
        if (clicks.size() >= MOST) return true;
        for (Click c : clicks.values()) if (c.age[0] > Math.max(20, delay * 3)) return true;
        return false;
    }

    boolean hangs() {
        for (Click c : clicks.values()) if (c.age[0] > HANGS) return true;
        return false;
    }

    boolean none() {
        return clicks.isEmpty();
    }

    int delayMillis() {
        return Math.round(delay * 50);
    }

    void clear() {
        clicks.clear();
    }
}
