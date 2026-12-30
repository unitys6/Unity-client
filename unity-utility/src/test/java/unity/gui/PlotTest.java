package unity.gui;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import unity.gui.components.Plot;

class PlotTest {
    @Test
    void picksRoundSteps() {
        assertEquals(5, Plot.step(17, 4));
        assertEquals(20, Plot.step(80, 4));
        assertEquals(50, Plot.step(81, 2));
        assertEquals(0.2f, Plot.step(0.7f, 4), 1e-6);
        assertEquals(1, Plot.step(4, 4));
        assertEquals(1000, Plot.step(3400, 4));
        assertEquals(1, Plot.step(0, 4));
        assertEquals(1, Plot.step(Float.NaN, 4));
        for (float top = 0.013f; top < 1e6; top *= 1.37f) {
            int steps = (int) Math.ceil(top / Plot.step(top, 4) - 0.001);
            assertTrue(steps >= 1 && steps <= 4, top + " makes " + steps + " steps");
        }
    }

    @Test
    void writesAmountsShort() {
        assertEquals("0", Plot.amount(0));
        assertEquals("0.25", Plot.amount(0.25f));
        assertEquals("3", Plot.amount(3));
        assertEquals("3.4", Plot.amount(3.4f));
        assertEquals("340", Plot.amount(340.4f));
        assertEquals("1.2k", Plot.amount(1200));
        assertEquals("12k", Plot.amount(12_000));
        assertEquals("3.4M", Plot.amount(3_400_000));
    }
}
