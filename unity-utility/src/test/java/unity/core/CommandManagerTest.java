package unity.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class CommandManagerTest {
    @Test
    void splitsWordsAndQuotes() {
        assertEquals(List.of("waypoint", "add", "my base", "1", "2", "3"), CommandManager.split("waypoint add \"my base\"  1 2 3"));
        assertEquals(List.of("a", ""), CommandManager.split("a \"\""));
        assertEquals(List.of(), CommandManager.split(""));
    }

    @Test
    void suggestsTheClosestWord() {
        List<String> names = List.of("toggle", "waypoint", "config", "friend");
        assertEquals("toggle", CommandManager.closest("togle", names));
        assertEquals("waypoint", CommandManager.closest("Waypiont", names));
        assertNull(CommandManager.closest("zzzzzz", names));
    }

    @Test
    void readsKeyNames() {
        assertEquals(org.lwjgl.glfw.GLFW.GLFW_KEY_G, Keybind.parse("g"));
        assertEquals(org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_SHIFT, Keybind.parse("right_shift"));
        assertEquals(Keybind.MOUSE + 3, Keybind.parse("mouse4"));
        assertNull(Keybind.parse("no such key"));
    }
}
