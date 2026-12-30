package unity.modules.world;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.gui.animations.Anim;
import unity.gui.themes.Theme;
import unity.rendering.WorldCanvas;
import unity.world.analysis.ChunkReport;

/**
 * Sus chunks as sheets of coloured glass over the land. Chunks that touch melt into one shape with a single
 * glowing edge; new ones open from their middle, and a wave runs out over them when a scan starts or ends.
 */
final class SusSheets {
    /** Blocks between the corners that are shaded on their own. */
    private static final int CELL = 8;
    /** Blocks the wave travels in a second, and how wide it is. */
    private static final float WAVE = 170, CREST = 14;
    private static final int MOST_PINGS = 160, VISITED = 0xFF3DF5A6;
    private static final int[][] SIDES = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

    /**
     * @param color of a chunk that only just stands out, {@code strong} of one that could hardly score higher
     * @param through how much still shows where blocks are in front, 0 to 1
     * @param level the height of every sheet, or NaN to put each just above its own land
     */
    record Look(int color, int strong, float opacity, float edge, float through, boolean ground, double level, boolean shimmer) {
        /** The colour for a score, without opacity. */
        int of(int score) {
            return Theme.mix(color, strong, 0.22f * heat(score));
        }

        private static float heat(int score) {
            return Math.max(0, Math.min(1, (score - 45) / 50f));
        }
    }

    private static final class Tile {
        final int x, z;
        ChunkReport report;
        boolean wanted, seen;
        float shown, wait, been;
        /** Where it lies and where it's going to. */
        double level = Double.NaN, target;

        Tile(int x, int z) {
            this.x = x;
            this.z = z;
        }
    }

    private record Ping(int x, int z, long from) {}

    private final Map<Long, Tile> tiles = new HashMap<>();
    private final ArrayDeque<Ping> pings = new ArrayDeque<>();
    private final Set<Long> scanned = new HashSet<>();
    private List<Group> groups = List.of();
    private ClientLevel world;
    private double waveX, waveZ, height;
    private long wave, last;
    private int grouped, beat;

    /** Chunks that touch, with the one of them that scores highest and its middle. */
    record Group(ChunkReport best, int chunks, double x, double y, double z) {}

    /** Nothing from another world is ever drawn in this one. */
    private void enter(ClientLevel level) {
        if (level == world) return;
        clear();
        world = level;
    }

    /** What has to be on show from now on. Everything else fades away. {@code seen} are the chunks the player has been in. */
    void want(Collection<ChunkReport> hot, Set<Long> seen, Look look) {
        ClientLevel level = UnityClient.mc().level;
        if (level == null) return;
        enter(level);
        for (Tile t : tiles.values()) t.wanted = false;
        boolean changed = false;
        for (ChunkReport r : hot) {
            Tile t = tiles.get(r.key());
            if (t == null) {
                tiles.put(r.key(), t = new Tile(r.x, r.z));
                // Where the wave hasn't been yet it brings them out.
                float age = (System.nanoTime() - wave) / 1e9f;
                t.wait = Math.max(0, Math.min(2.5f, (float) Math.hypot(r.x * 16 + 8 - waveX, r.z * 16 + 8 - waveZ) / WAVE - age));
                changed = true;
            }
            t.wanted = true;
            t.report = r;
            t.seen = seen.contains(r.key());
        }
        // Land that arrives later, or a change of the settings, moves them too.
        if (changed || hot.size() != grouped || ++beat % 6 == 0 || look.level != height) settle(level, look);
        grouped = hot.size();
        height = look.level;
    }

    /** Lets every sheet fade away. */
    void dismiss() {
        groups = List.of();
        grouped = 0;
        for (Tile t : tiles.values()) t.wanted = false;
    }

    /** Starts the wave from a place. */
    void wave(Vec3 from) {
        waveX = from.x;
        waveZ = from.z;
        wave = System.nanoTime();
    }

    /** A chunk was looked at for the first time: it flashes briefly. */
    void scanned(ChunkReport r, boolean show) {
        if (scanned.add(r.key()) && show && pings.size() < MOST_PINGS) pings.add(new Ping(r.x, r.z, System.nanoTime()));
    }

    /** What's on show, as whole shapes. */
    List<Group> groups() {
        return groups;
    }

    void clear() {
        tiles.clear();
        pings.clear();
        scanned.clear();
        groups = List.of();
        grouped = 0;
    }

    boolean idle() {
        return tiles.isEmpty() && pings.isEmpty();
    }

