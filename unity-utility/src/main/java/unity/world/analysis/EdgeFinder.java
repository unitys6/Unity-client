package unity.world.analysis;

import java.util.ArrayList;
import java.util.List;

/**
 * Finds where flat ceilings meet straight walls in one chunk, for grounds of which only the shape was sent. Floors are
 * full of things there, all of them rock as well. Ceilings are mostly bare, and caves have none that are flat and
 * square.
 */
final class EdgeFinder {
    /** Shorter than this, a piece that ends within the chunk isn't worth keeping. */
    static final int SHORT = 3;
    private static final int ALL = 0xFFFF;

    private EdgeFinder() {}

    /** What the next chunk has to say about a piece at its border is left open here. */
    static List<Edge> find(int cx, int cz, int minY, Rows rows) {
        List<Edge> out = new ArrayList<>();
        for (int along = 0; along < 2; along++) {
            int[] open = rows.open()[along], solid = rows.solid()[along];
            int across = (along == 1 ? cz : cx) * 16, run = (along == 1 ? cx : cz) * 16;
            for (int y = 1; y < rows.layers() - 1; y++) {
                for (int plane = 0; plane < 16; plane++) {
                    int roofed = open[y << 4 | plane] & solid[y + 1 << 4 | plane];
                    if (roofed == 0) continue;
                    for (int side = -1; side <= 1; side += 2) {
                        int wall = plane + side, inner = plane - side;
                        boolean walled = wall >= 0 && wall < 16, inside = inner >= 0 && inner < 16;
                        int top = roofed & (walled ? solid[y << 4 | wall] : ALL);
                        if (top == 0) continue;
                        int deep = open[y - 1 << 4 | plane] & (walled ? solid[y - 1 << 4 | wall] : ALL) & (inside ? open[y << 4 | inner] & solid[y + 1 << 4 | inner] : ALL);
                        int closed = solid[y << 4 | plane] & (inside ? solid[y << 4 | inner] : ALL);
                        for (int at = 0; at < 16; at++) {
                            if ((top >>> at & 1) == 0) continue;
                            int from = at;
                            while (at < 15 && (top >>> at + 1 & 1) != 0) at++;
                            boolean low = from == 0, high = at == 15;
                            if (!low && (closed >>> from - 1 & 1) == 0 || !high && (closed >>> at + 1 & 1) == 0) continue;
                            int length = at - from + 1, good = Integer.bitCount(deep >>> from & (1 << length) - 1);
                            if (length < SHORT ? !low && !high : good * 2 < length) continue;
                            out.add(new Edge(along == 1, side, minY + y, across + plane, run + from, run + at));
                        }
                    }
                }
            }
        }
        return List.copyOf(out);
    }
}
