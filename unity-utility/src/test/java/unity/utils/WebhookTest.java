package unity.utils;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class WebhookTest {
    private static final String KEY = "aB3_-".repeat(13) + "xyz";

    @Test
    void onlyDiscordOrThisComputer() {
        for (String good : new String[] {"https://discord.com/api/webhooks/123456789012345678/" + KEY, "  https://discord.com/api/webhooks/123456789012345678/" + KEY + "\n", "https://ptb.discord.com/api/v10/webhooks/123456789012345678/" + KEY,
            "https://discordapp.com/api/webhooks/123456789012345678/" + KEY + "?thread_id=99887766554433", "http://localhost:8080/hook", "http://127.0.0.1:5001/a/b?c=d"}) assertTrue(Webhook.valid(good), good);
        for (String bad : new String[] {"", "discord", "http://discord.com/api/webhooks/123456789012345678/" + KEY, "https://discord.com.evil.example/api/webhooks/123456789012345678/" + KEY, "https://evil.example/https://discord.com/api/webhooks/123456789012345678/" + KEY,
            "https://discord.com/channels/1/2", "https://discord.com/api/webhooks/123456789012345678/", "https://user@discord.com/api/webhooks/123456789012345678/" + KEY, "http://localhost.evil.example/hook", "http://localhost:80@evil.example/hook", "https://example.com/hook"}) assertFalse(Webhook.valid(bad), bad);
    }

    @Test
    void hardlyAnythingOfItIsShown() {
        String masked = Webhook.masked("https://discord.com/api/webhooks/123456789012345678/" + KEY);
        assertEquals(12, masked.length());
        assertTrue(masked.endsWith(KEY.substring(KEY.length() - 4)));
        assertEquals("", Webhook.masked("  "));
    }

    private record Got(String type, byte[] body) {}

    private static Webhook.Answer send(int status, String later, byte[] picture, AtomicReference<Got> got) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/hook", e -> {
            got.set(new Got(e.getRequestHeaders().getFirst("Content-Type"), e.getRequestBody().readAllBytes()));
            if (later != null) e.getResponseHeaders().add("Retry-After", later);
            e.sendResponseHeaders(status, -1);
            e.close();
        });
        server.start();
        try {
            JsonObject m = new JsonObject();
            m.addProperty("content", "Gr\u00fc\u00dfe");
            return Webhook.post("http://127.0.0.1:" + server.getAddress().getPort() + "/hook", m, picture).get(20, TimeUnit.SECONDS);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void sendsWhatItShould() throws Exception {
        AtomicReference<Got> got = new AtomicReference<>();
        Webhook.Answer a = send(204, null, null, got);
        assertTrue(a.ok());
        assertEquals("application/json", got.get().type);
        assertEquals("{\"content\":\"Gr\u00fc\u00dfe\"}", new String(got.get().body, StandardCharsets.UTF_8));
        byte[] picture = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 0, -1};
        assertTrue(send(200, null, picture, got).ok());
        String edge = got.get().type.replace("multipart/form-data; boundary=", ""), body = new String(got.get().body, StandardCharsets.ISO_8859_1);
        String[] parts = body.split("--" + edge, -1);
        assertEquals(4, parts.length, body);
        assertTrue(parts[1].contains("name=\"payload_json\"") && parts[1].contains("{\"content\":"));
        assertTrue(parts[2].endsWith("\r\n\r\n" + new String(picture, StandardCharsets.ISO_8859_1) + "\r\n"), parts[2]);
        assertEquals("--\r\n", parts[3]);
    }

    @Test
    void saysWhetherToTryAgain() throws Exception {
        AtomicReference<Got> got = new AtomicReference<>();
        Webhook.Answer busy = send(429, "2.5", null, got), gone = send(404, null, null, got), ill = send(502, "nonsense", null, got);
        assertTrue(busy.later() && !busy.ok() && busy.pause() == 2.5);
        assertTrue(!gone.later() && !gone.ok() && gone.words().contains("webhook"));
        assertTrue(ill.later() && ill.pause() == 5);
        Webhook.Answer nobody = Webhook.post("http://127.0.0.1:1/hook", new JsonObject(), null).get(20, TimeUnit.SECONDS);
        assertTrue(nobody.status() == 0 && nobody.later());
        assertEquals(404, Webhook.post("https://example.com/hook", new JsonObject(), null).get().status(), "never sent anywhere else");
    }
}
