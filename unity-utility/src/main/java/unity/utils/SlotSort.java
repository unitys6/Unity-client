package unity.utils;

import java.util.Arrays;
import java.util.Comparator;

/**
 * Works out how to sort slots with ordinary clicks, one move at a time and from nothing but what the slots hold now,
 * so it stays right when something changes in between. A move picks one slot up, puts it down on another, and puts
 * whatever is then in hand back where the first came from.
 */
public final class SlotSort {
    /**
     * @param kind  the same for what stacks together, in the order it's to be sorted; ignored when empty
     * @param count 0 for an empty slot
     */
    public record Pile(int kind, int count, int max) {
        public static final Pile EMPTY = new Pile(-1, 0, 64);

        boolean empty() {
            return count == 0;
        }

        private boolean partial() {
            return count > 0 && count < max;
        }
    }

    private static final Comparator<Pile> ORDER = Comparator.comparing(Pile::empty).thenComparingInt(Pile::kind).thenComparingInt(p -> -p.count);

    private SlotSort() {}

    /** The next move as {from, to}, or null when everything is in order. Half-full stacks are put together first. */
    public static int[] next(Pile[] slots) {
        for (int from = slots.length - 1; from > 0; from--) {
            if (!slots[from].partial()) continue;
            for (int to = 0; to < from; to++) if (slots[to].partial() && slots[to].kind == slots[from].kind) return new int[] {from, to};
        }
        Pile[] wanted = slots.clone();
        Arrays.sort(wanted, ORDER);
        for (int to = 0; to < slots.length; to++) {
            if (same(slots[to], wanted[to])) continue;
            int from = -1;
            for (int i = to + 1; i < slots.length; i++) {
                if (!same(slots[i], wanted[to]) || same(slots[i], wanted[i])) continue;
                if (from < 0) from = i;
                // Better still when both end up where they belong.
                if (same(slots[to], wanted[i])) {
                    from = i;
                    break;
                }
            }
            return from < 0 ? null : new int[] {from, to};
        }
        return null;
    }

    /** What a move leaves behind, as Minecraft's own clicks do it. */
    public static void apply(Pile[] slots, int[] move) {
        Pile hand = slots[move[0]], there = slots[move[1]];
        slots[move[0]] = Pile.EMPTY;
        if (!there.empty() && there.kind == hand.kind) {
            int moved = Math.min(hand.count, there.max - there.count);
            slots[move[1]] = new Pile(there.kind, there.count + moved, there.max);
            if (hand.count > moved) slots[move[0]] = new Pile(hand.kind, hand.count - moved, hand.max);
        } else {
            slots[move[1]] = hand;
            if (!there.empty()) slots[move[0]] = there;
        }
    }

    private static boolean same(Pile a, Pile b) {
        return a.empty() ? b.empty() : a.kind == b.kind && a.count == b.count;
    }
}
