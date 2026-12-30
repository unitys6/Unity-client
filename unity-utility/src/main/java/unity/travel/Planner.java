package unity.travel;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Finds a way on foot through blocks that were received: walking, jumping up one, dropping up to three, swimming at
 * the surface and climbing. Nothing is broken or placed, and nothing is assumed about ground that isn't known: the way
 * ends where the known ground does.
 *
 * <p>Heights are in sixteenths of a block, so slabs, carpets and chests are what they are.
 */
final class Planner {
    enum Kind { START, WALK, STAIR, JUMP, DROP, SWIM, CLIMB }

    /**
     * @param h    where the feet are, in sixteenths of a block
     * @param edge whether a step aside would be deadly: lava, fire or the void
     */
    record Step(int x, int y, int z, int h, Kind kind, boolean edge) {}

    enum End {
        /** The way leads all the way. */
        THERE,
        /** It leads to where the known ground ends. */
        EDGE,
        /** It leads closer, and there may be more; the search was cut short. */
        CLOSER,
        NO_WAY, NO_START, CANCELLED
    }

    record Plan(List<Step> steps, End end, int looked) {}

    static final int NONE = Integer.MIN_VALUE;
    private static final int BODY = 29, STEP = 9, JUMP = 20, DROP = 48, HIGH = 5;
    private static final int[] DX = {1, -1, 0, 0, 1, 1, -1, -1}, DZ = {0, 0, 1, -1, 1, -1, 1, -1};
    /** Somewhat greedy: a way that's a little longer is found many times faster. */
    private static final float GREED = 1.25f;

    private final Terrain terrain;
    /** Above a long fall it goes as slowly as above a deadly one. */
    private final boolean steady;
    private int n;
    private int[] xs, ys, zs, hs, from, heap, place;
    private float[] g, f, extra;
    private byte[] kinds;
    private boolean[] edges, shut;
    private int size;
    private final Long2IntOpenHashMap index = new Long2IntOpenHashMap();
    private int tx, ty, tz, within;

    Planner(Terrain terrain) {
        this(terrain, false);
    }

    Planner(Terrain terrain, boolean steady) {
        this.terrain = terrain;
        index.defaultReturnValue(-1);
        this.steady = steady;
    }

    // ------------------------------------------------------------ places

    /** Where the feet are when standing or swimming in this cell, in sixteenths, or {@link #NONE}. */
    int floor(int x, int y, int z) {
        int c = terrain.cell(x, y, z), top = Cells.top(c), h = y << 4;
        if ((c & (Cells.UNKNOWN | Cells.DANGER | Cells.LAVA)) != 0) return NONE;
        if (top > 0) {
            if (top >= 16 || Cells.low(c) > 0 || (c & Cells.STAND) == 0) return NONE;
            h += top;
        } else {
            int below = terrain.cell(x, y - 1, z);
            if (Cells.top(below) != 16 || (below & Cells.STAND) == 0) {
                if ((c & (Cells.WATER | Cells.CLIMB)) == 0) return NONE;
            } else if ((below & (Cells.DANGER | Cells.LAVA)) != 0) return NONE;
        }
        return clear(x, z, h, h + BODY) ? h : NONE;
    }

    /** Whether a body fits into a column between two heights, and comes to no harm there. */
    private boolean clear(int x, int z, int low, int high) {
        for (int y = low >> 4; y <= high - 1 >> 4; y++) {
            int c = terrain.cell(x, y, z);
            if ((c & (Cells.UNKNOWN | Cells.DANGER | Cells.LAVA)) != 0) return false;
            if (Cells.top(c) > 0 && (y << 4) + Cells.low(c) < high && (y << 4) + Cells.top(c) > low) return false;
        }
        return true;
    }

    /** Whether a step that was planned can still be taken. */
    boolean holds(Step s) {
        return floor(s.x, s.y, s.z) == s.h;
    }

    /** What going over that side means: 0 nothing, 1 a long fall, 2 death. */
    private int side(int x, int z, int h) {
        int y = h >> 4;
        for (int i = 1; i >= -HIGH; i--) {
            int c = terrain.cell(x, y + i, z);
            if ((c & (Cells.LAVA | Cells.DANGER)) != 0) return 2;
            if ((c & Cells.UNKNOWN) != 0) return 0;
            if (i <= 0 && (Cells.top(c) > 0 || (c & Cells.WATER) != 0)) return 0;
        }
        for (int i = HIGH + 1; i < 400; i++) {
            int c = terrain.cell(x, y - i, z);
            if ((c & Cells.LAVA) != 0 || c == VOID) return 2;
            if (Cells.top(c) > 0 || (c & (Cells.WATER | Cells.UNKNOWN)) != 0) return 1;
        }
        return 2;
    }

