package unity.world.growth;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import unity.world.growth.Freshness.State;

/**
 * Follows a strip of chunks that were there before through land that's new: the way somebody took. Works out which way it
 * goes on from what the chunks around look like. Chunks that say neither count for nothing, and those that never came
 * aren't asked about.
 */
public final class Trail {
    /** What a chunk looks like, or null when it hasn't been sent. */
    public interface Chunks {
        State at(int x, int z);
    }

    /**
     * @param yaw   which way it goes on, in degrees as Minecraft counts them
     * @param old   chunks ahead that were there before
     * @param fresh chunks ahead that are new
     */
    public record Way(double yaw, int old, int fresh) {
        /** Whether there's a trail to go by at all. */
        public boolean sure() {
            return old >= LEAST;
        }

        /** New land and nothing else. */
        public boolean over() {
            return old < LEAST && fresh >= LEAST * 3;
        }
    }

    /** So few chunks can be anything. */
    static final int LEAST = 3;
    /** Half the angle it looks into, in degrees, and the steps it does that in. */
    private static final int AHEAD = 65, STEP = 5;
    /** Half as wide as what somebody leaves behind at the least, in chunks. */
    private static final double HALF = 3;
    /** What lies further to the sides counts a little as well, which keeps to the middle of a wide one. */
    private static final double WIDE = 8, SIDES = 0.35;
    /** How far around you the chunks are that the rest is expected to be like. */
    private static final double AROUND = 4.5;
    /**
     * How much each kind of chunk says for a trail there or against it. Most say nothing on a trail as well as off it,
     * but where many are and none is old there's hardly one.
     */
    private static final double OLD = 2.3, NEW = -2.7, SILENT = -0.15;
    /** What a turn has to be worth, for each degree: straight on it is, as long as nothing speaks against it. */
    private static final double TURN = 0.006;
    /** So much of the land may be missing when it says that a trail ends. */
    private static final double GAPS = 0.12;

    private Trail() {}

    /**
     * @param cx    where you are, in chunks and parts of them
     * @param yaw   which way you're going
     * @param reach how many chunks around you to go by
     */
    public static Way ahead(Chunks chunks, double cx, double cz, double yaw, int reach) {
        int side = 2 * reach + 3, x0 = (int) Math.floor(cx) - reach - 1, z0 = (int) Math.floor(cz) - reach - 1, old = 0, fresh = 0;
        State[] seen = new State[side * side];
        double fx = -Math.sin(Math.toRadians(yaw)), fz = Math.cos(Math.toRadians(yaw)), least = Math.cos(Math.toRadians(AHEAD));
        for (int i = 0; i < seen.length; i++) {
            double dx = x0 + i % side + 0.5 - cx, dz = z0 + i / side + 0.5 - cz, far = Math.hypot(dx, dz);
            if (far > reach) continue;
            State s = seen[i] = chunks.at(x0 + i % side, z0 + i / side);
            if (far < 1.5 || (dx * fx + dz * fz) / far < least) continue;
            if (s == State.OLD) old++;
            if (s == State.NEW) fresh++;
        }
        if (old < LEAST) return new Way(yaw, old, fresh);
        // What hasn't been sent yet is taken to be like the chunks around you, so that land that's late is no reason to turn.
        double near = 0, known = 0;
        for (int i = 0; i < seen.length; i++) {
            if (seen[i] == null || Math.hypot(x0 + i % side + 0.5 - cx, z0 + i / side + 0.5 - cz) > AROUND) continue;
            near += says(seen[i]);
            known++;
        }
        double like = known == 0 ? 0 : Math.max(0, near / known) * 0.95;
        // For each way it could go on: what the chunks in a strip along it say, on average.
        double best = Double.NEGATIVE_INFINITY, to = yaw;
        for (int turn = 0; turn <= AHEAD; turn += STEP) {
            for (int sign = -1; sign <= 1; sign += 2) {
                double way = Math.toRadians(yaw + sign * turn), wx = -Math.sin(way), wz = Math.cos(way), sum = 0, all = 0, sides = 0, both = 0;
                for (int i = 0; i < seen.length; i++) {
                    double dx = x0 + i % side + 0.5 - cx, dz = z0 + i / side + 0.5 - cz;
                    if (seen[i] == null && Math.hypot(dx, dz) > reach) continue;
                    double along = dx * wx + dz * wz, aside = Math.abs(dx * wz - dz * wx);
                    if (along < 1 || aside > WIDE + 0.5) continue;
                    double w = Math.min(1, along / 4), says = w * (seen[i] == null ? like : says(seen[i]));
                    if (aside > HALF + 0.5) {
                        sides += says;
                        both += w;
                    } else {
                        sum += says;
                        all += w;
                    }
                }
                double score = sum / Math.max(all, 1) + SIDES * sides / Math.max(both, 1) - TURN * turn;
                if (score <= best + 1e-9) continue;
                best = score;
                to = yaw + sign * turn;
            }
        }
        return new Way(to, old, fresh);
    }

    private static double says(State s) {
        return switch (s) {
            case OLD -> OLD;
            case NEW -> NEW;
            case UNKNOWN -> SILENT;
        };
    }

    /** The way to begin: the one you look, or else the one with the most old chunks. */
    public static Way start(Chunks chunks, double cx, double cz, double yaw, int reach) {
        Way best = ahead(chunks, cx, cz, yaw, reach);
        if (best.sure()) return best;
        for (int turn = 30; turn < 360; turn += 30) {
            Way w = ahead(chunks, cx, cz, yaw + turn, reach);
            if (w.old > best.old) best = w;
        }
        return best;
    }

