package unity.builder;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * One kind of block in a design, and what it takes to place it.
 *
 * @param want the block in the end
 * @param item what to hold for it
 * @param amount how many of them go into one block
 */
public record Piece(BlockState want, Kind kind, Item item, int amount) {
    public enum Kind {
        AIR,
        /** Nobody can place it: water, fire, a portal. */
        NEVER,
        /** The other half of a door or a bed. */
        ITSELF,
        SOLID,
        /** Goes on something else and is in nobody's way: torches, carpets, redstone. */
        DECOR,
        /** Closes a way through, so it comes last. */
        DOOR
    }

    /** Less than this much of a block is something that hangs or stands on others. */
    private static final double SMALL = 0.2;

    /** Whether it's one of the blocks that somebody has to place. */
    public boolean placed() {
        return kind == Kind.SOLID || kind == Kind.DECOR || kind == Kind.DOOR;
    }

    public static Piece of(BlockState state) {
        if (state.isAir()) return new Piece(state, Kind.AIR, Items.AIR, 0);
        // These are made from dirt with a tool afterwards.
        BlockState want = state.is(Blocks.FARMLAND) || state.is(Blocks.DIRT_PATH) ? Blocks.DIRT.defaultBlockState() : state;
        Block block = want.getBlock();
        if (want.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && want.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER
            || block instanceof BedBlock && want.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD) return new Piece(want, Kind.ITSELF, Items.AIR, 0);
        Item item = block.asItem();
        if (!(item instanceof BlockItem)) return new Piece(want, Kind.NEVER, Items.AIR, 0);
        Kind kind = block instanceof DoorBlock || block instanceof FenceGateBlock || block instanceof TrapDoorBlock ? Kind.DOOR : small(want) ? Kind.DECOR : Kind.SOLID;
        return new Piece(want, kind, item, Match.amount(want));
    }

    private static boolean small(BlockState s) {
        if (s.getBlock() instanceof CrossCollisionBlock || s.getBlock() instanceof WallBlock) return false;
        VoxelShape shape;
        try {
            shape = s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        } catch (RuntimeException e) {
            // Some blocks of other mods want a world for that.
            return false;
        }
        double volume = 0;
        for (AABB b : shape.toAabbs()) volume += b.getXsize() * b.getYsize() * b.getZsize();
        return volume < SMALL;
    }
}