    /** Everything on show in words, for tests. */
    List<String> lines() {
        List<String> out = new ArrayList<>();
        for (Tile t : tiles.values()) {
            if (t.shown <= 0) continue;
            out.add("sheet " + t.x + " " + t.z + " " + Math.round(t.shown * 100) + " " + String.format(java.util.Locale.ROOT, "%.2f", t.level));
            if (t.been > 0.5f) out.add("seen " + t.x + " " + t.z);
        }
        for (Group g : groups) out.add("group " + g.best.x + " " + g.best.z + " " + g.chunks);
        return out;
    }

    /** The height a chunk's sheet lies at, or NaN. */
    double level(long key) {
        Tile t = tiles.get(key);
        return t == null ? Double.NaN : t.target;
    }

    private Tile at(int x, int z) {
        return tiles.get(ChunkReport.key(x, z));
    }

    /** Gives every group of touching chunks one height: above most of its land, so that hilltops rise through it. */
    private void settle(ClientLevel level, Look look) {
        Set<Tile> left = new HashSet<>();
        for (Tile t : tiles.values()) if (t.wanted) left.add(t);
        List<Group> all = new ArrayList<>();
        while (!left.isEmpty()) {
            List<Tile> group = new ArrayList<>();
            ArrayDeque<Tile> open = new ArrayDeque<>();
            Tile first = left.iterator().next();
            left.remove(first);
            open.add(first);
            while (!open.isEmpty()) {
                Tile t = open.poll();
                group.add(t);
                for (int[] s : SIDES) {
                    Tile next = at(t.x + s[0], t.z + s[1]);
                    if (next != null && left.remove(next)) open.add(next);
                }
            }
            double y = Double.isNaN(look.level) ? above(level, group) : look.level;
            for (Tile t : group) {
                t.target = y;
                if (Double.isNaN(t.level)) t.level = y;
            }
            Tile best = group.getFirst();
            for (Tile t : group) if (t.report.score > best.report.score) best = t;
            all.add(new Group(best.report, group.size(), best.x * 16 + 8, y, best.z * 16 + 8));
        }
        groups = all;
    }

