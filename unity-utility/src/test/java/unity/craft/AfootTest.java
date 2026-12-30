package unity.craft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import net.minecraft.core.BlockPos;

class AfootTest {
    private final Set<BlockPos> blocks = new HashSet<>();

    private void fill(int x0, int y0, int z0, int x1, int y1, int z1, boolean put) {
        for (BlockPos p : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) {
            if (put) blocks.add(p.immutable());
            else blocks.remove(p);
        }
    }

    private List<BlockPos> from(int x, int y, int z) {
        return Afoot.from(new BlockPos(x, y, z), p -> Math.abs(p.getX()) <= 10 && Math.abs(p.getZ()) <= 10 && p.getY() >= -6 && p.getY() <= 8, p -> !blocks.contains(p), blocks::contains, 4000);
    }

    /** A room with a door: outside is reached through the door, and nobody gets onto its roof. */
    @Test
    void leavesTheRoomThroughTheDoor() {
        fill(-10, -1, -10, 10, -1, 10, true);
        fill(-4, 0, -4, 4, 3, 4, true);
        fill(-3, 0, -3, 3, 2, 3, false);
        assertEquals(49, from(0, 0, 0).size());
        fill(0, 0, 4, 0, 1, 4, false);
        List<BlockPos> all = from(0, 0, 0);
        assertEquals(21 * 21 - 32 + 1 + 0, all.size());
        assertTrue(all.contains(new BlockPos(0, 0, -8)));
        assertTrue(all.stream().allMatch(p -> p.getY() == 0));
        assertTrue(all.indexOf(new BlockPos(0, 0, 5)) < all.indexOf(new BlockPos(0, 0, -5)));
    }

    @Test
    void goesUpStepsAndDownDropsThatDontHurt() {
        fill(-10, -1, -10, 10, -1, 10, true);
        fill(2, 0, -10, 2, 0, 10, true);
        fill(3, 0, -10, 10, 1, 10, true);
        assertTrue(from(0, 0, 0).contains(new BlockPos(5, 2, 0)));
        // Two at once is a wall.
        fill(2, 0, -10, 2, 0, 10, false);
        assertFalse(from(0, 0, 0).contains(new BlockPos(5, 2, 0)));
        assertTrue(from(5, 2, 0).contains(new BlockPos(0, 0, 0)));
        // Four down is too far.
        fill(-10, -3, -10, 2, -1, 10, false);
        fill(-10, -4, -10, 2, -4, 10, true);
        assertFalse(from(5, 2, 0).contains(new BlockPos(0, -3, 0)));
    }
}
