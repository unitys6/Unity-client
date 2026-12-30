package unity.craft;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** The places somebody can walk to without digging or building: a step up, and drops that don't hurt. */
public final class Afoot {
    private static final int DROP = 3;

    private Afoot() {}

    /**
     * Nearest first, by the way there and not as the crow flies.
     *
     * @param open whether nothing is in the way in a cell
     * @param floor whether one can stand on a block
     * @param most this many at most
     */
    public static List<BlockPos> from(BlockPos start, Predicate<BlockPos> within, Predicate<BlockPos> open, Predicate<BlockPos> floor, int most) {
        List<BlockPos> out = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> next = new ArrayDeque<>();
        next.add(start.immutable());
        seen.add(start.immutable());
        while (!next.isEmpty() && out.size() < most) {
            BlockPos at = next.poll();
            out.add(at);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos to = at.relative(side);
                if (!open.test(to.above())) continue;
                if (!open.test(to)) {
                    // Up a step, with room to jump.
                    if (!floor.test(to) || !open.test(at.above(2)) || !open.test(to.above(2))) continue;
                    to = to.above();
                } else {
                    int fell = 0;
                    while (fell <= DROP && open.test(to.below())) {
                        to = to.below();
                        fell++;
                    }
                    if (fell > DROP || !floor.test(to.below())) continue;
                }
                if (within.test(to) && seen.add(to)) next.add(to);
            }
        }
        return out;
    }
}
