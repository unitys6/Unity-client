package unity.utils;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import unity.utils.SearchPattern.Stop;

class SearchPatternTest {
    /** Goes to every stop that isn't left out. @return how many, how far in all, and the longest way straight on. */
    private static double[] walk(SearchPattern p, double x, double z, java.util.function.Predicate<Stop> known, int most) {
        Set<Stop> been = new HashSet<>();
        double walked = 0, straight = 0, longest = 0, dx = 0, dz = 0;
        for (Stop s; been.size() < most && (s = p.next(x, z, o -> known.test(o) || been.contains(o))) != null; ) {
            assertTrue(been.add(s));
            double far = Math.sqrt(s.from(x, z)), nx = (s.x() - x) / Math.max(far, 1e-9), nz = (s.z() - z) / Math.max(far, 1e-9);
            straight = nx * dx + nz * dz > 0.98 ? straight + far : far;
            longest = Math.max(longest, straight);
            walked += far;
            dx = nx;
            dz = nz;
            x = s.x();
            z = s.z();
        }
        return new double[] {been.size(), walked, longest};
    }

    @Test
    void goesOnceEverywhere() {
        double[] w = walk(new SearchPattern(-5, 33, 10, 5, 4), -5, 33, o -> false, Integer.MAX_VALUE);
        assertEquals(81, w[0]);
        assertTrue(w[1] < 81 * 10 * 1.6, "walked " + w[1]);
    }

    @Test
    void keepsTurning() {
        // Twelve chunks apart as Base Hunter does it, for the first hour or so.
        double[] fresh = walk(new SearchPattern(0, 0, 12, 6, 26), 0, 0, o -> false, 120);
        assertTrue(fresh[2] * 16 <= 1000, "straight on for " + fresh[2] * 16 + " m");
        // The land around home was seen on earlier days: once out there it must turn just as often.
        SearchPattern p = new SearchPattern(0, 0, 12, 6, 26);
        java.util.function.Predicate<Stop> seen = o -> Math.max(Math.abs(o.x()), Math.abs(o.z())) < 60;
        Stop first = p.next(0, 0, seen);
        assertTrue(Math.hypot(first.x(), first.z()) < 100, "begins at " + first);
        double[] later = walk(p, first.x(), first.z(), seen, 120);
        assertTrue(later[2] * 16 <= 1000, "straight on for " + later[2] * 16 + " m");
    }

    /** Flown with 1500 m a leg, as Base Hunter does it. */
    @Test
    void longWaysNeitherCircleNorGoOneWay() {
        for (int seed = 0; seed < 20; seed++) {
            SearchPattern p = new SearchPattern(40, -70, 12, 6, 26);
            Set<Stop> been = new HashSet<>();
            java.util.Random random = new java.util.Random(seed);
            double x = 40, z = -70, heading = 0, way = 0, turned = 0, sides = 0;
            int crossed = 0, legs = 14, long_ = 0;
            boolean[] quarter = new boolean[4];
            for (int i = 0; i < legs; i++) {
                Stop s = p.leg(x, z, heading, 1500 / 16.0, been::contains, i == 0 ? () -> 0 : random);
                assertNotNull(s, "leg " + i);
                double dx = s.x() - x, dz = s.z() - z, far = Math.hypot(dx, dz), now = Math.atan2(dz, dx), by = Math.IEEEremainder(now - heading, Math.PI * 2);
                if (i == 0) assertEquals(0, by, 0.15, "the first goes straight on");
                turned += Math.abs(by);
                sides += Math.signum(by);
                heading = now;
                way += far;
                if (far > 45) long_++;
                for (double d = 0; d <= far; d += 2) {
                    been.add(p.at(x + dx * d / far, z + dz * d / far));
                    crossed++;
                }
                x = s.x();
                z = s.z();
                quarter[(x > 40 ? 1 : 0) + (z > -70 ? 2 : 0)] = true;
            }
            assertTrue(long_ >= legs - 2, "only " + long_ + " long ones");
            // Nearly all of it is new land: a circle would come back to where it was.
            assertTrue(been.size() * 12 > way * 0.8, been.size() + " squares on " + way + " chunks");
            assertTrue(Math.abs(sides) < legs - 1, "always turns the same way");
            assertTrue(Math.toDegrees(turned) / legs < 50, "turns " + Math.round(Math.toDegrees(turned) / legs) + " degrees each time with seed " + seed);
            int quarters = 0;
            for (boolean q : quarter) if (q) quarters++;
            assertTrue(quarters >= 2, "stays on one side with seed " + seed);
        }
    }

    @Test
    void nothingNewMeansNoLongWay() {
        assertNull(new SearchPattern(0, 0, 12, 6, 26).leg(0, 0, 0, 94, o -> true, new java.util.Random(1)));
    }

    @Test
    void staysNearTheStart() {
        SearchPattern p = new SearchPattern(0, 0, 12, 6, 26);
        Set<Stop> been = new HashSet<>();
        double x = 0, z = 0;
        for (int i = 0; i < 81; i++) {
            Stop s = p.next(x, z, been::contains);
            been.add(s);
            x = s.x();
            z = s.z();
        }
        // Nine patches of nine: on every side of the start, and none far out.
        assertTrue(been.stream().allMatch(s -> Math.max(Math.abs(s.x()), Math.abs(s.z())) <= 12 * 7), been.toString());
        for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2) {
            int a = sx, b = sz;
            assertTrue(been.stream().anyMatch(s -> s.x() * a > 20 && s.z() * b > 20));
        }
    }

    @Test
    void stopsAreInTheMiddleOfTheirSquares() {
        Stop s = new SearchPattern(-1, 21, 20, 4, 0).next(-1, 21, o -> false);
        assertEquals(new Stop(-1, 1, -16, 24), s);
    }

    @Test
    void leavesOutWhatIsDone() {
        SearchPattern p = new SearchPattern(0, 0, 20, 4, 50);
        // As in the End, where nothing is found near the middle.
        Stop s = p.next(0, 0, o -> Math.hypot(o.x(), o.z()) < 64);
        assertTrue(Math.hypot(s.x(), s.z()) >= 64 && Math.hypot(s.x(), s.z()) < 90, s.toString());
        assertNull(p.next(0, 0, o -> true));
    }

    @Test
    void startsFromTheNearest() {
        SearchPattern p = new SearchPattern(0, 0, 16, 8, 3);
        Stop s = p.next(40, 8, o -> o.col() == 0 && o.row() == 0);
        assertEquals(1, s.col());
        assertEquals(0, s.row());
    }

    @Test
    void refusesNonsense() {
        assertThrows(IllegalArgumentException.class, () -> new SearchPattern(0, 0, 0, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new SearchPattern(0, 0, 4, 4, 1));
    }
}
