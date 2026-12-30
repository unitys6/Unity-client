package unity.world.predictions;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tells which chunks somebody else keeps loaded, from the numbers of the animals and things in them.
 *
 * <p>A server numbers everything that lives or lies around in the order it's created or loaded, and sends the number
 * along. What is loaded because of you has a number from after you came near. A cow with one from well before that was
 * there already, so something else had its chunk loaded: a player, however deep, or a chunk loader. Where they are
 * follows from how far around a player chunks are loaded: within reach of every such chunk, and out of reach of those
 * that were only loaded for you.
 *
 * <p>It never says that nobody is there: a chunk without animals says nothing. Belongs to one thread.
 */
public final class MobNumbers {
    /**
     * Something that was there before you came near.
     *
     * @param seconds how long before, or NaN as long as nobody can tell
     */
    public record Sign(int id, int cx, int cz, double seconds, long time) {}

    /**
     * Where whoever keeps those chunks loaded can be, in chunks, all of them included.
     *
     * @param cx      the chunk in the middle
     * @param signs   how many chunks were loaded before
     * @param against how many of them don't fit
     * @param sure    0 to 1: that somebody or something keeps them loaded, not that it's right in the middle
     */
    public record Reach(int minX, int minZ, int maxX, int maxZ, int cx, int cz, int signs, int against, double sure, long time) {
        /** The longer side, in chunks. */
        public int across() {
            return Math.max(maxX - minX, maxZ - minZ) + 1;
        }

        public boolean holds(int x, int z) {
            return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
        }

        /** Whether two of them are about the same place. */
        public boolean near(Reach o) {
            return Math.abs(o.cx - cx) <= 12 && Math.abs(o.cz - cz) <= 12;
        }
    }

    /** What came into view. {@code before} and {@code then} as its chunk has them. */
    private record Seen(int id, int cx, int cz, long before, long then, boolean stays, long time) {}

    /**
     * A chunk within reach of you. {@code before}: what's below this was there before you; {@code then}: what's above
     * this wasn't. Both come from the newest number known as you came near, which can be an old one by then.
     */
    private static final class Near {
        long before, then, left;
    }

    private record Count(long time, long newest) {}

    /** The server can know a little before you that you came near. */
    private static final long LEAD = 3000;
    /** This long after joining what comes was sent for that. */
    private static final long JOINING = 20_000;
    /** After this long out of reach it's certain that the server has let go of what you had loaded. */
    private static final long AWAY = 120_000;
    private static final long KEPT = 10 * 60_000;
    /** Steps between the numbers of two things that both exist. Some plugins make up figures with any number at all. */
    private static final int LEAP = 200_000;
    /** How far things walk, in chunks, and how much further than it says a server loads. */
    private static final int WALKS = 3, MORE = 3;
    private static final int MOST = 4, SEEN = 4000;

    private final Map<Long, Near> near = new HashMap<>();
    private final Map<Integer, Seen> seen = new HashMap<>();
    private final ArrayDeque<Count> counts = new ArrayDeque<>();
    private long newest = -1, odd = -1, joined = -1, joinedAt;
    private int cx = Integer.MIN_VALUE, cz, radius = -1;

    /** @param own your own number, given to you as you joined, or -1 when that was before this was switched on */
    public void reset(int own, long now) {
        near.clear();
        seen.clear();
        counts.clear();
        newest = odd = -1;
        cx = Integer.MIN_VALUE;
        radius = -1;
        joined = own;
        joinedAt = now;
        if (own >= 0) number(own, now);
    }

    /** Another dimension of the same server: other chunks, but it goes on counting. */
    public void elsewhere() {
        near.clear();
        seen.clear();
        joined = -1;
        cx = Integer.MIN_VALUE;
        radius = -1;
    }

    /** One that says nothing after all. */
    public void forget(int id) {
        seen.remove(id);
    }

