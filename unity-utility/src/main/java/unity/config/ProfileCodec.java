package unity.config;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.Map;
import unity.UnityClient;
import unity.core.Keybind;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.modules.Module;
import unity.setting.Setting;

/** Turns the client's current state into a profile document and back. Anything invalid is skipped and reported. */
final class ProfileCodec {
    static final int FORMAT = 1;
    /** The version whose new modules are switched on once. Raise it with every version that has some, or they come back on with every start. */
    static final String NEWS = "2.6";
    /** Profiles that don't say are from before that was noted. */
    private static final String BEFORE = "1.5";
    /** What versions before 1.2 showed out of the box, and where. A HUD still like that gets today's starting layout instead. */
    private static final Map<String, float[]> FIRST_HUD = Map.of("fps", new float[] {0, 0}, "ping", new float[] {0, 0.045f}, "coordinates", new float[] {0, 1},
        "direction", new float[] {0.5f, 0.01f}, "death-coordinates", new float[] {0.5f, 0.12f});

    private ProfileCodec() {}

    static JsonObject save(ProfileKind kind) {
        JsonObject root = new JsonObject();
        root.addProperty("format", FORMAT);
        root.addProperty("kind", kind.folder);
        root.addProperty("saved-by", UnityClient.version());
        root.addProperty("news-on", NEWS);
        JsonObject data = new JsonObject();
        switch (kind) {
            case MODULES, HUD -> {
                for (Module module : UnityClient.get().modules.all()) {
                    if (module instanceof HudModule != (kind == ProfileKind.HUD)) continue;
                    JsonObject entry = new JsonObject();
                    entry.addProperty("enabled", module.isEnabled());
                    if (module instanceof HudModule hud) hud.savePlacement(entry);
                    JsonObject settings = new JsonObject();
                    for (Setting<?> setting : module.settings()) if (!setting.save().isJsonNull()) settings.add(setting.id, setting.save());
                    entry.add("settings", settings);
                    data.add(module.id, entry);
                }
            }
            case KEYBINDS -> {
                for (Module module : UnityClient.get().modules.all()) {
                    if (!module.bind.isSet() && module.bind.keyFirst == Keybind.NONE) continue;
                    JsonObject entry = new JsonObject();
                    entry.addProperty("key", module.bind.key);
                    entry.addProperty("hold", module.bind.hold);
                    data.add(module.id, entry);
                }
            }
            case THEME -> Theme.save(data);
        }
        root.add("data", data);
        return root;
    }

    /** Why a document can't be used as this kind of profile, or null if it can. */
    static String problem(ProfileKind kind, JsonObject root) {
        if (root == null) return "That isn't a Unity Client profile";
        if (!(root.get("data") instanceof JsonObject)) return "The profile has no data";
        if (JsonStore.number(root, "format", 0) > FORMAT) return "The profile was made by a newer version";
        ProfileKind stated = ProfileKind.find(JsonStore.string(root, "kind", ""));
        if (stated == null) return "The profile doesn't say what it's for";
        if (stated != kind) return "That's a " + stated.label + " profile, not a " + kind.label + " one";
        return null;
    }

    /** Whether an old HUD profile was never arranged: the same elements in the same places as it started with. */
    private static boolean untouched(JsonObject data) {
        for (String id : data.keySet()) {
            JsonObject entry = JsonStore.object(data, id);
            float[] first = FIRST_HUD.get(id);
            if (JsonStore.bool(entry, "enabled", false) != (first != null)) return false;
            if (first == null) continue;
            if (Math.abs(JsonStore.number(entry, "x", -1) - first[0]) > 1e-3 || Math.abs(JsonStore.number(entry, "y", -1) - first[1]) > 1e-3) return false;
        }
        return true;
    }

    /** Whether a version such as 1.10 comes after another. Nothing is no version. */
    static boolean later(String version, String than) {
        if (version.isEmpty()) return false;
        String[] a = version.split("\\."), b = than.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int left = i < a.length ? number(a[i]) : 0, right = i < b.length ? number(b[i]) : 0;
            if (left != right) return left > right;
        }
        return false;
    }

    private static int number(String part) {
        return part.matches("\\d{1,6}") ? Integer.parseInt(part) : 0;
    }

    /**
     * Applies a checked document, adding a line to {@code skipped} per ignored value. Modules it doesn't mention
     * go to their defaults. What's new since the profile was last saved is switched on once.
     */
    static void load(ProfileKind kind, JsonObject root, List<String> skipped) {
        JsonObject data = JsonStore.object(root, "data");
        boolean old = !root.has("saved-by") && !data.isEmpty();
        // Once, what came with a newer version is switched on, also over a test build's "off". From then on it stays as the player leaves it.
        String seen = JsonStore.string(root, "news-on", BEFORE);
        if (kind == ProfileKind.HUD && old && untouched(data)) {
            data = new JsonObject();
            old = false;
        }
        if (kind == ProfileKind.MODULES) Moved.settings(data);
        switch (kind) {
            case MODULES, HUD -> {
                for (Module module : UnityClient.get().modules.all()) {
                    if (module instanceof HudModule != (kind == ProfileKind.HUD)) continue;
                    JsonObject entry = JsonStore.object(data, module.id);
                    JsonObject settings = JsonStore.object(entry, "settings");
                    for (Setting<?> setting : module.settings()) {
                        setting.reset();
                        if (settings.has(setting.id) && !setting.load(settings.get(setting.id))) {
                            setting.reset();
                            skipped.add(module.name + ": " + setting.name);
                        }
                    }
                    if (module instanceof HudModule hud) hud.loadPlacement(entry);
                    module.setEnabled(module.enabledByDefault && later(module.since, seen) || JsonStore.bool(entry, "enabled", module.enabledByDefault && !old));
                }
            }
            case KEYBINDS -> {
                for (Module module : UnityClient.get().modules.all()) {
                    module.bind.reset();
                    JsonObject entry = JsonStore.object(data, module.id);
                    int key = (int) JsonStore.number(entry, "key", module.bind.keyFirst);
                    if (key < Keybind.NONE || key > Keybind.MOUSE + 7) {
                        skipped.add(module.name + ": keybind");
                        continue;
                    }
                    module.bind.key = key;
                    module.bind.hold = JsonStore.bool(entry, "hold", module.bind.holdFirst);
                }
                // A key that came with an update never takes one the player had given to something else.
                for (Module module : UnityClient.get().modules.all()) {
                    if (module.bind.isSet() && !data.has(module.id) && UnityClient.get().keybinds.clash(module) != null) module.bind.clear();
                }
            }
            case THEME -> Theme.load(data, skipped);
        }
        for (Map.Entry<String, com.google.gson.JsonElement> entry : data.entrySet()) {
            if (kind != ProfileKind.THEME && UnityClient.get().modules.byId(entry.getKey()) == null && UnityClient.get().modules.shelved(entry.getKey()) == null) skipped.add("Unknown module " + entry.getKey());
        }
    }
}
