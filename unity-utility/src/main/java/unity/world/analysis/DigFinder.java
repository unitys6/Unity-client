package unity.world.analysis;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import unity.world.chunks.BlockVolume;

/**
 * Finds what was dug in one chunk: tunnels of any size, staircases, shafts and rooms.
 *
 * <p>Caves are the main source of false alarms, so this looks for what erosion noise doesn't make: spaces
 * with a rectangular cross-section, closed on every side, that stay straight and level. Minecraft's own
 * corridors (mineshafts, strongholds, monster rooms) have that shape too, but they're filled with "cave
 * air", and digging leaves plain air. A shape made mostly of cave air is left out.
 */
final class DigFinder {
    static final int TUNNEL = 7, BORE = 8, STAIRS = 7, SHAFT = 9;
    static final byte OPEN = 0, FLUID = 1, SOLID = 2;
    private static final int WIDEST = 6, LIMIT = 80;
    /** A hall whose sides are all beyond the chunk's edge can be this tall. Anything taller is the open Nether or a great cave. */
    private static final int HALL = 10;
    /** Flood-fill memory, one per worker. */
    private static final ThreadLocal<int[]> QUEUE = ThreadLocal.withInitial(() -> new int[0]);

    private final int cx, cz, minY, h;
    private final byte[] space;
    private final int[] ground;
    private final BitSet generated;
    /**
     * Rows of 16 cells as bits, so whole rows can be ruled out at once: which are open and which are solid,
     * running along z (0) and along x (1). A row is found at {@code y << 4 | across}.
     */
    private final int[][] open = new int[2][], solid = new int[2][];
    private final List<Dig> found = new ArrayList<>();
    /** Cells already explained by a tunnel or shaft, so a room isn't reported for the same digging. */
    private final BitSet dug = new BitSet();

    /**
     * @param space     what each cell is
     * @param ground    height of the rock in each column, from the bottom
     * @param generated cells of cave air, which only world generation places
     */
    DigFinder(int cx, int cz, int minY, int h, byte[] space, int[] ground, BitSet generated) {
        this.cx = cx;
        this.cz = cz;
        this.minY = minY;
        this.h = h;
        this.space = space;
        this.ground = ground;
        this.generated = generated;
    }

    private void pack() {
        for (int i = 0; i < 2; i++) {
            open[i] = new int[h * 16];
            solid[i] = new int[h * 16];
        }
        for (int i = 0; i < space.length; i++) {
            byte s = space[i];
            if (s == FLUID) continue;
            int[][] into = s == OPEN ? open : solid;
            int x = i & 15, z = i >> 4 & 15, layer = i >> 8 << 4;
            into[1][layer | z] |= 1 << x;
            into[0][layer | x] |= 1 << z;
        }
    }

    /** Solid cells of a row, or all of them beyond the chunk's edge, where there may be a wall. */
    private int walls(int[] solid, int y, int b) {
        return b < 0 || b > 15 ? 0xFFFF : solid[y << 4 | b];
    }

    List<Dig> find() {
        pack();
        for (boolean alongX : new boolean[] {true, false}) {
            tunnels(alongX);
            bores(alongX);
            stairs(alongX, 1);
            stairs(alongX, -1);
        }
        shafts();
        rooms();
        found.sort(Comparator.comparingInt(d -> -d.length() * d.wide() * d.tall()));
        return List.copyOf(found.size() > LIMIT ? found.subList(0, LIMIT) : found);
    }

    // ------------------------------------------------------------ reading cells

    private byte at(int x, int y, int z) {
        return space[(y << 4 | z) << 4 | x];
    }

    /** The cell at {@code a} along the run and {@code b} across it. */
    private byte at(int a, int y, int b, boolean alongX) {
        return alongX ? at(a, y, b) : at(b, y, a);
    }

    /** Like {@link #at}, but across the chunk's edge, where nothing is known, there may be a wall. */
    private boolean wall(int a, int y, int b, boolean alongX) {
        return b < 0 || b > 15 || at(a, y, b, alongX) == SOLID;
    }

