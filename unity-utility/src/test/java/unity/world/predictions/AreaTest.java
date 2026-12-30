package unity.world.predictions;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import unity.world.predictions.Area.Hint;

class AreaTest {
    private static Hint hint(double x, double z, double strength) {
        return new Hint(x, -30, z, strength, "Sound", null);
    }

    @Test
    void nothingMakesNoArea() {
        assertTrue(Area.find(List.of(), 0.5, 4).isEmpty());
        assertTrue(Area.find(List.of(hint(0, 0, 0.3)), 0.5, 4).isEmpty());
    }

    @Test
    void theHintIsInTheMiddle() {
        Area a = Area.find(List.of(hint(-5, 100, 0.8)), 0.5, 4).getFirst();
        assertEquals(-1, a.cx());
        assertEquals(6, a.cz());
        assertEquals(-8, a.middleX());
        assertEquals(104, a.middleZ());
        assertTrue(a.holds(-24.5, 90) && a.holds(15.9, 127.9));
        assertFalse(a.holds(16, 100) || a.holds(-5, 128));
    }

    @Test
    void hintsCloseToEachOtherAddUp() {
        Area a = Area.find(List.of(hint(0, 0, 0.4), hint(20, 0, 0.4), hint(40, 5, 0.4)), 0.5, 4).getFirst();
        assertEquals(1, a.cx(), "the only square that holds all three");
        assertEquals(3, a.because().size());
        assertTrue(a.sure() > 0.6 && a.sure() < 0.8, "" + a.sure());
    }

    @Test
    void manyWeakOnesNeverMakeItCertain() {
        List<Hint> many = java.util.stream.IntStream.range(0, 200).mapToObj(i -> hint(i % 16, i / 16, 0.15)).toList();
        assertTrue(Area.find(many, 0, 4).getFirst().sure() < 0.5);
    }

    @Test
    void twoPlayersMakeTwoAreas() {
        List<Area> both = Area.find(List.of(hint(0, 0, 0.7), hint(300, 0, 0.9), hint(305, 4, 0.9)), 0.5, 4);
        assertEquals(2, both.size());
        assertTrue(both.getFirst().holds(300, 0) && both.getLast().holds(0, 0));
        assertFalse(both.getFirst().near(both.getLast()));
        assertEquals(1, Area.find(List.of(hint(0, 0, 0.7), hint(300, 0, 0.9)), 0.5, 1).size());
    }

    @Test
    void namesWhoItIsWhenThatIsKnown() {
        Area a = Area.find(List.of(hint(0, 0, 0.9), new Hint(4, -40, 4, 0.8, "Steve vanished here", "Steve")), 0.5, 4).getFirst();
        assertEquals("Steve", a.who());
        assertEquals("sound, steve vanished here", a.words());
        assertTrue(a.y() < -30 && a.y() > -40);
    }
}