    private static double above(ClientLevel level, List<Tile> group) {
        int[] heights = new int[group.size() * 9];
        int n = 0;
        for (Tile t : group) {
            if (!level.getChunkSource().hasChunk(t.x, t.z)) continue;
            for (int i = 0; i < 9; i++) heights[n++] = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, t.x * 16 + 2 + i % 3 * 6, t.z * 16 + 2 + i / 3 * 6);
        }
        if (n == 0) return group.getFirst().target;
        Arrays.sort(heights, 0, n);
        return heights[Math.min(n - 1, n * 3 / 4)] + 1.35;
    }

    /** @param strength of everything, 0 to 1 */
    void draw(WorldCanvas c, Look look, float strength) {
        enter(UnityClient.mc().level);
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - last) / 1e9f);
        last = now;
        for (Iterator<Tile> it = tiles.values().iterator(); it.hasNext(); ) {
            Tile t = it.next();
            if (t.wanted && t.wait > 0) {
                t.wait -= dt;
                continue;
            }
            t.shown = t.wanted ? Math.min(1, t.shown + dt / 0.55f) : t.shown - dt / 0.3f;
            t.been = Anim.approach(t.been, t.seen ? 1 : 0, 5, dt);
            t.level = Anim.approach((float) t.level, (float) t.target, 6, dt);
            if (t.shown <= 0) it.remove();
        }
        while (!pings.isEmpty() && now - pings.peek().from > 800_000_000L) pings.poll();
        if (strength <= 0) return;
        c.throughWalls(false);
        for (Ping p : pings) ping(c, p, (now - p.from) / 8e8f, look, strength);
        if (tiles.isEmpty()) return;
        float age = (now - wave) / 1e9f, time = now / 1_000_000 % 1_000_000 / 1000f;
        float reach = age < 3 ? age * WAVE : -1000;
        // In front of blocks at full strength; behind them only a hint of it.
        for (int pass = look.through > 0 ? 0 : 1; pass < 2; pass++) {
            c.throughWalls(pass == 0);
            float by = strength * (pass == 0 ? look.through : 1 - look.through * 0.5f);
            for (Tile t : tiles.values()) {
                if (t.shown <= 0) continue;
                if (look.ground) land(c, t, look, by);
                else sheet(c, t, look, by, time, reach);
            }
        }
    }

    /** Purple to magenta by score; green once the player has been there. */
    private static int tint(Tile t, Look look) {
        int own = look.of(t.report.score);
        return t.been <= 0 ? own : Theme.mix(own, VISITED, 0.85f * t.been);
    }

    // ------------------------------------------------------------ a sheet

    /** The height at a chunk's corner: between those of the sheets that meet there, so moving ones stay in one piece. */
    private double corner(Tile t, int cx, int cz) {
        double sum = 0;
        int n = 0;
        for (int i = 0; i < 4; i++) {
            Tile o = at(cx - (i & 1), cz - (i >> 1));
            if (o == null || o.shown <= 0) continue;
            sum += o.level;
            n++;
        }
        return n == 0 ? t.level : sum / n;
    }

    private void sheet(WorldCanvas c, Tile t, Look look, float strength, float time, float reach) {
        float in = Anim.smooth(t.shown), flash = t.wanted ? 1 - in : 0;
        // A new one opens from its middle; one that goes just fades.
        double half = t.wanted ? 8 * in : 8, mx = t.x * 16 + 8, mz = t.z * 16 + 8;
        double y00 = corner(t, t.x, t.z), y10 = corner(t, t.x + 1, t.z), y01 = corner(t, t.x, t.z + 1), y11 = corner(t, t.x + 1, t.z + 1);
        int base = tint(t, look), n = 16 / CELL;
        float alpha = strength * in * look.opacity * (0.8f + 0.2f * Math.min(1, t.report.score / 80f));
        double[][] ys = new double[n + 1][n + 1];
        int[][] colors = new int[n + 1][n + 1];
        for (int i = 0; i <= n; i++) {
            for (int k = 0; k <= n; k++) {
                double u = (double) i / n, v = (double) k / n, px = mx + (u * 2 - 1) * half, pz = mz + (v * 2 - 1) * half;
                ys[i][k] = (y00 * (1 - u) + y10 * u) * (1 - v) + (y01 * (1 - u) + y11 * u) * v;
                float light = flash * 0.7f;
                if (look.shimmer) {
                    // A broad band of light that keeps crossing the land.
                    double phase = (px + pz) / 260 - time * 0.16;
                    light += 0.22f * Math.max(0, 1 - (float) Math.abs(phase - Math.floor(phase) - 0.5) * 7);
                }
                light += 0.75f * Math.max(0, 1 - Math.abs((float) Math.hypot(px - waveX, pz - waveZ) - reach) / CREST);
                light = Math.min(1, light);
                colors[i][k] = Theme.alpha(Theme.mix(base, 0xFFFFFFFF, light * 0.45f), Math.round(255 * Math.min(0.92f, alpha * (1 + light * 0.7f))));
            }
        }
        for (int i = 0; i < n; i++) {
            for (int k = 0; k < n; k++) {
                double x0 = mx + (2.0 * i / n - 1) * half, x1 = mx + (2.0 * (i + 1) / n - 1) * half, z0 = mz + (2.0 * k / n - 1) * half, z1 = mz + (2.0 * (k + 1) / n - 1) * half;
                c.quad(x0, ys[i][k], z0, colors[i][k], x1, ys[i + 1][k], z0, colors[i + 1][k], x1, ys[i + 1][k + 1], z1, colors[i + 1][k + 1], x0, ys[i][k + 1], z1, colors[i][k + 1]);
            }
        }
        if (look.edge <= 0) return;
        double ax = mx - half, az = mz - half, bx = mx + half, bz = mz + half;
        edge(c, t, 0, look, base, strength * in, ax, y00, az, bx, y10, az, 0, 1);
        edge(c, t, 1, look, base, strength * in, bx, y10, az, bx, y11, bz, -1, 0);
        edge(c, t, 2, look, base, strength * in, bx, y11, bz, ax, y01, bz, 0, -1);
        edge(c, t, 3, look, base, strength * in, ax, y01, bz, ax, y00, az, 1, 0);
    }

    /** The glowing rim along one side, unless the shape goes on there. {@code ix, iz} point inwards. */
    private void edge(WorldCanvas c, Tile t, int side, Look look, int base, float strength, double ax, double ay, double az, double bx, double by, double bz, int ix, int iz) {
        Tile next = at(t.x + SIDES[side][0], t.z + SIDES[side][1]);
        float s = strength * look.edge * (next == null || !next.wanted && t.wanted ? 1 : 1 - Anim.smooth(Math.max(0, next.shown)));
        if (s < 0.02f) return;
        // The rim says more plainly how much stands out than the glass does.
        int lit = Theme.mix(base, t.been > 0.5f ? VISITED : look.strong, 0.75f * Look.heat(t.report.score)), rim = Theme.mix(lit, 0xFFFFFFFF, 0.4f), glow = Theme.alpha(lit, Math.round(150 * s)), none = lit & 0xFFFFFF;
        final double in = 2.6, high = 2.2;
        c.quad(ax, ay, az, glow, bx, by, bz, glow, bx + ix * in, by, bz + iz * in, none, ax + ix * in, ay, az + iz * in, none);
        int curtain = Theme.fade(glow, 0.6f);
        c.quad(ax, ay, az, curtain, bx, by, bz, curtain, bx, by + high, bz, none, ax, ay + high, az, none);
        c.line(ax, ay, az, bx, by, bz, 7, Theme.alpha(lit, Math.round(80 * s)));
        c.line(ax, ay, az, bx, by, bz, 2, Theme.alpha(rim, Math.round(245 * s)));
    }

    // ------------------------------------------------------------ over the ground

    private static double top(int x, int z, double otherwise) {
        ClientLevel level = UnityClient.mc().level;
        return level.getChunkSource().hasChunk(x >> 4, z >> 4) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 0.1 : otherwise;
    }

    /** Follows the ground in steps of four blocks. */
    private void land(WorldCanvas c, Tile t, Look look, float strength) {
        float in = Anim.smooth(t.shown) * strength;
        int x = t.x * 16, z = t.z * 16, base = tint(t, look), fill = Theme.alpha(base, Math.round(255 * in * look.opacity)), rim = Theme.alpha(Theme.mix(base, 0xFFFFFFFF, 0.42f), Math.round(245 * in * look.edge));
        double[][] y = new double[5][5];
        for (int i = 0; i < 5; i++) for (int k = 0; k < 5; k++) y[i][k] = top(x + i * 4, z + k * 4, top(x + Math.min(15, i * 4), z + Math.min(15, k * 4), t.level));
        for (int i = 0; i < 4; i++) {
            int a = i * 4, b = a + 4;
            for (int k = 0; k < 4; k++) c.quad(x + a, y[i][k], z + k * 4, fill, x + b, y[i + 1][k], z + k * 4, fill, x + b, y[i + 1][k + 1], z + k * 4 + 4, fill, x + a, y[i][k + 1], z + k * 4 + 4, fill);
            if (alone(t, 0)) c.line(x + a, y[i][0], z, x + b, y[i + 1][0], z, 2, rim);
            if (alone(t, 1)) c.line(x + 16, y[4][i], z + a, x + 16, y[4][i + 1], z + b, 2, rim);
            if (alone(t, 2)) c.line(x + a, y[i][4], z + 16, x + b, y[i + 1][4], z + 16, 2, rim);
            if (alone(t, 3)) c.line(x, y[0][i], z + a, x, y[0][i + 1], z + b, 2, rim);
        }
    }

    private boolean alone(Tile t, int side) {
        Tile next = at(t.x + SIDES[side][0], t.z + SIDES[side][1]);
        return next == null || !next.wanted;
    }

    // ------------------------------------------------------------ the scan

    private static void ping(WorldCanvas c, Ping p, float t, Look look, float strength) {
        if (t < 0 || t >= 1) return;
        double half = 8 * Anim.smooth(Math.min(1, t * 2.2f)), mx = p.x * 16 + 8, mz = p.z * 16 + 8, mid = top(p.x * 16 + 8, p.z * 16 + 8, Double.NaN);
        if (Double.isNaN(mid)) return;
        mid += 0.6;
        float fade = (1 - t) * (1 - t) * strength;
        int tint = Theme.mix(look.color, 0xFFFFFFFF, 0.55f), fill = Theme.alpha(tint, Math.round(46 * fade)), rim = Theme.alpha(tint, Math.round(200 * fade));
        c.quad(mx - half, mid, mz - half, fill, mx + half, mid, mz - half, fill, mx + half, mid, mz + half, fill, mx - half, mid, mz + half, fill);
        c.line(mx - half, mid, mz - half, mx + half, mid, mz - half, 1.5f, rim);
        c.line(mx + half, mid, mz - half, mx + half, mid, mz + half, 1.5f, rim);
        c.line(mx + half, mid, mz + half, mx - half, mid, mz + half, 1.5f, rim);
        c.line(mx - half, mid, mz + half, mx - half, mid, mz - half, 1.5f, rim);
    }
}
