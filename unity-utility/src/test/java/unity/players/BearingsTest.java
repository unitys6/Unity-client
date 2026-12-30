package unity.players;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BearingsTest {
    private static double to(double x, double z, double tx, double tz) {
        return Math.atan2(-(tx - x), tz - z);
    }

    @Test
    void oneDirectionIsNoPlace() {
        Bearings b = new Bearings();
        b.add(0, 0, to(0, 0, 1000, 1000), 0);
        assertNull(b.spot(0));
        // Straight towards them nothing new is learnt.
        b.add(100, 100, to(100, 100, 1000, 1000), 1000);
        assertNull(b.spot(1000));
    }

    @Test
    void directionsFromTwoPlacesMeet() {
        Bearings b = new Bearings();
        for (int i = 0; i <= 5; i++) b.add(i * 40, -i * 30, to(i * 40, -i * 30, 1700, 2100) + (i % 2 == 0 ? 0.004 : -0.004), i * 1000);
        Bearings.Spot s = b.spot(5000);
        assertNotNull(s);
        assertTrue(Math.hypot(s.x() - 1700, s.z() - 2100) < s.off() * 1.2, s.toString());
        assertTrue(s.off() < 1000, s.toString());
    }

    @Test
    void whereSomebodyWasBeforeTheyMovedNoLongerCounts() {
        Bearings b = new Bearings();
        for (int i = 0; i < 5; i++) b.add(i * 50, 0, to(i * 50, 0, -900, 1500), i * 1000);
        for (int i = 5; i < 14; i++) b.add(i * 50, 0, to(i * 50, 0, 2500, 1500), i * 1000);
        Bearings.Spot s = b.spot(14_000);
        assertNotNull(s);
        assertEquals(2500, s.x(), 200);
        assertEquals(1500, s.z(), 200);
        assertNull(b.spot(10_000_000), "from hours ago");
    }
}
