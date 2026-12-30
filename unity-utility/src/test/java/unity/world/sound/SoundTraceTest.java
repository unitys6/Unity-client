package unity.world.sound;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import unity.world.sound.SoundTrace.By;
import unity.world.sound.SoundTrace.Heard;

class SoundTraceTest {
    private final SoundTrace trace = new SoundTrace();

    private void hear(long time, String id, String source, By by, String who, double x, double y, double z) {
        trace.add(new Heard(time, id, SoundKind.of(id, source), SoundNames.of(id, null, null), by, who, x, y, z, false));
    }

    @Test
    void theSameThingAtTheSamePlaceIsCounted() {
        for (int i = 0; i < 3; i++) hear(i * 900 + i * i * 500, "block.chest.open", "block", By.SOMEBODY, null, 10, -38, 10);
        hear(5000, "block.chest.open", "block", By.SOMEBODY, null, 20, -38, 10);
        hear(5000, "block.barrel.open", "block", By.SOMEBODY, null, 10, -38, 10);
        assertEquals(3, trace.places().size());
        assertEquals(3, trace.places().getFirst().count);
        assertEquals("Barrel open", trace.recent(1).getFirst().last.name());
    }

    @Test
    void evenIntervalsAreAMachine() {
        for (int i = 0; i < 8; i++) hear(1000 + i * 2000 + i % 2 * 50, "block.iron_door.open", "block", By.SOMEBODY, null, 0, 0, 0);
        assertEquals(2000, trace.places().getFirst().every(), 60);
        assertTrue(trace.places().getFirst().machine());
    }

    @Test
    void somebodyAtAChestIsNoMachine() {
        long t = 0;
        for (int gap : new int[] {0, 1200, 4000, 700, 9000, 2500, 3100, 800}) hear(t += gap, "block.chest.open", "block", By.SOMEBODY, null, 0, 0, 0);
        assertEquals(0, trace.places().getFirst().every());
    }

    @Test
    void whoWalksOrDigsEvenlyIsNoMachine() {
        for (int i = 0; i < 12; i++) {
            hear(i * 300, "block.stone.step", "player", By.SOMEBODY, null, i * 1.4, 0, 0);
            hear(i * 1500, "block.deepslate.break", "block", By.SOMEBODY, null, 50 + i, 0, 0);
            hear(i * 1500, "block.cobblestone.break", "block", By.SOMEBODY, null, 90, 0, 0);
        }
        assertTrue(trace.places().stream().noneMatch(SoundTrace.Place::machine));
    }

    @Test
    void stepsBecomeAPathWithADirection() {
        for (int i = 0; i < 9; i++) hear(i * 350, "block.stone.step", "player", By.SOMEBODY, null, 100 - i * 1.6, -50, 40);
        assertEquals(1, trace.ways().size());
        assertEquals("Somebody walking west", trace.ways().getFirst().title());
        assertEquals(1, trace.places().size(), "one entry for all of it");
        assertEquals(9, trace.places().getFirst().count);
    }

    @Test
    void twoPeopleAreTwoPaths() {
        for (int i = 0; i < 6; i++) {
            hear(i * 350, "block.stone.step", "player", By.PLAYER, "Vega", i * 1.5, 0, 0);
            hear(i * 350 + 20, "block.stone.step", "player", By.SOMEBODY, null, 0, 0, 30 - i * 1.5);
        }
        assertEquals(2, trace.ways().size());
        assertTrue(trace.ways().stream().anyMatch(w -> w.title().equals("Vega walking east")));
        assertTrue(trace.ways().stream().anyMatch(w -> w.title().equals("Somebody walking north")));
    }

    @Test
    void brokenBlocksBecomeATunnel() {
        for (int i = 0; i < 10; i++) hear(i * 1500, "block.deepslate.break", "block", By.SOMEBODY, null, i / 2, -40 - i % 2, -i / 2);
        assertEquals("Somebody digging north-east", trace.ways().getFirst().title());
        for (int i = 0; i < 8; i++) hear(100_000 + i * 1500, "block.deepslate.break", "block", By.SOMEBODY, null, 200, 60 - i, 0);
        assertEquals("Somebody digging down", trace.ways().getLast().title());
    }

    @Test
    void whatIsOldGoes() {
        hear(0, "block.chest.open", "block", By.SOMEBODY, null, 0, 0, 0);
        hear(9000, "block.stone.step", "player", By.SOMEBODY, null, 0, 0, 0);
        trace.forget(5000);
        assertEquals(1, trace.places().size());
        assertEquals(1, trace.recent(9).size());
        trace.forget(9001);
        assertTrue(trace.places().isEmpty() && trace.ways().isEmpty() && trace.recent(9).isEmpty());
    }

    @Test
    void aFloodStaysSmall() {
        for (int i = 0; i < 5000; i++) hear(i, "block.stone.break", "block", By.SOMEBODY, null, i * 10, 0, 0);
        assertTrue(trace.places().size() <= 400 && trace.recent(9999).size() <= 400 && trace.ways().size() <= 40);
    }
}
