package unity.config;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OnlinePresetTest {
    @Test void onlyBuiltInIds() {
        assertEquals(List.of(OnlinePreset.values()), OnlinePreset.parse("[1,2,3]"));
        assertEquals(List.of(OnlinePreset.QUIET, OnlinePreset.GEAR), OnlinePreset.parse("[3,2]"));
        assertTrue(OnlinePreset.parse("[]").isEmpty());
    }

    @Test void rejectsUnknownOrExtraData() {
        for (String bad : List.of("[4]", "[1,1]", "[0]", "[1,2,3]x", "[1,2,3,1]", "{}", "[\"IGN\"]", "[1,null]", "[]\n"))
            assertThrows(IllegalArgumentException.class, () -> OnlinePreset.parse(bad));
    }
}
