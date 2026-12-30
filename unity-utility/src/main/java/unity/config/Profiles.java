package unity.config;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Named profile files, one folder per {@link ProfileKind}. Methods that can fail return the reason, or null. */
public final class Profiles {
    public static final String DEFAULT = "Default";
    private final Path root;

    /** What loading came to: {@code problem} is null when the profile was applied. */
    public record Loaded(JsonStore.State state, String problem, List<String> skipped) {}

    public Profiles(Path root) {
        this.root = root;
    }

    public Path file(ProfileKind kind, String name) {
        return root.resolve(kind.folder).resolve(name + ".json");
    }

    public static boolean validName(String name) {
        return name.matches("[\\p{L}\\p{N} _-]{1,32}") && name.equals(name.strip());
    }

    public List<String> names(ProfileKind kind) {
        List<String> names = new ArrayList<>(List.of(DEFAULT));
        Path folder = root.resolve(kind.folder);
        if (Files.isDirectory(folder)) {
            try (Stream<Path> files = Files.list(folder)) {
                files.map(f -> f.getFileName().toString()).filter(n -> n.endsWith(".json")).map(n -> n.substring(0, n.length() - 5))
                    .filter(n -> !n.equals(DEFAULT)).sorted(String.CASE_INSENSITIVE_ORDER).forEach(names::add);
            } catch (IOException e) {
                // Only Default is offered.
            }
        }
        return names;
    }

    public JsonObject snapshot(ProfileKind kind) {
        return ProfileCodec.save(kind);
    }

    /** Reads and applies a profile. A missing Default simply means the defaults. */
    public Loaded load(ProfileKind kind, String name) {
        JsonStore.Result file = JsonStore.read(file(kind, name));
        List<String> skipped = new ArrayList<>();
        if (file.state() != JsonStore.State.OK) {
            boolean fresh = file.state() == JsonStore.State.MISSING && name.equals(DEFAULT);
            ProfileCodec.load(kind, new JsonObject(), skipped);
            return new Loaded(file.state(), fresh ? null : file.state() == JsonStore.State.MISSING ? "There's no profile called " + name : "The profile file was damaged", skipped);
        }
        String problem = ProfileCodec.problem(kind, file.json());
        if (problem != null) return new Loaded(JsonStore.State.OK, problem, skipped);
        ProfileCodec.load(kind, file.json(), skipped);
        return new Loaded(JsonStore.State.OK, null, skipped);
    }

    public String nameProblem(ProfileKind kind, String name) {
        if (!validName(name)) return "Use 1 to 32 letters, numbers, spaces, - or _";
        for (String other : names(kind)) if (other.equalsIgnoreCase(name)) return "There's already a profile called " + other;
        return null;
    }

    public String rename(ProfileKind kind, String from, String to) {
        if (from.equals(DEFAULT)) return "The Default profile can't be renamed";
        String problem = nameProblem(kind, to);
        if (problem != null) return problem;
        return attempt("rename", () -> Files.move(file(kind, from), file(kind, to)));
    }

    /** Copies a profile to the first free "name 2", "name 3"... */
    public String duplicate(ProfileKind kind, String name) {
        String base = name.length() > 28 ? name.substring(0, 28).strip() : name;
        int n = 2;
        while (names(kind).contains(base + " " + n)) n++;
        String copy = base + " " + n;
        return attempt("copy", () -> {
            if (Files.exists(file(kind, name))) Files.copy(file(kind, name), file(kind, copy));
            else JsonStore.write(file(kind, copy), snapshot(kind));
        });
    }

    public String delete(ProfileKind kind, String name) {
        return attempt("delete", () -> Files.deleteIfExists(file(kind, name)));
    }

    /** The profile as text, for the clipboard; null if it can't be read. */
    public String exportText(ProfileKind kind, String name) {
        try {
            return Files.exists(file(kind, name)) ? Files.readString(file(kind, name)) : JsonStore.text(snapshot(kind));
        } catch (IOException e) {
            return null;
        }
    }

    /** Checks a shared profile and stores it under a new name, without switching to it. */
    public String importText(ProfileKind kind, String name, String text) {
        JsonObject json = JsonStore.parse(text);
        String problem = ProfileCodec.problem(kind, json);
        if (problem == null) problem = nameProblem(kind, name);
        if (problem != null) return problem;
        return attempt("import", () -> JsonStore.write(file(kind, name), json));
    }

    private interface FileJob {
        void run() throws IOException;
    }

    private static String attempt(String what, FileJob job) {
        try {
            job.run();
            return null;
        } catch (IOException e) {
            return "Couldn't " + what + " the profile: " + e.getMessage();
        }
    }
}
