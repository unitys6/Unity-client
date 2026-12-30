package unity.world.underground;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import unity.players.Source;
import unity.world.underground.Inference.Coverage;
import unity.world.underground.Inference.Seen;
import unity.world.underground.Verdict.Level;

class InferenceTest {
    private static final long NOW = System.currentTimeMillis();
    private static final Coverage ALL = new Coverage(5, 0, 0, 0, 0), NONE = new Coverage(0, 0, 0, 5, 0);

    private static Clue clue(Clue.Kind kind, long secondsAgo) {
        return new Clue(kind, NOW - secondsAgo * 1000, "minecraft:overworld", 1, -30, 1, 1, 1, "Something.");
    }

    private static Seen seen(Source source, long secondsAgo) {
        return new Seen("Orion", source, 1, -30, 1, NOW - secondsAgo * 1000);
    }

    private static Verdict judge(List<Seen> players, List<Clue> clues, Coverage coverage) {
        return Inference.judge(NOW, players, clues, List.of(), coverage);
    }

    @Test
    void onlyASightingConfirms() {
        assertEquals(Level.CONFIRMED, judge(List.of(seen(Source.DIRECT, 0)), List.of(), ALL).level());
        List<Clue> many = new ArrayList<>();
        for (Clue.Kind k : Clue.Kind.values()) for (int i = 0; i < 20; i++) many.add(clue(k, 0));
        Verdict v = judge(List.of(), many, ALL);
        assertEquals(Level.POSSIBLE, v.level());
        assertTrue(v.confidence() <= 0.9f, "never certain without a sighting: " + v.confidence());
        assertTrue(v.reasons().size() >= Clue.Kind.values().length);
    }

    @Test
    void feedAndHistoryStayApart() {
        Verdict fed = judge(List.of(seen(Source.DIAGNOSTIC, 5)), List.of(), NONE);
        assertEquals(Level.AUTHORIZED, fed.level());
        assertTrue(fed.confidence() < 0.98f);
        Verdict old = judge(List.of(seen(Source.HISTORICAL, 600)), List.of(), ALL);
        assertEquals(Level.HISTORICAL, old.level());
        assertEquals(0.3, old.confidence(), 0.01);
        assertEquals(Level.POSSIBLE, judge(List.of(seen(Source.INFERRED, 1)), List.of(), ALL).level());
    }

    @Test
    void cluesFadeAndNewerNewsWins() {
        float fresh = judge(List.of(), List.of(clue(Clue.Kind.BREAKING, 5)), ALL).confidence(), stale = judge(List.of(), List.of(clue(Clue.Kind.BREAKING, 1200)), ALL).confidence();
        assertTrue(fresh > 0.85 && stale < 0.3 && stale > 0.1, fresh + ", " + stale);
        assertEquals(Level.INSUFFICIENT, judge(List.of(), List.of(clue(Clue.Kind.BREAKING, 86400)), ALL).level());
        assertEquals(Level.POSSIBLE, judge(List.of(seen(Source.HISTORICAL, 3600)), List.of(clue(Clue.Kind.SOUND, 5)), ALL).level());
        assertEquals(Level.HISTORICAL, judge(List.of(seen(Source.HISTORICAL, 5)), List.of(clue(Clue.Kind.SOUND, 60)), ALL).level());
    }

    @Test
    void oneLooseItemProvesNothing() {
        assertFalse(Clue.Kind.ITEM.live, "Even a stasis pearl does not establish a current player");
        Clue item = new Clue(Clue.Kind.ITEM, NOW, "minecraft:overworld", 1, -30, 1, 0.25f, 1, "Seeds.");
        assertEquals(Level.INSUFFICIENT, judge(List.of(), List.of(item), ALL).level());
    }

    @Test
    void missingIsSaidAndNotGuessed() {
        Verdict v = judge(List.of(), List.of(), NONE);
        assertEquals(Level.INSUFFICIENT, v.level());
        assertEquals(0, v.confidence());
        assertTrue(v.summary().contains("None of this area"), v.summary());
        assertEquals("Not received", v.reasons().getFirst().title());
        assertTrue(judge(List.of(), List.of(), new Coverage(2, 3, 0, 0, 0)).summary().contains("rest can't be judged"));
        String waiting = judge(List.of(), List.of(), new Coverage(0, 0, 0, 0, 5)).summary();
        assertTrue(waiting.contains("still being analysed"), waiting);
    }

    @Test
    void theLogCountsRepeatsAndSurvivesSaving() {
        ClueLog log = new ClueLog();
        for (int i = 0; i < 5; i++) log.add(clue(Clue.Kind.BREAKING, 5 - i));
        log.add(clue(Clue.Kind.SOUND, 1));
        assertEquals(2, log.all().size());
        ClueLog copy = new ClueLog();
        copy.load(log.save());
        assertEquals(log.in(0, 0), copy.in(0, 0));
        assertEquals(5, copy.in(0, 0).stream().filter(c -> c.kind() == Clue.Kind.BREAKING).findFirst().orElseThrow().count());
        for (int i = 0; i < ClueLog.LIMIT + 50; i++) copy.add(new Clue(Clue.Kind.CHANGED, NOW + i, "minecraft:overworld", i * 20, 0, 0, 1, 1, ""));
        assertTrue(copy.all().size() <= ClueLog.LIMIT);
    }
}
