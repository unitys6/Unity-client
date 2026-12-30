package unity.utils;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;

/**
 * Where to look next when going through land from a start outwards. Everything is in chunks.
 *
 * @param startX  where the search began
 * @param spacing how far the stops are apart, which is also how wide the square around each is
 * @param offset  where in its square a stop is, counted from the lowest corner
 * @param rings   how many rings around the one it began in
 */
public record SearchPattern(int startX, int startZ, int spacing, int offset, int rings) {
    /** How many stops a patch is wide. */
    private static final int PATCH = 3;
    /** Directions a leg can go in, and how much of what it crosses has to be new. */
    private static final int WAYS = 24;
    private static final double FRESH = 0.34;

    /** @param x its chunk, {@code col} and {@code row} its place on the grid */
    public record Stop(int col, int row, int x, int z) {
        /** How far it is, squared. */
        double from(double cx, double cz) {
            return (x - cx) * (x - cx) + (z - cz) * (z - cz);
        }
    }

    public SearchPattern {
        if (spacing < 1 || offset < 0 || offset >= spacing || rings < 0) throw new IllegalArgumentException("spacing " + spacing + ", offset " + offset + ", rings " + rings);
    }

    /**
     * The next stop. The land is gone through in patches of three by three stops: one patch is finished before the next
     * begins, and the next is one that's near both the start and you. So it turns all the time and gets to every side,
     * also when a lot of land around the start is left out.
     *
     * @param done which ones are left out
     * @return null when nothing is left
     */
    public Stop next(double cx, double cz, Predicate<Stop> done) {
        int col = Math.floorDiv(startX, spacing), row = Math.floorDiv(startZ, spacing);
        // The patch you're in comes first once it's begun.
        int a = Math.floorDiv(Math.floorDiv((int) Math.floor(cx), spacing) - col + 1, PATCH), b = Math.floorDiv(Math.floorDiv((int) Math.floor(cz), spacing) - row + 1, PATCH);
        Stop here = begun(col, row, a, b, done) ? nearest(col, row, a, b, cx, cz, done) : null;
        if (here != null) return here;
        double wide = PATCH * spacing, x0 = col * spacing + offset, z0 = row * spacing + offset, least = Double.MAX_VALUE;
        Stop best = null;
        for (int r = 0; r <= (rings + 1) / PATCH && 2 * r * wide < least; r++) {
            for (int i = 0; i < Math.max(1, 8 * r); i++) {
                int[] at = around(r, i);
                double x = x0 + at[0] * wide, z = z0 + at[1] * wide, cost = 2 * r * wide + Math.hypot(x - cx, z - cz);
                if (cost >= least) continue;
                Stop s = nearest(col, row, at[0], at[1], cx, cz, done);
                if (s == null) continue;
                least = cost;
                best = s;
            }
        }
        return best;
    }

    /**
     * Where to go straight on to next, for somebody who's fast and wants to see a lot: the end of a long way through land
     * that's still new. Which way is left to chance among the good ones, so it neither circles nor goes one way for ever.
     * Up to 60 degrees aside are all the same to it; sharper than that only when there's little new ahead.
     *
     * @param heading which way you've been going, as an angle from the x axis toward the z axis
     * @param length  how far at most
     * @param random  one that always says 0 keeps going straight
     * @return null when there's no such way from here; then {@link #next} still knows what's left
     */
    public Stop leg(double cx, double cz, double heading, double length, Predicate<Stop> done, RandomGenerator random) {
        Map<Stop, Boolean> known = new HashMap<>();
        double most = Double.NEGATIVE_INFINITY, home = Math.hypot(cx - startX, cz - startZ);
        Stop best = null, here = at(cx, cz);
        for (int i = 0; i < WAYS; i++) {
            double turn = Math.PI * 2 * i / WAYS, dx = Math.cos(heading + turn), dz = Math.sin(heading + turn), chance = 0.25 * random.nextDouble();
            for (double part : new double[] {1, 0.6, 0.35}) {
                double far = length * part;
                Stop end = at(cx + dx * far, cz + dz * far);
                if (end.equals(here) || !inside(end.col - Math.floorDiv(startX, spacing), end.row - Math.floorDiv(startZ, spacing)) || known.computeIfAbsent(end, done::test)) continue;
                Set<Stop> crossed = new HashSet<>(Set.of(end));
                for (double s = spacing; s < far; s += spacing / 2.0) crossed.add(at(cx + dx * s, cz + dz * s));
                double fresh = crossed.stream().filter(s -> !known.computeIfAbsent(s, done::test)).count() / (double) crossed.size();
                if (fresh < FRESH) continue;
                double score = fresh * Math.sqrt(part) + chance + 0.05 * Math.cos(turn) + 0.4 * Math.min(Math.cos(turn), 0.5) + 0.1 * (Math.hypot(end.x - startX, end.z - startZ) - home) / length;
                if (score <= most) continue;
                most = score;
                best = end;
            }
        }
        return best;
    }

    /** The stop whose square a place is in. */
    public Stop at(double cx, double cz) {
        return stop(Math.floorDiv((int) Math.floor(cx), spacing), Math.floorDiv((int) Math.floor(cz), spacing));
    }

    private boolean begun(int col, int row, int a, int b, Predicate<Stop> done) {
        boolean some = false;
        for (int i = 0; i < PATCH * PATCH; i++) some |= inside(a * PATCH - 1 + i % PATCH, b * PATCH - 1 + i / PATCH) && done.test(stop(col + a * PATCH - 1 + i % PATCH, row + b * PATCH - 1 + i / PATCH));
        return some;
    }

    /**
     * What's left of a patch, the nearest to you first. Along the outside it goes in and out instead of straight on: the
     * patches north and south of the start are gone through from north to south, the others from east to west.
     */
    private Stop nearest(int col, int row, int a, int b, double cx, double cz, Predicate<Stop> done) {
        double wx = Math.abs(a) > Math.abs(b) ? 0.7 : 1, wz = Math.abs(a) > Math.abs(b) ? 1 : 0.7, least = Double.MAX_VALUE;
        Stop best = null;
        for (int i = 0; i < PATCH * PATCH; i++) {
            int x = a * PATCH - 1 + i % PATCH, z = b * PATCH - 1 + i / PATCH;
            if (!inside(x, z)) continue;
            Stop s = stop(col + x, row + z);
            double cost = (s.x() - cx) * (s.x() - cx) * wx + (s.z() - cz) * (s.z() - cz) * wz;
            if (cost >= least || done.test(s)) continue;
            least = cost;
            best = s;
        }
        return best;
    }

    private boolean inside(int x, int z) {
        return Math.max(Math.abs(x), Math.abs(z)) <= rings;
    }

    /** The {@code i}th place of a ring, clockwise from its north-west corner. */
    private static int[] around(int r, int i) {
        int side = 2 * r, along = r == 0 ? 0 : i % side;
        return r == 0 ? new int[] {0, 0} : switch (i / side) {
            case 0 -> new int[] {along - r, -r};
            case 1 -> new int[] {r, along - r};
            case 2 -> new int[] {r - along, r};
            default -> new int[] {-r, r - along};
        };
    }

    private Stop stop(int col, int row) {
        return new Stop(col, row, col * spacing + offset, row * spacing + offset);
    }
}
