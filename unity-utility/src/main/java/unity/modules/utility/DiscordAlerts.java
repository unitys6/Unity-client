package unity.modules.utility;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import unity.UnityClient;
import unity.config.JsonStore;
import unity.core.NotificationManager;
import unity.core.Session;
import unity.events.Events;
import unity.events.Events.Found.Kind;
import unity.modules.*;
import unity.modules.Module;
import unity.rendering.Snapshot;
import unity.setting.*;
import unity.utils.Webhook;

/**
 * Sends what the finders turn up to a Discord channel of yours, with the coordinates and a picture. The webhook's
 * address stays on your computer, in a file of its own: it isn't part of a profile you may share, nor of the log.
 */
@ModuleInfo(id = "discord-alerts", name = "Discord Alerts", category = Category.UTILITY, icon = "send", since = "1.8", enabled = true, description = "Sends finds to your Discord channel with coordinates and a picture, so you can leave Base Hunter or Auto RTP running. Paste a webhook: in Discord it's under Edit Channel, Integrations, Webhooks.")
public final class DiscordAlerts extends Module {
    public enum Ping { NOBODY, HERE, EVERYONE }

    /** Two finds of a kind this near to each other are one, for so long. */
    private static final int SAME = 64, WAITING = 25, TRIES = 4, WIDTH = 1280;
    private static final long AGAIN = 20 * 60_000L;

    private final TextSetting address = add(new TextSetting("Webhook", "Its address, starting with https://discord.com/api/webhooks/. Whoever has it can post there, so don't show it to anybody.", "", 220).secret());
    private final MultiSetting about = add(new MultiSetting("Send", "What gets a message.", Arrays.stream(Kind.values()).map(k -> k.label).toList(),
        Set.of(Kind.BASE.label, Kind.HIDDEN.label, Kind.CHANGED.label, Kind.ELYTRA.label, Kind.SHIP.label, Kind.PEARL.label, Kind.DEATH.label, Kind.STOPPED.label)));
    private final BoolSetting picture = add(new BoolSetting("Picture", "What you see at that moment, without the HUD.", true));
    private final BoolSetting coords = add(new BoolSetting("Coordinates", "Where it is.", true));
    private final BoolSetting server = add(new BoolSetting("Server name", "Which world or server you're on.", true));
    private final ModeSetting<Ping> ping = add(new ModeSetting<>("Ping", "Whom Discord notifies.", Ping.NOBODY));

    /** @param tries how often it was sent already */
    private record Mail(JsonObject message, byte[] picture, int tries, boolean test) {}

    private final ArrayDeque<Mail> waiting = new ArrayDeque<>();
    private final List<Object[]> told = new ArrayList<>();
    private final Path file = UnityClient.get().config.folder.resolve("discord.json");
    private String saved = "", problem = "";
    private boolean sending;
    private long next;
    private int clock, sent, pictures;

    public DiscordAlerts() {
        saved = JsonStore.string(Objects.requireNonNullElseGet(JsonStore.read(file).json(), JsonObject::new), "webhook", "");
        address.set(saved);
        add(new ActionSetting("Test", "Sends a message to see whether it works.", "Send", this::test));
        on(Events.Found.class, e -> {
            if (about.has(e.kind().label) && Webhook.valid(address.get()) && fresh(e)) announce(e);
        });
        on(Events.Tick.class, e -> {
            if (++clock % 20 == 0 && !address.get().equals(saved)) keep();
            send();
        });
    }

    private void keep() {
        saved = address.get();
        problem = "";
        JsonObject json = new JsonObject();
        json.addProperty("webhook", saved.strip());
        UnityClient.get().workers.io(() -> {
            try {
                JsonStore.write(file, json);
            } catch (IOException error) {
                UnityClient.LOG.warn("Couldn't save the webhook", error);
            }
        });
    }

    private boolean fresh(Events.Found f) {
        long now = System.currentTimeMillis();
        told.removeIf(t -> now - (long) t[4] > AGAIN);
        String where = UnityClient.get().session.place() + UnityClient.get().session.dimension();
        // A player is known by name, everything else by where it is.
        boolean moves = f.kind() == Kind.PLAYER || f.kind() == Kind.STOPPED || f.kind() == Kind.DEATH;
        for (Object[] t : told) if (t[0] == f.kind() && t[5].equals(where) && (moves ? t[3].equals(f.title() + f.what()) && f.kind() != Kind.DEATH : Math.abs((int) t[1] - f.x()) < SAME && Math.abs((int) t[2] - f.z()) < SAME)) return false;
        told.add(new Object[] {f.kind(), f.x(), f.z(), f.title() + f.what(), now, where});
        return true;
    }

    private void announce(Events.Found f) {
        with(message(f.title(), f.what(), f.kind().color, coords.get() ? f.x() + " " + f.y() + " " + f.z() : null), false);
    }

