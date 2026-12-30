package unity.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import unity.UnityClient;
import unity.config.JsonStore;
import unity.core.Session;

/**
 * Keeps worlds behind one address apart. A lobby, a survival world and a mining world can all call themselves the
 * Overworld and have a chunk at the same place, and comparing one with another would find everything changed.
 */
final class WorldNames {
    /** A server that comes with more worlds than this makes the number up as it goes, so it means nothing. */
    static final int MANY = 12;

    private WorldNames() {}

    /**
     * What the files of a world are called.
     *
     * @param folder where what's known about the server is kept
     * @param world  the number the server sends with each world
     */
    static String file(Path folder, String dimension, long world) {
        Path file = folder.resolve("worlds.json");
        JsonObject json = JsonStore.read(file).json();
        if (json == null) json = new JsonObject();
        List<String> known = new ArrayList<>();
        for (JsonElement e : JsonStore.array(json, dimension)) if (e.isJsonPrimitive()) known.add(e.getAsString());
        int at = at(known, Long.toHexString(world));
        JsonArray list = new JsonArray();
        known.forEach(list::add);
        if (!list.equals(json.get(dimension))) {
            json.add(dimension, list);
            try {
                JsonStore.write(file, json);
            } catch (IOException e) {
                UnityClient.LOG.warn("Couldn't save which worlds {} has", folder, e);
            }
        }
        // The first one keeps the name everything had before worlds were told apart.
        return Session.fileName(dimension) + (at == 0 ? "" : "~" + (at + 1));
    }

    /** Which of the known worlds this is; a new one is added. */
    static int at(List<String> known, String world) {
        int at = known.indexOf(world);
        if (at >= 0 && known.size() <= MANY) return at;
        if (known.size() > MANY) return 0;
        known.add(world);
        return known.size() > MANY ? 0 : known.size() - 1;
    }
}
