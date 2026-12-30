package unity.utils;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ClickStatsTest {
    private static final long MS = 1_000_000;

    @Test
    void measuresEvenClicks() {
        ClickStats s = new ClickStats(50);
        for (int i = 0; i < 20; i++) s.click(i * 100 * MS);
        ClickStats.Summary r = s.summary();
        assertEquals(10, r.cps(), 1e-9);
        assertEquals(1, r.consistency(), 1e-9);
        assertEquals(100, s.gap(0), 1e-9);
        assertEquals(11, s.cps(1900 * MS));
        assertEquals(0, s.cps(5000 * MS));
    }

    @Test
    void ignoresPausesAndForgetsOldClicks() {
        ClickStats s = new ClickStats(4);
        for (long t : new long[] {0, 1, 2, 3, 4000, 4100, 4300}) s.click(t * MS);
        ClickStats.Summary r = s.summary();
        assertEquals(4, r.clicks());
        assertEquals(150, r.meanGap(), 1e-9);
        assertEquals(50, r.deviation(), 1e-9);
        assertEquals(-1, s.gap(3));
        s.reset();
        assertEquals(0, s.summary().clicks());
    }

    @Test
    void formats() {
        assertEquals("850 m", Format.distance(850.2));
        assertEquals("12.4 km", Format.distance(12_400));
        assertEquals("-1, 64, 0", Format.coords(-0.5, 64.9, 0.2));
        assertEquals("Oak planks", Format.block("minecraft:oak_planks"));
        assertEquals("3 min 20 s", Format.duration(200_000));
        assertEquals("12.3k", Format.count(12_345));
    }
}
