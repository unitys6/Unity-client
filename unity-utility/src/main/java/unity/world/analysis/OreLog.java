package unity.world.analysis;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import unity.UnityClient;
import unity.config.JsonStore;

/** What OreWatch counted in one dimension, day by day. Amounts only: no ore's place is ever written down. */
public final class OreLog {
    /**
     * @param day    days since 1 January 1970, by your clock
     * @param chunks how many were counted that day
     * @param ores   all their ores together, by name
     */
    public record Day(long day, int chunks, Map<String, Integer> ores) {
        public double perChunk(String ore) {
            return chunks == 0 ? 0 : ores.getOrDefault(ore, 0) / (double) chunks;
        }
    }

    private static final int MOST = 400;
    private final Path file;
    private final TreeMap<Long, Day> days = new TreeMap<>();
    private boolean dirty;

    public OreLog(Path file) {
        this.file = file;
    }

    /** IO thread. */
    public void open() {
        JsonObject json = JsonStore.read(file).json();
        if (json == null) return;
        for (JsonElement e : JsonStore.array(json, "days")) {
            if (!(e instanceof JsonObject o)) continue;
            Map<String, Integer> ores = new TreeMap<>();
            JsonObject counts = JsonStore.object(o, "ores");
            for (String name : counts.keySet()) ores.put(name, (int) JsonStore.number(counts, name, 0));
            add(new Day((long) JsonStore.number(o, "day", 0), (int) JsonStore.number(o, "chunks", 0), ores));
        }
    }

    private synchronized void add(Day more) {
        days.merge(more.day, more, (a, b) -> {
            Map<String, Integer> ores = new TreeMap<>(a.ores);
            b.ores.forEach((name, n) -> ores.merge(name, n, Integer::sum));
            return new Day(a.day, a.chunks + b.chunks, ores);
        });
        while (days.size() > MOST) days.pollFirstEntry();
    }

    /** Counts a chunk for today. Ores a server disguises are left out. */
    public synchronized void count(ChunkReport r) {
        if (r.obfuscated) return;
        Map<String, Integer> ores = new TreeMap<>();
        for (String name : r.ores.keySet()) ores.put(name, r.ore(name));
        add(new Day(LocalDate.now().toEpochDay(), 1, ores));
        dirty = true;
    }

    /** Oldest first. */
    public synchronized List<Day> days() {
        return List.copyOf(days.values());
    }

    /** IO thread. */
    public void save() {
        JsonArray all = new JsonArray();
        synchronized (this) {
            if (!dirty) return;
            dirty = false;
            for (Day d : days.values()) {
                JsonObject o = new JsonObject(), ores = new JsonObject();
                o.addProperty("day", d.day);
                o.addProperty("chunks", d.chunks);
                d.ores.forEach(ores::addProperty);
                o.add("ores", ores);
                all.add(o);
            }
        }
        JsonObject json = new JsonObject();
        json.add("days", all);
        try {
            JsonStore.write(file, json);
        } catch (IOException e) {
            UnityClient.LOG.warn("Couldn't save the ore log", e);
        }
    }
}
