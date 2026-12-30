package unity.players;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class HurtTest {
    @Test
    void aSharpNetheriteSword() {
        // Eight for the sword and three for Sharpness V.
        assertEquals(11, Hurt.swing(8, 5, 1, false), 0.001);
        // A critical hit makes half as much again of the sword, not of the enchantment.
        assertEquals(15, Hurt.swing(8, 5, 1, true), 0.001);
        // Clicking away without waiting does hardly anything.
        assertEquals(1.6f + 0.3f, Hurt.swing(8, 5, 0.1f, false) + 0.0f, 0.15);
        assertEquals(8, Hurt.swing(8, 0, 1, false), 0.001);
    }

    @Test
    void fullNetheriteWithProtection() {
        // Twenty armor and twelve toughness: 11 points become 11 * (1 - (20 - 11 / 5) / 25) and of those 9 in 25 get through.
        float armor = 11 * (1 - (20 - 11 / 5f) / 25);
        assertEquals(armor * 9 / 25, Hurt.after(11, 20, 12, 16, 0, 0), 0.001);
        assertEquals(armor, Hurt.after(11, 20, 12, 0, 0, 0), 0.001);
        assertEquals(11, Hurt.after(11, 0, 0, 0, 0, 0), 0.001);
        assertEquals(11 * 0.8f, Hurt.after(11, 0, 0, 0, 1, 0), 0.001);
    }

    @Test
    void enchantmentsStopAtTwenty() {
        assertEquals(Hurt.after(10, 0, 0, 20, 0, 0), Hurt.after(10, 0, 0, 32, 0, 0));
        // Breach IV leaves less than half of what armor does.
        assertTrue(Hurt.after(10, 20, 12, 0, 0, 4) > 2 * Hurt.after(10, 20, 12, 0, 0, 0));
    }
}
