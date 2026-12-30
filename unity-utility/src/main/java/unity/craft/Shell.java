package unity.craft;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Where the blocks of a shell around something go. */
public final class Shell {
    public enum Shape {
        /** The six blocks that touch it. */
        SIDES,
        /** All around it, corners as well. */
        BOX,
        /** A room with space around it, as mobs need to come out of a spawner. */
        ROOM
    }

    private Shell() {}

    /**
     * @param wide  blocks of space to each side, only for a room
     * @param above blocks of space over it
     * @param below blocks of space under it
     * @param door  the side to leave a gap in, two blocks high, or null for none
     */
    public static List<BlockPos> around(BlockPos middle, Shape shape, int wide, int above, int below, Direction door) {
        List<BlockPos> out = new ArrayList<>();
        if (shape == Shape.SIDES) {
            for (Direction d : Direction.values()) out.add(middle.relative(d));
            return out;
        }
        int r = shape == Shape.BOX ? 1 : wide + 1, up = shape == Shape.BOX ? 1 : above + 1, down = shape == Shape.BOX ? 1 : below + 1;
        BlockPos gap = door == null || shape == Shape.BOX ? null : middle.relative(door, r).below(down - 1);
        for (int y = -down; y <= up; y++) for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            if (Math.abs(x) != r && Math.abs(z) != r && y != -down && y != up) continue;
            BlockPos p = middle.offset(x, y, z);
            if (p.equals(gap) || gap != null && p.equals(gap.above())) continue;
            out.add(p);
        }
        return out;
    }
}
