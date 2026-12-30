package unity.builder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;
import java.util.function.ToIntFunction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** What a design takes, what of it is built, and what you carry. */
public final class Bill {
    /** @param need for all of it, @param left for what isn't built yet, @param have what you carry */
    public record Line(Item item, int need, int left, int have) {
        public int missing() {
            return Math.max(0, left - have);
        }

        public String name() {
            return new ItemStack(item).getHoverName().getString();
        }
    }

    private Bill() {}

    /** @param done whether a place is finished, by its number in the site */
    public static List<Line> of(Site site, IntPredicate done, ToIntFunction<Item> carried) {
        Map<Item, int[]> sums = new IdentityHashMap<>();
        for (int i = 0; i < site.size(); i++) {
            Piece p = site.piece(i);
            if (!p.placed()) continue;
            int[] n = sums.computeIfAbsent(p.item(), k -> new int[2]);
            n[0] += p.amount();
            if (!done.test(i)) n[1] += p.amount();
        }
        List<Line> out = new ArrayList<>();
        sums.forEach((item, n) -> out.add(new Line(item, n[0], n[1], carried.applyAsInt(item))));
        // What's missing first, then what there's most of.
        out.sort(Comparator.comparing((Line l) -> l.missing() == 0).thenComparingInt(l -> -l.need).thenComparing(l -> l.item.toString()));
        return out;
    }
}
