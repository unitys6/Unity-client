package unity.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * JSON files that survive trouble: written beside the target then moved over it, so a crash never leaves
 * half a file; one that can't be read is kept as {@code *.corrupt} for inspection.
 */
public final class JsonStore {
    private static final Gson PRETTY = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** What reading a file came to. {@code json} is null unless {@code state} is OK. */
    public record Result(State state, JsonObject json) {}

    public enum State { OK, MISSING, CORRUPT }

    private JsonStore() {}

    public static Result read(Path file) {
        if (!Files.exists(file)) return new Result(State.MISSING, null);
        try {
            JsonObject json = parse(Files.readString(file, StandardCharsets.UTF_8));
            if (json != null) return new Result(State.OK, json);
        } catch (IOException e) {
            // Handled below, like any other unreadable file.
        }
        try {
            Files.move(file, file.resolveSibling(file.getFileName() + ".corrupt"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            // The next save replaces it.
        }
        return new Result(State.CORRUPT, null);
    }

    /** The object in a piece of text, or null if it isn't one. */
    public static JsonObject parse(String text) {
        try {
            JsonElement parsed = JsonParser.parseString(text);
            return parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        } catch (JsonParseException | IllegalStateException e) {
            return null;
        }
    }

    public static String text(JsonElement json) {
        return PRETTY.toJson(json);
    }

    public static void write(Path file, JsonElement json) throws IOException {
        writeText(file, text(json));
    }

    public static void writeText(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temporary, text, StandardCharsets.UTF_8);
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
    }

    // Lenient getters: a missing or mistyped member gives the fallback.

    public static String string(JsonObject json, String key, String fallback) {
        return json.get(key) instanceof com.google.gson.JsonPrimitive p && p.isString() ? p.getAsString() : fallback;
    }

    public static double number(JsonObject json, String key, double fallback) {
        return json.get(key) instanceof com.google.gson.JsonPrimitive p && p.isNumber() && Double.isFinite(p.getAsDouble()) ? p.getAsDouble() : fallback;
    }

    public static boolean bool(JsonObject json, String key, boolean fallback) {
        return json.get(key) instanceof com.google.gson.JsonPrimitive p && p.isBoolean() ? p.getAsBoolean() : fallback;
    }

    public static JsonObject object(JsonObject json, String key) {
        return json.get(key) instanceof JsonObject o ? o : new JsonObject();
    }

    public static com.google.gson.JsonArray array(JsonObject json, String key) {
        return json.get(key) instanceof com.google.gson.JsonArray a ? a : new com.google.gson.JsonArray();
    }
}
