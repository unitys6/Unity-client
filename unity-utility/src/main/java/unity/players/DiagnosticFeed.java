package unity.players;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import unity.config.JsonStore;

/**
 * Player positions exported by a server you run, from a file or an http(s) address. The format:
 *
 * <pre>{"format": 1, "server": "play.example.net", "players": [
 *   {"uuid": "...", "name": "...", "x": 0, "y": 64, "z": 0, "dimension": "minecraft:overworld", "time": 1700000000000}]}</pre>
 *
 * {@code server} must name the server you're on, so a feed can't be mixed up with somewhere else.
 */
final class DiagnosticFeed {
    record Entry(UUID uuid, String name, PlayerRecord.Point point) {}

    /** {@code problem} is null when the feed was read. */
    record Reading(List<Entry> entries, String problem) {}

    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private HttpClient http;

    /** Runs on the IO thread. */
    Reading read(String location, String server) {
        try {
            String text;
            if (location.startsWith("http://") || location.startsWith("https://")) {
                if (http == null) http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
                HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create(location)).timeout(Duration.ofSeconds(8)).build(), HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() != 200) return new Reading(List.of(), "The feed answered with status " + response.statusCode());
                text = response.body();
            } else {
                Path file = Path.of(location);
                if (!Files.isRegularFile(file)) return new Reading(List.of(), "There's no feed file at that path");
                if (Files.size(file) > MAX_BYTES) return new Reading(List.of(), "The feed file is too large");
                text = Files.readString(file);
            }
            return parse(text, server);
        } catch (IOException | IllegalArgumentException e) {
            return new Reading(List.of(), "Couldn't read the feed: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Reading(List.of(), "Stopped");
        }
    }

    static Reading parse(String text, String server) {
        JsonObject json = JsonStore.parse(text);
        if (json == null || JsonStore.number(json, "format", 0) != 1) return new Reading(List.of(), "That isn't a format 1 player feed");
        String stated = JsonStore.string(json, "server", "");
        if (!stated.equalsIgnoreCase(server)) return new Reading(List.of(), "The feed is for \"" + stated + "\", and this is \"" + server + "\"");
        List<Entry> entries = new ArrayList<>();
        for (JsonElement e : JsonStore.array(json, "players")) {
            if (!(e instanceof JsonObject o)) continue;
            PlayerRecord.Point point = PlayerRecord.point(o);
            try {
                if (point != null) entries.add(new Entry(UUID.fromString(JsonStore.string(o, "uuid", "")), JsonStore.string(o, "name", "?"), point));
            } catch (IllegalArgumentException badUuid) {
                // Skip just this player.
            }
        }
        return new Reading(entries, null);
    }
}
