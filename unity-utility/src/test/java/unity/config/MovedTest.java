package unity.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class MovedTest {
    private static JsonObject mode(String json) {
        JsonObject data = JsonParser.parseString(json).getAsJsonObject();
        Moved.settings(data);
        return data.getAsJsonObject("base-mode").getAsJsonObject("settings");
    }

    @Test
    void whoeverHadNoCleanLookKeepsTheirOwn() {
        assertEquals("YOUR_OWN", mode("{\"base-mode\":{\"settings\":{\"clean-look\":false}}}").get("setup").getAsString());
    }

    @Test
    void everybodyElseGetsTheNewSetup() {
        assertFalse(mode("{\"base-mode\":{\"settings\":{\"clean-look\":true}}}").has("setup"));
        assertFalse(mode("{}").has("setup"));
    }

    @Test
    void whatWasChosenSinceStays() {
        assertEquals("CLEAN", mode("{\"base-mode\":{\"settings\":{\"clean-look\":false,\"setup\":\"CLEAN\"}}}").get("setup").getAsString());
    }
}
