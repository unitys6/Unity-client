package unity.players;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.config.JsonStore;
import unity.core.EventManager;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.utils.Strangers;

/**
 * DeepScan's memory. Observes players the server is currently sending, remembers what was seen, and keeps
 * direct sightings, estimates, feed data and history strictly apart (see {@link Source}). It can't and
 * doesn't detect anybody in chunks the server hasn't sent.
 */
public final class PlayerIntel {
    /** What DeepScan's settings ask for. */
    public interface Tuning {
        boolean on();

        int intervalTicks();

        double inferSeconds();

        double trailGap();

        boolean alerts(PlayerRecord player);

        /** Whether to say so when somebody goes out of view. */
        boolean farewells(PlayerRecord player);

        /** Where the diagnostic feed is, or "" for none. */
        String feed();
    }

    private final Map<UUID, PlayerRecord> records = new HashMap<>();
    private final DiagnosticFeed feed = new DiagnosticFeed();
    private final AtomicBoolean reading = new AtomicBoolean();
    private Tuning tuning;
    private Path file;
    private boolean dirty;
    private int clock;
    private String feedProblem;

    public void start(EventManager events) {
        events.on(Events.WorldChange.class, e -> enter());
        events.on(Events.Tick.class, e -> tick());
    }

    public void tuning(Tuning tuning) {
        this.tuning = tuning;
    }

    private void enter() {
        for (PlayerRecord r : records.values()) r.direct = false;
        Path next = UnityClient.mc().level == null ? null : UnityClient.get().config.folder.resolve("players").resolve(UnityClient.get().session.place() + ".json");
        if (java.util.Objects.equals(next, file)) return;
        save(false);
        records.clear();
        feedProblem = null;
        file = next;
        if (file == null) return;
        JsonObject json = JsonStore.read(file).json();
        if (json == null) return;
        for (JsonElement e : JsonStore.array(json, "players")) {
            PlayerRecord r = e instanceof JsonObject o ? PlayerRecord.load(o) : null;
            if (r != null) records.put(r.uuid, r);
        }
    }

    private void tick() {
        if (++clock % 600 == 0) save(false);
        if (!tuning.on()) {
            if (clock % 20 == 0) for (PlayerRecord r : records.values()) r.direct = false;
            return;
        }
        int interval = tuning.intervalTicks();
        if (clock % interval == 0) observe(interval);
        if (clock % 40 == 0) readFeed();
    }

