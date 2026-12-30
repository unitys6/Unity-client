package unity.modules.exploration;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import unity.UnityClient;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.ActionSetting;
import unity.setting.ModeSetting;
import unity.setting.Setting;
import unity.setting.TextSetting;

/**
 * Everything that finds bases, on at once and set so that the marks go together: each thing is marked by one module only.
 * What was there before is kept, and comes back when it's switched off. Nothing in here moves you or clicks for you.
 */
@ModuleInfo(id = "base-mode", name = "Base Mode", category = Category.EXPLORATION, icon = "house", since = "2.4", enabled = true, description = "One switch for everything that finds bases, set up for you, with a line to everything it finds. Off puts your modules and settings back as they were. Whatever you change in between stays yours.")
public final class BaseMode extends Module {
    /** How the finders are set. */
    enum Setup { BEST, CLEAN, YOUR_OWN }

    /** Goes up when a setup changes, so that everybody gets the new one. */
    private static final int VERSION = 2;

    /** What's switched on. */
    static final List<String> FINDERS = List.of("chunk-sleuth", "base-blocks", "storage-esp", "block-entity-debug", "light-debug", "world-finds", "hole-esp", "amethyst-finder", "deep-scan",
        "cave-mapper", "underground-map", "sound-debug", "new-chunks", "pearl-finder", "netherite-finder", "spawner-highlight", "spawner-notifier", "player-esp", "player-finder", "player-detection",
        "seed-finder", "seed-compare", "structure-locator", "base-book", "arrows");

    /** What comes on top of that. */
    static final List<String> MORE = List.of("fullbright", "logout-spots", "base-debug");

    /** Settings that keep the picture clear, by module. */
    private static final Map<String, Map<String, JsonElement>> CLEAN = Map.of(
        // Its names say what's what. The lines come from Base Blocks.
        "block-entity-debug", Map.of("names", yes(true), "most-names", number(20), "details", yes(true)),
        "storage-esp", Map.of("tracers", yes(false), "fill", yes(true)),
        "base-blocks", Map.of("tracers", yes(true), "box-around-it", yes(true), "label", yes(true)),
        // Bases have their boxes from Base Blocks, and the arrows point there.
        "world-finds", Map.of("tracers", yes(false), "beams", yes(true), "labels", yes(true)),
        "light-debug", Map.of("also-nature-s", yes(false), "caves", yes(true)),
        "sound-debug", Map.of("hidden-only", yes(true), "list", yes(false)),
        "deep-scan", Map.of("trails", yes(false), "name-clues", yes(false), "underground-analysis", yes(true)),
        "hole-esp", Map.of("filled-in", yes(true), "names", yes(false), "tracer", yes(false)),
        "chunk-sleuth", Map.of("heatmap-in-the-world", yes(true), "labels", yes(true), "tracers", yes(false)));

    /** A line to everything that was found, each in its own colour, and as far as the server sends anything. */
    private static final Map<String, Map<String, JsonElement>> BEST = Map.ofEntries(
        Map.entry("chunk-sleuth", Map.of("heatmap-in-the-world", yes(true), "range", number(512))),
        Map.entry("base-blocks", Map.of("tracers", yes(true), "most-tracers", number(600), "distance", number(512), "box-around-it", yes(true), "label", yes(true))),
        // Loose chests and stashes. What stands in a base has its line from Base Blocks.
        Map.entry("storage-esp", Map.of("tracers", yes(true), "most-tracers", number(150), "range", number(256), "fill", yes(true), "storage", all("Chests", "Barrels", "Ender chests", "Shulker boxes", "Hoppers", "Dispensers", "Furnaces"))),
        Map.entry("block-entity-debug", Map.of("names", yes(true), "most-names", number(40), "details", yes(true), "whose", yes(true), "distance", number(256))),
        Map.entry("player-esp", Map.of("tracers", yes(true), "health-bar", yes(true), "label", yes(true))),
        Map.entry("player-finder", Map.of("tracer", yes(true), "beam", yes(true), "old-mobs", yes(true), "locator-bar", yes(true))),
        // Thin, so that you still see something inside of a tunnel.
        Map.entry("world-finds", Map.of("tracers", yes(true), "beams", yes(true), "labels", yes(true), "range", number(512), "tunnel-fill", number(8))),
        // The card is enough: the blocks light up already.
        Map.entry("base-debug", Map.of("boxes", yes(false))),
        Map.entry("spawner-highlight", Map.of("tracer", yes(true), "distance", number(256))),
        Map.entry("spawner-notifier", Map.of("distance", number(256))),
        Map.entry("hole-esp", Map.of("filled-in", yes(true), "name-filled-ones", yes(true), "names", yes(false), "tracer", yes(false), "distance", number(256))),
        Map.entry("amethyst-finder", Map.of("distance", number(256))),
        Map.entry("light-debug", Map.of("also-nature-s", yes(false), "caves", yes(true), "distance", number(160))),
        Map.entry("sound-debug", Map.of("hidden-only", yes(true), "list", yes(false), "paths", yes(true), "distance", number(256))),
        // Where somebody must be is Player Finder's to mark.
        Map.entry("deep-scan", Map.of("trails", yes(false), "name-clues", yes(false), "underground-analysis", yes(true), "predictions-in-world", yes(false))));

    private final ModeSetting<Setup> setup = add(new ModeSetting<>("Setup", "Best: everything on, seen as far as the server sends it, with a line to every chest, base block, spawner and player. Clean: fewer lines and names. Your own: only switches them on and leaves your settings alone.", Setup.BEST));
    /** How everything was: what was off, and the settings with what they were changed to. Empty while nothing was changed. */
    private final TextSetting before = add(Setting.when(() -> false, new TextSetting("Before", "Settings saved before Base Mode was enabled.", "", 20_000)));

