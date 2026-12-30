package unity.world.growth;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;
import unity.UnityClient;
import unity.world.growth.Growth.Mark;

/** How everything that grows stood when you last saw it, for one dimension of one world. One file. */
public final class GrowthStore {
    private static final int MAGIC = 0x554E4731; // UNG1
    private static final int MAX_CHUNKS = 200_000, MAX_MARKS = 5000;

    /**
     * @param looked when {@code growth} was read
     * @param until  when you were last there
     * @param own    milliseconds the chunk has been loaded for you altogether
     */
    public record Entry(int x, int z, Growth growth, long looked, long until, long own) {}

    private final Path file;
    private final Map<Long, Entry> entries = new ConcurrentHashMap<>();
    private volatile boolean dirty;

    public GrowthStore(Path file) {
        this.file = file;
    }

    public Entry get(long key) {
        return entries.get(key);
    }

    public void put(long key, Entry entry) {
        entries.put(key, entry);
        dirty = true;
    }

    /** You were in this chunk's reach until now, for so many more milliseconds. */
    public void left(long key, long now, long stayed) {
        if (entries.computeIfPresent(key, (k, e) -> new Entry(e.x, e.z, e.growth, e.looked, now, e.own + stayed)) != null) dirty = true;
    }

    public int size() {
        return entries.size();
    }

    /** Reads the file. Anything already noted wins. */
    public void open() {
        if (!Files.exists(file)) return;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new InflaterInputStream(Files.newInputStream(file)), 1 << 15))) {
            if (in.readInt() != MAGIC) throw new IOException("Not a growth file");
            int count = in.readInt();
            if (count < 0 || count > MAX_CHUNKS) throw new IOException("Impossible number of chunks: " + count);
            Plant[] plants = Plant.values();
            for (int i = 0; i < count; i++) {
                int x = in.readInt(), z = in.readInt();
                long looked = in.readLong(), until = in.readLong(), own = in.readLong();
                int n = in.readUnsignedShort();
                if (n > MAX_MARKS) throw new IOException("Impossible number of plants: " + n);
                List<Mark> marks = new ArrayList<>(n);
                for (int k = 0; k < n; k++) {
                    int plant = in.readUnsignedByte(), key = in.readInt(), stage = in.readByte(), progress = in.readUnsignedByte();
                    boolean free = in.readBoolean();
                    if (plant < plants.length) marks.add(new Mark(plants[plant], key, stage, progress, free));
                }
                entries.putIfAbsent(unity.world.analysis.ChunkReport.key(x, z), new Entry(x, z, new Growth(List.copyOf(marks)), looked, until, own));
            }
        } catch (IOException | RuntimeException e) {
            UnityClient.LOG.warn("What was known about growth in {} can't be read, starting over", file, e);
        }
    }

    /** Writes the file when something changed, keeping the {@code limit} chunks you were in last. */
    public void save(int limit) {
        if (!dirty) return;
        dirty = false;
        List<Entry> all = new ArrayList<>(entries.values());
        if (all.size() > limit) {
            all.sort(Comparator.comparingLong(e -> -e.until));
            all = all.subList(0, limit);
        }
        try {
            Files.createDirectories(file.getParent());
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new DeflaterOutputStream(Files.newOutputStream(temporary)), 1 << 15))) {
                out.writeInt(MAGIC);
                out.writeInt(all.size());
                for (Entry e : all) {
                    out.writeInt(e.x);
                    out.writeInt(e.z);
                    out.writeLong(e.looked);
                    out.writeLong(e.until);
                    out.writeLong(e.own);
                    List<Mark> marks = e.growth.marks();
                    out.writeShort(marks.size());
                    for (Mark m : marks) {
                        out.writeByte(m.plant().ordinal());
                        out.writeInt(m.key());
                        out.writeByte(m.stage());
                        out.writeByte(Math.min(255, m.progress()));
                        out.writeBoolean(m.free());
                    }
                }
            }
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            UnityClient.LOG.warn("Couldn't save what's known about growth in {}", file, e);
        }
    }
}
