package unity.world.seed;

import java.io.ByteArrayOutputStream;
import java.util.*;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import unity.world.chunks.BlockVolume;
import unity.world.chunks.ChunkCapture;

/**
 * What was made of a seed so far: one {@link SeedWorld} for each dimension, and the chunks that were finished, packed.
 * Only for {@code Workers.land}, which does one thing at a time.
 */
public final class Lands {
    /** Packed chunks to keep. About 15 kB each. */
    private static final int KEPT = 1500;
    private static final Map<String, SeedWorld> WORLDS = new HashMap<>();
    private static final Map<String, SeedChunks> CHUNKS = new HashMap<>();
    private static final Map<String, Packed> DONE = new LinkedHashMap<>(256, 0.75f, true);

    private record Packed(int minY, int height, String[] palette, byte[] cells, int[] turned) {}

    public enum OreProfile { CURRENT, LEGACY }

    private Lands() {}

    /** @param dimension {@code overworld}, {@code the_nether} or {@code the_end} */
    public static SeedWorld world(long seed, String dimension) {
        SeedWorld w = WORLDS.get(dimension);
        if (w != null && w.seed == seed) return w;
        CHUNKS.clear();
        DONE.clear();
        WORLDS.values().removeIf(o -> o.seed != seed);
        w = new SeedWorld(seed, dimension);
        WORLDS.put(dimension, w);
        return w;
    }

    /** A chunk as the seed makes it. {@code whole}: see {@link SeedChunks#SeedChunks}. */
    public static BlockVolume chunk(long seed, String dimension, boolean whole, int x, int z) {
        return chunk(seed, dimension, whole, x, z, OreProfile.CURRENT);
    }

    public static BlockVolume chunk(long seed, String dimension, boolean whole, int x, int z, OreProfile profile) {
        SeedWorld w = world(seed, dimension);
        String key = dimension + whole + profile, at = key + "/" + x + "/" + z;
        Packed p = DONE.get(at);
        if (p != null) return unpack(p);
        // One dimension at a time: what's kept of the others is of no use for now.
        CHUNKS.keySet().removeIf(k -> !k.equals(key));
        BlockVolume v = ChunkCapture.of(x, z, w.height.getMinY(), CHUNKS.computeIfAbsent(key, k -> new SeedChunks(w, whole, profile)).chunk(x, z)).unpack();
        DONE.put(at, pack(v));
        if (DONE.size() > KEPT) DONE.remove(DONE.keySet().iterator().next());
        return v;
    }

    /** Lets go of everything but the last few chunks. */
    public static void rest() {
        CHUNKS.clear();
    }

    private static Packed pack(BlockVolume v) {
        short[] cells = v.cells();
        // The low halves first: the high ones are nearly always nothing.
        byte[] raw = new byte[cells.length * 2];
        for (int i = 0; i < cells.length; i++) {
            raw[i] = (byte) cells[i];
            raw[cells.length + i] = (byte) (cells[i] >> 8);
        }
        Deflater d = new Deflater(Deflater.BEST_SPEED);
        try {
            d.setInput(raw);
            d.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 15);
            byte[] part = new byte[1 << 14];
            while (!d.finished()) out.write(part, 0, d.deflate(part));
            return new Packed(v.minY, v.height, v.palette(), out.toByteArray(), v.turned().clone());
        } finally {
            d.end();
        }
    }

    private static BlockVolume unpack(Packed p) {
        byte[] raw = new byte[p.height * 512];
        Inflater i = new Inflater();
        try {
            i.setInput(p.cells);
            for (int n = 0; n < raw.length; ) n += i.inflate(raw, n, raw.length - n);
        } catch (DataFormatException never) {
            throw new IllegalStateException(never);
        } finally {
            i.end();
        }
        short[] cells = new short[raw.length / 2];
        for (int k = 0; k < cells.length; k++) cells[k] = (short) (raw[k] & 255 | raw[cells.length + k] << 8);
        return new BlockVolume(p.minY, p.height, cells, p.palette, p.turned);
    }
}
