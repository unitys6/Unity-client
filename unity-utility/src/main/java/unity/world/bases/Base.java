package unity.world.bases;

import com.google.gson.JsonObject;
import java.util.UUID;
import unity.config.JsonStore;

/** One entry of the base book. */
public final class Base {
    public final String id;
    /** What you call it, and what you wrote about it. */
    public String name, note;
    /** What was found there. */
    public String what;
    public int x, y, z;
    public final String dimension;
    /** When it was found, and when you were there, in epoch milliseconds. 0 for never. */
    public final long found;
    public long visited;
    /** The name of its picture in the book's folder, or "", and how far away that was taken from. */
    public String picture = "";
    public double from = Double.MAX_VALUE;

    Base(String id, String name, String what, int x, int y, int z, String dimension, long found) {
        this.id = id;
        this.name = name;
        this.what = what;
        this.x = x;
        this.y = y;
        this.z = z;
        this.dimension = dimension;
        this.found = found;
        note = "";
    }

    JsonObject save() {
        JsonObject json = new JsonObject();
        json.addProperty("id", id);
        json.addProperty("name", name);
        json.addProperty("what", what);
        json.addProperty("note", note);
        json.addProperty("x", x);
        json.addProperty("y", y);
        json.addProperty("z", z);
        json.addProperty("dimension", dimension);
        json.addProperty("found", found);
        json.addProperty("visited", visited);
        if (!picture.isEmpty()) {
            json.addProperty("picture", picture);
            json.addProperty("from", from);
        }
        return json;
    }

    /** Null when the entry has no usable position. */
    static Base load(JsonObject json) {
        double x = JsonStore.number(json, "x", Double.NaN), z = JsonStore.number(json, "z", Double.NaN);
        if (Double.isNaN(x) || Double.isNaN(z) || Math.abs(x) > 3.2e7 || Math.abs(z) > 3.2e7) return null;
        Base b = new Base(JsonStore.string(json, "id", UUID.randomUUID().toString()), JsonStore.string(json, "name", "Base"), JsonStore.string(json, "what", ""),
            (int) x, (int) JsonStore.number(json, "y", 64), (int) z, JsonStore.string(json, "dimension", "minecraft:overworld"), (long) JsonStore.number(json, "found", 0));
        b.note = JsonStore.string(json, "note", "");
        b.visited = (long) JsonStore.number(json, "visited", 0);
        String picture = JsonStore.string(json, "picture", "");
        // Only ever a file of its own, whatever the book says.
        if (picture.matches("[A-Za-z0-9_-]{1,60}\\.png")) {
            b.picture = picture;
            b.from = JsonStore.number(json, "from", 0);
        }
        return b;
    }
}
