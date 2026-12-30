package unity.travel;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/** What a block means to somebody walking: where its solid part begins and ends, in sixteenths, and what else it does. */
final class Cells {
    static final int WATER = 1 << 10, LAVA = 1 << 11, DANGER = 1 << 12, CLIMB = 1 << 13, STAIR = 1 << 14, STAND = 1 << 15, UNKNOWN = 1 << 16;
    static final int AIR = 0, FULL = solid(0, 16) | STAND;
    /** By state id, one more than the code; 0 where it hasn't been worked out. Every thread comes to the same answer. */
    private static int[] known = new int[0];

    private Cells() {}

    static int solid(int low, int top) {
        return low | top << 5;
    }

    static int low(int cell) {
        return cell & 31;
    }

    static int top(int cell) {
        return cell >> 5 & 31;
    }

    static int of(BlockState state) {
        if (state.isAir()) return AIR;
        int id = Block.getId(state);
        int[] table = known;
        if (id < table.length && table[id] != 0) return table[id] - 1;
        int cell = read(state);
        synchronized (Cells.class) {
            if (id >= known.length) known = java.util.Arrays.copyOf(known, Math.max(id + 1, 32768));
            known[id] = cell + 1;
        }
        return cell;
    }

    private static int read(BlockState s) {
        Block b = s.getBlock();
        int cell = 0;
        Fluid fluid = s.getFluidState().getType();
        if (Fluids.WATER.isSame(fluid)) cell |= WATER;
        if (Fluids.LAVA.isSame(fluid)) cell |= LAVA;
        if (b instanceof BaseFireBlock || b instanceof CactusBlock || b instanceof MagmaBlock || b instanceof SweetBerryBushBlock || b instanceof PowderSnowBlock || b instanceof WebBlock || b instanceof WitherRoseBlock
            || b instanceof CampfireBlock || b instanceof PointedDripstoneBlock || b instanceof BubbleColumnBlock || b instanceof LavaCauldronBlock
            // Not a way to anywhere on this side of it.
            || b instanceof NetherPortalBlock || b instanceof EndPortalBlock || b instanceof EndGatewayBlock) cell |= DANGER;
        if (b instanceof LadderBlock || s.is(BlockTags.CLIMBABLE) && !(b instanceof ScaffoldingBlock)) return cell | CLIMB;
        // An open door stands along the way through it.
        if (b instanceof DoorBlock && s.getValue(DoorBlock.OPEN)) return cell;
        VoxelShape shape = s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        if (shape.isEmpty()) return cell;
        AABB box = shape.bounds();
        cell |= solid(Math.max(0, (int) Math.floor(box.minY * 16)), Math.min(31, (int) Math.ceil(box.maxY * 16)));
        if (box.getXsize() > 0.85 && box.getZsize() > 0.85 && !(b instanceof CrossCollisionBlock) && !(b instanceof WallBlock)) cell |= STAND;
        if (b instanceof StairBlock && s.getValue(StairBlock.HALF) == net.minecraft.world.level.block.state.properties.Half.BOTTOM) cell |= STAIR;
        return cell;
    }
}
