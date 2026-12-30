package unity.craft;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;
import unity.craft.Shell.Shape;

class ShellTest {
    private static final BlockPos AT = new BlockPos(100, 20, -50);

    @Test
    void sidesAndBox() {
        assertEquals(6, Shell.around(AT, Shape.SIDES, 4, 1, 1, Direction.EAST).size());
        List<BlockPos> box = Shell.around(AT, Shape.BOX, 4, 1, 1, Direction.EAST);
        assertEquals(26, new HashSet<>(box).size());
        assertFalse(box.contains(AT));
    }

    @Test
    void aRoomIsClosedButForTheWayIn() {
        List<BlockPos> closed = Shell.around(AT, Shape.ROOM, 4, 1, 1, null), open = Shell.around(AT, Shape.ROOM, 4, 1, 1, Direction.EAST);
        assertEquals(11 * 11 * 2 + 40 * 3, new HashSet<>(closed).size());
        assertEquals(closed.size() - 2, open.size());
        // On the floor, in the middle of that side.
        assertFalse(open.contains(AT.offset(5, -1, 0)) || open.contains(AT.offset(5, 0, 0)));
        assertTrue(open.contains(AT.offset(5, 1, 0)) && open.contains(AT.offset(-5, -1, 0)));
        assertTrue(closed.stream().noneMatch(p -> Math.abs(p.getX() - 100) <= 4 && Math.abs(p.getZ() + 50) <= 4 && Math.abs(p.getY() - 20) <= 1));
    }
}
