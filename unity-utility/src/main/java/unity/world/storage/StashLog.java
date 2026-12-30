package unity.world.storage;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import unity.config.JsonStore;

/** The containers you've opened in one dimension. */
public final class StashLog {
    /** More than this, and those you haven't opened for the longest go. */
    private static final int MOST = 4000;
    private final List<Stash> all = new ArrayList<>();

    public List<Stash> all() {
        return Collections.unmodifiableList(all);
    }

    public Stash at(int x, int y, int z) {
        for (Stash s : all) if (s.covers(x, y, z)) return s;
        return null;
    }

    /** Puts it in, in place of what was known about the same blocks. */
    public void put(Stash s) {
        all.removeIf(o -> s.ender() ? o.ender() : o.covers(s.x(), s.y(), s.z()) || o.covers(s.x2(), s.y(), s.z2()));
        all.add(s);
        if (all.size() > MOST) all.remove(all.stream().min(Comparator.comparingLong(Stash::time)).orElseThrow());
    }

    /** One that's been broken. Returns whether there was one. */
    public boolean remove(int x, int y, int z) {
        return all.removeIf(s -> s.covers(x, y, z));
    }

    public boolean remove(Stash s) {
        return all.remove(s);
    }

    public JsonObject save() {
        JsonArray out = new JsonArray();
        for (Stash s : all) out.add(s.save());
        JsonObject json = new JsonObject();
        json.addProperty("format", 1);
        json.add("chests", out);
        return json;
    }

    public static StashLog load(JsonObject json) {
        StashLog log = new StashLog();
        if (json == null) return log;
        for (JsonElement e : JsonStore.array(json, "chests")) {
            Stash s = e instanceof JsonObject o ? Stash.load(o) : null;
            if (s != null) log.all.add(s);
        }
        return log;
    }
}
