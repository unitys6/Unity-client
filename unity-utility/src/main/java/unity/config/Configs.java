package unity.config;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import unity.UnityClient;

/**
 * Whole setups, each in one file: the modules, the HUD, the keys and the theme. Unlike a profile, a config doesn't change
 * by itself once it's saved. What was there before the last one was loaded is kept, to go back to.
 */
public final class Configs {
    static final String KIND = "config";
    /**
     * What stays with whoever typed it, and is neither shared nor taken over from somebody else: what's sent to the server
     * as if you had typed it, which may be a password or a payment, and the words you cover up.
     */
    private static final Map<String, String> OWN = Map.of("auto-rtp", "command", "auto-reconnect", "then-send", "name-hider", "also-hide");

    /** @param parts what's in it, @param changed when it was last saved */
    public record Entry(String name, Set<ProfileKind> parts, long changed) {}

    /** What there's to go back to: from before {@code loaded}. */
    public record Before(String loaded, long at) {}

    private final Path folder, kept;
    private final Map<String, Entry> read = new HashMap<>();
    private Before before;
    private boolean looked;
    /** The one that was loaded or saved last. */
    private String current = "";
    /** Every module, the HUD and the keys as they come. */
    private JsonObject defaults = new JsonObject();

    public Configs(Path root) {
        folder = root.resolve("configs");
        kept = root.resolve("before-config.json");
    }

    public Path folder() {
        return folder;
    }

    public String current() {
        return current;
    }

    /** For the start of the game, or once nothing of it is left. */
    public void current(String name) {
        current = name;
    }

    /** Called before anything is read: everything is still as it comes. */
    public void begin() {
        defaults = now();
    }

    // ------------------------------------------------------------ what a file holds

    /** The parts of a config, or of a single profile, by what they're for. */
    static Map<ProfileKind, JsonObject> parts(JsonObject root) {
        Map<ProfileKind, JsonObject> out = new EnumMap<>(ProfileKind.class);
        if (root == null) return out;
        if (JsonStore.string(root, "kind", "").equals(KIND)) {
            for (ProfileKind kind : ProfileKind.values()) if (root.get(kind.folder) instanceof JsonObject part && ProfileCodec.problem(kind, part) == null) out.put(kind, part);
        } else {
            ProfileKind kind = ProfileKind.find(JsonStore.string(root, "kind", ""));
            if (kind != null && ProfileCodec.problem(kind, root) == null) out.put(kind, root);
        }
        return out;
    }

    /** Why it can't be used as a config, or null if it can. */
    static String problem(JsonObject root) {
        if (root == null) return "That isn't a Unity config";
        if (JsonStore.number(root, "format", 0) > ProfileCodec.FORMAT) return "It was made by a newer version of Unity";
        return parts(root).isEmpty() ? "That isn't a Unity config" : null;
    }

    static JsonObject join(Map<ProfileKind, JsonObject> parts) {
        JsonObject root = new JsonObject();
        root.addProperty("format", ProfileCodec.FORMAT);
        root.addProperty("kind", KIND);
        parts.forEach((kind, part) -> root.add(kind.folder, part));
        return root;
    }

    /** Takes out what's only for whoever typed it. */
    static void clean(JsonObject root) {
        JsonObject modules = JsonStore.object(parts(root).getOrDefault(ProfileKind.MODULES, new JsonObject()), "data");
        OWN.forEach((module, setting) -> JsonStore.object(JsonStore.object(modules, module), "settings").remove(setting));
    }

    private static JsonObject now() {
        Map<ProfileKind, JsonObject> all = new EnumMap<>(ProfileKind.class);
        for (ProfileKind kind : ProfileKind.values()) all.put(kind, ProfileCodec.save(kind));
        return join(all);
    }

    // ------------------------------------------------------------ the files

    private Path file(String name) {
        return folder.resolve(name + ".json");
    }

