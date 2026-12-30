package unity.builder;

import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

/** Small designs that are always there, to begin with. */
public final class Starters {
    private static final String BY = "Unity";
    private static List<Design> all;

    private Starters() {}

    public static synchronized List<Design> all() {
        if (all == null) all = List.of(hut(), bunker(), storage(), tower());
        return all;
    }

    private static BlockState of(Block b) {
        return b.defaultBlockState();
    }

    private static BlockState facing(Block b, Direction to) {
        return b.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, to);
    }

    private static void door(Design.Maker m, int x, int y, int z, Block door, Direction to) {
        BlockState low = of(door).setValue(DoorBlock.FACING, to);
        m.set(x, y, z, low);
        m.set(x, y + 1, z, low.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    private static void walls(Design.Maker m, int x0, int y0, int z0, int x1, int y1, int z1, BlockState s) {
        m.fill(x0, y0, z0, x1, y1, z0, s);
        m.fill(x0, y0, z1, x1, y1, z1, s);
        m.fill(x0, y0, z0, x0, y1, z1, s);
        m.fill(x1, y0, z0, x1, y1, z1, s);
    }

    /** Wood and cobblestone with a pitched roof: what the first night needs. */
    static Design hut() {
        Design.Maker m = new Design.Maker(9, 9, 7);
        BlockState planks = of(Blocks.OAK_PLANKS), log = of(Blocks.OAK_LOG);
        m.fill(1, 0, 0, 7, 0, 6, of(Blocks.COBBLESTONE));
        walls(m, 1, 1, 0, 7, 3, 6, planks);
        for (int x : new int[] {1, 7}) for (int z : new int[] {0, 6}) m.fill(x, 1, z, x, 3, z, log);
        for (int x : new int[] {2, 6}) m.set(x, 2, 0, of(Blocks.GLASS_PANE));
        for (int x : new int[] {3, 4, 5}) m.set(x, 2, 6, of(Blocks.GLASS_PANE));
        for (int x : new int[] {1, 7}) m.set(x, 2, 3, of(Blocks.GLASS_PANE));
        // The roof goes up from both sides, and the gables fill what's under it.
        for (int i = 0; i < 4; i++) for (int z = 0; z < 7; z++) {
            m.set(i, 3 + i, z, of(Blocks.OAK_STAIRS).setValue(StairBlock.FACING, Direction.EAST));
            m.set(8 - i, 3 + i, z, of(Blocks.OAK_STAIRS).setValue(StairBlock.FACING, Direction.WEST));
            if (z == 0 || z == 6) for (int x = i + 1; x < 8 - i; x++) if (3 + i > 3) m.set(x, 3 + i, z, planks);
        }
        for (int z = 0; z < 7; z++) m.set(4, 7, z, of(Blocks.OAK_SLAB));
        door(m, 4, 1, 0, Blocks.OAK_DOOR, Direction.SOUTH);
        m.set(2, 1, 5, of(Blocks.WHITE_BED).setValue(BedBlock.FACING, Direction.EAST));
        m.set(3, 1, 5, of(Blocks.WHITE_BED).setValue(BedBlock.FACING, Direction.EAST).setValue(BedBlock.PART, BedPart.HEAD));
        m.set(6, 1, 5, facing(Blocks.CHEST, Direction.NORTH));
        m.set(6, 1, 1, facing(Blocks.FURNACE, Direction.WEST));
        m.set(6, 1, 2, of(Blocks.CRAFTING_TABLE));
        m.set(2, 3, 1, facing(Blocks.WALL_TORCH, Direction.SOUTH).setValue(WallTorchBlock.FACING, Direction.SOUTH));
        m.set(6, 3, 5, facing(Blocks.WALL_TORCH, Direction.NORTH).setValue(WallTorchBlock.FACING, Direction.NORTH));
        return m.make("Starter hut", BY);
    }

    /** A closed box of deepslate with a hatch in the roof. */
    static Design bunker() {
        Design.Maker m = new Design.Maker(9, 6, 9);
        BlockState brick = of(Blocks.DEEPSLATE_BRICKS), floor = of(Blocks.POLISHED_DEEPSLATE);
        m.fill(0, 0, 0, 8, 0, 8, floor);
        walls(m, 0, 1, 0, 8, 4, 8, brick);
        m.fill(0, 5, 0, 8, 5, 8, brick);
        for (int i : new int[] {0, 8}) for (int j : new int[] {0, 8}) m.fill(i, 1, j, i, 4, j, of(Blocks.POLISHED_BLACKSTONE));
        for (int y = 1; y < 6; y++) m.set(1, y, 4, of(Blocks.LADDER).setValue(LadderBlock.FACING, Direction.EAST));
        m.set(1, 5, 4, of(Blocks.SPRUCE_TRAPDOOR).setValue(TrapDoorBlock.FACING, Direction.EAST).setValue(TrapDoorBlock.HALF, Half.TOP));
        for (int z : new int[] {1, 2}) m.set(7, 1, z, facing(Blocks.CHEST, Direction.WEST));
        m.set(7, 1, 4, facing(Blocks.FURNACE, Direction.WEST));
        m.set(7, 1, 5, facing(Blocks.BLAST_FURNACE, Direction.WEST));
        m.set(7, 1, 7, of(Blocks.CRAFTING_TABLE));
        m.set(4, 4, 4, of(Blocks.LANTERN).setValue(BlockStateProperties.HANGING, true));
        for (int i : new int[] {2, 6}) {
            m.set(i, 3, 1, of(Blocks.WALL_TORCH).setValue(WallTorchBlock.FACING, Direction.SOUTH));
            m.set(i, 3, 7, of(Blocks.WALL_TORCH).setValue(WallTorchBlock.FACING, Direction.NORTH));
        }
        m.set(2, 1, 7, of(Blocks.RED_BED).setValue(BedBlock.FACING, Direction.EAST));
        m.set(3, 1, 7, of(Blocks.RED_BED).setValue(BedBlock.FACING, Direction.EAST).setValue(BedBlock.PART, BedPart.HEAD));
        return m.make("Bunker", BY);
    }

    /** Barrels along both sides of a corridor. */
    static Design storage() {
        Design.Maker m = new Design.Maker(7, 6, 11);
        BlockState planks = of(Blocks.SPRUCE_PLANKS);
        m.fill(0, 0, 0, 6, 0, 10, planks);
        walls(m, 0, 1, 0, 6, 4, 10, of(Blocks.STONE_BRICKS));
        m.fill(0, 5, 0, 6, 5, 10, of(Blocks.SPRUCE_SLAB).setValue(SlabBlock.TYPE, SlabType.BOTTOM));
        for (int z = 1; z < 10; z++) {
            boolean post = z % 4 == 1;
            for (int y = 1; y < 4; y++) {
                m.set(1, y, z, post ? of(Blocks.SPRUCE_LOG) : of(Blocks.BARREL).setValue(BarrelBlock.FACING, Direction.EAST));
                m.set(5, y, z, post ? of(Blocks.SPRUCE_LOG) : of(Blocks.BARREL).setValue(BarrelBlock.FACING, Direction.WEST));
            }
            if (post) {
                m.set(2, 3, z, of(Blocks.WALL_TORCH).setValue(WallTorchBlock.FACING, Direction.EAST));
                m.set(4, 3, z, of(Blocks.WALL_TORCH).setValue(WallTorchBlock.FACING, Direction.WEST));
            }
        }
        m.fill(3, 1, 1, 3, 1, 9, of(Blocks.GRAY_CARPET));
        door(m, 3, 1, 0, Blocks.SPRUCE_DOOR, Direction.SOUTH);
        return m.make("Storage room", BY);
    }

    /** Fourteen blocks high, with a ladder inside. */
    static Design tower() {
        Design.Maker m = new Design.Maker(7, 15, 7);
        BlockState stone = of(Blocks.STONE_BRICKS);
        m.fill(1, 0, 1, 5, 0, 5, of(Blocks.COBBLESTONE));
        walls(m, 1, 1, 1, 5, 11, 5, stone);
        for (int y : new int[] {4, 8}) for (int[] p : new int[][] {{3, 1}, {1, 3}, {5, 3}}) m.set(p[0], y, p[1], Blocks.AIR.defaultBlockState());
        m.fill(0, 12, 0, 6, 12, 6, of(Blocks.OAK_PLANKS));
        walls(m, 0, 13, 0, 6, 13, 6, of(Blocks.STONE_BRICK_WALL));
        for (int i : new int[] {0, 6}) for (int j : new int[] {0, 6}) m.set(i, 14, j, of(Blocks.TORCH));
        for (int y = 1; y < 13; y++) m.set(3, y, 4, of(Blocks.LADDER).setValue(LadderBlock.FACING, Direction.NORTH));
        door(m, 3, 1, 1, Blocks.OAK_DOOR, Direction.SOUTH);
        return m.make("Watchtower", BY);
    }
}
