package unity.modules.utility;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Stream;
import unity.UnityClient;
import unity.config.JsonStore;
import unity.core.Session;
import unity.events.Events;
import unity.gui.clickgui.UnityScreen;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.ActionSetting;
import unity.utils.Format;

@ModuleInfo(id = "screenshot-manager", name = "Screenshot Manager", category = Category.UTILITY, icon = "image", description = "Notes where each new screenshot was taken, for the gallery.", enabled = true)
public final class ScreenshotManager extends Module {
    private final Path index = UnityClient.get().config.folder.resolve("screenshots.json");
    private JsonObject places;
    private Set<String> known;
    private int clock;

    public ScreenshotManager() {
        add(new ActionSetting("Gallery", "Look through, rename and delete screenshots.", "Open", () -> UnityScreen.open("screenshots")));
        on(Events.Tick.class, e -> {
            if (++clock % 40 != 0) return;
            String place = UnityClient.get().session.label() + ", " + Session.dimensionName(UnityClient.get().session.dimension()) + ", " + Format.coords(mc.player.getX(), mc.player.getY(), mc.player.getZ());
            UnityClient.get().workers.io(() -> look(place));
        });
    }

    public static Path folder() {
        return mc.gameDirectory.toPath().resolve("screenshots");
    }

    private synchronized void look(String place) {
        load();
        Set<String> now = new HashSet<>();
        if (!Files.isDirectory(folder())) {
            known = now;
            return;
        }
        try (Stream<Path> files = Files.list(folder())) {
            files.map(f -> f.getFileName().toString()).filter(n -> n.endsWith(".png")).forEach(now::add);
        } catch (IOException error) {
            return;
        }
        boolean changed = false;
        // The first look only learns what's there already.
        if (known != null) {
            for (String name : now) {
                if (known.contains(name) || places.has(name)) continue;
                places.addProperty(name, place);
                changed = true;
            }
        }
        known = now;
        if (changed) save();
    }

    private void load() {
        if (places == null) places = JsonStore.read(index).json() instanceof JsonObject o ? o : new JsonObject();
    }

    private void save() {
        try {
            JsonStore.write(index, places);
        } catch (IOException error) {
            UnityClient.LOG.warn("Couldn't save the screenshot index", error);
        }
    }

    /** Where a screenshot was taken, or null. */
    public synchronized String place(String file) {
        load();
        return places.has(file) ? JsonStore.string(places, file, null) : null;
    }

    public synchronized void renamed(String from, String to) {
        load();
        if (known != null) known.add(to);
        if (places.has(from)) {
            places.add(to, places.remove(from));
            save();
        }
    }
}