    private static long key(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    /** The newest number from {@code ago} milliseconds back, or -1 when nothing was known then. */
    private long newest(long now, long ago) {
        long found = -1;
        for (Iterator<Count> it = counts.descendingIterator(); it.hasNext(); ) {
            Count c = it.next();
            if (c.time <= now - ago) {
                found = c.newest;
                break;
            }
        }
        return found;
    }

    /** How far it has counted by now at most, or -1 when that can't be told: the newest known one can be from a while ago. */
    private long upTo(long now) {
        Count last = counts.peekLast();
        double rate = rate();
        if (last == null || Double.isNaN(rate)) return -1;
        return newest + Math.round(3 * rate * (now - last.time) / 1000);
    }

    /** The number of something that says nothing about its chunk, only how far the server has counted. */
    public void number(int id, long now) {
        if (id <= newest) return;
        if (newest >= 0 && id - newest > LEAP) {
            // Only once a second one is about as high.
            boolean again = odd >= 0 && odd != id && Math.abs(id - odd) <= LEAP;
            odd = id;
            if (!again) return;
        }
        newest = id;
        Count last = counts.peekLast();
        if (last != null && now - last.time < 500) counts.removeLast();
        else last = null;
        counts.addLast(new Count(last == null ? now : last.time, newest));
        while (counts.size() > 2 && now - counts.peekFirst().time > KEPT) counts.removeFirst();
    }

    /** New ones a second, or NaN before that can be told. */
    public double rate() {
        if (counts.size() < 2) return Double.NaN;
        Count a = counts.peekFirst(), b = counts.peekLast();
        return b.time - a.time < JOINING ? Double.NaN : Math.max(0.05, (b.newest - a.newest) * 1000.0 / (b.time - a.time));
    }

    /**
     * Where you are. Call it before the entities of the same moment.
     *
     * @param reach how many chunks around a player the server says it sends
     */
    public void at(int x, int z, int reach, long now) {
        if (x == cx && z == cz && reach == radius) return;
        cx = x;
        cz = z;
        radius = reach;
        int r = reach + MORE;
        long before = newest(now, LEAD), then = upTo(now);
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            Near n = near.get(key(x + dx, z + dz));
            if (n == null || n.left > 0 && now - n.left > AWAY) {
                n = new Near();
                n.before = before;
                n.then = then;
                near.put(key(x + dx, z + dz), n);
            }
            n.left = 0;
        }
        near.entrySet().removeIf(e -> {
            int ox = (int) (e.getKey() >> 32), oz = (int) (long) e.getKey();
            if (Math.abs(ox - x) <= r && Math.abs(oz - z) <= r) return false;
            Near n = e.getValue();
            if (n.left == 0) n.left = now;
            return now - n.left > AWAY;
        });
    }

    /**
     * Something came into view.
     *
     * @param walks whether it can have come from a chunk next to it
     * @param stays whether it's saved with its chunk and hardly ever appears by itself: an animal, an item frame
     */
    public void add(int id, int x, int z, boolean walks, boolean stays, long now) {
        if (id < 0) return;
        Near own = near.get(key(x, z));
        if (own != null) {
            long before = own.before, then = own.then;
            if (walks) for (int dx = -WALKS; dx <= WALKS; dx++) for (int dz = -WALKS; dz <= WALKS; dz++) {
                Near n = near.get(key(x + dx, z + dz));
                if (n != null) before = Math.min(before, n.before);
            }
            Seen old = seen.get(id);
            // It has been told apart already, and came back into view.
            if (old == null || !(old.before >= 0 && id < old.before)) seen.put(id, new Seen(id, x, z, before, then, stays, now));
        }
        number(id, now);
        if (seen.size() > SEEN) {
            long oldest = seen.values().stream().mapToLong(Seen::time).min().orElse(0);
            seen.values().removeIf(s -> s.time <= oldest + 1000);
        }
    }

    private boolean earlier(Seen s, double rate) {
        if (s.before >= 0) return s.id < s.before;
        // Just joined: nothing is known of the time before, but your own number says when that was.
        return joined >= 0 && s.time - joinedAt < JOINING && !Double.isNaN(rate) && s.id < joined - Math.max(20, rate * JOINING / 1000);
    }

    /** What was there before you, as far as that's known. */
    public List<Sign> signs(long now) {
        double rate = rate();
        List<Sign> out = new ArrayList<>();
        for (Seen s : seen.values()) {
            if (now - s.time > KEPT || !earlier(s, rate)) continue;
            out.add(new Sign(s.id, s.cx, s.cz, (Math.max(s.then, joined) - s.id) / rate, s.time));
        }
        return out;
    }

