package unity.players;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import unity.config.JsonStore;
import unity.setting.ColorSetting;

/** What's known about one player on this server. */
public final class PlayerRecord {
    static final int TRAIL = 240;

    public record Point(double x, double y, double z, String dimension, long time) {}

    public final UUID uuid;
    public String name;
    public String note = "";
    /** Their own colour, or 0 for the usual one. */
    public int color;
    public boolean friend;
    /** Tell me when they appear, whatever DeepScan's alert setting says. */
    public boolean alert;
    /** Separate times they've come into view. */
    public int sightings;
    public long firstSeen;
    /** Milliseconds they've been in view altogether. */
    public long observed;

    /** In view this moment. */
    boolean direct;
    Point last;
    double vx, vy, vz;
    public boolean underground;
    public float health = -1;
    Point diagnostic;
    /** From the locator bar, and how many blocks off it may be. */
    Point located;
    double off;
    private final Deque<Point> trail = new ArrayDeque<>();

    PlayerRecord(UUID uuid, String name) {
        this.uuid = uuid;
        this.name = name;
    }

    public boolean direct() {
        return direct;
    }

    /** Where they were last actually seen, or null. */
    public Point last() {
        return last;
    }

    public Deque<Point> trail() {
        return trail;
    }

    void seen(Point point, double minGap) {
        last = point;
        Point end = trail.peekLast();
        boolean moved = end == null || !end.dimension.equals(point.dimension) || square(end.x - point.x) + square(end.y - point.y) + square(end.z - point.z) >= minGap * minGap;
        if (!moved) return;
        trail.addLast(point);
        if (trail.size() > TRAIL) trail.removeFirst();
    }

    private static double square(double v) {
        return v * v;
    }

    /** How fast they were moving over the ground when last seen, in blocks a second. */
    public double pace() {
        return Math.hypot(vx, vz) * 20;
    }

    /** Which way they were going, as a direction of length one, or nothing when they stood still. */
    public double headingX() {
        double v = Math.hypot(vx, vz);
        return v < 0.005 ? 0 : vx / v;
    }

    public double headingZ() {
        double v = Math.hypot(vx, vz);
        return v < 0.005 ? 0 : vz / v;
    }

    /** "north-east". */
    public String heading() {
        String[] names = {"south", "south-west", "west", "north-west", "north", "north-east", "east", "south-east"};
        return names[Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(-vx, vz)) / 45), 8)];
    }

    /** The best source for a position now. {@code inferSeconds} is how long an estimate is worth making. */
    public Source source(long now, double inferSeconds) {
        if (direct) return Source.DIRECT;
        if (diagnostic != null && now - diagnostic.time < 30_000) return Source.DIAGNOSTIC;
        if (located != null && now - located.time < 5000) return Source.LOCATED;
        if (last != null && inferSeconds > 0 && now - last.time < inferSeconds * 1000 && vx * vx + vz * vz > 0.0025) return Source.INFERRED;
        return Source.HISTORICAL;
    }

    /** The position that goes with {@link #source}; null when they've only been noted, never seen. */
    public Point position(Source source, long now) {
        return switch (source) {
            case DIRECT, HISTORICAL -> last;
            case DIAGNOSTIC -> diagnostic;
            case LOCATED -> located;
            case INFERRED -> {
                double ahead = walk(now).ahead();
                yield new Point(last.x + headingX() * ahead, last.y, last.z + headingZ() * ahead, last.dimension, last.time);
            }
        };
    }

    /** What's likely to have happened to their position since they were last seen. */
    public Walk walk(long now) {
        return Walk.after(Math.max(0, now - last.time) / 1000.0, pace());
    }

    /** How far off a position that isn't seen could be by now, in blocks. */
    public double uncertainty(long now) {
        if (located != null && now - located.time < 5000) return off;
        return last == null ? 0 : walk(now).radius();
    }

    JsonObject save() {
        JsonObject json = new JsonObject();
        json.addProperty("uuid", uuid.toString());
        json.addProperty("name", name);
        if (!note.isEmpty()) json.addProperty("note", note);
        if (color != 0) json.addProperty("color", String.format("#%06X", color & 0xFFFFFF));
        json.addProperty("friend", friend);
        json.addProperty("alert", alert);
        json.addProperty("sightings", sightings);
        json.addProperty("firstSeen", firstSeen);
        json.addProperty("observed", observed);
        if (last != null) json.add("last", point(last));
        JsonArray points = new JsonArray();
        // The recent end of the trail is enough to keep.
        trail.stream().skip(Math.max(0, trail.size() - 80)).forEach(p -> points.add(point(p)));
        json.add("trail", points);
        return json;
    }

    private static JsonObject point(Point p) {
        JsonObject json = new JsonObject();
        json.addProperty("x", Math.round(p.x * 10) / 10.0);
        json.addProperty("y", Math.round(p.y * 10) / 10.0);
        json.addProperty("z", Math.round(p.z * 10) / 10.0);
        json.addProperty("dimension", p.dimension);
        json.addProperty("time", p.time);
        return json;
    }

    static Point point(JsonObject json) {
        double x = JsonStore.number(json, "x", Double.NaN), y = JsonStore.number(json, "y", 64), z = JsonStore.number(json, "z", Double.NaN);
        return Double.isNaN(x) || Double.isNaN(z) ? null : new Point(x, y, z, JsonStore.string(json, "dimension", "minecraft:overworld"), (long) JsonStore.number(json, "time", 0));
    }

    static PlayerRecord load(JsonObject json) {
        try {
            PlayerRecord r = new PlayerRecord(UUID.fromString(JsonStore.string(json, "uuid", "")), JsonStore.string(json, "name", "?"));
            r.note = JsonStore.string(json, "note", "");
            Integer color = ColorSetting.parse(JsonStore.string(json, "color", ""));
            r.color = color == null ? 0 : color;
            r.friend = JsonStore.bool(json, "friend", false);
            r.alert = JsonStore.bool(json, "alert", false);
            r.sightings = (int) JsonStore.number(json, "sightings", 0);
            r.firstSeen = (long) JsonStore.number(json, "firstSeen", 0);
            r.observed = (long) JsonStore.number(json, "observed", 0);
            if (json.has("last")) r.last = point(JsonStore.object(json, "last"));
            for (JsonElement e : JsonStore.array(json, "trail")) {
                Point p = e instanceof JsonObject o ? point(o) : null;
                if (p != null && r.trail.size() < TRAIL) r.trail.addLast(p);
            }
            return r;
        } catch (IllegalArgumentException badUuid) {
            return null;
        }
    }
}