    /** The same, read, and what it was read from. */
    private String read = "";
    private JsonObject was;

    public BaseMode() {
        add(new ActionSetting("Set up again", "Switches all of them on again and sets them up, also what you've changed since.", "Set up", () -> {
            again(true);
        }));
        // Not while a profile is still being read: what comes after this one in it isn't there yet.
        on(Events.Tick.class, e -> {
            JsonObject was = kept();
            if (was == null) apply(Set.of(), true);
            else if (!made().equals(was.has("made") ? was.get("made").getAsString() : "")) {
                Set<String> yours = yours(was);
                undo();
                apply(yours, true);
            }
        });
    }

    private void again(boolean say) {
        if (!isEnabled()) setEnabled(true);
        undo();
        apply(Set.of(), say);
    }

    /** Everything on, the way it finds the most. Whoever asks for it says so. */
    public void best() {
        setup.set(Setup.BEST);
        again(false);
    }

    /** What it switches on. */
    public static List<String> finders() {
        return FINDERS;
    }

    private String made() {
        return setup.get() + " " + VERSION;
    }

    private JsonObject kept() {
        String text = before.get();
        if (!text.equals(read)) {
            read = text;
            was = !text.isEmpty() && JsonParser.parseString(text) instanceof JsonObject o ? o : null;
        }
        return was;
    }

    /** What you've changed since it was set up: settings as "module/setting", and modules you've switched off. */
    private static Set<String> yours(JsonObject was) {
        Set<String> out = new HashSet<>();
        if (was.has("yours")) for (JsonElement e : was.getAsJsonArray("yours")) out.add(e.getAsString());
        for (Map.Entry<String, JsonElement> e : was.getAsJsonObject("settings").entrySet()) {
            String[] at = e.getKey().split("/");
            Module module = UnityClient.get().modules.byId(at[0]);
            Setting<?> s = module == null ? null : setting(module, at[1]);
            if (s != null && !s.save().equals(e.getValue().getAsJsonArray().get(1))) out.add(e.getKey());
        }
        // All of them were on.
        for (String id : FINDERS) {
            Module module = UnityClient.get().modules.byId(id);
            if (module != null && !module.isEnabled()) out.add(id);
        }
        return out;
    }

    private static JsonElement all(String... kinds) {
        JsonArray out = new JsonArray();
        for (String k : kinds) out.add(k);
        return out;
    }

    private static JsonElement yes(boolean on) {
        return new JsonPrimitive(on);
    }

    private static JsonElement number(double n) {
        return new JsonPrimitive(n);
    }

    private static Setting<?> setting(Module module, String id) {
        for (Setting<?> s : module.settings()) if (s.id.equals(id)) return s;
        return null;
    }

    /** @param yours what to leave alone */
    private void apply(Set<String> yours, boolean say) {
        JsonObject was = new JsonObject(), settings = new JsonObject();
        JsonArray off = new JsonArray(), left = new JsonArray();
        yours.forEach(left::add);
        Map<String, Map<String, JsonElement>> look = switch (setup.get()) {
            case BEST -> BEST;
            case CLEAN -> CLEAN;
            case YOUR_OWN -> Map.of();
        };
        List<String> ids = new ArrayList<>(FINDERS);
        if (setup.get() == Setup.BEST) ids.addAll(MORE);
        for (String id : ids) {
            Module module = UnityClient.get().modules.byId(id);
            if (module == null) continue;
            for (Map.Entry<String, JsonElement> want : look.getOrDefault(id, Map.of()).entrySet()) {
                Setting<?> s = setting(module, want.getKey());
                if (s == null) {
                    UnityClient.LOG.error("Base Mode knows no {} of {}", want.getKey(), id);
                    continue;
                }
                JsonElement old = s.save();
                if (yours.contains(id + "/" + s.id) || !s.load(want.getValue()) || s.save().equals(old)) continue;
                JsonArray change = new JsonArray();
                change.add(old);
                change.add(s.save());
                settings.add(id + "/" + s.id, change);
            }
            if (module.isEnabled() || yours.contains(id)) continue;
            off.add(id);
            module.setEnabled(true);
        }
        was.addProperty("made", made());
        was.add("yours", left);
        was.add("off", off);
        was.add("settings", settings);
        before.set(was.toString());
        UnityClient.get().config.markDirty();
        if (say) UnityClient.get().notifications.post(NotificationManager.Type.SUCCESS, "Base Mode is on", on() + " base finders are on. Switch it off in the menu to have your old setup back");
    }

    /** Puts back what nobody has changed since. */
    private void undo() {
        JsonObject was = kept();
        before.set("");
        if (was == null) return;
        for (Map.Entry<String, JsonElement> e : was.getAsJsonObject("settings").entrySet()) {
            String[] at = e.getKey().split("/");
            Module module = UnityClient.get().modules.byId(at[0]);
            Setting<?> s = module == null ? null : setting(module, at[1]);
            JsonArray change = e.getValue().getAsJsonArray();
            if (s != null && s.save().equals(change.get(1))) s.load(change.get(0));
        }
        for (JsonElement id : was.getAsJsonArray("off")) {
            Module module = UnityClient.get().modules.byId(id.getAsString());
            if (module != null) module.setEnabled(false);
        }
        UnityClient.get().config.markDirty();
    }

    private static long on() {
        return FINDERS.stream().map(id -> UnityClient.get().modules.byId(id)).filter(m -> m != null && m.isEnabled()).count();
    }

    @Override
    protected void onDisable() {
        // Reading a profile switches modules, too: what it says goes.
        if (!UnityClient.get().config.loading()) undo();
    }

    @Override
    public String status() {
        return on() + " on";
    }
}
