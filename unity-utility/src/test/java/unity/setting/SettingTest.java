package unity.setting;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SettingTest {
    private enum Way { LEFT, RIGHT_NOW }

    @Test
    void numbersStayInRangeAndOnSteps() {
        NumberSetting n = new NumberSetting("Range", "", 10, 0, 100, 5, " m");
        n.set(52.4);
        assertEquals(50, n.get());
        n.set(1e9);
        assertEquals(100, n.get());
        n.set(-3.0);
        assertEquals(0, n.get());
        assertEquals("0 m", n.display());
        assertFalse(n.load(JsonParser.parseString("\"many\"")));
        assertEquals(0, n.get());
        n.reset();
        assertTrue(n.isDefault());
    }

    @Test
    void everythingSurvivesSaving() {
        ColorSetting c = new ColorSetting("Colour", "", 0xFF112233);
        c.set(0x80ABCDEF);
        ColorSetting c2 = new ColorSetting("Colour", "", 0);
        assertTrue(c2.load(c.save()));
        assertEquals(0x80ABCDEF, c2.get());
        ModeSetting<Way> m = new ModeSetting<>("Way", "", Way.LEFT), m2 = new ModeSetting<>("Way", "", Way.LEFT);
        m.setIndex(1);
        assertTrue(m2.load(m.save()));
        assertEquals(Way.RIGHT_NOW, m2.get());
        assertEquals(List.of("Left", "Right now"), m.labels());
        MultiSetting s = new MultiSetting("Kinds", "", List.of("a", "b", "c"), Set.of("a")), s2 = new MultiSetting("Kinds", "", List.of("a", "b", "c"), Set.of("a"));
        s.toggle("c");
        s.toggle("a");
        assertTrue(s2.load(s.save()));
        assertEquals(Set.of("c"), s2.get());
        assertTrue(s2.load(JsonParser.parseString("[\"b\", \"gone\", 3]")));
        assertEquals(Set.of("b"), s2.get());
        BoolSetting b = new BoolSetting("On", "", false);
        assertFalse(b.load(JsonParser.parseString("3")));
        assertTrue(b.load(JsonParser.parseString("true")) && b.get());
        TextSetting t = new TextSetting("Text", "", "", 4);
        t.set("too long");
        assertEquals(4, t.get().length());
    }

    @Test
    void parsesColours() {
        assertEquals(0xFF2589FF, ColorSetting.parse("#2589ff"));
        assertEquals(0x802589FF, ColorSetting.parse("802589FF"));
        assertNull(ColorSetting.parse("#12"));
        assertNull(ColorSetting.parse("blue"));
    }
}
