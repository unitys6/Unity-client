package unity.world.mapping;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import unity.world.analysis.ChunkReport;
import unity.world.chunks.BlockVolume;
import unity.world.underground.LitSpace;

/**
 * The space under the ground that light reaches, in its real shape: floors, walls and a line along their foot.
 * It takes nothing but the light the server sent, so it also shows a cave whose blocks never came. A wall is where
 * light that's bright enough to go on stops dead; where it only runs out, nothing is claimed. For a worker.
 */
public final class LightMesh {
    /** @param map where the ground is */
    public record Column(ChunkMap map, LitSpace light) {}

    /** What the light is coloured by: somebody's own light, nature's, and daylight falling in. */
    public record Colors(int own, int nature, int day) {}

    private static final int ORANGE = 0xFFFF6A1F, NIGHT = 0xFF0B2E66, NONE = -1;
    private static final float INSET = 0.03f, LINE = 0.14f;
    private static final float FLOOR = 0.52f, WALL = 0.36f, CEILING = 0.08f, FOOT = 1;
    /** How strongly somebody's light is drawn, and nature's. */
    private static final float CLEAR = 1.35f, FAINT = 0.8f;

    /** Corners are relative to this point. */
    public final int x, y, z;
    /** Blocks of lit space: in all, those lit by somebody's light, and those the server didn't send. */
    public int cells, own, unsent;
    private final int range;
    private final Colors colors;
    private final Column[] grid;
    /** For each column which cells somebody's light reaches. */
    private final BitSet[] mine;
    private final int west, north, wide, base;
    private final FaceBuffer sent = new FaceBuffer(), held = new FaceBuffer();
    private ByteBuffer sentData, heldData;

