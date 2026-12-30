package unity.modules.world;

import java.util.List;
import org.junit.jupiter.api.Test;
import unity.world.underground.Clue;
import static org.junit.jupiter.api.Assertions.*;
import static unity.world.underground.Clue.Kind.*;

class HiddenActivityTest {
    private static final long NOW = 100_000;
    private static final Clue MINING = clue(BREAKING, 0, 15, -48);

    private static Clue clue(Clue.Kind kind, int age, int x, int y) {
        return new Clue(kind, NOW - age, "overworld", x, y, 0, 1, 1, "");
    }

    private static HiddenActivity.Match find(Clue... clues) {
        return HiddenActivity.find(List.of(clues), "overworld", NOW, 0, 0, 20, c -> c.y() < 10);
    }

    @Test void pairsDifferentEventsAcrossChunkBoundary() {
        var used = clue(USED, 12000, 16, -48);
        assertEquals(new HiddenActivity.Match(MINING, used), find(used, MINING));
        assertNotNull(find(MINING, clue(SOUND, 500, 16, -48)));
    }

    @Test void emptyOrOneActionCannotCreateAnAlert() {
        assertNull(find());
        assertNull(find(MINING));
        assertNull(find(MINING, clue(BROKEN, 1500, 16, -48)));
        assertNull(find(clue(SOUND, 1000, 16, -48), clue(USED, 0, 16, -48)));
        assertNull(find(MINING, clue(ITEM, 2000, 16, -48)));
        assertNull(find(MINING, clue(SOUND, 499, 16, -48)));
    }

    @Test void rejectsStaleFutureOrDistantEvents() {
        assertNull(find(MINING, clue(USED, -1200, 15, -48)));
        assertNull(find(MINING, clue(USED, 12001, 15, -48)));
        assertNull(find(clue(BREAKING, 29000, 15, -48), clue(USED, 31000, 15, -48)));
        assertNull(find(MINING, clue(USED, 1000, 21, -48)));
        assertNull(find(MINING, clue(USED, 1000, 15, -39)));
    }

    @Test void requiresBothMaskedAndSameDimensionAndStrong() {
        assertNull(find(clue(BREAKING, 0, 15, 9), clue(USED, 1000, 15, 10)));
        assertNull(find(MINING, new Clue(SOUND, NOW-1000, "nether", 15, -48, 0, 1, 1, "")));
        assertNull(find(MINING, new Clue(SOUND, NOW-1000, "overworld", 15, -48, 0, .4f, 1, "")));
    }
}
