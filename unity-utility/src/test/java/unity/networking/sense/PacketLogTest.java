package unity.networking.sense;

import static org.junit.jupiter.api.Assertions.*;

import java.util.EnumSet;
import org.junit.jupiter.api.Test;

class PacketLogTest {
    private static final int NONE = PacketLog.NONE;
    private final PacketLog log = new PacketLog(100);

    private long add(long time, PacketKind kind, boolean in, String type, String what, int x, int z, int entity) {
        PacketReading r = new PacketReading();
        r.kind = kind;
        r.what = what;
        r.x = x;
        r.z = z;
        r.entity = entity;
        r.trip = -1;
        return log.add(time, in, type, r, 50, 40);
    }

    private void some() {
        add(1000, PacketKind.CHUNK, true, "level_chunk_with_light", null, 12, -4, NONE);
        add(2000, PacketKind.SPAWN, true, "add_entity", "zombie", 12, -4, 81);
        add(3000, PacketKind.MOVE, true, "move_entity_pos", null, 3, 3, 81);
        add(4000, PacketKind.BLOCK, true, "block_update", "diamond_ore", 12, 5, NONE);
        add(5000, PacketKind.POSITION, false, "move_player_pos", null, 3, 3, NONE);
    }

    private int count(String text) {
        PacketLog.Filter f = new PacketLog.Filter();
        f.text(text);
        return log.find(f, 1000).length;
    }

    @Test
    void searchesNamesChunksAndEntities() {
        some();
        assertEquals(5, count(""));
        assertEquals(1, count("chunk"));
        assertEquals(1, count("Zombie"));
        assertEquals(1, count("diamond ore"), "words of one name");
        assertEquals(1, count("add zombie"), "words of two names");
        assertEquals(2, count("#81"));
        assertEquals(2, count("81"));
        assertEquals(2, count("12 -4"));
        assertEquals(2, count("12, -4"));
        assertEquals(1, count("zombie 12 -4"));
        assertEquals(3, count("12"), "either coordinate");
        assertEquals(0, count("creeper"));
        assertEquals(0, count("99999999999"), "too large for a number, so it's a name");
        assertEquals(0, count("-"));
    }

    @Test
    void filtersByKindDirectionPlaceAndTime() {
        some();
        PacketLog.Filter f = new PacketLog.Filter();
        assertTrue(f.everything());
        f.kinds.retainAll(EnumSet.of(PacketKind.SPAWN, PacketKind.MOVE));
        assertFalse(f.everything());
        assertArrayEquals(new long[] {2, 1}, log.find(f, 10), "newest first");
        assertArrayEquals(new long[] {2}, log.find(f, 1));
        f = new PacketLog.Filter();
        f.incoming = false;
        assertArrayEquals(new long[] {4}, log.find(f, 10));
        f = new PacketLog.Filter();
        f.x = f.z = 3;
        assertEquals(2, log.find(f, 10).length);
        f.until = 3500;
        assertArrayEquals(new long[] {2}, log.find(f, 10));
    }

    @Test
    void forgetsTheOldestFirst() {
        for (int i = 0; i < 250; i++) add(i * 10L, PacketKind.MOVE, true, "move", null, i, 0, i);
        assertEquals(250, log.end());
        assertEquals(150, log.first());
        assertEquals(1500, log.since());
        assertNull(log.get(149));
        assertEquals(150, log.get(150).x());
        assertEquals(249, log.get(249).entity());
        // Something about an event that's gone already.
        log.handled(10, 1, 1);
        assertEquals(NONE, log.get(210).handled());
    }

    @Test
    void keepsTheNewestWhenResized() {
        for (int i = 0; i < 90; i++) add(i, PacketKind.MOVE, true, "move", "n" + i, i, 0, i);
        log.resize(40);
        assertEquals(50, log.first());
        for (int i = 50; i < 90; i++) assertEquals("n" + i, log.get(i).what());
        log.resize(70);
        for (int i = 0; i < 40; i++) add(90 + i, PacketKind.MOVE, true, "move", "n" + (90 + i), i, 0, i);
        assertEquals(60, log.first());
        for (int i = 60; i < 130; i++) assertEquals("n" + i, log.get(i).what());
    }

    @Test
    void addsWhatIsLearntLater() {
        long id = add(0, PacketKind.MOVE, true, "move_entity_pos", null, NONE, NONE, 7);
        assertFalse(log.get(id).located());
        log.placed(id, -3, 9, "cow");
        log.handled(id, 1200, 35);
        PacketLog.Event e = log.get(id);
        assertEquals("cow", e.what());
        assertEquals(-3, e.x());
        assertEquals(1200, e.waited());
        assertEquals(35, e.handled());
        log.placed(id, 5, 5, "pig");
        assertEquals("cow", log.get(id).what(), "what was known stays");
        assertEquals(-3, log.get(id).x());
    }

    @Test
    void spreadsOverTime() {
        for (int i = 0; i < 60; i++) add(i * 1000L, i % 2 == 0 ? PacketKind.MOVE : PacketKind.BLOCK, true, "p", null, 0, 0, NONE);
        PacketLog.Filter f = new PacketLog.Filter();
        assertArrayEquals(new int[] {10, 10, 10, 10, 10, 10}, log.spread(f, 0, 60_000, 6));
        f.kinds.remove(PacketKind.BLOCK);
        assertArrayEquals(new int[] {5, 5, 5, 5, 5, 5}, log.spread(f, 0, 60_000, 6));
        assertArrayEquals(new int[] {5, 5, 5}, log.spread(f, 30_000, 60_000, 3));
    }

    @Test
    void isFastEnoughToSearchWhilePacketsComeIn() {
        PacketLog big = new PacketLog(100_000);
        PacketReading r = new PacketReading();
        String[] types = {"move_entity_pos", "level_chunk_with_light", "set_entity_data", "block_update"}, what = {"zombie", null, "cow", "stone"};
        for (int i = 0; i < 100_000; i++) {
            r.kind = PacketKind.ALL[i % 12];
            r.what = what[i % 4];
            r.x = i % 40;
            r.z = i % 37;
            r.entity = i;
            big.add(i, true, types[i % 4], r, 10, 10);
        }
        PacketLog.Filter f = new PacketLog.Filter();
        f.text("zom");
        for (int i = 0; i < 20; i++) big.find(f, 3000);
        long start = System.nanoTime();
        for (int i = 0; i < 20; i++) {
            big.find(f, 100_000);
            big.spread(f, 0, 100_000, 110);
        }
        double each = (System.nanoTime() - start) / 20e6;
        assertTrue(each < 60, "takes " + each + " ms");
    }
}
