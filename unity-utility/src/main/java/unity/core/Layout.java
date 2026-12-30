package unity.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import unity.UnityClient;
import unity.config.JsonStore;
import unity.modules.Module;

/** Where the main window sits and how it was left, plus favourite and recent modules. */
public final class Layout {
    public static final float MIN_WIDTH = 620, MIN_HEIGHT = 380;
    private static final float WIDTH = 800, HEIGHT = 460, TOP_WIDTH = 690, TOP_HEIGHT = 420;
    private static final int RECENT = 8;

    /** The window's centre as a fraction of the screen, so it survives a change of resolution. */
    public float centreX = 0.5f, centreY = 0.5f;
    public float width = WIDTH, height = HEIGHT;
    /** Width of the settings panel on the right. */
    public float inspector = 220;
    /** Whether the size belongs to a window with its categories along the top. */
    private boolean top;
    public String page = "combat";
    private final Set<String> favourites = new LinkedHashSet<>();
    private final List<String> recent = new ArrayList<>();

    public boolean favourite(Module module) {
        return favourites.contains(module.id);
    }

    public void toggleFavourite(Module module) {
        if (!favourites.remove(module.id)) favourites.add(module.id);
        UnityClient.get().config.markDirty();
    }

    void used(Module module) {
        recent.remove(module.id);
        recent.addFirst(module.id);
        while (recent.size() > RECENT) recent.removeLast();
        UnityClient.get().config.markDirty();
    }

    public List<Module> favourites() {
        return resolve(favourites);
    }

    public List<Module> recent() {
        return resolve(recent);
    }

    private static List<Module> resolve(Iterable<String> ids) {
        List<Module> modules = new ArrayList<>();
        for (String id : ids) {
            Module module = UnityClient.get().modules.byId(id);
            if (module != null) modules.add(module);
        }
        return modules;
    }

    /** Told where the window's categories are; a change starts it at the size that suits them. */
    public void navigation(ClientOptions.Navigation navigation) {
        if (top == (navigation == ClientOptions.Navigation.TOP)) return;
        top = !top;
        resetWindow();
    }

    public void resetWindow() {
        centreX = centreY = 0.5f;
        width = top ? TOP_WIDTH : WIDTH;
        height = top ? TOP_HEIGHT : HEIGHT;
        inspector = 220;
        UnityClient.get().config.markDirty();
    }

    JsonObject save() {
        JsonObject json = new JsonObject();
        json.addProperty("x", centreX);
        json.addProperty("y", centreY);
        json.addProperty("width", width);
        json.addProperty("height", height);
        json.addProperty("inspector", inspector);
        json.addProperty("top", top);
        json.addProperty("page", page);
        json.add("favourites", array(favourites));
        json.add("recent", array(recent));
        return json;
    }

    private static JsonArray array(Iterable<String> values) {
        JsonArray array = new JsonArray();
        values.forEach(array::add);
        return array;
    }

    void load(JsonObject json) {
        centreX = clamp(JsonStore.number(json, "x", centreX), 0, 1);
        centreY = clamp(JsonStore.number(json, "y", centreY), 0, 1);
        width = clamp(JsonStore.number(json, "width", width), MIN_WIDTH, 2000);
        height = clamp(JsonStore.number(json, "height", height), MIN_HEIGHT, 1400);
        inspector = clamp(JsonStore.number(json, "inspector", inspector), 180, 360);
        page = JsonStore.string(json, "page", page);
        top = JsonStore.bool(json, "top", false);
        for (JsonElement e : JsonStore.array(json, "favourites")) if (e.isJsonPrimitive()) favourites.add(e.getAsString());
        for (JsonElement e : JsonStore.array(json, "recent")) if (e.isJsonPrimitive()) recent.add(e.getAsString());
    }

    private static float clamp(double v, float min, float max) {
        return (float) Math.max(min, Math.min(max, v));
    }
}
