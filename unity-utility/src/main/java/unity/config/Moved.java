package unity.config;

import com.google.gson.JsonObject;

/** Takes along what was set in modules that have become part of another one. */
final class Moved {
    private Moved() {}

    /** Changes a saved list of modules in place. What this version saved already isn't touched. */
    static void settings(JsonObject data) {
        JsonObject view = part(data, "view-model"), set = part(view, "settings");
        if (!set.has("shield-while-blocking")) {
            JsonObject low = JsonStore.object(data, "low-shield"), lowSet = JsonStore.object(low, "settings");
            // It used to be one number for both here.
            double both = JsonStore.number(set, "shield-lower", 0);
            if (JsonStore.bool(low, "enabled", false)) {
                set.addProperty("shield-lower", Math.max(both, JsonStore.number(lowSet, "held", 45)));
                set.addProperty("shield-while-blocking", Math.max(both, JsonStore.number(lowSet, "blocking", 35)));
                view.addProperty("enabled", true);
            } else if (JsonStore.bool(view, "enabled", false)) {
                set.addProperty("shield-lower", both);
                set.addProperty("shield-while-blocking", both);
                set.addProperty("no-dip-when-you-hit", false);
            }
        }
        JsonObject mode = part(part(data, "base-mode"), "settings");
        // "Clean look" used to be a switch. Off, it left the settings alone.
        if (!mode.has("setup") && !JsonStore.bool(mode, "clean-look", true)) mode.addProperty("setup", "YOUR_OWN");
        JsonObject knives = part(part(data, "knives"), "settings");
        if (!knives.has("inspect-key")) {
            JsonObject inspect = JsonStore.object(JsonStore.object(data, "inspect"), "settings");
            if (JsonStore.number(knives, "trick-key", -1) >= 0) knives.add("inspect-key", knives.get("trick-key"));
            else if (inspect.has("key")) knives.add("inspect-key", inspect.get("key"));
            if (inspect.has("how")) knives.add("other-items", inspect.get("how"));
            if (inspect.has("duration")) knives.add("other-items-take", inspect.get("duration"));
        }
    }

    private static JsonObject part(JsonObject of, String name) {
        if (!of.has(name) || !of.get(name).isJsonObject()) of.add(name, new JsonObject());
        return of.getAsJsonObject(name);
    }
}