    /** Below the world. */
    static final int VOID = Cells.DANGER | Cells.LAVA;

    private boolean wet(int x, int y, int z) {
        return (terrain.cell(x, y, z) & Cells.WATER) != 0;
    }

    /** Nothing under the feet but water. */
    private boolean floats(int x, int y, int z) {
        if (!wet(x, y, z)) return false;
        int below = terrain.cell(x, y - 1, z);
        return Cells.top(terrain.cell(x, y, z)) == 0 && Cells.top(below) != 16;
    }

    // ------------------------------------------------------------ search

    /** Looks for a start under or beside where somebody is. {@code feet} is in sixteenths. */
    int[] start(double px, double feet, double pz) {
        int bx = (int) Math.floor(px), bz = (int) Math.floor(pz);
        int[] best = null;
        double least = Double.MAX_VALUE;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            double off = Math.hypot(bx + dx + 0.5 - px, bz + dz + 0.5 - pz);
            // Your feet reach 0.3 over the edge of a block.
            if (off > 1.2) continue;
            for (int y = (int) Math.floor(feet / 16) + 1; y >= (int) Math.floor(feet / 16) - 3; y--) {
                int h = floor(bx + dx, y, bz + dz);
                if (h == NONE || h > feet + 12) continue;
                double score = off + Math.abs(feet - h) / 12;
                if (score < least) {
                    least = score;
                    best = new int[] {bx + dx, y, bz + dz};
                }
                break;
            }
        }
        return best;
    }

    /**
     * @param avoid  ends that were tried already, as {x, z}
     * @param budget the most places to look at
     */
    Plan plan(int[] start, int tx, int ty, int tz, int within, List<int[]> avoid, int budget, BooleanSupplier cancelled) {
        this.tx = tx;
        this.ty = ty;
        this.tz = tz;
        this.within = within;
        if (start == null) return new Plan(List.of(), End.NO_START, 0);
        reset();
        int h = floor(start[0], start[1], start[2]);
        if (h == NONE) return new Plan(List.of(), End.NO_START, 0);
        boolean targetKnown = known(tx, ty, tz);
        add(start[0], start[1], start[2], h, Kind.START, -1, 0);
        float first = away(start[0], start[1], start[2]);
        int looked = 0, edge = -1, closest = -1;
        float edgeScore = Float.MAX_VALUE, least = first - 6;
        while (size > 0) {
            int at = pop();
            shut[at] = true;
            looked++;
            if (there(xs[at], ys[at], zs[at])) return new Plan(steps(at), End.THERE, looked);
            if ((looked & 255) == 0 && cancelled.getAsBoolean()) return new Plan(List.of(), End.CANCELLED, looked);
            float left = away(xs[at], ys[at], zs[at]);
            if (left < least && !tried(at, avoid)) {
                least = left;
                closest = at;
            }
            if (borders(at) && !tried(at, avoid)) {
                if (!targetKnown) return new Plan(steps(at), End.EDGE, looked);
                if (left + g[at] * 0.3f < edgeScore) {
                    edgeScore = left + g[at] * 0.3f;
                    edge = at;
                }
            }
            if (looked >= budget) break;
            expand(at);
        }
        if (edge >= 0) return new Plan(steps(edge), End.EDGE, looked);
        if (looked >= budget && closest >= 0) return new Plan(steps(closest), End.CLOSER, looked);
        return new Plan(List.of(), End.NO_WAY, looked);
    }

    // ------------------------------------------------------------ everywhere

    /** Begins to go everywhere instead of to one place. @return whether there's ground to begin on */
    boolean spread(int[] start) {
        if (start == null) return false;
        reset();
        tx = start[0];
        ty = start[1];
        tz = start[2];
        within = 1 << 24;
        int h = floor(start[0], start[1], start[2]);
        if (h == NONE) return false;
        add(start[0], start[1], start[2], h, Kind.START, -1, 0);
        return true;
    }

    /** The next nearest place, by the way there, or -1. */
    int nearest() {
        if (size == 0) return -1;
        int at = pop();
        shut[at] = true;
        return at;
    }

    /** Goes on from a place to those around it. */
    void onward(int at) {
        expand(at);
    }

    Step place(int at) {
        return new Step(xs[at], ys[at], zs[at], hs[at], Kind.values()[kinds[at]], edges[at]);
    }

    float way(int at) {
        return g[at];
    }

    private boolean known(int x, int y, int z) {
        return (terrain.cell(x, y, z) & Cells.UNKNOWN) == 0;
    }

    /** Whether the ground right beside it isn't known. Only so at the edge of a chunk. */
    private boolean borders(int at) {
        int x = xs[at], y = ys[at], z = zs[at];
        return (x & 15) == 0 && !known(x - 1, y, z) || (x & 15) == 15 && !known(x + 1, y, z) || (z & 15) == 0 && !known(x, y, z - 1) || (z & 15) == 15 && !known(x, y, z + 1);
    }

    private boolean tried(int at, List<int[]> avoid) {
        for (int[] a : avoid) if (Math.abs(a[0] - xs[at]) <= 6 && Math.abs(a[1] - zs[at]) <= 6) return true;
        return false;
    }

    boolean there(int x, int y, int z) {
        int dx = x - tx, dy = y - ty, dz = z - tz;
        return within <= 0 ? dx == 0 && dz == 0 && Math.abs(dy) <= 1 : dx * dx + dy * dy + dz * dz <= within * within;
    }

    private float away(int x, int y, int z) {
        int dx = Math.abs(x - tx), dz = Math.abs(z - tz), dy = Math.abs(y - ty);
        return Math.max(0, Math.max(dx, dz) + 0.414f * Math.min(dx, dz) + 0.6f * dy - within);
    }

    private void expand(int at) {
        int x = xs[at], y = ys[at], z = zs[at], h = hs[at];
        int here = terrain.cell(x, y, z);
        boolean floats = floats(x, y, z), under = wet(x, y + 1, z);
        // Straight up out of deep water, and up or down whatever can be climbed.
        if (floats && under) {
            int up = floor(x, y + 1, z);
            if (up != NONE) add(x, y + 1, z, up, Kind.SWIM, at, 1.5f);
        }
        if ((here & Cells.CLIMB) != 0) {
            int up = floor(x, y + 1, z), down = floor(x, y - 1, z);
            if (up != NONE && (terrain.cell(x, y + 1, z) & Cells.CLIMB) != 0) add(x, y + 1, z, up, Kind.CLIMB, at, 2);
            if (down != NONE) add(x, y - 1, z, down, Kind.CLIMB, at, 2);
        } else if ((terrain.cell(x, y - 1, z) & Cells.CLIMB) != 0) {
            int down = floor(x, y - 1, z);
            if (down != NONE) add(x, y - 1, z, down, Kind.CLIMB, at, 2.5f);
        }
        for (int d = 0; d < 8; d++) {
            int nx = x + DX[d], nz = z + DZ[d];
            boolean across = d >= 4;
            if (!known(nx, y, nz)) continue;
            for (int ny = y + 2; ny >= y - 4; ny--) {
                int nh = floor(nx, ny, nz);
                if (nh == NONE) continue;
                int by = nh - h;
                if (by > JUMP || by < -DROP) continue;
                // Afloat, nothing is there to jump from: the bank can't be higher than the water.
                if (floats && by > 16) continue;
                if (across && Math.abs(by) > STEP) continue;
                if (by > 0 ? !clear(x, z, h, nh + BODY) : !clear(nx, nz, nh, h + BODY)) continue;
                if (across && !(clear(nx, z, Math.max(h, nh), Math.max(h, nh) + BODY) && clear(x, nz, Math.max(h, nh), Math.max(h, nh) + BODY) && side(nx, z, h) < 2 && side(x, nz, h) < 2)) continue;
                boolean swim = floats(nx, ny, nz);
                // Down there you'd run out of air.
                if (wet(nx, ny + 1, nz) && !under) break;
                Kind kind = by > STEP ? (terrain.cell(nx, ny - 1, nz) & Cells.STAIR) != 0 && !floats ? Kind.STAIR : Kind.JUMP : by < -STEP ? Kind.DROP : swim ? Kind.SWIM : Kind.WALK;
                float cost = across ? 1.414f : 1;
                if (wet(nx, ny, nz)) cost *= under ? 6 : 2.5f;
                if (kind == Kind.JUMP) cost += 1;
                if (by < -STEP) cost += -by / 24f;
                add(nx, ny, nz, nh, kind, at, cost);
                break;
            }
        }
    }

    // ------------------------------------------------------------ bookkeeping

    private void reset() {
        n = size = 0;
        index.clear();
        if (xs == null) {
            int c = 4096;
            xs = new int[c];
            ys = new int[c];
            zs = new int[c];
            hs = new int[c];
            from = new int[c];
            heap = new int[c];
            place = new int[c];
            g = new float[c];
            f = new float[c];
            extra = new float[c];
            kinds = new byte[c];
            edges = new boolean[c];
            shut = new boolean[c];
        }
    }

    private static long key(int x, int y, int z) {
        return (x & 0x3FFFFFFL) << 38 | (z & 0x3FFFFFFL) << 12 | y & 0xFFFL;
    }

    private void add(int x, int y, int z, int h, Kind kind, int parent, float cost) {
        long key = key(x, y, z);
        int i = index.get(key);
        if (i < 0) {
            if (n == xs.length) {
                int c = n * 2;
                xs = java.util.Arrays.copyOf(xs, c);
                ys = java.util.Arrays.copyOf(ys, c);
                zs = java.util.Arrays.copyOf(zs, c);
                hs = java.util.Arrays.copyOf(hs, c);
                from = java.util.Arrays.copyOf(from, c);
                heap = java.util.Arrays.copyOf(heap, c);
                place = java.util.Arrays.copyOf(place, c);
                g = java.util.Arrays.copyOf(g, c);
                f = java.util.Arrays.copyOf(f, c);
                extra = java.util.Arrays.copyOf(extra, c);
                kinds = java.util.Arrays.copyOf(kinds, c);
                edges = java.util.Arrays.copyOf(edges, c);
                shut = java.util.Arrays.copyOf(shut, c);
            }
            i = n++;
            index.put(key, i);
            xs[i] = x;
            ys[i] = y;
            zs[i] = z;
            hs[i] = h;
            shut[i] = false;
            g[i] = Float.MAX_VALUE;
            place[i] = -1;
            float worst = 0;
            boolean deadly = false;
            for (int d = 0; d < 8; d++) {
                int s = side(x + DX[d], z + DZ[d], h);
                deadly |= s == 2 || steady && s == 1;
                worst = Math.max(worst, s == 2 ? d < 4 ? 8 : 4 : s);
            }
            edges[i] = deadly;
            // Kept with the place, and paid by whoever goes there.
            extra[i] = worst;
        }
        if (shut[i]) return;
        float total = parent < 0 ? 0 : g[parent] + cost + extra[i];
        if (total >= g[i]) return;
        g[i] = total;
        from[i] = parent;
        kinds[i] = (byte) kind.ordinal();
        f[i] = total + GREED * away(x, y, z);
        if (place[i] < 0) {
            place[i] = size;
            heap[size++] = i;
        }
        up(place[i]);
    }

    private void up(int at) {
        int i = heap[at];
        while (at > 0) {
            int above = at - 1 >> 1;
            if (f[heap[above]] <= f[i]) break;
            heap[at] = heap[above];
            place[heap[at]] = at;
            at = above;
        }
        heap[at] = i;
        place[i] = at;
    }

    private int pop() {
        int out = heap[0], last = heap[--size];
        place[out] = -1;
        if (size == 0) return out;
        int at = 0;
        while (true) {
            int child = at * 2 + 1;
            if (child >= size) break;
            if (child + 1 < size && f[heap[child + 1]] < f[heap[child]]) child++;
            if (f[heap[child]] >= f[last]) break;
            heap[at] = heap[child];
            place[heap[at]] = at;
            at = child;
        }
        heap[at] = last;
        place[last] = at;
        return out;
    }

    private List<Step> steps(int end) {
        List<Step> out = new ArrayList<>();
        for (int i = end; i >= 0; i = from[i]) out.add(new Step(xs[i], ys[i], zs[i], hs[i], Kind.values()[kinds[i]], edges[i]));
        Collections.reverse(out);
        return out;
    }
}
