package unity.world.predictions;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds where somebody must have stayed for a square of chunks to have been kept loaded.
 *
 * <p>A player keeps every chunk within the server's simulation distance growing, a square around them. So
 * somebody who stayed in one place is within that distance of every chunk that grew for long, and further
 * than that from every chunk that hardly grew. Each chunk rules places in or out; what's left is where they
 * can have been. Pure maths, no Minecraft.
 */
public final class Stays {
    /** What one chunk knows: seconds it was loaded for at least and at most. {@code own} says part of that may be your own time. */
    public record Clock(int x, int z, double atLeast, double atMost, boolean own) {}

    /**
     * A place that explains the loaded chunks around it.
     *
     * @param x          middle, in blocks
     * @param radius     blocks within which the place lies, four times out of five
     * @param seconds    how long somebody was there, at least
     * @param chunks     loaded chunks it explains
     * @param against    chunks within reach that hardly grew, which speak against it
     */
    public record Stay(double x, double z, double radius, double confidence, double seconds, int chunks, int against, boolean own) {}

    /** Loaded for less than this isn't a stay but somebody passing through. */
    private static final double SHORTEST = 15 * 60, LONGEST = 3 * 3600;
    /** What it costs an explanation to leave out a chunk that grew, and to include one that didn't. */
    private static final double MISSED = 2, WRONG = 3;
    private static final int MOST = 5;
    /** People move about where they live, so a place is never known better than this, in blocks. */
    private static final double LEAST = 24;

    private Stays() {}

    /** @param reach the server's simulation distance, in chunks */
    public static List<Stay> find(Collection<Clock> clocks, int reach) {
        List<Stay> out = new ArrayList<>();
        Set<Clock> left = new HashSet<>();
        for (Clock c : clocks) if (c.atLeast >= SHORTEST) left.add(c);
        while (!left.isEmpty()) {
            // Chunks one stay can explain are never further apart than its whole square.
            List<Clock> group = new ArrayList<>();
            Deque<Clock> queue = new ArrayDeque<>();
            Clock first = left.iterator().next();
            left.remove(first);
            queue.add(first);
            while (!queue.isEmpty()) {
                Clock at = queue.poll();
                group.add(at);
                for (Clock o : List.copyOf(left)) {
                    if (Math.max(Math.abs(o.x - at.x), Math.abs(o.z - at.z)) > reach * 2 || !left.remove(o)) continue;
                    queue.add(o);
                }
            }
            places(group, clocks, reach, out);
        }
        return out;
    }

    private static void places(List<Clock> group, Collection<Clock> all, int reach, List<Stay> out) {
        List<Clock> rest = new ArrayList<>(group);
        List<Stay> found = new ArrayList<>();
        while (!rest.isEmpty() && found.size() < MOST) {
            double longest = rest.stream().mapToDouble(Clock::atLeast).max().orElse(0), wanted = Math.max(SHORTEST, Math.min(LONGEST, longest * 0.4));
            List<Clock> hot = rest.stream().filter(c -> c.atLeast >= wanted).toList();
            Stay stay = place(hot, all, wanted, longest, reach);
            found.add(stay);
            double cx = stay.x / 16, cz = stay.z / 16;
            // Chunks within reach are explained by this one, however short their claim.
            if (!rest.removeIf(c -> Math.abs(c.x + 0.5 - cx) <= reach + 1 && Math.abs(c.z + 0.5 - cz) <= reach + 1)) break;
            if (rest.size() < 2) break;
        }
        // Several overlapping stays are a busy area, where no single place is much of an answer.
        double crowd = Math.pow(0.8, found.size() - 1);
        for (Stay s : found) out.add(new Stay(s.x, s.z, s.radius, s.confidence * crowd, s.seconds, s.chunks, s.against, s.own));
    }

    private static Stay place(List<Clock> hot, Collection<Clock> all, double wanted, double longest, int reach) {
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (Clock c : hot) {
            x0 = Math.min(x0, c.x - reach);
            z0 = Math.min(z0, c.z - reach);
            x1 = Math.max(x1, c.x + reach);
            z1 = Math.max(z1, c.z + reach);
        }
        int w = x1 - x0 + 1, h = z1 - z0 + 1;
        // Each chunk adds to every place within its reach: marks at the corners of its square, summed up afterwards.
        double[] score = new double[(w + 1) * (h + 1)];
        for (Clock c : hot) square(score, w, h, c.x - reach - x0, c.z - reach - z0, reach * 2 + 1, MISSED);
        for (Clock c : all) if (c.atMost < wanted && c.atLeast < SHORTEST) square(score, w, h, c.x - reach - x0, c.z - reach - z0, reach * 2 + 1, -WRONG);
        double best = Double.NEGATIVE_INFINITY;
        for (int z = 0; z < h; z++) {
            for (int x = 0; x < w; x++) {
                int i = z * (w + 1) + x;
                score[i] += (x > 0 ? score[i - 1] : 0) + (z > 0 ? score[i - w - 1] : 0) - (x > 0 && z > 0 ? score[i - w - 2] : 0);
                best = Math.max(best, score[i]);
            }
        }
        double sum = 0, mx = 0, mz = 0;
        for (int z = 0; z < h; z++) {
            for (int x = 0; x < w; x++) {
                double p = Math.exp(score[z * (w + 1) + x] - best);
                sum += p;
                mx += p * x;
                mz += p * z;
            }
        }
        mx /= sum;
        mz /= sum;
        // How far out four fifths of what's possible lie.
        double[] rings = new double[(int) Math.ceil(Math.hypot(w, h)) + 2];
        for (int z = 0; z < h; z++) for (int x = 0; x < w; x++) rings[(int) Math.hypot(x - mx, z - mz)] += Math.exp(score[z * (w + 1) + x] - best);
        double inside = 0, radius = 0;
        for (int r = 0; r < rings.length; r++) {
            inside += rings[r];
            if (inside >= sum * 0.8) {
                radius = r + 1;
                break;
            }
        }
        double px = x0 + mx, pz = z0 + mz;
        int explained = 0, against = 0;
        boolean own = false;
        for (Clock c : hot) {
            if (Math.abs(c.x - px) <= reach + 0.5 && Math.abs(c.z - pz) <= reach + 0.5) explained++;
            own |= c.own;
        }
        for (Clock c : all) if (c.atMost < wanted && c.atLeast < SHORTEST && Math.abs(c.x - px) < reach - 0.5 && Math.abs(c.z - pz) < reach - 0.5) against++;
        double fit = explained / (double) hot.size() * (explained / (explained + against + 0.0001));
        double confidence = 0.95 * fit * (1 - Math.exp(-explained / 1.6)) * (own ? 0.6 : 1);
        return new Stay((px + 0.5) * 16, (pz + 0.5) * 16, Math.max(LEAST, radius * 16), confidence, longest, explained, against, own);
    }

    private static void square(double[] score, int w, int h, int x, int z, int side, double value) {
        int a = Math.max(0, x), b = Math.max(0, z), c = Math.min(w, x + side), d = Math.min(h, z + side);
        if (a >= c || b >= d) return;
        score[b * (w + 1) + a] += value;
        score[b * (w + 1) + c] -= value;
        score[d * (w + 1) + a] -= value;
        score[d * (w + 1) + c] += value;
    }
}
