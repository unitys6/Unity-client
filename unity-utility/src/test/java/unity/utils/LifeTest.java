package unity.utils;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** What's worth eating, wearing and refilling. */
class LifeTest {
    private static double steak(int hunger) {
        return Foods.worth(hunger, 0, 8, 12.8f);
    }

    private static double bread(int hunger) {
        return Foods.worth(hunger, 0, 5, 6);
    }

    @Test
    void richFoodFirstWhenItAllCounts() {
        assertTrue(steak(8) > bread(8));
        assertTrue(Foods.worth(14, 0, 6, 14.4f) > steak(14), "a golden carrot beats a steak");
    }

    @Test
    void wasteCounts() {
        assertTrue(bread(15) > steak(15), "a steak would waste three");
        assertTrue(Foods.worth(18, 0, 2, 0.4f) > bread(18), "a cookie is enough");
        assertTrue(Foods.worth(20, 5, 8, 12.8f) < 0);
    }

    @Test
    void saturationStopsAtTheHungerBar() {
        assertEquals(6 + 4, Foods.worth(6, 8, 6, 14.4f), 1e-6);
        assertEquals(0, Foods.worth(20, 20, 0, 10), 1e-6);
    }

    @Test
    void foodHealsOnlyWhenHealingWaitsForIt() {
        assertTrue(Foods.heals(17, 5));
        assertTrue(Foods.heals(19, 0));
        assertFalse(Foods.heals(18, 5));
        assertFalse(Foods.heals(20, 0));
    }

    @Test
    void armor() {
        double iron = ArmorWorth.of(6, 0, 0, 0, 0, 0), ironFour = ArmorWorth.of(6, 0, 0, 4, 0, 0);
        double diamond = ArmorWorth.of(8, 2, 0, 0, 0, 0), diamondFour = ArmorWorth.of(8, 2, 0, 4, 0, 3), netherite = ArmorWorth.of(8, 3, 0.1, 0, 0, 0);
        assertTrue(ArmorWorth.better(iron, 0));
        assertTrue(ArmorWorth.better(ironFour, iron));
        assertTrue(ArmorWorth.better(diamond, ironFour));
        assertTrue(ArmorWorth.better(netherite, diamond));
        assertTrue(ArmorWorth.better(diamondFour, netherite));
        assertFalse(ArmorWorth.better(iron, iron), "the same again isn't better");
        assertFalse(ArmorWorth.better(0, -1), "no armor at all");
    }

    @Test
    void lowStacks() {
        assertTrue(LowStack.low(16, 64, 25));
        assertFalse(LowStack.low(17, 64, 25));
        assertTrue(LowStack.low(4, 16, 25));
        assertFalse(LowStack.low(5, 16, 25));
        assertTrue(LowStack.low(1, 16, 1), "the last one is always low");
        assertFalse(LowStack.low(1, 1, 90), "a sword isn't a stack");
        assertFalse(LowStack.low(0, 64, 90));
        assertFalse(LowStack.low(64, 64, 90));
    }
}
