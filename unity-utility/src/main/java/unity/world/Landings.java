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

/** Where random teleports have led on this server, on earlier days too, so that the same place isn't gone through twice. */
public final class Landings {
    private static final int MOST = 600;
    /** So many times as far still counts as the same place when it's the same kind of land. */
    private static final int SAME_LAND = 3;

    /** @param biome its name, such as "jungle" */
    public record Place(String dimension, int x, int z, String biome) {}

    private final List<Place> all = new ArrayList<>();
    private Path file;

    private void open() {
        Path now = UnityClient.get().session.folder("landings").resolve("places.json");
        if (Objects.equals(now, file)) return;
        file = now;
        all.clear();
        JsonStore.Result read = JsonStore.read(file);
        if (read.json() == null || !read.json().has("places") || !read.json().get("places").isJsonArray()) return;
        for (JsonElement e : read.json().getAsJsonArray("places")) {
            if (!e.isJsonObject()) continue;
            JsonObject o = e.getAsJsonObject();
            all.add(new Place(JsonStore.string(o, "in", ""), (int) JsonStore.number(o, "x", 0), (int) JsonStore.number(o, "z", 0), JsonStore.string(o, "biome", "")));
        }
    }

    /** One it has looked at that counts as the same as this one, or null. */
    public Place same(Place here, double apart) {
        open();
        return same(all, here, apart);
    }

    static Place same(List<Place> all, Place here, double apart) {
        Place best = null;
        double least = Double.MAX_VALUE;
        for (Place p : all) {
            if (!p.dimension.equals(here.dimension)) continue;
            double far = Math.hypot(p.x - here.x, p.z - here.z);
            if (far >= least || far > (p.biome.equals(here.biome) && !here.biome.isEmpty() ? apart * SAME_LAND : apart)) continue;
            least = far;
            best = p;
        }
        return best;
    }

    public void add(Place place) {
        open();
        all.add(place);
        if (all.size() > MOST) all.removeFirst();
        JsonArray places = new JsonArray();
        for (Place p : all) {
            JsonObject o = new JsonObject();
            o.addProperty("in", p.dimension);
            o.addProperty("x", p.x);
            o.addProperty("z", p.z);
            o.addProperty("biome", p.biome);
            places.add(o);
        }
        JsonObject json = new JsonObject();
        json.add("places", places);
        Path to = file;
        UnityClient.get().workers.io(() -> {
            try {
                JsonStore.write(to, json);
            } catch (IOException error) {
                UnityClient.LOG.error("Couldn't save where Auto RTP has been", error);
            }
        });
    }

    public int size() {
        open();
        return all.size();
    }
}
