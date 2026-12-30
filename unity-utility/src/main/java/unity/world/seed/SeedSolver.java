package unity.world.seed;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Works out a world's seed from where buildings start. Where one starts within its region comes from two random numbers
 * that depend on the lower 48 bits of the seed. Their remainder by 8 depends on the lowest 20 only, so those are found
 * first and the 28 above them after. The last 16 bits play no part in it. They come from the hash of the seed every
 * server sends when you join.
 */
public final class SeedSolver {
    /**
     * Fewer than LEAST leave too many seeds to go through. Fewer than SURE could fit by chance, so even if a single one is
     * left it isn't believed without the hash. Seeds that place nearly everything alike take 30 to 80 starts to tell apart.
     */
    public static final int LEAST = 5, SURE = 12;
    static final long MUL = 0x5DEECE66DL, ADD = 0xBL, MASK = (1L << 48) - 1, X = 341873128712L, Z = 132897987541L;
    private static final int LOW = 20, MOST = 1 << 18;

    /** Where a building starts, in chunks. */
    public record Start(Landmark kind, int x, int z) {
        int regionX() {
            return Math.floorDiv(x, Landmark.SPACING);
        }

        int regionZ() {
            return Math.floorDiv(z, Landmark.SPACING);
        }

        /** Two of a kind never share a region. */
        public boolean clashes(Start o) {
            return kind == o.kind && regionX() == o.regionX() && regionZ() == o.regionZ();
        }

        /** Whether a world with this seed has the building there, biome aside. */
        public boolean fits(long seed) {
            return matches(seed, regionX() * X + regionZ() * Z + kind.salt, Math.floorMod(x, Landmark.SPACING), Math.floorMod(z, Landmark.SPACING));
        }
    }

    public enum Outcome {
        /** The whole seed, and its hash is the one the server sent. */
        FOUND,
        /** The part of it that places structures, from enough of them to be sure. The server's hash belongs to no seed that fits. */
        PLACEMENT,
        /** Several fit, and none has the server's hash. */
        MANY,
        /** None fits. The server has numbers of its own for its structures, or some of what was found was built by hand. */
        NONE,
        /** Too many fit to try them all on the hash. */
        TOO_FEW, CANCELLED
    }

    /** @param fitting how many ways the lower 48 bits could be */
    public record Result(Outcome outcome, long seed, int used, int fitting) {}

    private SeedSolver() {}

    /** Takes seconds with seven or more starts, longer with fewer. Not for the client thread. */
    public static Result solve(List<Start> all, long hash, BooleanSupplier cancelled, Consumer<String> progress) {
        List<Start> starts = new ArrayList<>();
        for (Start s : all) if (starts.stream().noneMatch(s::clashes)) starts.add(s);
        if (starts.size() < LEAST) return new Result(Outcome.TOO_FEW, 0, starts.size(), 0);
        Result r = attempt(starts, hash, cancelled, progress);
        if (r.outcome != Outcome.NONE || starts.size() <= LEAST + 1) return r;
        // One that somebody copied by hand spoils them all.
        for (int skip = 0; skip < starts.size(); skip++) {
            List<Start> fewer = new ArrayList<>(starts);
            fewer.remove(skip);
            Result without = attempt(fewer, hash, cancelled, progress);
            if (without.outcome == Outcome.FOUND || without.outcome == Outcome.PLACEMENT || without.outcome == Outcome.CANCELLED) return without;
        }
        return r;
    }

    private static Result attempt(List<Start> starts, long hash, BooleanSupplier cancelled, Consumer<String> progress) {
        int n = starts.size();
        long[] base = new long[n];
        int[] x = new int[n], z = new int[n];
        for (int i = 0; i < n; i++) {
            Start s = starts.get(i);
            base[i] = s.regionX() * X + s.regionZ() * Z + s.kind.salt;
            x[i] = Math.floorMod(s.x, Landmark.SPACING);
            z[i] = Math.floorMod(s.z, Landmark.SPACING);
            if (x[i] >= Landmark.SPREAD || z[i] >= Landmark.SPREAD) return new Result(Outcome.NONE, 0, n, 0);
        }
        List<Integer> lows = new ArrayList<>();
        for (int low = 0; low < 1 << LOW; low++) if (lowFits(low, base, x, z)) lows.add(low);
        long[] fitting = new long[64];
        int found = 0;
        for (int k = 0; k < lows.size(); k++) {
            int low = lows.get(k);
            for (int high = 0; high < 1 << 48 - LOW; high++) {
                if ((high & 0xFFFFFF) == 0) {
                    if (cancelled.getAsBoolean()) return new Result(Outcome.CANCELLED, 0, n, 0);
                    progress.accept("step 1 of 2, " + (int) (100 * (k + high / (double) (1 << 48 - LOW)) / lows.size()) + "%");
                }
                long seed = (long) high << LOW | low;
                if (!fits(seed, base, x, z)) continue;
                if (found == MOST) return new Result(Outcome.TOO_FEW, 0, n, found);
                if (found == fitting.length) fitting = Arrays.copyOf(fitting, found * 2);
                fitting[found++] = seed;
            }
        }
        if (found == 0) return new Result(Outcome.NONE, 0, n, 0);
        SeedHash sha = new SeedHash();
        for (int i = 0; i < found; i++) {
            if (cancelled.getAsBoolean()) return new Result(Outcome.CANCELLED, 0, n, 0);
            if (i % 16 == 0) progress.accept("step 2 of 2, " + 100 * i / found + "%");
            for (long top = 0; top < 1 << 16; top++) if (sha.of(top << 48 | fitting[i]) == hash) return new Result(Outcome.FOUND, top << 48 | fitting[i], n, found);
        }
        return new Result(found == 1 && n >= SURE ? Outcome.PLACEMENT : Outcome.MANY, fitting[0], n, found);
    }

    private static boolean lowFits(long seed, long[] base, int[] x, int[] z) {
        for (int i = 0; i < base.length; i++) {
            long s = (seed + base[i] ^ MUL) * MUL + ADD;
            if ((s >>> 17 & 7) != (x[i] & 7)) return false;
            if ((s * MUL + ADD >>> 17 & 7) != (z[i] & 7)) return false;
        }
        return true;
    }

    private static boolean fits(long seed, long[] base, int[] x, int[] z) {
        for (int i = 0; i < base.length; i++) if (!matches(seed, base[i], x[i], z[i])) return false;
        return true;
    }

    private static boolean matches(long seed, long base, int x, int z) {
        long s = (seed + base ^ MUL) * MUL + ADD & MASK;
        if ((int) (s >>> 17) % Landmark.SPREAD != x) return false;
        return (int) ((s * MUL + ADD & MASK) >>> 17) % Landmark.SPREAD == z;
    }
}
