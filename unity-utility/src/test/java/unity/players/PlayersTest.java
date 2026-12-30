package unity.players;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlayersTest {
    private static final String WORLD = "minecraft:overworld";

    @Test
    void readsAFeedForThisServerOnly() {
        String feed = "{\"format\": 1, \"server\": \"play.example.net\", \"players\": [{\"uuid\": \"069a79f4-44e9-4726-a5be-fca90e38aaf5\", \"name\": \"Notch\", \"x\": 1.5, \"y\": 64, \"z\": -3, \"dimension\": \"minecraft:the_nether\", \"time\": 5}, {\"uuid\": \"bad\", \"x\": 1, \"z\": 1}, 7]}";
        DiagnosticFeed.Reading r = DiagnosticFeed.parse(feed, "Play.Example.net");
        assertNull(r.problem());
        assertEquals(1, r.entries().size());
        assertEquals("minecraft:the_nether", r.entries().getFirst().point().dimension());
        assertNotNull(DiagnosticFeed.parse(feed, "other.example.net").problem());
        assertNotNull(DiagnosticFeed.parse("[]", "play.example.net").problem());
    }

    @Test
    void saysWhereAPositionComesFrom() {
        PlayerRecord r = new PlayerRecord(new UUID(1, 2), "Someone");
        long now = 1_000_000;
        assertEquals(Source.HISTORICAL, r.source(now, 10));
        assertNull(r.position(Source.HISTORICAL, now));
        r.seen(new PlayerRecord.Point(100, 64, 0, WORLD, now), 4);
        r.direct = true;
        r.vx = 0.2;
        assertEquals(Source.DIRECT, r.source(now, 10));
        r.direct = false;
        assertEquals(Source.INFERRED, r.source(now + 2000, 10));
        double x = r.position(Source.INFERRED, now + 2000).x();
        assertTrue(x > 107 && x < 108, "a little less far than straight on, was " + x);
        assertTrue(108 - x < r.uncertainty(now + 2000), "straight on is inside the circle");
        assertTrue(r.uncertainty(now + 2000) > r.uncertainty(now));
        assertEquals(Source.HISTORICAL, r.source(now + 11_000, 10));
        assertEquals(100, r.position(Source.HISTORICAL, now + 11_000).x());
        assertEquals(Source.HISTORICAL, r.source(now + 2000, 0), "no guesses when they're turned off");
        r.diagnostic = new PlayerRecord.Point(5, 5, 5, WORLD, now + 9000);
        assertEquals(Source.DIAGNOSTIC, r.source(now + 11_000, 10));
    }

    @Test
    void survivesSaving() {
        PlayerRecord r = new PlayerRecord(new UUID(3, 4), "Someone");
        r.note = "owes me iron";
        r.friend = true;
        r.color = 0xFF00FF00;
        for (int i = 0; i < 400; i++) r.seen(new PlayerRecord.Point(i * 5, 64, 0, WORLD, i), 4);
        assertEquals(PlayerRecord.TRAIL, r.trail().size());
        PlayerRecord back = PlayerRecord.load(r.save());
        assertEquals(r.name, back.name);
        assertEquals(r.note, back.note);
        assertEquals(r.color, back.color);
        assertTrue(back.friend);
        assertEquals(r.last(), back.last());
        assertFalse(back.trail().isEmpty());
    }
}
