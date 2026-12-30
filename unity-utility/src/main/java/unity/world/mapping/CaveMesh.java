package unity.world.mapping;

import java.nio.ByteBuffer;
import java.util.List;

/**
 * The caves below a point, as faces for the graphics card: every floor, and a glow up the walls around it.
 * The deeper, the darker. Pure computation, for a worker.
 */
public final class CaveMesh {
    /** A chunk, and which of its 16-block sections arrived with blocks that can be relied on, from the bottom. */
    public record Column(ChunkMap map, boolean[] certain) {}

    /** Bytes per corner: three floats and a colour. */
    public static final int STRIDE = FaceBuffer.STRIDE;
    private static final float WALL = 1.7f, LINE = 0.14f;

    /** Corners are relative to this point. */
    public final int x, y, z;
    /** Blocks of cave floor, and how many of them are the surface of water or lava. */
    public int floors, wet;
    private final int range, depth, near, deep, liquid;
    private final FaceBuffer out = new FaceBuffer();
    private ByteBuffer data;

    private CaveMesh(int x, int y, int z, int range, int depth, int near) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.range = range;
        this.depth = depth;
        this.near = near;
        deep = FaceBuffer.mix(near, 0xFF0A2A5C, 0.62f);
        liquid = 0xFF1E5FB8;
    }

    /**
     * @param x     the middle of what's shown, and {@code y} the height it's seen from
     * @param range how far around the middle, in blocks
     * @param depth how far below {@code y}
     * @param near  colour (ARGB) of a floor right below
     */
    public static CaveMesh build(List<Column> columns, int x, int y, int z, int range, int depth, int near) {
        CaveMesh mesh = new CaveMesh(x, y, z, range, depth, near);
        // From the bottom up, so the nearer floors are blended over the deeper ones.
        for (int level = y - depth; level < y - 1 && !mesh.out.full(); level++) for (Column c : columns) mesh.layer(c, level);
        mesh.data = mesh.out.finish();
        return mesh;
    }

    public int faces() {
        return out.faces();
    }

    public ByteBuffer data() {
        return data;
    }

    /** Whether a floor starts at a height: two blocks of space over something to stand on, below the ground, all of it really sent. */
    private void layer(Column c, int level) {
        ChunkMap m = c.map;
        int y = level - m.minY;
        if (y < 1 || y + 1 >= m.height || !c.certain[y >> 4] || !c.certain[y - 1 >> 4]) return;
        int[] rows = new int[16];
        boolean any = false;
        for (int word = 0; word < 4; word++) {
            long floor = m.open[y * 4 + word] & m.open[y * 4 + 4 + word] & ~m.open[y * 4 - 4 + word];
            for (int row = 0; row < 4 && floor != 0; row++) rows[word * 4 + row] = (int) (floor >>> row * 16 & 0xFFFF);
        }
        for (int row = 0; row < 16; row++) {
            for (int bits = rows[row]; bits != 0; bits &= bits - 1) {
                int column = Integer.numberOfTrailingZeros(bits);
                // Out under the sky, or under a tree or a roof: that's no cave.
                if (level >= m.ground(column, row)) rows[row] &= ~(1 << column);
            }
            any |= rows[row] != 0;
        }
        if (!any) return;
        for (int row = 0; row < 16; row++) floors += Integer.bitCount(rows[row]);
        walls(m, rows, y, level);
        // As few and as large rectangles as go into it, taken greedily; floors and liquids apart.
        int[] pools = new int[16];
        for (int row = 0; row < 16; row++) {
            for (int bits = rows[row]; bits != 0; bits &= bits - 1) {
                int column = Integer.numberOfTrailingZeros(bits);
                if (m.fluid(column, y - 1, row)) pools[row] |= 1 << column;
            }
            wet += Integer.bitCount(pools[row]);
            rows[row] &= ~pools[row];
        }
        rectangles(m, rows, level, false);
        rectangles(m, pools, level, true);
    }

    private void rectangles(ChunkMap m, int[] rows, int level, boolean pool) {
        for (int row = 0; row < 16; row++) {
            while (rows[row] != 0) {
                int from = Integer.numberOfTrailingZeros(rows[row]), wide = Integer.numberOfTrailingZeros(~(rows[row] >>> from));
                int mask = (1 << wide) - 1 << from, tall = 0;
                while (row + tall < 16 && (rows[row + tall] & mask) == mask) rows[row + tall++] &= ~mask;
                float x0 = m.x * 16 + from - x, z0 = m.z * 16 + row - z, h = level + 0.03f - y;
                face(x0, h, z0, x0, h, z0 + tall, x0 + wide, h, z0 + tall, x0 + wide, h, z0, pool ? 0.42f : 0.3f, pool ? 0.42f : 0.3f, pool);
            }
        }
    }

    /** Where rock stands beside a floor: a line along its foot, and light that fades going up. */
    private void walls(ChunkMap m, int[] rows, int y, int level) {
        for (int side = 0; side < 4; side++) {
            boolean alongX = side < 2;
            int step = (side & 1) == 0 ? -1 : 1;
            for (int a = 0; a < 16; a++) {
                int beside = a + step;
                // What's across the edge of the chunk isn't known here, so nothing is claimed.
                if (beside < 0 || beside > 15) continue;
                int run = 0;
                for (int b = 0; b <= 16; b++) {
                    boolean wall = b < 16 && (alongX ? rows[a] >> b & 1 : rows[b] >> a & 1) != 0 && closed(m, alongX ? b : beside, y, alongX ? beside : b);
                    if (wall) run++;
                    else if (run > 0) {
                        wall(m, alongX, step, a, b - run, b, level);
                        run = 0;
                    }
                }
            }
        }
    }

    private static boolean closed(ChunkMap m, int cx, int y, int cz) {
        return !m.open(cx, y, cz) && !m.fluid(cx, y, cz) && !m.open(cx, y + 1, cz);
    }

    private void wall(ChunkMap m, boolean alongX, int step, int a, int from, int to, int level) {
        float at = a + (step > 0 ? 1 : 0), in = at - step * LINE, h = level + 0.04f - y, x0 = m.x * 16 - x, z0 = m.z * 16 - z;
        if (alongX) {
            face(x0 + from, h, z0 + at, x0 + from, h, z0 + in, x0 + to, h, z0 + in, x0 + to, h, z0 + at, 0.95f, 0.95f, false);
            face(x0 + from, h, z0 + at, x0 + to, h, z0 + at, x0 + to, h + WALL, z0 + at, x0 + from, h + WALL, z0 + at, 0.5f, 0, false);
        } else {
            face(x0 + at, h, z0 + from, x0 + in, h, z0 + from, x0 + in, h, z0 + to, x0 + at, h, z0 + to, 0.95f, 0.95f, false);
            face(x0 + at, h, z0 + from, x0 + at, h, z0 + to, x0 + at, h + WALL, z0 + to, x0 + at, h + WALL, z0 + from, 0.5f, 0, false);
        }
    }

    /** Four corners; the first two are {@code first} strong and the others {@code last}. */
    private void face(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float dx, float dy, float dz, float first, float last, boolean pool) {
        if (!out.face()) return;
        corner(ax, ay, az, first, pool);
        corner(bx, by, bz, first, pool);
        corner(cx, cy, cz, last, pool);
        corner(dx, dy, dz, last, pool);
    }

    private void corner(float px, float py, float pz, float strength, boolean pool) {
        float down = Math.max(0, Math.min(1, -py / depth)), away = (float) Math.sqrt(px * px + pz * pz) / range;
        int color = pool ? liquid : FaceBuffer.mix(near, deep, down);
        // Fading out towards the edge, and with the depth.
        float alpha = strength * (1 - 0.45f * down) * Math.max(0, Math.min(1, (1 - away) * 4));
        out.corner(px, py, pz, color, alpha);
    }
}
