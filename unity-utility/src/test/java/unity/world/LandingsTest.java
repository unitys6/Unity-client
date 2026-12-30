package unity.world;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class LandingsTest {
    private static Landings.Place at(int x, int z, String biome) {
        return new Landings.Place("minecraft:overworld", x, z, biome);
    }

    @Test
    void theSamePlaceIsTheSame() {
        List<Landings.Place> all = List.of(at(0, 0, "minecraft:jungle"), at(5000, 0, "minecraft:plains"));
        assertEquals(all.get(0), Landings.same(all, at(100, 50, "minecraft:desert"), 300));
        assertNull(Landings.same(all, at(400, 0, "minecraft:desert"), 300));
        assertNull(Landings.same(all, new Landings.Place("minecraft:the_nether", 0, 0, "minecraft:jungle"), 300));
    }

    @Test
    void aHugeJungleIsStillTheSameJungle() {
        List<Landings.Place> all = List.of(at(0, 0, "minecraft:jungle"));
        assertNotNull(Landings.same(all, at(500, 0, "minecraft:jungle"), 300));
        assertNull(Landings.same(all, at(500, 0, "minecraft:bamboo_jungle"), 300));
        // Another jungle at the other end of the world is another one.
        assertNull(Landings.same(all, at(9000, 0, "minecraft:jungle"), 300));
        // Where the biome isn't known, only the distance counts.
        assertNull(Landings.same(List.of(at(0, 0, "")), at(500, 0, ""), 300));
    }

    @Test
    void theNearestOfSeveral() {
        List<Landings.Place> all = List.of(at(0, 0, "minecraft:jungle"), at(250, 0, "minecraft:jungle"));
        assertEquals(all.get(1), Landings.same(all, at(200, 0, "minecraft:jungle"), 300));
    }
}
