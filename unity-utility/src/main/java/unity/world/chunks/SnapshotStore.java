package unity.world.chunks;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import unity.UnityClient;
import unity.world.analysis.ChunkReport;

/** The latest snapshot of every chunk seen in one dimension of one world, a file each. */
public final class SnapshotStore {
    private static final String SUFFIX = ".uns";
    private final Path folder;
    private final Set<Long> known = ConcurrentHashMap.newKeySet();

    public SnapshotStore(Path folder) {
        this.folder = folder;
    }

    private Path file(int x, int z) {
        return folder.resolve(x + "." + z + SUFFIX);
    }

    /** Told about a chunk that's stored, and when it was. */
    public interface Listed {
        void chunk(int x, int z, long time);
    }

    /** Lists what's stored, dropping the oldest beyond {@code limit}. Runs on the IO thread. */
    public void open(int limit, Listed each) {
        if (!Files.isDirectory(folder)) return;
        record Entry(Path path, long time, long key) {}
        List<Entry> entries = new ArrayList<>();
        try (Stream<Path> files = Files.list(folder)) {
            for (Path path : files.toList()) {
                String[] name = path.getFileName().toString().split("\\.");
                if (name.length != 3 || !path.toString().endsWith(SUFFIX)) continue;
                try {
                    entries.add(new Entry(path, Files.getLastModifiedTime(path).toMillis(), ChunkReport.key(Integer.parseInt(name[0]), Integer.parseInt(name[1]))));
                } catch (NumberFormatException e) {
                    // Not one of ours.
                }
            }
            entries.sort(Comparator.comparingLong(Entry::time));
            for (int i = 0; i < entries.size() - limit; i++) Files.deleteIfExists(entries.get(i).path);
            for (int i = Math.max(0, entries.size() - limit); i < entries.size(); i++) known.add(entries.get(i).key);
            for (Entry e : entries) each.chunk((int) e.key, (int) (e.key >> 32), e.time);
        } catch (IOException e) {
            UnityClient.LOG.warn("Couldn't list chunk snapshots in {}", folder, e);
        }
    }

    public boolean has(int x, int z) {
        return known.contains(ChunkReport.key(x, z));
    }

    /** Keys ({@link ChunkReport#key}) of every stored chunk. */
    public Set<Long> known() {
        return known;
    }

    /** The stored snapshot, or null when there's none or it can't be read. */
    public SnapshotCodec.Snapshot read(int x, int z) {
        Path file = file(x, z);
        if (!Files.exists(file)) return null;
        try {
            return SnapshotCodec.decode(Files.readAllBytes(file));
        } catch (IOException | RuntimeException e) {
            UnityClient.LOG.warn("Discarding a damaged chunk snapshot: {}", file);
            try {
                Files.deleteIfExists(file);
            } catch (IOException ignored) {
                // It's overwritten by the next save anyway.
            }
            known.remove(ChunkReport.key(x, z));
            return null;
        }
    }

    public void write(int x, int z, SnapshotCodec.Snapshot snapshot) {
        try {
            Files.createDirectories(folder);
            Path temporary = folder.resolve(x + "." + z + ".tmp");
            Files.write(temporary, SnapshotCodec.encode(snapshot));
            Files.move(temporary, file(x, z), StandardCopyOption.REPLACE_EXISTING);
            known.add(ChunkReport.key(x, z));
        } catch (IOException e) {
            UnityClient.LOG.warn("Couldn't save a chunk snapshot in {}", folder, e);
        }
    }
}
