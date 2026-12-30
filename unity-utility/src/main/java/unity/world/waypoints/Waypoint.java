package unity.world.waypoints;

import com.google.gson.JsonObject;
import java.util.UUID;
import unity.config.JsonStore;
import unity.setting.ColorSetting;

public final class Waypoint {
    public static final int[] COLORS = {0xFF2589FF, 0xFF3DD68C, 0xFFF5B83D, 0xFFF2555A, 0xFFB49CFF, 0xFF5DE8D4, 0xFFFF8FC7, 0xFFF1F5FC};

    public final String id;
    public String name;
    public String category;
    public int x, y, z;
    public String dimension;
    public int color;
    public boolean visible = true;
    public final long created;

    public Waypoint(String name, String category, int x, int y, int z, String dimension, int color) {
        this(UUID.randomUUID().toString(), name, category, x, y, z, dimension, color, System.currentTimeMillis());
    }

    private Waypoint(String id, String name, String category, int x, int y, int z, String dimension, int color, long created) {
        this.id = id;
        this.name = name;
        this.category = category;
        this.x = x;
        this.y = y;
        this.z = z;
        this.dimension = dimension;
        this.color = color;
        this.created = created;
    }

    JsonObject save() {
        JsonObject json = new JsonObject();
        json.addProperty("id", id);
        json.addProperty("name", name);
        json.addProperty("category", category);
        json.addProperty("x", x);
        json.addProperty("y", y);
        json.addProperty("z", z);
        json.addProperty("dimension", dimension);
        json.addProperty("color", String.format("#%06X", color & 0xFFFFFF));
        json.addProperty("visible", visible);
        json.addProperty("created", created);
        return json;
    }

    /** Null when the entry has no usable name or position. */
    static Waypoint load(JsonObject json) {
        String name = JsonStore.string(json, "name", "").strip();
        double x = JsonStore.number(json, "x", Double.NaN), y = JsonStore.number(json, "y", 64), z = JsonStore.number(json, "z", Double.NaN);
        if (name.isEmpty() || Double.isNaN(x) || Double.isNaN(z) || Math.abs(x) > 3.2e7 || Math.abs(z) > 3.2e7) return null;
        Integer color = ColorSetting.parse(JsonStore.string(json, "color", "#2589FF"));
        Waypoint w = new Waypoint(JsonStore.string(json, "id", UUID.randomUUID().toString()), name.length() > 40 ? name.substring(0, 40) : name, JsonStore.string(json, "category", "General"),
            (int) x, (int) y, (int) z, JsonStore.string(json, "dimension", "minecraft:overworld"), color == null ? COLORS[0] : color, (long) JsonStore.number(json, "created", 0));
        w.visible = JsonStore.bool(json, "visible", true);
        return w;
    }
}
