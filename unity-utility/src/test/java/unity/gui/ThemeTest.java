package unity.gui;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import unity.gui.themes.Palette;
import unity.gui.themes.Theme;

class ThemeTest {
    @AfterEach
    void reset() {
        Theme.use(Theme.MIDNIGHT);
        Theme.customAccent(0);
    }

    private static Palette loaded(JsonObject json) {
        List<String> skipped = new ArrayList<>();
        Theme.load(json, skipped);
        assertTrue(skipped.isEmpty(), skipped.toString());
        return Theme.palette();
    }

    @Test
    void itIsMidnightUnlessSomebodyChoseOtherwise() {
        Theme.use(Theme.NEON);
        assertSame(Theme.MIDNIGHT, loaded(new JsonObject()));
        assertSame(Theme.MIDNIGHT, Theme.ALL.getFirst());
    }

    @Test
    void everyThemeComesBackAsItWasSaved() {
        for (Palette p : Theme.ALL) {
            Theme.use(p);
            JsonObject json = new JsonObject();
            Theme.save(json);
            Theme.use(Theme.MIDNIGHT);
            assertSame(p, loaded(json));
        }
    }
}