    /** Chunks that were loaded for you: what's saved with them has a number from after you came near. */
    private Set<Long> fresh(long now) {
        Set<Long> out = new HashSet<>();
        for (Seen s : seen.values()) if (s.stays && s.then >= 0 && s.id > s.then && now - s.time <= KEPT) out.add(key(s.cx, s.cz));
        return out;
    }

    /**
     * Where others can be, the surest first.
     *
     * @param known chunks somebody you can see is in: what's loaded around them needs no other reason
     */
    public List<Reach> find(Collection<int[]> known, long now) {
        Map<Long, Long> old = new HashMap<>();
        for (Sign s : signs(now)) {
            if (known.stream().noneMatch(k -> Math.abs(k[0] - s.cx) <= radius + 2 && Math.abs(k[1] - s.cz) <= radius + 2)) old.merge(key(s.cx, s.cz), s.time, Math::max);
        }
        if (old.isEmpty()) return List.of();
        Set<Long> fresh = fresh(now);
        fresh.removeAll(old.keySet());
        List<Reach> out = new ArrayList<>();
        while (!old.isEmpty() && out.size() < MOST) {
            Reach r = best(old, fresh);
            if (r == null) break;
            out.add(r);
            old.keySet().removeIf(k -> Math.abs((int) (k >> 32) - r.cx) <= 2 * radius && Math.abs((int) (long) k - r.cz) <= 2 * radius);
        }
        return out;
    }

    /** Loaded around a player: to this far for certain, and from this far on for certain not. */
    private Reach best(Map<Long, Long> old, Set<Long> fresh) {
        // The newest one decides which group it's about.
        long first = old.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();
        int fx = (int) (first >> 32), fz = (int) first, wide = radius + 1, sure = Math.max(1, radius - 1), n = 2 * wide + 1;
        double[] score = new double[n * n];
        spread(score, n, fx - wide, fz - wide, old.keySet(), wide, 1);
        spread(score, n, fx - wide, fz - wide, fresh, sure, -0.6);
        double top = 0;
        for (double s : score) top = Math.max(top, s);
        if (top < 0.99) return null;
        int minX = Integer.MAX_VALUE, minZ = minX, maxX = Integer.MIN_VALUE, maxZ = maxX, count = 0;
        double sx = 0, sz = 0;
        for (int i = 0; i < score.length; i++) {
            if (score[i] < top - 0.01) continue;
            int x = fx - wide + i % n, z = fz - wide + i / n;
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minZ = Math.min(minZ, z);
            maxZ = Math.max(maxZ, z);
            sx += x;
            sz += z;
            count++;
        }
        int mx = (int) Math.round(sx / count), mz = (int) Math.round(sz / count), signs = 0, against = 0;
        long time = 0;
        for (var e : old.entrySet()) {
            int x = (int) (e.getKey() >> 32), z = (int) (long) e.getKey();
            if (Math.abs(x - mx) > 2 * wide || Math.abs(z - mz) > 2 * wide) continue;
            if (Math.abs(x - mx) <= wide && Math.abs(z - mz) <= wide) signs++;
            else against++;
            time = Math.max(time, e.getValue());
        }
        for (long k : fresh) if (Math.abs((int) (k >> 32) - mx) <= sure && Math.abs((int) k - mz) <= sure) against++;
        double share = signs / (double) (signs + against);
        return new Reach(minX, minZ, maxX, maxZ, mx, mz, signs, against, Math.min(0.95, (1 - 0.5 * Math.pow(0.7, signs - 1)) * share), time);
    }

    @Override
    public String toString() {
        return "at " + cx + " " + cz + " reach " + radius + ", newest " + newest + ", " + (Double.isNaN(rate()) ? "?" : Math.round(rate() * 10) / 10.0) + " a second, " + seen.size() + " seen";
    }

    private static void spread(double[] score, int n, int x0, int z0, Set<Long> chunks, int far, double weight) {
        for (long k : chunks) {
            int x = (int) (k >> 32) - x0, z = (int) k - z0;
            for (int i = Math.max(0, x - far); i <= Math.min(n - 1, x + far); i++) for (int j = Math.max(0, z - far); j <= Math.min(n - 1, z + far); j++) score[i + j * n] += weight;
        }
    }
}
