package unity.builder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.stream.Stream;
import unity.UnityClient;

/** The designs you can choose from: a few that are always there, and the files in Unity's schematics folder. */
public final class Library {
    /** @param file its name in the folder, or null for one that's always there */
    public record Entry(String name, String file, long size) {
        /** What it's remembered by. */
        public String key() {
            return file == null ? "starter:" + name : file;
        }
    }

    private static List<Entry> entries;
    private static long listed;

    private Library() {}

    public static Path folder() {
        return UnityClient.get().config.folder.resolve("schematics");
    }

    /** What there is, looked up again every other second. */
    public static List<Entry> all() {
        long now = System.nanoTime();
        if (entries != null && now - listed < 2_000_000_000L) return entries;
        listed = now;
        List<Entry> out = new ArrayList<>();
        for (Design d : Starters.all()) out.add(new Entry(d.name(), null, 0));
        try (Stream<Path> files = Files.isDirectory(folder()) ? Files.list(folder()) : Stream.empty()) {
            files.filter(Files::isRegularFile).filter(f -> DesignReader.readable(f.toString())).sorted().limit(500).forEach(f -> out.add(new Entry(title(f.getFileName().toString()), f.getFileName().toString(), f.toFile().length())));
        } catch (IOException e) {
            UnityClient.LOG.warn("Can't list the schematics", e);
        }
        return entries = List.copyOf(out);
    }

    private static String title(String file) {
        String name = file.substring(0, file.lastIndexOf('.')).replace('_', ' ').replace('-', ' ').strip();
        return name.isEmpty() ? file : Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    /** A file was added, and is to be seen at once. */
    public static void changed() {
        listed = 0;
        entries = null;
    }

    /**
     * Opens one in the background.
     *
     * @param then gets the design, or what went wrong, on the game's own thread
     */
    public static void open(String key, BiConsumer<Design, String> then) {
        if (key.startsWith("starter:")) {
            String name = key.substring(8);
            for (Design d : Starters.all()) if (d.name().equals(name)) {
                then.accept(d, null);
                return;
            }
            then.accept(null, "There's no design called " + name);
            return;
        }
        Path file = folder().resolve(key).normalize();
        if (!file.startsWith(folder().normalize()) || !Files.isRegularFile(file)) {
            then.accept(null, "The file is gone");
            return;
        }
        UnityClient.get().workers.io(() -> {
            Design design = null;
            String wrong = null;
            try {
                design = DesignReader.read(file);
            } catch (IOException | RuntimeException e) {
                UnityClient.LOG.warn("Can't read {}", key, e);
                wrong = e instanceof IOException && e.getMessage() != null ? e.getMessage() : "The file can't be read";
            }
            Design got = design;
            String why = wrong;
            UnityClient.mc().execute(() -> then.accept(got, why));
        });
    }
}
