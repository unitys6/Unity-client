package unity.world.storage;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import unity.config.JsonStore;

/**
 * What was in a container when you last closed it.
 *
 * @param kind   the block, such as "chest"
 * @param name   what it's called when somebody renamed it, or ""
 * @param x2     the other half of a double chest, or the same place again
 * @param size   how many slots it has
 * @param time   when you closed it, in epoch milliseconds
 */
public record Stash(String kind, String name, int x, int y, int z, int x2, int z2, int size, long time, List<Held> items) {
    /** The ender chest: the same wherever you open one. */
    public static final String ENDER = "ender_chest";

    /**
     * One stack.
     *
     * @param data   everything about it, as Minecraft writes items down, or null
     * @param words  what one could look for: names, enchantments, potions. Lower case
     * @param inside what's in it when it's a shulker box or a bundle
     */
    public record Held(int slot, String id, int count, String name, JsonElement data, String words, List<Held> inside) {
        boolean matches(String wanted) {
            return words.contains(wanted);
        }

        JsonObject save() {
            JsonObject json = new JsonObject();
            json.addProperty("slot", slot);
            json.addProperty("id", id);
            json.addProperty("count", count);
            json.addProperty("name", name);
            if (data != null) json.add("data", data);
            json.addProperty("words", words);
            if (!inside.isEmpty()) json.add("inside", all(inside));
            return json;
        }

        static JsonArray all(List<Held> from) {
            JsonArray out = new JsonArray();
            from.forEach(h -> out.add(h.save()));
            return out;
        }

        static List<Held> load(JsonArray from, int deep) {
            List<Held> out = new ArrayList<>();
            for (JsonElement e : from) {
                if (!(e instanceof JsonObject o)) continue;
                String id = JsonStore.string(o, "id", "");
                int count = (int) JsonStore.number(o, "count", 0);
                if (id.isEmpty() || count <= 0) continue;
                out.add(new Held((int) JsonStore.number(o, "slot", 0), id, count, JsonStore.string(o, "name", id), o.get("data"), JsonStore.string(o, "words", id).toLowerCase(Locale.ROOT), deep > 3 ? List.of() : load(JsonStore.array(o, "inside"), deep + 1)));
            }
            return List.copyOf(out);
        }
    }

    public boolean ender() {
        return kind.equals(ENDER);
    }

    public boolean covers(int bx, int by, int bz) {
        return !ender() && y == by && (x == bx && z == bz || x2 == bx && z2 == bz);
    }

    /** How many of what's looked for are in it, boxes inside it included. 0 when there are none. */
    public int count(String wanted) {
        String[] parts = wanted.strip().toLowerCase(Locale.ROOT).split("\\s+");
        return count(items, parts);
    }

    private static int count(List<Held> items, String[] parts) {
        int n = 0;
        for (Held h : items) {
            boolean all = true;
            for (String p : parts) all &= h.matches(p);
            if (all) n += h.count;
            else n += count(h.inside, parts);
        }
        return n;
    }

    JsonObject save() {
        JsonObject json = new JsonObject();
        json.addProperty("kind", kind);
        if (!name.isEmpty()) json.addProperty("name", name);
        json.addProperty("x", x);
        json.addProperty("y", y);
        json.addProperty("z", z);
        if (x2 != x || z2 != z) {
            json.addProperty("x2", x2);
            json.addProperty("z2", z2);
        }
        json.addProperty("size", size);
        json.addProperty("time", time);
        json.add("items", Held.all(items));
        return json;
    }

    static Stash load(JsonObject json) {
        double x = JsonStore.number(json, "x", Double.NaN), y = JsonStore.number(json, "y", Double.NaN), z = JsonStore.number(json, "z", Double.NaN);
        if (Double.isNaN(x) || Double.isNaN(y) || Double.isNaN(z)) return null;
        return new Stash(JsonStore.string(json, "kind", "chest"), JsonStore.string(json, "name", ""), (int) x, (int) y, (int) z, (int) JsonStore.number(json, "x2", x), (int) JsonStore.number(json, "z2", z),
            Math.max(1, Math.min(108, (int) JsonStore.number(json, "size", 27))), (long) JsonStore.number(json, "time", 0), Held.load(JsonStore.array(json, "items"), 0));
    }
}
