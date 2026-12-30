package unity.world.seed;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** The outside of a heap of blocks as a few flat rectangles, so a tunnel is drawn as a tunnel and not as a box around it. */
public final class Shell {
    /** In blocks from the chunk's corner and the bottom of the world. Flat along one axis. */
    public record Face(int x0, int y0, int z0, int x1, int y1, int z1) {}

    private Shell() {}

    /** @param cells counted like {@code BlockVolume.index} @param most how many at the most */
    public static List<Face> of(int[] cells, int most) {
        BitSet in = new BitSet();
        for (int c : cells) in.set(c);
        List<Face> out = new ArrayList<>();
        // Along x, z and y: how far the next cell is, how far the next one in the face's own two directions, and how many there are at most.
        for (int axis = 0; axis < 3; axis++) {
            int step = axis == 0 ? 1 : axis == 1 ? 16 : 256, a = axis == 0 ? 16 : 1, b = axis == 2 ? 16 : 256;
            for (int side = -1; side <= 1; side += 2) {
                BitSet bare = new BitSet();
                for (int c : cells) {
                    int at = axis == 0 ? c & 15 : axis == 1 ? c >> 4 & 15 : c >> 8;
                    boolean edge = side < 0 ? at == 0 : axis < 2 && at == 15;
                    if (edge || !in.get(c + side * step)) bare.set(c);
                }
                for (int c = bare.nextSetBit(0); c >= 0; c = bare.nextSetBit(c + 1)) {
                    int wide = 1, tall = 1, room = 16 - (a == 1 ? c & 15 : c >> 4 & 15), high = b == 16 ? 16 - (c >> 4 & 15) : Integer.MAX_VALUE;
                    while (wide < room && bare.get(c + wide * a)) wide++;
                    while (tall < high && row(bare, c + tall * b, a, wide)) tall++;
                    for (int t = 0; t < tall; t++) for (int w = 0; w < wide; w++) bare.clear(c + t * b + w * a);
                    int x = c & 15, z = c >> 4 & 15, y = c >> 8, on = side > 0 ? 1 : 0;
                    out.add(switch (axis) {
                        case 0 -> new Face(x + on, y, z, x + on, y + tall, z + wide);
                        case 1 -> new Face(x, y, z + on, x + wide, y + tall, z + on);
                        default -> new Face(x, y + on, z, x + wide, y + on, z + tall);
                    });
                    if (out.size() >= most) return out;
                }
            }
        }
        return out;
    }

    private static boolean row(BitSet bare, int from, int step, int n) {
        for (int i = 0; i < n; i++) if (!bare.get(from + i * step)) return false;
        return true;
    }
}