    private void observe(int interval) {
        var mc = UnityClient.mc();
        long now = System.currentTimeMillis();
        String dimension = UnityClient.get().session.dimension();
        Set<UUID> here = new HashSet<>();
        for (AbstractClientPlayer player : mc.level.players()) {
            if (player == mc.player) continue;
            // Server NPCs reuse player entities.
            if (!Strangers.person(player)) continue;
            here.add(player.getUUID());
            PlayerRecord r = records.computeIfAbsent(player.getUUID(), id -> new PlayerRecord(id, player.getGameProfile().name()));
            r.name = player.getGameProfile().name();
            boolean appeared = !r.direct;
            if (r.firstSeen == 0) r.firstSeen = now;
            if (appeared) r.sightings++;
            else r.observed += interval * 50L;
            r.direct = true;
            Vec3 moved = player.position().subtract(new Vec3(player.xo, player.yo, player.zo));
            // Smoothed, so one jump or stumble doesn't decide where an estimate goes.
            double k = appeared ? 1 : Math.min(1, 0.15 * interval);
            r.vx += (moved.x - r.vx) * k;
            r.vy += (moved.y - r.vy) * k;
            r.vz += (moved.z - r.vz) * k;
            r.health = player.getHealth();
            r.underground = mc.level.getBrightness(LightLayer.SKY, player.blockPosition().above()) == 0 && mc.level.dimensionType().hasSkyLight();
            r.seen(new PlayerRecord.Point(player.getX(), player.getY(), player.getZ(), dimension, now), tuning.trailGap());
            dirty = true;
            if (appeared && tuning.alerts(r)) {
                UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "New player observation",
                    r.name + " spotted" + (r.underground ? " underground, " : ", ") + Math.round(player.distanceTo(mc.player)) + " m away", r.color != 0 ? r.color : NotificationManager.Type.WARNING.color(), 0);
            }
        }
        for (LocatorBar.Located l : UnityClient.get().locator.unseen()) {
            if (!l.known() || mc.getConnection() == null || mc.getConnection().getPlayerInfo(l.id()) == null) continue;
            PlayerRecord r = records.computeIfAbsent(l.id(), id -> new PlayerRecord(id, l.name()));
            if (r.firstSeen == 0) r.firstSeen = now;
            r.located = new PlayerRecord.Point(l.x(), Double.isNaN(l.y()) ? mc.player.getY() : l.y(), l.z(), dimension, now);
            r.off = l.off();
        }
        for (PlayerRecord r : records.values()) {
            if (!r.direct || here.contains(r.uuid)) continue;
            r.direct = false;
            if (!tuning.farewells(r)) continue;
            boolean online = mc.getConnection() != null && mc.getConnection().getPlayerInfo(r.uuid) != null;
            UnityClient.get().notifications.post(NotificationManager.Type.INFO, "Player out of view", r.name + (!online ? " logged out" : r.pace() < 0.5 ? " left your view" : " left your view, going " + r.heading()), r.color != 0 ? r.color : NotificationManager.Type.INFO.color(), 0);
        }
    }

    private void readFeed() {
        String location = tuning.feed();
        if (location.isEmpty()) {
            feedProblem = null;
            return;
        }
        // One read at a time, however slow the feed is.
        if (!reading.compareAndSet(false, true)) return;
        String server = UnityClient.get().session.label();
        Path at = file;
        UnityClient.get().workers.io(() -> {
            DiagnosticFeed.Reading result;
            try {
                result = feed.read(location, server);
            } finally {
                reading.set(false);
            }
            UnityClient.mc().execute(() -> {
                if (file != at) return;
                feedProblem = result.problem();
                for (DiagnosticFeed.Entry e : result.entries()) records.computeIfAbsent(e.uuid(), id -> new PlayerRecord(id, e.name())).diagnostic = e.point();
            });
        });
    }

    /** Why the diagnostic feed isn't being used, or null. */
    public String feedProblem() {
        return feedProblem;
    }

    public Collection<PlayerRecord> all() {
        return records.values();
    }

    public PlayerRecord get(UUID uuid) {
        return records.get(uuid);
    }

    public PlayerRecord find(String name) {
        for (PlayerRecord r : records.values()) if (r.name.equalsIgnoreCase(name)) return r;
        return null;
    }

    /** The record for a player, made if this is the first anyone's heard of them. */
    public PlayerRecord remember(UUID uuid, String name) {
        dirty = true;
        return records.computeIfAbsent(uuid, id -> new PlayerRecord(id, name));
    }

    public boolean friend(UUID uuid) {
        PlayerRecord r = records.get(uuid);
        return r != null && r.friend;
    }

    public List<PlayerRecord> friends() {
        return records.values().stream().filter(r -> r.friend).sorted(java.util.Comparator.comparing(r -> r.name.toLowerCase(java.util.Locale.ROOT))).toList();
    }

    public Source source(PlayerRecord r) {
        return r.source(System.currentTimeMillis(), tuning.inferSeconds());
    }

    public void forget(PlayerRecord r) {
        records.remove(r.uuid);
        dirty = true;
    }

    /** After editing a record's note, colour or flags. */
    public void changed() {
        dirty = true;
    }

    public void save(boolean wait) {
        if (!dirty || file == null) return;
        dirty = false;
        JsonArray players = new JsonArray();
        for (PlayerRecord r : records.values()) players.add(r.save());
        JsonObject json = new JsonObject();
        json.addProperty("format", 1);
        json.add("players", players);
        Path target = file;
        Runnable job = () -> {
            try {
                JsonStore.write(target, json);
            } catch (IOException e) {
                UnityClient.LOG.error("Couldn't save player records", e);
            }
        };
        if (wait) job.run();
        else UnityClient.get().workers.io(job);
    }
}
