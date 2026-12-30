package unity.config;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import unity.UnityClient;

/** The server can only select and order these local HUD changes. */
public enum OnlinePreset {
    METRICS("Performance", "monitor", "Show FPS and ping.", true, "fps", "ping"),
    GEAR("Equipment", "shield", "Show armor and active effects.", true, "armor-hud", "effects"),
    QUIET("Quiet HUD", "sparkles", "Hide FPS, ping, armor and effects.", false, "fps", "ping", "armor-hud", "effects");

    public final String title, icon, about;
    private final boolean enabled;
    private final List<String> modules;

    OnlinePreset(String title, String icon, String about, boolean enabled, String... modules) {
        this.title = title;
        this.icon = icon;
        this.about = about;
        this.enabled = enabled;
        this.modules = List.of(modules);
    }

    public String apply() {
        var config = UnityClient.get().config;
        String problem = config.configs.keep(title);
        if (problem != null) return problem;
        Ready.set(enabled, modules);
        config.configs.current("");
        config.markDirty();
        return null;
    }

    // Canonical JSON only. Never interpret server data as config files, names or commands.
    static List<OnlinePreset> parse(String json) {
        if (json.equals("[]")) return List.of();
        if (!json.matches("\\[[1-3](,[1-3]){0,2}\\]")) throw new IllegalArgumentException();
        List<OnlinePreset> result = new ArrayList<>();
        for (int i = 1; i < json.length(); i += 2) {
            OnlinePreset item = switch (json.charAt(i)) {
                case '1' -> METRICS;
                case '2' -> GEAR;
                case '3' -> QUIET;
                default -> throw new IllegalArgumentException();
            };
            if (result.contains(item)) throw new IllegalArgumentException();
            result.add(item);
        }
        return List.copyOf(result);
    }

    public static CompletableFuture<List<OnlinePreset>> fetch() {
        return CompletableFuture.supplyAsync(() -> {
            var req = HttpRequest.newBuilder(URI.create("https://unitys.pages.dev/configs/v1"))
                .timeout(Duration.ofSeconds(6)).header("User-Agent", "Unity-Presets").GET().build();
            try (var client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER)
                    .connectTimeout(Duration.ofSeconds(4)).build()) {
                var response = client.send(req, HttpResponse.BodyHandlers.ofInputStream());
                try (var body = response.body()) {
                    if (response.statusCode() != 200 || !response.headers().firstValue("Content-Type")
                            .orElse("").equals("application/json")) throw new IllegalArgumentException();
                    return parse(new String(body.readNBytes(8), StandardCharsets.US_ASCII));
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
        }).orTimeout(8, TimeUnit.SECONDS);
    }
}
