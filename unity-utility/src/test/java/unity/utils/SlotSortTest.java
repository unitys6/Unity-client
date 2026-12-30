package unity.utils;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import unity.utils.SlotSort.Pile;

class SlotSortTest {
    private static Map<Integer, Integer> totals(Pile[] slots) {
        Map<Integer, Integer> out = new TreeMap<>();
        for (Pile p : slots) if (p.count() > 0) out.merge(p.kind(), p.count(), Integer::sum);
        return out;
    }

    private static int sort(Pile[] slots) {
        int n = 0;
        for (int[] move = SlotSort.next(slots); move != null; move = SlotSort.next(slots)) {
            SlotSort.apply(slots, move);
            assertTrue(++n <= slots.length * 2 + 10, "goes on and on: " + Arrays.toString(slots));
        }
        return n;
    }

    @Test
    void mergesAndOrders() {
        Pile[] slots = {new Pile(1, 1, 1), Pile.EMPTY, new Pile(0, 40, 64), new Pile(1, 1, 1), new Pile(0, 40, 64)};
        sort(slots);
        assertArrayEquals(new Pile[] {new Pile(0, 64, 64), new Pile(0, 16, 64), new Pile(1, 1, 1), new Pile(1, 1, 1), Pile.EMPTY}, slots);
    }

    @Test
    void leavesASortedChestAlone() {
        assertNull(SlotSort.next(new Pile[] {new Pile(0, 64, 64), new Pile(0, 3, 64), new Pile(2, 16, 16), Pile.EMPTY}));
        assertNull(SlotSort.next(new Pile[] {Pile.EMPTY, Pile.EMPTY}));
        assertNull(SlotSort.next(new Pile[0]));
    }

    @Test
    void nothingIsLostWhateverTheChest() {
        Random random = new Random(7);
        for (int round = 0; round < 2000; round++) {
            Pile[] slots = new Pile[random.nextInt(1, 55)];
            int kinds = random.nextInt(1, 12);
            for (int i = 0; i < slots.length; i++) {
                int kind = random.nextInt(kinds), max = new int[] {64, 16, 1}[kind % 3];
                slots[i] = random.nextInt(4) == 0 ? Pile.EMPTY : new Pile(kind, random.nextInt(1, max + 1), max);
            }
            Map<Integer, Integer> before = totals(slots);
            sort(slots);
            assertEquals(before, totals(slots));
            boolean ended = false;
            for (int i = 0; i < slots.length; i++) {
                if (slots[i].count() == 0) ended = true;
                else assertTrue(!ended && (i == 0 || slots[i - 1].kind() <= slots[i].kind()), Arrays.toString(slots));
                assertTrue(slots[i].count() <= slots[i].max());
            }
        }
    }
}
