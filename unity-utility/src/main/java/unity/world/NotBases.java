package unity.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import unity.UnityClient;
import unity.config.JsonStore;

/** Places you said aren't bases. They stay quiet for good, in this world or on this server. Any thread may ask. */
public final class NotBases {
    /** Chunks around the middle that belong to such a place. */
    private static final int AROUND = 2, MOST = 2000;

    public record Place(String dimension, int cx, int cz) {
        boolean holds(int x, int z) {
            return Math.abs(cx - x) <= AROUND && Math.abs(cz - z) <= AROUND;
        }
    }

    private volatile List<Place> all = List.of();
    private Path file;

    /** Reads them for the world you're in. On the client's own thread. */
    public void open() {
        Path now = UnityClient.get().session.folder("not-bases").resolve("places.json");
        if (Objects.equals(now, file)) return;
        file = now;
        List<Place> read = new ArrayList<>();
        JsonObject json = JsonStore.read(file).json();
        if (json != null && json.has("places") && json.get("places").isJsonArray()) for (JsonElement e : json.getAsJsonArray("places")) {
            if (e.isJsonObject()) read.add(new Place(JsonStore.string(e.getAsJsonObject(), "in", ""), (int) JsonStore.number(e.getAsJsonObject(), "x", 0), (int) JsonStore.number(e.getAsJsonObject(), "z", 0)));
        }
        all = List.copyOf(read);
    }

    public boolean holds(String dimension, int cx, int cz) {
        for (Place p : all) if (p.holds(cx, cz) && p.dimension.equals(dimension)) return true;
        return false;
    }

    /** For a block in the dimension you're in. */
    public boolean here(double x, double z) {
        return !all.isEmpty() && holds(UnityClient.get().session.dimension(), (int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
    }

    public void add(String dimension, int cx, int cz) {
        open();
        List<Place> next = new ArrayList<>(all);
        next.add(new Place(dimension, cx, cz));
        if (next.size() > MOST) next.removeFirst();
        keep(next);
    }

    /** Takes back the last one. */
    public Place undo() {
        open();
        if (all.isEmpty()) return null;
        List<Place> next = new ArrayList<>(all);
        Place last = next.removeLast();
        keep(next);
        return last;
    }

    public int size() {
        return all.size();
    }

    private void keep(List<Place> next) {
        all = List.copyOf(next);
        JsonArray places = new JsonArray();
        for (Place p : next) {
            JsonObject o = new JsonObject();
            o.addProperty("in", p.dimension);
            o.addProperty("x", p.cx);
            o.addProperty("z", p.cz);
            places.add(o);
        }
        JsonObject json = new JsonObject();
        json.add("places", places);
        Path to = file;
        UnityClient.get().workers.io(() -> {
            try {
                JsonStore.write(to, json);
            } catch (IOException error) {
                UnityClient.LOG.error("Couldn't save what isn't a base", error);
            }
        });
    }
}