    private LightMesh(List<Column> columns, int x, int y, int z, int range, Colors colors) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.range = range;
        this.colors = colors;
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (Column c : columns) {
            x0 = Math.min(x0, c.light.x);
            z0 = Math.min(z0, c.light.z);
            x1 = Math.max(x1, c.light.x);
            z1 = Math.max(z1, c.light.z);
        }
        base = columns.isEmpty() ? 0 : columns.getFirst().light.minY;
        west = x0;
        north = z0;
        wide = columns.isEmpty() ? 0 : x1 - x0 + 1;
        grid = new Column[columns.isEmpty() ? 0 : wide * (z1 - z0 + 1)];
        mine = new BitSet[grid.length];
        for (Column c : columns) grid[slot(c.light.x, c.light.z)] = c;
    }

    /**
     * @param columns the nearest first, so that a limit takes away the farthest
     * @param lamps   lights that are likely somebody's, {x, y, z} each
     * @param all     whether space lit by anything else is drawn as well
     * @param x       the middle of what's shown; {@code range} how far around it, in blocks
     */
    public static LightMesh build(List<Column> columns, List<int[]> lamps, boolean all, int x, int y, int z, int range, Colors colors) {
        LightMesh mesh = new LightMesh(columns, x, y, z, range, colors);
        for (int[] lamp : lamps) mesh.follow(lamp);
        for (Column c : columns) mesh.column(c, all);
        mesh.sentData = mesh.sent.finish();
        mesh.heldData = mesh.held.finish();
        return mesh;
    }

    /** Faces around space whose blocks were sent, and around space whose blocks weren't. */
    public int sentFaces() {
        return sent.faces();
    }

    public int heldFaces() {
        return held.faces();
    }

    public ByteBuffer sentData() {
        return sentData;
    }

    public ByteBuffer heldData() {
        return heldData;
    }

    /** By chunk ({@link ChunkReport#key}), which cells somebody's light reaches, counted like {@link BlockVolume#index}. */
    public Map<Long, BitSet> somebodys() {
        Map<Long, BitSet> out = new HashMap<>();
        for (int i = 0; i < mine.length; i++) if (mine[i] != null) out.put(ChunkReport.key(west + i % wide, north + i / wide), mine[i]);
        return out;
    }

    private int slot(int cx, int cz) {
        if (cx < west || cx >= west + wide || cz < north) return NONE;
        int i = (cz - north) * wide + cx - west;
        return i < grid.length ? i : NONE;
    }

    /** The light from blocks at a place in the world, or -1 where it isn't known. */
    private int lamp(int wx, int y, int wz) {
        int i = slot(wx >> 4, wz >> 4);
        return i < 0 || grid[i] == null ? NONE : grid[i].light.lamp(wx & 15, y, wz & 15);
    }

    private int day(int wx, int y, int wz) {
        int i = slot(wx >> 4, wz >> 4);
        return i < 0 || grid[i] == null ? NONE : grid[i].light.day(wx & 15, y, wz & 15);
    }

    private int level(int wx, int y, int wz) {
        return Math.max(0, Math.max(lamp(wx, y, wz), day(wx, y, wz)));
    }

    /** Marks what one lamp lights up: from there on it gets darker with every step. */
    private void follow(int[] lamp) {
        ArrayDeque<int[]> open = new ArrayDeque<>();
        int first = slot(lamp[0] >> 4, lamp[2] >> 4);
        if (first < 0 || grid[first] == null) return;
        int[] start = {lamp[0], lamp[1] - grid[first].light.minY, lamp[2]};
        if (lamp(start[0], start[1], start[2]) > 0 && mark(start)) open.add(start);
        while (!open.isEmpty()) {
            int[] p = open.poll();
            int here = lamp(p[0], p[1], p[2]);
            for (int d = 0; d < 6; d++) {
                int[] n = {p[0] + step(d, 0), p[1] + step(d, 1), p[2] + step(d, 2)};
                int there = lamp(n[0], n[1], n[2]);
                if (there > 0 && there < here && mark(n)) open.add(n);
            }
        }
    }

    private boolean mark(int[] p) {
        int i = slot(p[0] >> 4, p[2] >> 4), cell = BlockVolume.index(p[0] & 15, p[1], p[2] & 15);
        if (mine[i] == null) mine[i] = new BitSet();
        if (mine[i].get(cell)) return false;
        mine[i].set(cell);
        return true;
    }

    /** Sides in the order west, east, north, south, down, up. */
    private static int step(int side, int axis) {
        return switch (axis) {
            case 0 -> side == 0 ? -1 : side == 1 ? 1 : 0;
            case 1 -> side == 4 ? -1 : side == 5 ? 1 : 0;
            default -> side == 2 ? -1 : side == 3 ? 1 : 0;
        };
    }

    private void column(Column c, boolean all) {
        LitSpace light = c.light;
        BitSet marked = mine[slot(light.x, light.z)];
        int[] ground = new int[256];
        for (int i = 0; i < 256; i++) ground[i] = c.map.ground(i & 15, i >> 4) - light.minY;
        for (int s = 0; s < light.height() / 16; s++) {
            if (!light.any(s)) continue;
            for (int i = 0; i < 4096; i++) {
                int cx = i & 15, cz = i >> 4 & 15, cy = s * 16 + (i >> 8);
                boolean hidden = light.held(cy);
                int here = hidden ? light.level(cx, cy, cz) : light.lamp(cx, cy, cz);
                // Above the ground, or under a tree or a roof, it's no cave.
                if (here <= 0 || cy >= ground[i & 255]) continue;
                boolean somebody = marked != null && marked.get(BlockVolume.index(cx, cy, cz));
                if (!somebody && !all) continue;
                cells++;
                if (somebody) own++;
                if (hidden) unsent++;
                // The last bit of light can't tell a wall from its own end.
                if (here < 2) continue;
                boolean sun = hidden && light.day(cx, cy, cz) > light.lamp(cx, cy, cz);
                sides(hidden ? held : sent, light.x * 16 + cx, cy, light.z * 16 + cz, sun ? colors.day : somebody ? colors.own : colors.nature, sun, somebody || sun ? CLEAR : FAINT);
            }
        }
    }

    /** Dark where light would have gone on: something solid is in the way. */
    private boolean wall(int wx, int y, int wz, boolean sun) {
        // Where only daylight comes in, not knowing about it isn't darkness.
        return lamp(wx, y, wz) == 0 && (day(wx, y, wz) == 0 || !sun && day(wx, y, wz) < 0);
    }

    private void sides(FaceBuffer out, int wx, int y, int wz, int color, boolean sun, float strength) {
        boolean floor = wall(wx, y - 1, wz, sun);
        float x0 = wx - x, z0 = wz - z, y0 = y + base - this.y, lo = y0 + INSET;
        if (floor) face(out, wx, y, wz, 4, color, strength * FLOOR, x0, lo, z0, x0, lo, z0 + 1, x0 + 1, lo, z0 + 1, x0 + 1, lo, z0);
        if (wall(wx, y + 1, wz, sun)) face(out, wx, y, wz, 5, color, strength * CEILING, x0, y0 + 1 - INSET, z0, x0, y0 + 1 - INSET, z0 + 1, x0 + 1, y0 + 1 - INSET, z0 + 1, x0 + 1, y0 + 1 - INSET, z0);
        for (int side = 0; side < 4; side++) {
            if (!wall(wx + step(side, 0), y, wz + step(side, 2), sun)) continue;
            boolean alongZ = side < 2;
            float at = (side & 1) == 0 ? INSET : 1 - INSET, in = (side & 1) == 0 ? at + LINE : at - LINE;
            if (alongZ) face(out, wx, y, wz, side, color, strength * WALL, x0 + at, y0, z0, x0 + at, y0, z0 + 1, x0 + at, y0 + 1, z0 + 1, x0 + at, y0 + 1, z0);
            else face(out, wx, y, wz, side, color, strength * WALL, x0, y0, z0 + at, x0 + 1, y0, z0 + at, x0 + 1, y0 + 1, z0 + at, x0, y0 + 1, z0 + at);
            if (!floor) continue;
            if (alongZ) face(out, wx, y, wz, side, color, strength * FOOT, x0 + at, lo, z0, x0 + in, lo, z0, x0 + in, lo, z0 + 1, x0 + at, lo, z0 + 1);
            else face(out, wx, y, wz, side, color, strength * FOOT, x0, lo, z0 + at, x0, lo, z0 + in, x0 + 1, lo, z0 + in, x0 + 1, lo, z0 + at);
        }
    }

    /** Four corners, each as bright as the lit cells that meet there. */
    private void face(FaceBuffer out, int wx, int y, int wz, int side, int color, float strength, float... p) {
        if (!out.face()) return;
        for (int i = 0; i < 12; i += 3) {
            // Which way from the middle of the cell this corner lies, along the two directions of the face.
            int dx = side < 2 ? 0 : p[i] > wx - x + 0.5f ? 1 : -1, dz = side == 2 || side == 3 ? 0 : p[i + 2] > wz - z + 0.5f ? 1 : -1, dy = side > 3 ? 0 : p[i + 1] > y + base - this.y + 0.5f ? 1 : -1;
            float bright = bright(wx, y, wz, dx, dy, dz) / 15f, away = (float) Math.sqrt(p[i] * p[i] + p[i + 2] * p[i + 2]) / range;
            int near = FaceBuffer.mix(color, 0xFFFFFFFF, 0.28f), far = FaceBuffer.mix(color, color == colors.own ? ORANGE : NIGHT, 0.6f);
            out.corner(p[i], p[i + 1], p[i + 2], FaceBuffer.mix(far, near, bright), strength * (0.2f + 0.8f * bright) * Math.max(0, Math.min(1, (1 - away) * 4)));
        }
    }

    /** The light at a corner: the average of the cells around it that are lit. */
    private float bright(int wx, int y, int wz, int dx, int dy, int dz) {
        int ax = dx, ay = dx == 0 ? dy : 0, bz = dz, by = dz == 0 ? dy : 0;
        int sum = level(wx, y, wz), n = 1;
        for (int i = 0; i < 3; i++) {
            boolean a = i != 1, b = i != 0;
            int l = level(wx + (a ? ax : 0), y + (a ? ay : 0) + (b ? by : 0), wz + (b ? bz : 0));
            if (l == 0) continue;
            sum += l;
            n++;
        }
        return (float) sum / n;
    }
}
