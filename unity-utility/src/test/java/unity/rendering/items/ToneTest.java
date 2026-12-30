package unity.rendering.items;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ToneTest {
    private static int sum(int rgb) {
        return (rgb >> 16 & 255) * 30 + (rgb >> 8 & 255) * 59 + (rgb & 255) * 11;
    }

    @Test
    void brighterStaysBrighter() {
        for (Tone t : Tone.values()) for (double b = 0.05; b <= 1; b += 0.05) assertTrue(sum(t.at(b)) >= sum(t.at(b - 0.05)), t + " at " + b);
    }

    @Test
    void keepsTheShapeAndColoursTheEyes() {
        int[] out = Tone.FROST.paint(new int[] {0x00123456, 0xFF201000, 0xFFF0E0A0, 0xFF20D040}, true);
        assertEquals(0, out[0] >>> 24);
        assertEquals(0xFF000000 | Tone.FROST.at(0), out[1]);
        assertEquals(0xFF000000 | Tone.FROST.at(1), out[2]);
        assertTrue((out[3] & 255) > (out[3] >> 16 & 255), "the eyes are " + Integer.toHexString(out[3]));
        assertEquals(255, out[3] >>> 24);
    }
}
