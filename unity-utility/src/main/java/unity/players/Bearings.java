package unity.players;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Works out where somebody is from directions alone: seen from two places, two directions meet in one spot. The locator
 * bar only gives a direction for players further off than 332 blocks, so moving sideways is what pins them down.
 */
public final class Bearings {
    /** @param off how many blocks away from there they may be */
    public record Spot(double x, double z, double off) {}

    /** @param yaw towards them, in radians: 0 is south and it grows to the west, as Minecraft counts */
    private record Sight(double x, double z, double yaw, long time) {}

    private static final int MOST = 48;
    private static final long OLD = 90_000;
    /** The server only sends a new direction once it's off by half a degree. */
    private static final double SLACK = 0.0095;
    /** Directions that miss each other by more than this mean that they moved meanwhile. */
    private static final double MISS = 0.02;
    private static final double APART = 3;

    private final Deque<Sight> sights = new ArrayDeque<>();

    public void add(double x, double z, double yaw, long now) {
        Sight last = sights.peekLast();
        if (last != null && Math.hypot(last.x - x, last.z - z) < APART) {
            if (Math.abs(turn(last.yaw, yaw)) < 1e-4) return;
            sights.removeLast();
        }
        sights.addLast(new Sight(x, z, yaw, now));
        while (sights.size() > MOST) sights.removeFirst();
    }

    /** The place they fit best, or null as long as the directions don't say. */
    public Spot spot(long now) {
        sights.removeIf(s -> now - s.time > OLD);
        while (sights.size() >= 2) {
            Sight[] all = sights.toArray(Sight[]::new);
            double[] at = meet(all);
            if (at == null) return null;
            double worst = 0, spread = 0, first = 0;
            for (int i = 0; i < all.length; i++) {
                double to = Math.atan2(-(at[0] - all[i].x), at[1] - all[i].z);
                worst = Math.max(worst, Math.abs(turn(to, all[i].yaw)));
                if (i == 0) first = to;
            }
            if (worst <= MISS) {
                double low = 0, high = 0;
                for (Sight s : all) {
                    double t = turn(first, Math.atan2(-(at[0] - s.x), at[1] - s.z));
                    low = Math.min(low, t);
                    high = Math.max(high, t);
                }
                spread = Math.min(Math.PI / 2, high - low);
                Sight me = all[all.length - 1];
                double far = Math.hypot(at[0] - me.x, at[1] - me.z);
                if (spread < SLACK * 2) return null;
                double off = Math.max(16, far * SLACK / Math.sin(spread));
                return off > far * 0.4 ? null : new Spot(at[0], at[1], off);
            }
            // They moved, so where they were at first no longer counts.
            sights.removeFirst();
        }
        return null;
    }

    /** The point nearest to all the lines, the near ones counting for more. */
    private static double[] meet(Sight[] all) {
        double[] at = null;
        for (int round = 0; round < 3; round++) {
            double a = 0, b = 0, c = 0, p = 0, q = 0;
            for (Sight s : all) {
                double nx = Math.cos(s.yaw), nz = Math.sin(s.yaw), much = at == null ? 1 : 1 / Math.max(1, (at[0] - s.x) * (at[0] - s.x) + (at[1] - s.z) * (at[1] - s.z)), d = nx * s.x + nz * s.z;
                a += much * nx * nx;
                b += much * nx * nz;
                c += much * nz * nz;
                p += much * nx * d;
                q += much * nz * d;
            }
            double det = a * c - b * b;
            if (Math.abs(det) < 1e-9 * (a + c) * (a + c)) return at;
            at = new double[] {(p * c - q * b) / det, (a * q - b * p) / det};
        }
        return at;
    }

    private static double turn(double from, double to) {
        return Math.atan2(Math.sin(to - from), Math.cos(to - from));
    }
}
