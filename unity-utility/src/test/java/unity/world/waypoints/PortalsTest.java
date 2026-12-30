package unity.world.waypoints;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class PortalsTest {
    @Test
    void dividesByEightRoundingDown() {
        assertEquals(12, Portals.toNether(100));
        assertEquals(-13, Portals.toNether(-100));
        assertEquals(-1, Portals.toNether(-1));
        assertEquals(800, Portals.toOverworld(100));
        for (int n = -500; n < 500; n++) assertEquals(n, Portals.toNether(Portals.toOverworld(n)));
    }

    @Test
    void convertsOnlyBetweenLinkedDimensions() {
        assertEquals(10, Portals.convert(80, Portals.OVERWORLD, Portals.NETHER));
        assertEquals(80, Portals.convert(80, Portals.OVERWORLD, Portals.OVERWORLD));
        assertTrue(Portals.linked(Portals.NETHER, Portals.OVERWORLD));
        assertFalse(Portals.linked("minecraft:the_end", Portals.OVERWORLD));
        assertTrue(Portals.linked("minecraft:the_end", "minecraft:the_end"));
    }
}
