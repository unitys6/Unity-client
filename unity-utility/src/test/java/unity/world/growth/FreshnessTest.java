package unity.world.growth;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import unity.world.growth.Freshness.Listing;
import unity.world.growth.Freshness.State;

class FreshnessTest {
    private static Exposure grown(double seconds) {
        return new Exposure(seconds, Double.POSITIVE_INFINITY, 9, null, 0, 0, 0, null, null, Growth.Tended.NONE, null);
    }

    @Test
    void saysNothingWithoutAReason() {
        assertEquals(State.UNKNOWN, Freshness.judge(0, 0, Listing.NONE, false, Exposure.UNKNOWN));
        assertEquals(State.UNKNOWN, Freshness.judge(0, 0, Listing.NONE, false, grown(0)));
        // One bucket of water, and a little that ran before it came.
        assertEquals(State.UNKNOWN, Freshness.judge(2, 0, Listing.NONE, false, Exposure.UNKNOWN));
        assertEquals(State.UNKNOWN, Freshness.judge(1, 30, Listing.NONE, false, Exposure.UNKNOWN));
        assertEquals(State.UNKNOWN, Freshness.judge(0, 3, Listing.NONE, false, Exposure.UNKNOWN));
    }

    @Test
    void waterThatStartsRunningIsNew() {
        assertEquals(State.NEW, Freshness.judge(3, 0, Listing.NONE, false, Exposure.UNKNOWN));
        assertEquals(State.NEW, Freshness.judge(40, 0, Listing.NONE, false, grown(60)));
        // Left half done by somebody else, or by you a while ago.
        assertEquals(State.UNKNOWN, Freshness.judge(40, 12, Listing.NONE, false, Exposure.UNKNOWN));
    }

    @Test
    void whatTookTimeIsOld() {
        assertEquals(State.OLD, Freshness.judge(0, 4, Listing.NONE, false, Exposure.UNKNOWN));
        assertEquals(State.OLD, Freshness.judge(0, 0, Listing.NONE, false, grown(300)));
        // Growth and people outweigh running water, which anybody can set off.
        assertEquals(State.OLD, Freshness.judge(20, 0, Listing.NONE, false, grown(3000)));
        assertEquals(State.OLD, Freshness.judge(20, 0, Listing.NONE, true, Exposure.UNKNOWN));
    }

    @Test
    void theOrderOfTheBlocksTells() {
        assertEquals(State.NEW, Freshness.judge(0, 0, new Listing(5, 0), false, Exposure.UNKNOWN));
        assertEquals(State.OLD, Freshness.judge(0, 0, new Listing(0, 5), false, Exposure.UNKNOWN));
        assertEquals(State.OLD, Freshness.judge(0, 0, new Listing(1, 7), false, Exposure.UNKNOWN));
        assertEquals(State.UNKNOWN, Freshness.judge(0, 0, new Listing(3, 4), false, Exposure.UNKNOWN));
        // Made since the server started, and left running for a while.
        assertEquals(State.OLD, Freshness.judge(0, 20, new Listing(5, 0), false, Exposure.UNKNOWN));
        // An old one with a lake that was cut open.
        assertEquals(State.OLD, Freshness.judge(30, 0, new Listing(0, 5), false, Exposure.UNKNOWN));
        // Somebody lives there, and the server hasn't been restarted since it was made.
        assertEquals(State.OLD, Freshness.judge(0, 0, new Listing(5, 0), true, Exposure.UNKNOWN));
    }
}