    /**
     * The way it has come. A trail is older than its two edges look, and wide enough to turn round on: where it ends,
     * what's old goes on in one direction only, and that's back.
     */
    public static final class Path {
        /** How far apart the points are, how near to its own way it counts as back on it, and from which turn on. In chunks and degrees. */
        private static final double EVERY = 1.5, NEAR = 14, BACK = 120, LONG = 12;
        /** How far from the last place, and how far off its own way at the least, it looks for where it goes on. */
        private static final double SEARCH = 32, ASIDE = 9;

        private record Point(double x, double z, double yaw, double gone) {}

        private final List<Point> points = new ArrayList<>();

        public void clear() {
            points.clear();
        }

        /**
         * Where what was there before goes on beside the way it has come. Whoever flies past a bend sees nothing but new
         * land ahead, though the trail only turned: its chunks still hang together with the last ones that were passed.
         *
         * @param chunks also those that have gone out of sight by now
         * @param not    places that have been tried already, as {x, z}
         * @return the furthest of them, or null if there's none: then it really ends
         */
        public double[] further(Chunks chunks, List<double[]> not) {
            if (points.isEmpty()) return null;
            Point last = points.getLast();
            Set<Long> seen = new HashSet<>();
            ArrayDeque<int[]> line = new ArrayDeque<>();
            for (Point p : points.reversed()) {
                if (last.gone - p.gone > SEARCH) break;
                spread(chunks, (int) Math.floor(p.x), (int) Math.floor(p.z), last, seen, line);
            }
            double[] best = null;
            double most = ASIDE;
            while (!line.isEmpty()) {
                int[] at = line.poll();
                double x = at[0] + 0.5, z = at[1] + 0.5, far = Double.MAX_VALUE;
                for (Point p : points) far = Math.min(far, Math.hypot(p.x - x, p.z - z));
                if (far > most && not.stream().allMatch(t -> Math.hypot(t[0] - x, t[1] - z) > ASIDE)) {
                    most = far;
                    best = new double[] {x, z};
                }
                spread(chunks, at[0], at[1], last, seen, line);
            }
            if (best == null) return null;
            // That's a corner of it, most likely. It goes on from the middle.
            double sx = 0, sz = 0;
            int n = 0;
            for (long one : seen) {
                double x = (int) (one >> 32) + 0.5, z = (int) one + 0.5;
                if (Math.hypot(x - best[0], z - best[1]) > WIDE) continue;
                sx += x;
                sz += z;
                n++;
            }
            return new double[] {sx / n, sz / n};
        }

        /** The old chunks around one, over a gap of one that says nothing. */
        private static void spread(Chunks chunks, int x, int z, Point last, Set<Long> seen, ArrayDeque<int[]> line) {
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                int cx = x + dx, cz = z + dz;
                if (Math.hypot(cx - last.x, cz - last.z) > SEARCH || chunks.at(cx, cz) != State.OLD || !seen.add((long) cx << 32 | cz & 0xFFFFFFFFL)) continue;
                line.add(new int[] {cx, cz});
            }
        }

        /** Takes back what led past the bend, up to where the way to this place branches off. Which way that is from there, in degrees. */
        public double back(double x, double z) {
            int nearest = 0;
            for (int i = 1; i < points.size(); i++) if (Math.hypot(points.get(i).x - x, points.get(i).z - z) < Math.hypot(points.get(nearest).x - x, points.get(nearest).z - z)) nearest = i;
            if (points.isEmpty()) return 0;
            Point from = points.get(nearest);
            points.subList(nearest + 1, points.size()).clear();
            // On its own way already.
            if (Math.hypot(from.x - x, from.z - z) < 2) return from.yaw;
            return Math.toDegrees(Math.atan2(from.x - x, z - from.z));
        }

        /**
         * Notes where it is now.
         *
         * @return where the trail ended, as {x, z}, once it's on its way back along it, otherwise null
         */
        public double[] at(double x, double z, double yaw) {
            Point last = points.isEmpty() ? null : points.getLast();
            double gone = last == null ? 0 : last.gone + Math.hypot(x - last.x, z - last.z);
            if (last == null || gone - last.gone >= EVERY) points.add(new Point(x, z, yaw, gone));
            for (int i = 0; i < points.size(); i++) {
                Point p = points.get(i);
                if (gone - p.gone < LONG) break;
                if (Math.hypot(x - p.x, z - p.z) > NEAR || Math.abs(turn(0, yaw - p.yaw, 180)) < BACK) continue;
                Point end = p;
                for (Point o : points.subList(i, points.size())) if (Math.hypot(o.x - p.x, o.z - p.z) > Math.hypot(end.x - p.x, end.z - p.z)) end = o;
                return new double[] {end.x, end.z};
            }
            return null;
        }
    }

    /** Whether too much of the land around a place hasn't been sent to say that nothing goes on there. */
    public static boolean gaps(Chunks chunks, double x, double z, int reach) {
        int missing = 0, all = 0;
        for (int dx = -reach; dx <= reach; dx++) for (int dz = -reach; dz <= reach; dz++) {
            if (Math.hypot(dx, dz) > reach) continue;
            all++;
            if (chunks.at((int) Math.floor(x) + dx, (int) Math.floor(z) + dz) == null) missing++;
        }
        return missing > all * GAPS;
    }

    /** From one yaw toward another, at most so many degrees. */
    public static double turn(double from, double to, double most) {
        double by = ((to - from) % 360 + 540) % 360 - 180;
        return from + Math.max(-most, Math.min(most, by));
    }
}
