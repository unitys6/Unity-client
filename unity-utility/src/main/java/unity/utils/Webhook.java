package unity.utils;

import com.google.gson.JsonObject;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

/**
 * Posts to a Discord webhook. Its address is a secret, as anybody who has it can post there: it never goes into the log
 * or into an error message.
 */
public final class Webhook {
    private static final Pattern DISCORD = Pattern.compile("https://(?:(?:ptb|canary)\\.)?discord(?:app)?\\.com/api/(?:v\\d{1,2}/)?webhooks/\\d{5,25}/[\\w-]{20,120}(?:\\?thread_id=\\d{5,25})?");
    /** A relay of your own on the same computer. */
    private static final Pattern HERE = Pattern.compile("http://(?:localhost|127\\.0\\.0\\.1)(?::\\d{1,5})?/[\\w/?=&.-]*");
    private static HttpClient client;

    /**
     * How it went.
     *
     * @param status HTTP's number, or 0 when nothing came back
     * @param pause  how many seconds to leave it alone, when it asks for that
     */
    public record Answer(int status, double pause) {
        public boolean ok() {
            return status >= 200 && status < 300;
        }

        /** Whether the same thing may work later. */
        public boolean later() {
            return status == 0 || status == 429 || status >= 500;
        }

        public String words() {
            return switch (status) {
                case 0 -> "Discord can't be reached";
                case 401, 403, 404 -> "Discord doesn't know this webhook. It may have been deleted";
                case 413 -> "The picture is too large";
                case 429 -> "Too many at once";
                default -> ok() ? "Sent" : "Discord answered " + status;
            };
        }
    }

    private Webhook() {}

    public static boolean valid(String address) {
        String a = address.strip();
        return DISCORD.matcher(a).matches() || HERE.matcher(a).matches();
    }

    /** The end of it, enough to tell two apart. */
    public static String masked(String address) {
        String a = address.strip();
        return a.isEmpty() ? "" : "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022" + a.substring(Math.max(0, a.length() - 4));
    }

    /** @param picture a PNG to go with it, or null. The message can show it as {@code attachment://view.png} */
    public static CompletableFuture<Answer> post(String address, JsonObject message, byte[] picture) {
        if (!valid(address)) return CompletableFuture.completedFuture(new Answer(404, 0));
        String edge = "unity-" + UUID.randomUUID();
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(address.strip())).timeout(Duration.ofSeconds(20)).header("User-Agent", "UnityUtility");
        if (picture == null) request.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(message.toString()));
        else request.header("Content-Type", "multipart/form-data; boundary=" + edge).POST(HttpRequest.BodyPublishers.ofByteArray(parts(edge, message, picture)));
        return client().sendAsync(request.build(), HttpResponse.BodyHandlers.discarding()).handle((r, error) -> {
            if (error != null) return new Answer(0, 0);
            return new Answer(r.statusCode(), r.headers().firstValue("Retry-After").map(Webhook::seconds).orElse(0.0));
        });
    }

    private static double seconds(String text) {
        try {
            return Math.max(0, Math.min(3600, Double.parseDouble(text)));
        } catch (NumberFormatException e) {
            return 5;
        }
    }

    static byte[] parts(String edge, JsonObject message, byte[] picture) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(picture.length + 2048);
        text(out, "--" + edge + "\r\nContent-Disposition: form-data; name=\"payload_json\"\r\nContent-Type: application/json\r\n\r\n" + message + "\r\n");
        text(out, "--" + edge + "\r\nContent-Disposition: form-data; name=\"files[0]\"; filename=\"view.png\"\r\nContent-Type: image/png\r\n\r\n");
        out.writeBytes(picture);
        text(out, "\r\n--" + edge + "--\r\n");
        return out.toByteArray();
    }

    private static void text(ByteArrayOutputStream out, String text) {
        out.writeBytes(text.getBytes(StandardCharsets.UTF_8));
    }

    private static synchronized HttpClient client() {
        if (client == null) client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NEVER).build();
        return client;
    }
}
