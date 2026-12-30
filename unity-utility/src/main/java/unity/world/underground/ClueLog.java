package unity.world.underground;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import unity.config.JsonStore;
import unity.world.analysis.ChunkReport;

/** Clues noticed in one world, by chunk. Repeats in the same spot are counted, not listed again. Client thread only. */
public final class ClueLog {
    static final int LIMIT = 2000;
    private static final int NEAR = 4;
    private static final long TOGETHER = 120_000;
    private final Map<Long, List<Clue>> byChunk = new HashMap<>();
    private int size;
    boolean dirty;

    /** Adds a clue, and returns it as it's kept: with its count, when it's another of the same. */
    public Clue add(Clue clue) {
        dirty = true;
        List<Clue> here = byChunk.computeIfAbsent(ChunkReport.key(clue.x() >> 4, clue.z() >> 4), k -> new ArrayList<>());
        for (int i = here.size() - 1; i >= 0; i--) {
            Clue old = here.get(i);
            if (old.kind() == clue.kind() && old.dimension().equals(clue.dimension()) && clue.time() - old.time() < TOGETHER
                && Math.abs(old.x() - clue.x()) <= NEAR && Math.abs(old.y() - clue.y()) <= NEAR && Math.abs(old.z() - clue.z()) <= NEAR) {
                Clue merged = old.again(clue.time(), clue.confidence(), clue.detail());
                here.set(i, merged);
                return merged;
            }
        }
        here.add(clue);
        if (++size > LIMIT) trim();
        return clue;
    }

    private void trim() {
        long cutoff = all().stream().mapToLong(Clue::time).sorted().skip(LIMIT / 10).findFirst().orElse(0);
        for (List<Clue> list : byChunk.values()) list.removeIf(c -> c.time() < cutoff);
        byChunk.values().removeIf(List::isEmpty);
        size = byChunk.values().stream().mapToInt(List::size).sum();
    }

    public List<Clue> in(int cx, int cz) {
        return byChunk.getOrDefault(ChunkReport.key(cx, cz), List.of());
    }

    public List<Clue> all() {
        List<Clue> out = new ArrayList<>();
        byChunk.values().forEach(out::addAll);
        return out;
    }

    public void clear() {
        dirty |= size > 0;
        byChunk.clear();
        size = 0;
    }

    public JsonObject save() {
        JsonArray list = new JsonArray();
        for (Clue c : all()) {
            JsonObject o = new JsonObject();
            o.addProperty("kind", c.kind().name());
            o.addProperty("time", c.time());
            o.addProperty("dimension", c.dimension());
            o.addProperty("x", c.x());
            o.addProperty("y", c.y());
            o.addProperty("z", c.z());
            o.addProperty("confidence", Math.round(c.confidence() * 100) / 100.0);
            o.addProperty("count", c.count());
            o.addProperty("detail", c.detail());
            list.add(o);
        }
        JsonObject json = new JsonObject();
        json.addProperty("format", 1);
        json.add("clues", list);
        return json;
    }

    public void load(JsonObject json) {
        if (json == null) return;
        for (JsonElement e : JsonStore.array(json, "clues")) {
            if (!(e instanceof JsonObject o) || size >= LIMIT) continue;
            try {
                Clue c = new Clue(Clue.Kind.valueOf(JsonStore.string(o, "kind", "")), (long) JsonStore.number(o, "time", 0), JsonStore.string(o, "dimension", ""), (int) JsonStore.number(o, "x", 0),
                    (int) JsonStore.number(o, "y", 0), (int) JsonStore.number(o, "z", 0), (float) Math.max(0, Math.min(1, JsonStore.number(o, "confidence", 0))), Math.max(1, (int) JsonStore.number(o, "count", 1)), JsonStore.string(o, "detail", ""));
                byChunk.computeIfAbsent(ChunkReport.key(c.x() >> 4, c.z() >> 4), k -> new ArrayList<>()).add(c);
                size++;
            } catch (IllegalArgumentException unknownKind) {
                // Skip just this one.
            }
        }
    }
}
