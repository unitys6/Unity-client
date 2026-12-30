package unity.setting;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class PixelsSettingTest {
    private static PixelsSetting small() {
        return new PixelsSetting("Picture", "", 5, "#.#", ".#.", "#.#");
    }

    @Test
    void beginsInTheMiddle() {
        PixelsSetting p = small();
        assertTrue(p.at(1, 1) && p.at(2, 2) && p.at(3, 3));
        assertFalse(p.at(0, 0) || p.at(2, 1) || p.at(-1, 0) || p.at(5, 0));
    }

    @Test
    void savedAndLoaded() {
        PixelsSetting p = small(), other = small();
        p.draw(0, 0, true);
        p.draw(2, 2, false);
        p.draw(9, 9, true);
        assertFalse(p.isDefault());
        assertTrue(other.load(p.save()));
        assertEquals(p.get(), other.get());
        p.reset();
        assertTrue(p.isDefault());
        assertTrue(other.at(0, 0));
    }

    @Test
    void brokenOnes() {
        PixelsSetting p = small();
        for (String bad : new String[] {"5", "[]", "[1,2,3,4,5]", "[\".....\",\".....\",\".....\",\".....\",\"...\"]"}) assertFalse(p.load(JsonParser.parseString(bad)), bad);
        assertTrue(p.isDefault());
    }
}
