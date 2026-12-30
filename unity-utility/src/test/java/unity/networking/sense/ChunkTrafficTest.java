package unity.networking.sense;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import unity.networking.sense.ChunkTraffic.Who;

class ChunkTrafficTest {
    private final ChunkTraffic traffic = new ChunkTraffic();

    @Test
    void remembersWhenAChunkWasHere() {
        assertNull(traffic.get(1, 2));
        traffic.loaded(1, 2, 1000);
        traffic.loaded(1, 2, 1500);
        assertTrue(traffic.get(1, 2).here());
        assertEquals(1, traffic.get(1, 2).spans.size(), "sent again while it was here");
        traffic.unloaded(1, 2, 4000);
        traffic.unloaded(1, 2, 5000);
        assertFalse(traffic.get(1, 2).here());
        assertEquals(new ChunkTraffic.Span(1000, 4000), traffic.get(1, 2).spans.getFirst());
        for (int i = 0; i < 60; i++) {
            traffic.loaded(1, 2, 10_000 + i * 100);
            traffic.unloaded(1, 2, 10_050 + i * 100);
        }
        assertEquals(24, traffic.get(1, 2).spans.size());
        assertEquals(15_950, traffic.get(1, 2).spans.getLast().to());
    }

    @Test
    void joinsChangesThatBelongTogether() {
        for (int i = 0; i < 5; i++) traffic.changed(0, 0, 1000 + i * 2000, i == 4 ? "minecraft:chest" : "minecraft:stone", Who.NOBODY, null, 0);
        // Somebody else at the same time isn't mixed in.
        traffic.changed(0, 0, 9500, "minecraft:oak_planks", Who.SEEN, "Vega", 4);
        traffic.changed(0, 0, 10_000, "minecraft:oak_planks", Who.SEEN, "Vega", 2.5);
        traffic.changed(0, 0, 10_500, "minecraft:stone", Who.NOBODY, null, 0);
        traffic.changed(0, 0, 40_000, "minecraft:stone", Who.NOBODY, null, 0);
        var bursts = traffic.get(0, 0).bursts;
        assertEquals(3, bursts.size());
        assertEquals(6, bursts.get(0).changes);
        assertEquals(1000, bursts.get(0).from);
        assertEquals(10_500, bursts.get(0).to);
        assertEquals("stone, chest", bursts.get(0).blocks());
        assertEquals("Vega", bursts.get(1).name);
        assertEquals(2.5, bursts.get(1).distance);
        assertEquals(1, bursts.get(2).changes);
    }

    @Test
    void ranksChunksByTraffic() {
        for (int i = 0; i < 5; i++) traffic.count(PacketKind.BLOCK, 0, 0, i);
        for (int i = 0; i < 9; i++) traffic.count(PacketKind.MOVE, 1, 0, i);
        traffic.count(PacketKind.CHUNK, 2, 0, 1);
        assertEquals(9, traffic.busiest());
        assertEquals(1, traffic.top(PacketKind.Group.ENTITIES, 5).size());
        assertEquals(0, traffic.top(PacketKind.Group.TERRAIN, 5).getFirst().x);
        assertEquals(2, traffic.top(PacketKind.Group.TERRAIN, 5).size());
        traffic.clear();
        assertEquals(0, traffic.size());
    }
}