    /** All of them, the last saved first. A file that isn't one is left out. */
    public List<Entry> all() {
        List<Entry> out = new ArrayList<>();
        if (Files.isDirectory(folder)) try (Stream<Path> files = Files.list(folder)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                String name = f.getFileName().toString().replaceAll("\\.json$", "");
                long changed = Files.getLastModifiedTime(f).toMillis();
                Entry known = read.get(name);
                if (known == null || known.changed != changed) {
                    known = new Entry(name, Set.copyOf(parts(JsonStore.parse(Files.readString(f))).keySet()), changed);
                    read.put(name, known);
                }
                if (!known.parts.isEmpty() && Profiles.validName(name)) out.add(known);
            }
        } catch (IOException e) {
            UnityClient.LOG.warn("Can't read the configs", e);
        }
        out.sort(java.util.Comparator.comparingLong((Entry e) -> -e.changed).thenComparing(Entry::name));
        return out;
    }

    /** Its name as it's written, whatever the case it was typed in; null if there's none. */
    public String find(String name) {
        return all().stream().map(Entry::name).filter(n -> n.equalsIgnoreCase(name)).findFirst().orElse(null);
    }

    private String taken(String name) {
        if (!Profiles.validName(name)) return "Use 1 to 32 letters, numbers, spaces, - or _";
        String other = find(name);
        return other == null ? null : "There's already a config called " + other;
    }

    /** Saves everything as it is now, under a new name. Returns a problem to show, or null. */
    public String create(String name) {
        String problem = taken(name);
        return problem != null ? problem : replace(name);
    }

    /** Saves everything as it is now over that one. */
    public String replace(String name) {
        String problem = attempt("save", () -> JsonStore.write(file(name), now()));
        if (problem == null) current(name, true);
        return problem;
    }

    /** Adds one from somebody else: its code, or what's in its file. */
    public String add(String name, String text) {
        boolean code = ConfigCode.in(text);
        JsonObject root = code ? ConfigCode.read(text) : JsonStore.parse(text);
        String problem = code && root == null ? "The code isn't complete. Copy all of it" : problem(root);
        if (problem == null) problem = taken(name);
        if (problem != null) return problem;
        if (code) ConfigCode.complete(root, defaults);
        clean(root);
        return attempt("import", () -> JsonStore.write(file(name), root));
    }

    /** The first name like that which is still free. */
    public String free(String wanted) {
        String name = wanted.replaceAll("[^\\p{L}\\p{N} _-]+", " ").replaceAll(" +", " ").strip();
        if (name.length() > 28) name = name.substring(0, 28).strip();
        if (name.isEmpty()) name = "Imported";
        if (find(name) == null) return name;
        int n = 2;
        while (find(name + " " + n) != null) n++;
        return name + " " + n;
    }

    /** Its code, to give to others; null if it can't be read. */
    public String share(String name) {
        String text = text(name);
        JsonObject root = text == null ? null : JsonStore.parse(text);
        if (problem(root) != null) return null;
        clean(root);
        ConfigCode.shorten(root, defaults);
        return ConfigCode.write(root);
    }

    private String text(String name) {
        try {
            return Files.readString(file(name));
        } catch (IOException e) {
            return null;
        }
    }

    public String rename(String from, String to) {
        // Only the case may change, too.
        String problem = from.equalsIgnoreCase(to) && Profiles.validName(to) ? null : taken(to);
        if (problem == null) problem = attempt("rename", () -> Files.move(file(from), file(to)));
        if (problem == null && current.equals(from)) current(to, true);
        return problem;
    }

    public String delete(String name) {
        String problem = attempt("delete", () -> Files.deleteIfExists(file(name)));
        if (problem == null && current.equals(name)) current("", true);
        return problem;
    }

    private void current(String name, boolean save) {
        current = name;
        if (save) UnityClient.get().config.markDirty();
    }

    // ------------------------------------------------------------ putting one to use

    /** What came of it: a problem, or how many values weren't valid and were left out. */
    public record Loaded(String problem, int skipped) {}

    /** Puts a config in place of what's there, or only some parts of it. */
    public Loaded load(String name, Set<ProfileKind> wanted) {
        String text = text(name);
        JsonObject root = text == null ? null : JsonStore.parse(text);
        String problem = text == null ? "There's no config called " + name : problem(root);
        if (problem != null) return new Loaded(problem, 0);
        Map<ProfileKind, JsonObject> parts = parts(root);
        parts.keySet().retainAll(wanted.isEmpty() ? EnumSet.noneOf(ProfileKind.class) : wanted);
        if (parts.isEmpty()) return new Loaded("It has none of the parts you've chosen to load", 0);
        problem = keep(name);
        if (problem != null) return new Loaded(problem, 0);
        int skipped = put(parts);
        current(name, true);
        return new Loaded(null, skipped);
    }

    static int put(Map<ProfileKind, JsonObject> parts) {
        List<String> skipped = new ArrayList<>();
        UnityClient.get().config.quietly(() -> parts.forEach((kind, part) -> ProfileCodec.load(kind, part, skipped)));
        if (!skipped.isEmpty()) UnityClient.LOG.info("Left out of the config: {}", skipped);
        return skipped.size();
    }

    /** Everything as it comes, for these parts. */
    static void fresh(Set<ProfileKind> parts) {
        UnityClient.get().config.quietly(() -> parts.forEach(kind -> ProfileCodec.load(kind, new JsonObject(), new ArrayList<>())));
    }

    /** Remembers how it is now, to go back to once that one is loaded. */
    String keep(String loading) {
        JsonObject root = now();
        long at = System.currentTimeMillis();
        root.addProperty("loaded", loading);
        root.addProperty("at", at);
        root.addProperty("current", current);
        String problem = attempt("keep what's there now", () -> JsonStore.write(kept, root));
        if (problem == null) {
            before = new Before(loading, at);
            looked = true;
        }
        return problem;
    }

    /** What there's to go back to, or null. */
    public Before before() {
        if (!looked) {
            looked = true;
            JsonStore.Result file = JsonStore.read(kept);
            if (file.json() != null && problem(file.json()) == null) before = new Before(JsonStore.string(file.json(), "loaded", ""), (long) JsonStore.number(file.json(), "at", 0));
        }
        return before;
    }

    /** Everything as it was before the last one was loaded. */
    public String undo() {
        if (before() == null) return "There's nothing to go back to";
        JsonObject root = JsonStore.read(kept).json();
        String problem = problem(root);
        if (problem != null) return problem;
        put(parts(root));
        current(JsonStore.string(root, "current", ""), true);
        before = null;
        return attempt("tidy up", () -> Files.deleteIfExists(kept));
    }

    /** In words, for the list. */
    public static String words(Set<ProfileKind> parts) {
        if (parts.size() == ProfileKind.values().length) return "Everything";
        List<String> out = new ArrayList<>();
        for (ProfileKind kind : ProfileKind.values()) if (parts.contains(kind)) out.add(out.isEmpty() || kind == ProfileKind.HUD ? kind.label : kind.label.toLowerCase(Locale.ROOT));
        return String.join(", ", out);
    }

    private interface FileJob {
        void run() throws IOException;
    }

    private static String attempt(String what, FileJob job) {
        try {
            job.run();
            return null;
        } catch (IOException e) {
            return "Couldn't " + what + ": " + e.getMessage();
        }
    }
}