    private void test() {
        if (!isEnabled()) {
            UnityClient.get().notifications.post(NotificationManager.Type.WARNING, name, "Switch it on first");
        } else if (!Webhook.valid(address.get())) {
            UnityClient.get().notifications.post(NotificationManager.Type.WARNING, name, address.get().isBlank() ? "Paste a webhook first" : "That isn't a Discord webhook");
        } else {
            problem = "";
            String at = mc.player == null || !coords.get() ? null : mc.player.getBlockX() + " " + mc.player.getBlockY() + " " + mc.player.getBlockZ();
            with(message("It works", "Finds from Unity Client come here from now on.", 0xFF2589FF, at), true);
        }
    }

    private JsonObject message(String title, String text, int color, String where) {
        JsonObject embed = new JsonObject();
        embed.addProperty("title", clip(title, 200));
        if (!text.isEmpty()) embed.addProperty("description", clip(text, 1500));
        embed.addProperty("color", color & 0xFFFFFF);
        embed.addProperty("timestamp", Instant.now().toString());
        JsonArray fields = new JsonArray();
        if (where != null) fields.add(field("Coordinates", "`" + where + "`"));
        fields.add(field("Dimension", Session.dimensionName(UnityClient.get().session.dimension())));
        if (server.get() && mc.level != null) fields.add(field("Server", clip(UnityClient.get().session.label(), 200)));
        embed.add("fields", fields);
        JsonArray embeds = new JsonArray(), who = new JsonArray();
        embeds.add(embed);
        JsonObject json = new JsonObject();
        if (ping.get() != Ping.NOBODY) {
            json.addProperty("content", ping.get() == Ping.HERE ? "@here" : "@everyone");
            who.add("everyone");
        }
        // Whatever a sign or a name says, nobody else is pinged.
        JsonObject allowed = new JsonObject();
        allowed.add("parse", who);
        json.add("allowed_mentions", allowed);
        json.add("embeds", embeds);
        return json;
    }

    private static JsonObject field(String name, String value) {
        JsonObject f = new JsonObject();
        f.addProperty("name", name);
        f.addProperty("value", value.isBlank() ? "-" : value);
        f.addProperty("inline", true);
        return f;
    }

    private static String clip(String text, int most) {
        return text.length() <= most ? text : text.substring(0, most - 1) + "\u2026";
    }

    /** Takes the picture first, if there's to be one. */
    private void with(JsonObject message, boolean test) {
        if (!picture.get() || mc.level == null) {
            queue(new Mail(message, null, 0, test));
            return;
        }
        Path to = file.resolveSibling("discord-" + pictures++ % 100 + ".png");
        Snapshot.take(to, WIDTH, there -> {
            if (!there) queue(new Mail(message, null, 0, test));
            else UnityClient.get().workers.io(() -> {
                byte[] png = null;
                try {
                    png = Files.readAllBytes(to);
                    Files.deleteIfExists(to);
                } catch (IOException error) {
                    UnityClient.LOG.warn("Couldn't read the picture for Discord", error);
                }
                byte[] image = png;
                mc.execute(() -> {
                    if (image != null) {
                        JsonObject at = new JsonObject();
                        at.addProperty("url", "attachment://view.png");
                        message.getAsJsonArray("embeds").get(0).getAsJsonObject().add("image", at);
                    }
                    queue(new Mail(message, image, 0, test));
                });
            });
        });
    }

    private void queue(Mail mail) {
        waiting.add(mail);
        if (waiting.size() > WAITING) waiting.removeFirst();
    }

    /** One at a time, as Discord wants it. */
    private void send() {
        if (sending || waiting.isEmpty() || System.currentTimeMillis() < next) return;
        Mail mail = waiting.removeFirst();
        sending = true;
        Webhook.post(address.get(), mail.message, mail.picture).thenAccept(answer -> mc.execute(() -> {
            sending = false;
            next = System.currentTimeMillis() + (long) (1000 * Math.max(1.2, answer.pause()));
            if (answer.ok()) {
                sent++;
                problem = "";
                if (mail.test) UnityClient.get().notifications.post(NotificationManager.Type.SUCCESS, name, "It works. Have a look at the channel");
                return;
            }
            if (answer.later() && mail.tries + 1 < TRIES && !mail.test) {
                next = Math.max(next, System.currentTimeMillis() + 5000L * (mail.tries + 1));
                waiting.addFirst(new Mail(mail.message, mail.picture, mail.tries + 1, false));
                return;
            }
            // Once, not for every find after it.
            if (!answer.words().equals(problem) || mail.test) UnityClient.get().notifications.post(NotificationManager.Type.ERROR, name, answer.words());
            problem = answer.words();
            if (!answer.later()) waiting.clear();
        }));
    }

    /** How many messages arrived. */
    public int sent() {
        return sent;
    }

    @Override
    protected void onDisable() {
        waiting.clear();
        told.clear();
    }

    @Override
    public String status() {
        if (address.get().isBlank()) return "no webhook";
        if (!Webhook.valid(address.get())) return "not a webhook";
        if (!problem.isEmpty()) return problem;
        return waiting.isEmpty() ? sent == 0 ? "ready" : sent + " sent" : waiting.size() + " waiting";
    }
}
