package unity.core;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import unity.UnityClient;
import unity.config.Configs;
import unity.config.JsonStore;
import unity.config.ProfileKind;
import unity.config.Profiles;

/**
 * Everything saved under {@code config/unityutility}. Changes mark the state dirty; a couple of seconds
 * after the last one, the active profiles and {@code client.json} are written on the IO thread.
 */
public final class ConfigManager {
    private static final int SAVE_DELAY_TICKS = 40;

    public final Path folder = FabricLoader.getInstance().getConfigDir().resolve("unityutility");
    private final Profiles profiles = new Profiles(folder.resolve("profiles"));
    /** Whole setups, each in one file. */
    public final Configs configs = new Configs(folder);
    private final Map<ProfileKind, String> active = new EnumMap<>(ProfileKind.class);
    private boolean loading;
    private int countdown = -1;

    ConfigManager() {
        for (ProfileKind kind : ProfileKind.values()) active.put(kind, Profiles.DEFAULT);
    }

    public Profiles profiles() {
        return profiles;
    }

    public String active(ProfileKind kind) {
        return active.get(kind);
    }

    /** Loads client.json and each active profile. Never throws: whatever can't be read falls back to defaults. */
    void loadAll() {
        loading = true;
        try {
            configs.begin();
            JsonStore.Result file = JsonStore.read(folder.resolve("client.json"));
            JsonObject json = file.json() == null ? new JsonObject() : file.json();
            UnityClient.get().options.load(JsonStore.object(json, "options"));
            UnityClient.get().layout.load(JsonStore.object(json, "layout"));
            configs.current(JsonStore.string(json, "config", ""));
            JsonObject chosen = JsonStore.object(json, "profiles");
            List<String> trouble = new ArrayList<>();
            if (file.state() == JsonStore.State.CORRUPT) trouble.add("client settings");
            for (ProfileKind kind : ProfileKind.values()) {
                String name = JsonStore.string(chosen, kind.folder, Profiles.DEFAULT);
                if (!Profiles.validName(name)) name = Profiles.DEFAULT;
                active.put(kind, name);
                Profiles.Loaded loaded = profiles.load(kind, name);
                if (loaded.state() == JsonStore.State.CORRUPT) trouble.add(kind.label + " profile \"" + name + "\"");
            }
            // Import the preview menu preference once. Future saves use the module profile.
            if (JsonStore.bool(JsonStore.object(json, "options"), "dropdown-menu", false))
                UnityClient.get().modules.get(unity.modules.render.GuiSwitch.class).setEnabled(true);
            if (!trouble.isEmpty()) {
                UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "Some settings were damaged",
                    "Using defaults for " + String.join(", ", trouble) + ". The old files are kept as .corrupt");
            }
        } finally {
            loading = false;
        }
    }

    /** Whether a profile is being read right now. */
    public boolean loading() {
        return loading;
    }

    /** Reads something into the modules and settings, without them taking it for changes by the player. */
    public void quietly(Runnable load) {
        loading = true;
        try {
            load.run();
        } finally {
            loading = false;
        }
        markDirty();
    }

    public void markDirty() {
        if (!loading) countdown = SAVE_DELAY_TICKS;
    }

    void tick() {
        if (countdown >= 0 && countdown-- == 0) save(false);
    }

    /** Writes everything now; {@code wait} does it on this thread (when the game is closing). */
    public void save(boolean wait) {
        countdown = -1;
        JsonObject client = new JsonObject();
        client.add("options", UnityClient.get().options.save());
        client.add("layout", UnityClient.get().layout.save());
        JsonObject chosen = new JsonObject();
        active.forEach((kind, name) -> chosen.addProperty(kind.folder, name));
        client.add("profiles", chosen);
        client.addProperty("config", configs.current());
        Map<Path, JsonObject> files = new java.util.LinkedHashMap<>();
        files.put(folder.resolve("client.json"), client);
        for (ProfileKind kind : ProfileKind.values()) files.put(profiles.file(kind, active(kind)), profiles.snapshot(kind));
        Runnable write = () -> files.forEach((path, json) -> {
            try {
                JsonStore.write(path, json);
            } catch (IOException e) {
                UnityClient.LOG.error("Couldn't save {}", path, e);
            }
        });
        if (wait) write.run();
        else UnityClient.get().workers.io(write);
    }

    /** Switches to a profile, saving the current one first. Returns a problem to show, or null. */
    public String use(ProfileKind kind, String name) {
        save(true);
        loading = true;
        try {
            Profiles.Loaded loaded = profiles.load(kind, name);
            if (loaded.problem() != null) {
                // Put back what was there: it was saved a moment ago.
                profiles.load(kind, active(kind));
                return loaded.problem();
            }
            active.put(kind, name);
            String detail = loaded.skipped().isEmpty() ? kind.label + ": " + name : loaded.skipped().size() + " values weren't valid and were left at their defaults";
            UnityClient.get().notifications.post(loaded.skipped().isEmpty() ? NotificationManager.Type.SUCCESS : NotificationManager.Type.WARNING, "Profile loaded", detail);
        } finally {
            loading = false;
        }
        markDirty();
        return null;
    }

    /** Saves the current state under a new name and switches to it. */
    public String create(ProfileKind kind, String name) {
        String problem = profiles.nameProblem(kind, name);
        if (problem != null) return problem;
        // The profile being left keeps its latest changes too.
        save(true);
        try {
            JsonStore.write(profiles.file(kind, name), profiles.snapshot(kind));
        } catch (IOException e) {
            return "Couldn't save the profile: " + e.getMessage();
        }
        active.put(kind, name);
        markDirty();
        return null;
    }

    public String rename(ProfileKind kind, String from, String to) {
        if (from.equals(active(kind))) save(true);
        String problem = profiles.rename(kind, from, to);
        if (problem == null && active(kind).equals(from)) {
            active.put(kind, to);
            markDirty();
        }
        return problem;
    }

    /** Deletes a profile. Deleting the active one switches to Default first. */
    public String delete(ProfileKind kind, String name) {
        if (name.equals(Profiles.DEFAULT)) return "The Default profile can't be deleted";
        if (name.equals(active(kind))) {
            String problem = use(kind, Profiles.DEFAULT);
            if (problem != null) return problem;
        }
        return profiles.delete(kind, name);
    }
}
