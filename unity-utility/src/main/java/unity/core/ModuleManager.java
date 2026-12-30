package unity.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import unity.UnityClient;
import unity.hud.HudModule;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.Setting;

/**
 * Finds and holds every module. Any class under {@code unity/modules} carrying {@link ModuleInfo} is
 * created and registered, so adding a module means adding one file.
 */
public final class ModuleManager {
    private final Map<String, Module> byId = new LinkedHashMap<>();
    private final Map<Class<?>, Module> byClass = new LinkedHashMap<>();
    private final Map<Category, List<Module>> byCategory = new LinkedHashMap<>();
    private List<HudModule> hud = List.of();
    /** Out of the menu, but there for the modules that ask them something. */
    private final Map<String, Module> shelf = new LinkedHashMap<>();

    void discover() {
        List<Module> found = new ArrayList<>();
        for (Path root : FabricLoader.getInstance().getModContainer(UnityClient.ID).orElseThrow().getRootPaths()) {
            Path folder = root.resolve("unity").resolve("modules");
            if (!Files.isDirectory(folder)) continue;
            try (Stream<Path> files = Files.walk(folder)) {
                for (Path file : files.filter(f -> f.toString().endsWith(".class")).toList()) {
                    String name = root.relativize(file).toString().replace('/', '.').replace('\\', '.');
                    name = name.substring(0, name.length() - ".class".length());
                    if (name.indexOf('$') >= 0) continue;
                    Class<?> type = Class.forName(name, false, getClass().getClassLoader());
                    if (type.isAnnotationPresent(ModuleInfo.class)) found.add((Module) type.getDeclaredConstructor().newInstance());
                }
            } catch (IOException | ReflectiveOperationException error) {
                throw new IllegalStateException("Couldn't load Unity Client's modules", error);
            }
        }
        found.sort(Comparator.comparing((Module m) -> m.category).thenComparing(m -> m.name));
        for (Category category : Category.values()) byCategory.put(category, new ArrayList<>());
        List<HudModule> elements = new ArrayList<>();
        for (Module module : found) {
            byClass.put(module.getClass(), module);
            if ((module.shelved ? shelf : byId).put(module.id, module) != null) throw new IllegalStateException("Two modules are called " + module.id);
            if (module.shelved) continue;
            byCategory.get(module.category).add(module);
            if (module instanceof HudModule element) elements.add(element);
        }
        hud = List.copyOf(elements);
        UnityClient.LOG.info("Registered {} modules, {} on the shelf", byId.size(), shelf.size());
    }

    public Collection<Module> all() {
        return byId.values();
    }

    public List<Module> in(Category category) {
        return byCategory.get(category);
    }

    public List<HudModule> hud() {
        return hud;
    }

    @SuppressWarnings("unchecked")
    public <M extends Module> M get(Class<M> type) {
        return (M) byClass.get(type);
    }

    public Module byId(String id) {
        return byId.get(id);
    }

    /** One that isn't in the menu any more, or null. */
    public Module shelved(String id) {
        return shelf.get(id);
    }

    /** By id or name, ignoring case and spaces. */
    public Module find(String text) {
        String wanted = text.toLowerCase(Locale.ROOT).replaceAll("[\\s_-]", "");
        for (Module module : byId.values()) {
            if (module.id.replace("-", "").equals(wanted) || module.name.toLowerCase(Locale.ROOT).replaceAll("[\\s_-]", "").equals(wanted)) return module;
        }
        return null;
    }

    /** Modules matching every word of a search, best matches (by name) first. */
    public List<Module> search(String query) {
        String[] words = query.toLowerCase(Locale.ROOT).trim().split("\\s+");
        record Hit(Module module, int score) {}
        List<Hit> hits = new ArrayList<>();
        for (Module module : byId.values()) {
            int score = 0;
            for (String word : words) {
                int s = score(module, word);
                if (s == 0) {
                    score = 0;
                    break;
                }
                score += s;
            }
            if (score > 0) hits.add(new Hit(module, score));
        }
        hits.sort(Comparator.comparingInt((Hit h) -> -h.score).thenComparing(h -> h.module.name));
        return hits.stream().map(Hit::module).toList();
    }

    private static int score(Module module, String word) {
        String name = module.name.toLowerCase(Locale.ROOT);
        if (name.startsWith(word)) return 100;
        if (name.contains(word) || name.replace(" ", "").contains(word)) return 60;
        if (module.category.label.toLowerCase(Locale.ROOT).startsWith(word)) return 30;
        if (module.description.toLowerCase(Locale.ROOT).contains(word)) return 20;
        for (Setting<?> setting : module.settings()) if (setting.name.toLowerCase(Locale.ROOT).contains(word)) return 10;
        return 0;
    }

    /** After a module was switched by hand: remembers it as recent, and says so if that's wanted. */
    public void toggled(Module module) {
        ClientManager client = UnityClient.get();
        client.layout.used(module);
        if (client.options.toggleNotifications.get() && UnityClient.mc().screen == null) {
            client.notifications.switched(module.name, module.isEnabled());
        }
    }
}
