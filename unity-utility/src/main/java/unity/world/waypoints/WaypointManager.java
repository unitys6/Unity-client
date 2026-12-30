package unity.world.waypoints;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import unity.UnityClient;
import unity.config.JsonStore;
import unity.core.EventManager;
import unity.core.NotificationManager;
import unity.events.Events;

/** Saved places, one file per world or server. */
public final class WaypointManager {
    private final List<Waypoint> waypoints = new ArrayList<>();
    private Path file;
    private boolean dirty;
    private int clock;

    public void start(EventManager events) {
        events.on(Events.WorldChange.class, e -> enter());
        events.on(Events.Tick.class, e -> {
            if (++clock % 40 == 0) save(false);
        });
    }

    private void enter() {
        Path next = UnityClient.mc().level == null ? null : UnityClient.get().config.folder.resolve("waypoints").resolve(UnityClient.get().session.place() + ".json");
        if (java.util.Objects.equals(next, file)) return;
        save(false);
        waypoints.clear();
        dirty = false;
        file = next;
        if (file == null) return;
        JsonStore.Result result = JsonStore.read(file);
        if (result.state() == JsonStore.State.CORRUPT) {
            UnityClient.get().notifications.post(NotificationManager.Type.ERROR, "Waypoints were damaged", "The file is kept as .corrupt, and a new one was started");
        }
        if (result.json() != null) waypoints.addAll(read(result.json()));
    }

    private static List<Waypoint> read(JsonObject json) {
        List<Waypoint> out = new ArrayList<>();
        for (JsonElement e : JsonStore.array(json, "waypoints")) {
            Waypoint w = e instanceof JsonObject o ? Waypoint.load(o) : null;
            if (w != null) out.add(w);
        }
        return out;
    }

    private static JsonObject write(List<Waypoint> from) {
        JsonArray array = new JsonArray();
        for (Waypoint w : from) array.add(w.save());
        JsonObject json = new JsonObject();
        json.addProperty("format", 1);
        json.add("waypoints", array);
        return json;
    }

    public void save(boolean wait) {
        if (!dirty || file == null) return;
        dirty = false;
        JsonObject json = write(waypoints);
        Path target = file;
        Runnable job = () -> {
            try {
                JsonStore.write(target, json);
            } catch (IOException e) {
                UnityClient.LOG.error("Couldn't save waypoints", e);
            }
        };
        if (wait) job.run();
        else UnityClient.get().workers.io(job);
    }

    /** After editing a waypoint's fields directly. */
    public void changed() {
        dirty = true;
    }

    public List<Waypoint> all() {
        return Collections.unmodifiableList(waypoints);
    }

    public Waypoint find(String name) {
        for (Waypoint w : waypoints) if (w.name.equalsIgnoreCase(name)) return w;
        return null;
    }

    public List<String> categories() {
        TreeSet<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        names.add("General");
        for (Waypoint w : waypoints) names.add(w.category);
        return List.copyOf(names);
    }

    /** Adds a waypoint, says so and plays the sound. */
    public Waypoint add(String name, String category, BlockPos pos, String dimension, int color) {
        Waypoint w = new Waypoint(freeName(name), category, pos.getX(), pos.getY(), pos.getZ(), dimension, color);
        waypoints.add(w);
        dirty = true;
        UnityClient.get().sounds.waypoint();
        UnityClient.get().notifications.post(NotificationManager.Type.SUCCESS, "Waypoint saved", w.name + " at " + w.x + ", " + w.y + ", " + w.z, w.color, 0);
        return w;
    }

    private String freeName(String name) {
        String base = name.isBlank() ? "Waypoint" : name.strip();
        if (base.length() > 36) base = base.substring(0, 36);
        if (find(base) == null) return base;
        int n = 2;
        while (find(base + " " + n) != null) n++;
        return base + " " + n;
    }

    public void remove(Waypoint waypoint) {
        if (waypoints.remove(waypoint)) dirty = true;
    }

    public String exportText() {
        return JsonStore.text(write(waypoints));
    }

    /** Adds the waypoints in exported text that aren't here already. Returns how many, or -1 when it isn't an export. */
    public int importText(String text) {
        JsonObject json = JsonStore.parse(text);
        if (json == null || !json.has("waypoints")) return -1;
        int added = 0;
        for (Waypoint w : read(json)) {
            boolean here = waypoints.stream().anyMatch(o -> o.id.equals(w.id) || o.name.equals(w.name) && o.x == w.x && o.y == w.y && o.z == w.z && o.dimension.equals(w.dimension));
            if (here) continue;
            waypoints.add(w);
            added++;
        }
        if (added > 0) dirty = true;
        return added;
    }

    /** Distance from the player, converting between the Overworld and the Nether; -1 when there's no way to compare. */
    public static double distance(Waypoint w) {
        var player = UnityClient.mc().player;
        String here = UnityClient.get().session.dimension();
        if (player == null || !Portals.linked(w.dimension, here)) return -1;
        double dx = Portals.convert(w.x, w.dimension, here) + 0.5 - player.getX(), dz = Portals.convert(w.z, w.dimension, here) + 0.5 - player.getZ();
        double dy = w.dimension.equals(here) ? w.y - player.getY() : 0;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
