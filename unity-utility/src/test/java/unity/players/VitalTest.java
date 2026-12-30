package unity.players;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class VitalTest {
    @Test
    void aNumberThatMovesIsReal() {
        Vital.Track t = new Vital.Track();
        assertFalse(t.look(20, 0));
        for (int hit = 0; hit < 5; hit++) {
            assertFalse(t.look(18 - hit, 10));
            assertFalse(t.look(18 - hit, 0));
        }
    }

    @Test
    void halfAHeartForEverybodyIsMadeUp() {
        Vital.Track t = new Vital.Track();
        assertTrue(t.look(1, 0));
        assertTrue(t.look(1, 0));
        // Until it changes: then it was somebody who really was that low.
        assertFalse(t.look(6, 0));
        assertFalse(t.look(1, 0));
    }

    @Test
    void hitAgainAndAgainWithoutLosingAnyIsMadeUp() {
        Vital.Track t = new Vital.Track();
        for (int hit = 1; hit <= 3; hit++) {
            assertEquals(hit >= 3, t.look(20, 10), "hit " + hit);
            // The flash counting down isn't another hit.
            for (int left = 9; left >= 0; left--) assertEquals(hit >= 3, t.look(20, left));
        }
    }

    @Test
    void noNumberIsNoHealth() {
        assertTrue(new Vital.Track().look(Float.NaN, 0));
        assertFalse(new Vital.Reading(Float.NaN, 20, 0).known());
        assertEquals(0.5f, new Vital.Reading(10, 20, 4).share());
        assertEquals(1, new Vital.Reading(30, 20, 0).share());
    }

    @Test
    void aHitThatChangesNothingGivesItAway() {
        Vital.Track t = new Vital.Track();
        assertFalse(t.look(20, 0));
        t.answer(false);
        assertTrue(t.look(20, 0));
        // A number that answers to the hits is real again.
        t.answer(true);
        assertFalse(t.look(16, 0));
    }

    @Test
    void whatIsWorkedOutSaysSo() {
        assertEquals("~14", new Vital.Reading(9.6f, 20, 4, true).text());
        assertEquals("20", new Vital.Reading(20, 20, 0).text());
        assertEquals("?", new Vital.Reading(Float.NaN, 20, 0).text());
    }
}
