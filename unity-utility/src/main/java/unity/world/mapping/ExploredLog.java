package unity.world.mapping;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import unity.UnityClient;
import unity.world.analysis.ChunkReport;

/** Which chunks of one dimension you've seen, since when and how often. Kept apart from the snapshots, which are dropped after a while. */
public final class ExploredLog {
    /** @param visits separate times you've been near it */
    public record Seen(int x, int z, long first, long last, int visits) {}

    private static final int VERSION = 1, MOST = 200_000;
    /** Coming back within this time is the same visit. */
    static final long SAME = 20 * 60_000;

    private final Path file;
    private final Map<Long, Seen> chunks = new ConcurrentHashMap<>();
    private volatile boolean dirty;
    private volatile int version;

    public ExploredLog(Path file) {
        this.file = file;
    }

    /** Reads what's on disk. Chunks seen in the meantime keep their new times. IO thread. */
    public void open() {
        if (!Files.exists(file)) return;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))))) {
            if (in.readInt() != VERSION) return;
            int n = in.readInt();
            for (int i = 0; i < Math.min(n, MOST); i++) {
                Seen old = new Seen(in.readInt(), in.readInt(), in.readLong(), in.readLong(), in.readUnsignedShort());
                chunks.merge(ChunkReport.key(old.x, old.z), old, (a, b) -> new Seen(a.x, a.z, Math.min(a.first, b.first), Math.max(a.last, b.last), a.visits + b.visits));
            }
        } catch (IOException | RuntimeException e) {
            UnityClient.LOG.warn("Couldn't read which chunks were explored: {}", file, e);
        }
        version++;
    }

    /** A chunk known from elsewhere, such as an older version's snapshots. Doesn't count as a visit. */
    public void known(int x, int z, long time) {
        if (chunks.putIfAbsent(ChunkReport.key(x, z), new Seen(x, z, time, time, 1)) == null) {
            dirty = true;
            version++;
        }
    }

    public void seen(int x, int z, long now) {
        chunks.merge(ChunkReport.key(x, z), new Seen(x, z, now, now, 1), (old, fresh) -> new Seen(x, z, Math.min(old.first, now), Math.max(old.last, now), Math.min(0xFFFF, old.visits + (now - old.last > SAME ? 1 : 0))));
        dirty = true;
        version++;
    }

    public Seen get(int x, int z) {
        return chunks.get(ChunkReport.key(x, z));
    }

    public int size() {
        return chunks.size();
    }

    /** Goes up whenever something here changes. */
    public int version() {
        return version;
    }

    /** When the first chunk was seen, or 0. */
    public long since() {
        return chunks.values().stream().mapToLong(Seen::first).min().orElse(0);
    }

    /** How many chunks were new in each of {@code bins} equal stretches of time. */
    public int[] discovered(long from, long to, int bins) {
        int[] out = new int[bins];
        for (Seen s : chunks.values()) if (s.first >= from && s.first <= to) out[(int) Math.min(bins - 1, (s.first - from) * bins / Math.max(1, to - from))]++;
        return out;
    }

    /** Writes everything down if anything changed. IO thread. */
    public void save() {
        if (!dirty) return;
        dirty = false;
        List<Seen> all = new ArrayList<>(chunks.values());
        if (all.size() > MOST) {
            all.sort(Comparator.comparingLong(Seen::last).reversed());
            all = all.subList(0, MOST);
        }
        try {
            Files.createDirectories(file.getParent());
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(temporary))))) {
                out.writeInt(VERSION);
                out.writeInt(all.size());
                for (Seen s : all) {
                    out.writeInt(s.x);
                    out.writeInt(s.z);
                    out.writeLong(s.first);
                    out.writeLong(s.last);
                    out.writeShort(Math.min(0xFFFF, s.visits));
                }
            }
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            dirty = true;
            UnityClient.LOG.warn("Couldn't save which chunks were explored", e);
        }
    }
}
