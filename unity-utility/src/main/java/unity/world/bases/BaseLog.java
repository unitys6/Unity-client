package unity.world.bases;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import unity.config.JsonStore;

/** The base book of one world or server: finds near to each other are one base. */
public final class BaseLog {
    /** In blocks, to each side. */
    public static final int SAME = 64;
    private final List<Base> bases = new ArrayList<>();
    /** Places you've crossed out. They don't come back by themselves. */
    private final Set<String> crossed = new HashSet<>();

    public List<Base> all() {
        return Collections.unmodifiableList(bases);
    }

    /** The one there, or null. */
    public Base at(int x, int z, String dimension) {
        for (Base b : bases) if (b.dimension.equals(dimension) && Math.abs(b.x - x) < SAME && Math.abs(b.z - z) < SAME) return b;
        return null;
    }

    /**
     * Writes one down.
     *
     * @param yours whether you asked for it, so that it's added even where you've crossed one out
     * @return the new one, or null when it's in the book already or was crossed out
     */
    public Base add(String name, String what, int x, int y, int z, String dimension, long now, boolean yours) {
        Base same = at(x, z, dimension);
        if (same != null) {
            // What's known about it only ever gets more.
            if (what.length() > same.what.length()) same.what = what;
            return null;
        }
        String place = place(x, z, dimension);
        if (yours) crossed.remove(place);
        else if (crossed.contains(place)) return null;
        String free = name;
        for (int n = 2; named(free); n++) free = name + " " + n;
        Base b = new Base(UUID.randomUUID().toString().substring(0, 12), free, what, x, y, z, dimension, now);
        bases.add(b);
        return b;
    }

    private boolean named(String name) {
        return bases.stream().anyMatch(b -> b.name.equalsIgnoreCase(name));
    }

    private static String place(int x, int z, String dimension) {
        return dimension + " " + Math.floorDiv(x, SAME) + " " + Math.floorDiv(z, SAME);
    }

    public void remove(Base base) {
        if (!bases.remove(base)) return;
        // The same find can come out a few blocks off the next time.
        for (int dx = -SAME / 2; dx <= SAME / 2; dx += SAME / 2) for (int dz = -SAME / 2; dz <= SAME / 2; dz += SAME / 2) crossed.add(place(base.x + dx, base.z + dz, base.dimension));
    }

    public JsonObject save() {
        JsonArray all = new JsonArray(), out = new JsonArray();
        for (Base b : bases) all.add(b.save());
        crossed.stream().sorted().forEach(out::add);
        JsonObject json = new JsonObject();
        json.addProperty("format", 1);
        json.add("bases", all);
        json.add("crossed", out);
        return json;
    }

    public static BaseLog load(JsonObject json) {
        BaseLog log = new BaseLog();
        if (json == null) return log;
        for (JsonElement e : JsonStore.array(json, "bases")) {
            Base b = e instanceof JsonObject o ? Base.load(o) : null;
            if (b != null) log.bases.add(b);
        }
        for (JsonElement e : JsonStore.array(json, "crossed")) if (e.isJsonPrimitive()) log.crossed.add(e.getAsString());
        return log;
    }
}
