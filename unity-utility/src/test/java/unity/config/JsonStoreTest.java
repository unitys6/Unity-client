package unity.config;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JsonStoreTest {
    @Test
    void writesAndReads(@TempDir Path folder) throws Exception {
        JsonObject json = new JsonObject();
        json.addProperty("name", "Größe ☾");
        json.addProperty("n", 4.5);
        Path file = folder.resolve("deep/er/file.json");
        JsonStore.write(file, json);
        JsonStore.Result back = JsonStore.read(file);
        assertEquals(JsonStore.State.OK, back.state());
        assertEquals(json, back.json());
        try (var files = Files.list(file.getParent())) {
            assertEquals(1, files.count(), "no temporary files stay behind");
        }
    }

    @Test
    void keepsDamagedFilesAside(@TempDir Path folder) throws Exception {
        Path file = folder.resolve("a.json");
        Files.writeString(file, "{\"half\": ");
        assertEquals(JsonStore.State.CORRUPT, JsonStore.read(file).state());
        assertFalse(Files.exists(file));
        assertEquals("{\"half\": ", Files.readString(folder.resolve("a.json.corrupt")));
        assertEquals(JsonStore.State.MISSING, JsonStore.read(file).state());
    }

    @Test
    void gettersForgiveWrongTypes() {
        JsonObject json = JsonStore.parse("{\"a\": \"text\", \"b\": 3, \"c\": true, \"d\": null, \"e\": []}");
        assertEquals("x", JsonStore.string(json, "b", "x"));
        assertEquals(7, JsonStore.number(json, "a", 7));
        assertTrue(JsonStore.bool(json, "d", true));
        assertTrue(JsonStore.object(json, "e").isEmpty());
        assertNull(JsonStore.parse("[1, 2]"));
        assertNull(JsonStore.parse("nonsense {"));
    }

    @Test
    void checksProfileNames() {
        assertTrue(Profiles.validName("My PvP-setup_2"));
        for (String bad : new String[] {"", " x", "../up", "a/b", "a.b", "x".repeat(33)}) assertFalse(Profiles.validName(bad), bad);
    }
}
