package unity.world.analysis;

import java.util.ArrayList;
import java.util.List;

/**
 * Finds flat pieces of wall in one chunk, for grounds of which only the shape was sent. A hall full of chests and
 * columns doesn't look like a square room there, since all of that is rock too, but its walls are still flat. Caves
 * bend: hardly one in a thousand chunks has a flat piece of more than ten by ten.
 */
final class WallFinder {
    /** Neither side of a piece is shorter than this, and none is smaller than AREA. */
    static final int SIDE = 5, AREA = 40;
    /** At least this wide and this large, one wall is enough to go by. Nature's got to 135 in 17,000 chunks, and a trial chamber's to 162. */
    static final int LONG = 10, LARGE = 176;
    private static final int PER_PLANE = 3;

    private WallFinder() {}

    static List<Wall> find(int cx, int cz, int minY, Rows sent) {
        int layers = sent.layers();
        int[][] open = sent.open(), solid = sent.solid();
        List<Wall> out = new ArrayList<>();
        int[] rows = new int[layers];
        for (int along = 0; along < 2; along++) {
            for (int plane = 0; plane < 16; plane++) {
                for (int side = -1; side <= 1; side += 2) {
                    int beyond = plane + side, cells = 0;
                    boolean known = beyond >= 0 && beyond < 16;
                    for (int y = 0; y < layers; y++) {
                        rows[y] = open[along][y << 4 | plane] & (known ? solid[along][y << 4 | beyond] : 0xFFFF);
                        cells += Integer.bitCount(rows[y]);
                    }
                    if (cells < AREA) continue;
                    int across = (along == 1 ? cz : cx) * 16, run = (along == 1 ? cx : cz) * 16;
                    for (int n = 0; n < PER_PLANE; n++) {
                        int[] r = largest(rows);
                        if (r == null) break;
                        out.add(new Wall(along == 1, side, across + plane, run + r[0], run + r[0] + r[1] - 1, minY + r[2], minY + r[2] + r[3] - 1, known));
                        for (int y = r[2]; y < r[2] + r[3]; y++) rows[y] &= ~((1 << r[1]) - 1 << r[0]);
                    }
                }
            }
        }
        return List.copyOf(out);
    }

    /** The largest filled rectangle as {from, wide, low, tall}, or null when none is large enough. */
    private static int[] largest(int[] rows) {
        int[] best = null;
        int most = AREA - 1;
        for (int low = 0; low < rows.length; low++) {
            int all = rows[low];
            for (int high = low; high < rows.length; high++) {
                all &= rows[high];
                // Too narrow already, however tall it gets.
                if (Integer.bitCount(all) < SIDE) break;
                int tall = high - low + 1;
                if (tall < SIDE) continue;
                for (int rest = all, at = 0; rest != 0; ) {
                    int skip = Integer.numberOfTrailingZeros(rest);
                    rest >>>= skip;
                    at += skip;
                    int wide = Integer.numberOfTrailingZeros(~rest);
                    if (wide >= SIDE && wide * tall > most) {
                        most = wide * tall;
                        best = new int[] {at, wide, low, tall};
                    }
                    rest >>>= wide;
                    at += wide;
                }
            }
        }
        return best;
    }
}