    /** Underground with a few blocks of cover, where an opening isn't just the landscape. */
    private boolean buried(int a, int y, int b, boolean alongX) {
        return y < ground[alongX ? b << 4 | a : a << 4 | b] - 3;
    }

    private int[] world(int x0, int y0, int z0, int x1, int y1, int z1) {
        return new int[] {cx * 16 + x0, y0 + minY, cz * 16 + z0, cx * 16 + x1, y1 + minY, cz * 16 + z1};
    }

    /** Whether most of a box was opened by world generation. */
    private boolean generated(int x0, int y0, int z0, int x1, int y1, int z1) {
        int natural = 0;
        for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) if (generated.get(BlockVolume.index(x, y, z))) natural++;
        return natural * 2 > (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1);
    }

    private void add(Dig.Type type, int x0, int y0, int z0, int x1, int y1, int z1, int length, int wide, int tall, int open, boolean alongX) {
        if (generated(x0, y0, z0, x1, y1, z1)) return;
        found.add(new Dig(type, world(x0, y0, z0, x1, y1, z1), length, wide, tall, 0, open, alongX));
        for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) dug.set(BlockVolume.index(x0, y, z), BlockVolume.index(x1, y, z) + 1);
    }

    /** Whether most of a layer is water or lava: the surface of a lake is flat all by itself. */
    private boolean liquid(int x0, int y, int z0, int x1, int z1) {
        int n = 0;
        for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) if (at(x, y, z) == FLUID) n++;
        return n * 2 > (x1 - x0 + 1) * (z1 - z0 + 1);
    }

    // ------------------------------------------------------------ level tunnels

    /** One step of a player-sized passage: two high, one wide, closed on every side. */
    private boolean passage(int a, int y, int b, boolean alongX) {
        return at(a, y, b, alongX) == OPEN && at(a, y + 1, b, alongX) == OPEN && at(a, y - 1, b, alongX) == SOLID && at(a, y + 2, b, alongX) == SOLID && buried(a, y, b, alongX)
            && wall(a, y, b - 1, alongX) && wall(a, y + 1, b - 1, alongX) && wall(a, y, b + 1, alongX) && wall(a, y + 1, b + 1, alongX);
    }

    private void tunnels(boolean alongX) {
        int[] open = this.open[alongX ? 1 : 0], solid = this.solid[alongX ? 1 : 0];
        for (int y = 1; y < h - 3; y++) {
            for (int b = 0; b < 16; b++) {
                int fits = open[y << 4 | b] & open[y + 1 << 4 | b] & solid[y - 1 << 4 | b] & solid[y + 2 << 4 | b];
                if (fits == 0) continue;
                fits &= walls(solid, y, b - 1) & walls(solid, y + 1, b - 1) & walls(solid, y, b + 1) & walls(solid, y + 1, b + 1);
                if (Integer.bitCount(fits) < TUNNEL - 2) continue;
                int run = 0, bends = 0;
                for (int a = 0; a <= 16; a++) {
                    boolean here = a < 16 && passage(a, y, b, alongX);
                    // Up to two steps may open to the side: a branch, or a cave the tunnel crosses.
                    if (!here && run > 0 && a < 15 && bends < 2 && at(a, y, b, alongX) == OPEN && at(a, y + 1, b, alongX) == OPEN && at(a, y - 1, b, alongX) == SOLID && passage(a + 1, y, b, alongX)) {
                        here = true;
                        bends++;
                    }
                    if (here) {
                        run++;
                        continue;
                    }
                    if (run >= TUNNEL) level(Dig.Type.TUNNEL, a - run, a - 1, y, b, 1, 2, alongX);
                    run = 0;
                    bends = 0;
                }
            }
        }
    }

    private void level(Dig.Type type, int from, int to, int y, int b, int wide, int tall, boolean alongX) {
        int open = b == 0 ? -1 : b + wide > 15 ? 1 : 0;
        if (alongX) add(type, from, y, b, to, y + tall - 1, b + wide - 1, to - from + 1, wide, tall, open, true);
        else add(type, b, y, from, b + wide - 1, y + tall - 1, to, to - from + 1, wide, tall, open, false);
    }

    /** The closed rectangle whose lower corner is here, as width and height packed together, or 0. Player-sized passages are left to {@link #passage}. */
    private int section(int a, int y, int b, boolean alongX) {
        if (at(a, y, b, alongX) != OPEN || at(a, y - 1, b, alongX) != SOLID || !wall(a, y, b - 1, alongX)) return 0;
        int wide = 1, tall = 1;
        while (wide <= WIDEST && b + wide < 16 && at(a, y, b + wide, alongX) == OPEN) wide++;
        while (tall <= WIDEST && y + tall < h && at(a, y + tall, b, alongX) == OPEN) tall++;
        // Open at both edges it's as wide as the chunk; that's no tunnel.
        if (wide > WIDEST || tall > WIDEST || y + tall >= h || tall < 2 || wide == 1 && tall == 2) return 0;
        for (int i = 0; i < wide; i++) {
            if (at(a, y - 1, b + i, alongX) != SOLID || at(a, y + tall, b + i, alongX) != SOLID || !buried(a, y + tall - 1, b + i, alongX)) return 0;
            for (int k = 1; k < tall; k++) if (at(a, y + k, b + i, alongX) != OPEN) return 0;
        }
        for (int k = 0; k < tall; k++) if (!wall(a, y + k, b - 1, alongX) || !wall(a, y + k, b + wide, alongX)) return 0;
        return wide << 4 | tall;
    }

    /** Whether the same rectangle is open here with a floor, even if a wall is missing. */
    private boolean clear(int a, int y, int b, int size, boolean alongX) {
        for (int i = 0; i < size >> 4; i++) {
            if (at(a, y - 1, b + i, alongX) != SOLID) return false;
            for (int k = 0; k < (size & 15); k++) if (at(a, y + k, b + i, alongX) != OPEN) return false;
        }
        return true;
    }

    private void bores(boolean alongX) {
        int[] open = this.open[alongX ? 1 : 0], solid = this.solid[alongX ? 1 : 0];
        for (int y = 1; y < h - 3; y++) {
            for (int b = 0; b < 16; b++) {
                int fits = open[y << 4 | b] & solid[y - 1 << 4 | b] & walls(solid, y, b - 1);
                if (Integer.bitCount(fits) < BORE - 2) continue;
                int run = 0, size = 0, gaps = 0;
                for (int a = 0; a <= 16; a++) {
                    int here = a < 16 ? section(a, y, b, alongX) : 0;
                    if (run > 0 && here != size && a < 15 && gaps < 2 && clear(a, y, b, size, alongX) && section(a + 1, y, b, alongX) == size) {
                        here = size;
                        gaps++;
                    }
                    if (here != 0 && here == size) {
                        run++;
                        continue;
                    }
                    if (run >= BORE) level((size >> 4) >= 3 && (size & 15) >= 3 ? Dig.Type.DRILLED : Dig.Type.TUNNEL, a - run, a - 1, y, b, size >> 4, size & 15, alongX);
                    size = here;
                    run = here == 0 ? 0 : 1;
                    gaps = 0;
                }
            }
        }
    }

    // ------------------------------------------------------------ staircases

    /** One tread: closed at the sides, room for a player above it, and a ceiling within reach. */
    private boolean tread(int a, int y, int b, boolean alongX) {
        if (at(a, y, b, alongX) != OPEN || at(a, y + 1, b, alongX) != OPEN || at(a, y - 1, b, alongX) != SOLID || !buried(a, y + 1, b, alongX)) return false;
        for (int k = 0; k < 2; k++) if (at(a, y + k, b - 1, alongX) != SOLID || at(a, y + k, b + 1, alongX) != SOLID) return false;
        return at(a, y + 2, b, alongX) == SOLID || at(a, y + 3, b, alongX) == SOLID || at(a, y + 4, b, alongX) == SOLID;
    }

    private void stairs(boolean alongX, int rise) {
        int[] open = this.open[alongX ? 1 : 0], solid = this.solid[alongX ? 1 : 0], fits = new int[h];
        for (int b = 1; b < 15; b++) {
            for (int y = 1; y < h - 5; y++) {
                int f = open[y << 4 | b] & open[y + 1 << 4 | b] & solid[y - 1 << 4 | b];
                fits[y] = f == 0 ? 0 : f & solid[y << 4 | b - 1] & solid[y << 4 | b + 1] & solid[y + 1 << 4 | b - 1] & solid[y + 1 << 4 | b + 1];
            }
            // Every diagonal across the chunk, by the height it has at a = 0.
            for (int start = rise > 0 ? -14 : 1; start < (rise > 0 ? h - 5 : h + 10); start++) {
                // Seven treads in a row take in the middle of the chunk one way or another.
                int six = start + rise * 6, nine = start + rise * 9;
                if ((six < 1 || six >= h || (fits[six] & 1 << 6) == 0) && (nine < 1 || nine >= h || (fits[nine] & 1 << 9) == 0)) continue;
                int run = 0;
                for (int a = 0; a <= 16; a++) {
                    int y = start + rise * a;
                    if (a < 16 && y >= 1 && y < h - 5 && tread(a, y, b, alongX)) {
                        run++;
                        continue;
                    }
                    if (run >= STAIRS) flight(a - run, a - 1, start, b, alongX, rise);
                    run = 0;
                }
            }
        }
    }

    private void flight(int from, int to, int start, int b, boolean alongX, int rise) {
        int natural = 0;
        for (int a = from; a <= to; a++) {
            int y = start + rise * a, cell = alongX ? BlockVolume.index(a, y, b) : BlockVolume.index(b, y, a);
            if (generated.get(cell)) natural++;
        }
        int steps = to - from + 1;
        if (natural * 2 > steps) return;
        for (int a = from; a <= to; a++) for (int k = 0; k < 2; k++) dug.set(alongX ? BlockVolume.index(a, start + rise * a + k, b) : BlockVolume.index(b, start + rise * a + k, a));
        int y0 = Math.min(start + rise * from, start + rise * to), y1 = Math.max(start + rise * from, start + rise * to) + 1;
        found.add(new Dig(Dig.Type.STAIRS, alongX ? world(from, y0, b, to, y1, b) : world(b, y0, from, b, y1, to), steps, 1, 2, rise, 0, alongX));
    }

    // ------------------------------------------------------------ shafts

    /** The closed rectangle seen from above whose north-west corner is here, or 0. */
    private int hole(int x, int y, int z) {
        if (at(x, y, z) != OPEN || at(x - 1, y, z) != SOLID || at(x, y, z - 1) != SOLID) return 0;
        int w = 1, d = 1;
        while (w <= 4 && x + w < 16 && at(x + w, y, z) == OPEN) w++;
        while (d <= 4 && z + d < 16 && at(x, y, z + d) == OPEN) d++;
        if (w > 4 || d > 4 || x + w > 15 || z + d > 15) return 0;
        // Next to a shaft the ground is higher than in it, where the ground is the shaft's own floor.
        if (y >= ground[z << 4 | x] && y >= Math.min(ground[z << 4 | x - 1], ground[z << 4 | x + w])) return 0;
        for (int i = 0; i < w; i++) {
            if (at(x + i, y, z - 1) != SOLID || at(x + i, y, z + d) != SOLID) return 0;
            for (int k = 0; k < d; k++) if (at(x + i, y, z + k) != OPEN) return 0;
        }
        for (int k = 0; k < d; k++) if (at(x - 1, y, z + k) != SOLID || at(x + w, y, z + k) != SOLID) return 0;
        return w << 4 | d;
    }

    private void shafts() {
        for (int z = 1; z < 15; z++) {
            // A shaft is long enough to pass through one of every nine layers.
            int columns = 0;
            for (int y = SHAFT; y < h; y += SHAFT) columns |= open[1][y << 4 | z] & solid[1][y << 4 | z] << 1 & solid[1][y << 4 | z - 1];
            for (int x = 1; x < 15; x++) {
                if ((columns & 1 << x) == 0) continue;
                int run = 0, size = 0;
                for (int y = 1; y < h; y++) {
                    int here = y < h - 1 ? hole(x, y, z) : 0;
                    if (here != 0 && here == size) {
                        run++;
                        continue;
                    }
                    if (run >= SHAFT) add(Dig.Type.SHAFT, x, y - run, z, x + (size >> 4) - 1, y - 1, z + (size & 15) - 1, run, size >> 4, size & 15, 0, false);
                    size = here;
                    run = here == 0 ? 0 : 1;
                }
            }
        }
    }

    // ------------------------------------------------------------ rooms

    /** Enclosed spaces that nearly fill their own bounding box. */
    private void rooms() {
        BitSet seen = new BitSet(space.length);
        int[] queue = QUEUE.get();
        if (queue.length < space.length) QUEUE.set(queue = new int[space.length]);
        for (int start = 256; start < space.length - 512; start++) {
            if (space[start] != OPEN || seen.get(start) || !buried(start & 15, start >> 8, start >> 4 & 15, true)) continue;
            int head = 0, tail = 0, x0 = 15, x1 = 0, y0 = h, y1 = 0, z0 = 15, z1 = 0, known = 0, natural = 0;
            boolean sky = false;
            queue[tail++] = start;
            seen.set(start);
            while (head < tail) {
                int i = queue[head++], x = i & 15, z = i >> 4 & 15, y = i >> 8;
                if (dug.get(i)) known++;
                if (generated.get(i)) natural++;
                // A hollow under an overhang leads outside.
                if (y > ground[i & 255]) sky = true;
                x0 = Math.min(x0, x);
                x1 = Math.max(x1, x);
                y0 = Math.min(y0, y);
                y1 = Math.max(y1, y);
                z0 = Math.min(z0, z);
                z1 = Math.max(z1, z);
                for (int d = 0; d < 6; d++) {
                    int nx = x + (d == 0 ? 1 : d == 1 ? -1 : 0), nz = z + (d == 2 ? 1 : d == 3 ? -1 : 0), ny = y + (d == 4 ? 1 : d == 5 ? -1 : 0);
                    if (nx < 0 || nx > 15 || nz < 0 || nz > 15 || ny < 1 || ny >= h) continue;
                    int n = BlockVolume.index(nx, ny, nz);
                    if (space[n] != OPEN || seen.get(n)) continue;
                    seen.set(n);
                    queue[tail++] = n;
                }
            }
            int w = x1 - x0 + 1, tall = y1 - y0 + 1, d = z1 - z0 + 1, volume = w * tall * d;
            if (sky || w < 3 || d < 3 || tall < 2 || volume < 18 || known > tail / 2 || natural > tail / 2) continue;
            // Something touching the chunk's edge may be a slice of a bigger cave.
            boolean cutOff = x0 == 0 || z0 == 0 || x1 == 15 || z1 == 15;
            // Open from edge to edge both ways, no wall was seen at all.
            if (w == 16 && d == 16 && tall > HALL || liquid(x0, y0 - 1, z0, x1, z1)) continue;
            // A cave's smallest pockets come close to a cube now and then, so in those one block at most may be off.
            if (volume <= 36 && tail < volume - 1) continue;
            if ((double) tail / volume >= (cutOff ? 0.97 : 0.9)) found.add(new Dig(Dig.Type.ROOM, world(x0, y0, z0, x1, y1, z1), Math.max(w, d), Math.min(w, d), tall, 0, 0, w > d));
        }
    }
}
