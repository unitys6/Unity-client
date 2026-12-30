package unity.world.growth;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import unity.world.chunks.BlockVolume;
import unity.world.chunks.ChunkCapture;
import unity.world.growth.Growth.Mark;

/** Finds what grows in a copied chunk. Runs on a worker. */
public final class GrowthReader {
    /** A kelp forest has a few hundred heads; more would only take time. */
    private static final int LIMIT = 700;
    private static final Direction[] SIDES = Direction.values();

    private GrowthReader() {}

    public static Growth read(ChunkCapture chunk) {
        List<Mark> out = new ArrayList<>();
        for (int s = 0; s < chunk.sections(); s++) {
            if (!chunk.has(s, state -> grows(state.getBlock()))) continue;
            for (int i = 0; i < 4096 && out.size() < LIMIT; i++) {
                int x = i & 15, z = i >> 4 & 15, y = s * 16 + (i >> 8);
                BlockState state = chunk.at(x, y, z);
                if (grows(state.getBlock())) mark(chunk, state, x, y, z, out);
            }
        }
        return out.isEmpty() ? Growth.NONE : new Growth(List.copyOf(out));
    }

    private static boolean grows(Block b) {
        return b == Blocks.BUDDING_AMETHYST || b == Blocks.KELP || b == Blocks.CAVE_VINES || b == Blocks.WEEPING_VINES || b == Blocks.TWISTING_VINES
            || b == Blocks.SUGAR_CANE || b == Blocks.CACTUS || b == Blocks.COCOA || b == Blocks.VINE || b == Blocks.BAMBOO || b == Blocks.BAMBOO_SAPLING
            || b == Blocks.SWEET_BERRY_BUSH || b == Blocks.POINTED_DRIPSTONE || b == Blocks.BEE_NEST;
    }

    private static void mark(ChunkCapture chunk, BlockState state, int x, int y, int z, List<Mark> out) {
        Block b = state.getBlock();
        if (b == Blocks.BUDDING_AMETHYST) amethyst(chunk, x, y, z, out);
        else if (b == Blocks.KELP) vine(chunk, Plant.KELP, state, Blocks.KELP_PLANT, x, y, z, 1, out);
        else if (b == Blocks.TWISTING_VINES) vine(chunk, Plant.TWISTING_VINES, state, Blocks.TWISTING_VINES_PLANT, x, y, z, 1, out);
        else if (b == Blocks.WEEPING_VINES) vine(chunk, Plant.WEEPING_VINES, state, Blocks.WEEPING_VINES_PLANT, x, y, z, -1, out);
        else if (b == Blocks.CAVE_VINES) vine(chunk, Plant.CAVE_VINES, state, Blocks.CAVE_VINES_PLANT, x, y, z, -1, out);
        else if (b == Blocks.COCOA) out.add(new Mark(Plant.COCOA, BlockVolume.index(x, y, z), state.getValue(CocoaBlock.AGE), state.getValue(CocoaBlock.AGE), true));
        else if (b == Blocks.VINE) hanging(chunk, x, y, z, out);
        else if (b == Blocks.BAMBOO || b == Blocks.BAMBOO_SAPLING) bamboo(chunk, state, x, y, z, out);
        else if (b == Blocks.SWEET_BERRY_BUSH) {
            int age = state.getValue(SweetBerryBushBlock.AGE);
            if (age < 3) out.add(new Mark(Plant.BERRIES, BlockVolume.index(x, y, z), age, age, true));
        } else if (b == Blocks.POINTED_DRIPSTONE) dripstone(chunk, state, x, y, z, out);
        else if (b == Blocks.BEE_NEST) {
            // The ones that come with a tree are empty.
            int honey = state.getValue(BeehiveBlock.HONEY_LEVEL);
            if (honey > 0) out.add(new Mark(Plant.HONEY, BlockVolume.index(x, y, z), honey, honey, true));
        }
        else stalk(chunk, b == Blocks.CACTUS ? Plant.CACTUS : Plant.CANE, state, x, y, z, out);
    }

    /** Every side of a budding block that isn't covered can grow a crystal of its own. */
    private static void amethyst(ChunkCapture chunk, int x, int y, int z, List<Mark> out) {
        int cell = BlockVolume.index(x, y, z);
        for (Direction side : SIDES) {
            BlockState next = chunk.at(x + side.getStepX(), y + side.getStepY(), z + side.getStepZ());
            // Outside this chunk nothing is known.
            if (next == null) continue;
            int stage = next.is(Blocks.SMALL_AMETHYST_BUD) ? 1 : next.is(Blocks.MEDIUM_AMETHYST_BUD) ? 2 : next.is(Blocks.LARGE_AMETHYST_BUD) ? 3 : next.is(Blocks.AMETHYST_CLUSTER) ? 4 : 0;
            // A crystal beside it may belong to another budding block.
            if (stage > 0 && next.getValue(AmethystClusterBlock.FACING) != side) continue;
            if (stage == 0 && !BuddingAmethystBlock.canClusterGrowAtState(next)) continue;
            out.add(new Mark(Plant.AMETHYST, cell << 3 | side.ordinal(), stage, stage, true));
        }
    }

    private static void vine(ChunkCapture chunk, Plant plant, BlockState head, Block body, int x, int y, int z, int way, List<Mark> out) {
        BlockState ahead = chunk.at(x, y + way, z);
        int root = y;
        while (chunk.at(x, root - way, z) instanceof BlockState below && below.is(body)) root -= way;
        boolean room = ahead != null && (plant == Plant.KELP ? ahead.is(Blocks.WATER) : ahead.isAir());
        out.add(new Mark(plant, BlockVolume.index(x, root, z), head.getValue(GrowingPlantHeadBlock.AGE), Math.abs(y - root), room));
    }

    /** The lowest of a string of vines: how far up until something beside one holds it. */
    private static void hanging(ChunkCapture chunk, int x, int y, int z, List<Mark> out) {
        BlockState below = chunk.at(x, y - 1, z);
        if (below != null && below.is(Blocks.VINE) || held(chunk, x, y, z)) return;
        int free = 1;
        while (chunk.at(x, y + free, z) instanceof BlockState above && above.is(Blocks.VINE) && !held(chunk, x, y + free, z)) free++;
        // One with nothing above it hung from leaves that are gone.
        out.add(new Mark(Plant.VINES, BlockVolume.index(x, y + free - 1, z), Math.min(120, free), free, below != null && below.isAir()));
    }

    /** Whether there's anything beside or over a vine that could hold it. Outside this chunk there may be. */
    private static boolean held(ChunkCapture chunk, int x, int y, int z) {
        for (Direction side : SIDES) {
            if (side == Direction.DOWN) continue;
            BlockState next = chunk.at(x + side.getStepX(), y + side.getStepY(), z + side.getStepZ());
            if (next == null || !next.isAir() && !next.is(Blocks.VINE) && next.getFluidState().isEmpty()) return true;
        }
        return false;
    }

    /** Only stalks that aren't finished and have room: one that never got going under a tree isn't either. */
    private static void bamboo(ChunkCapture chunk, BlockState state, int x, int y, int z, List<Mark> out) {
        if (state.is(Blocks.BAMBOO) && state.getValue(BambooStalkBlock.STAGE) != 0) return;
        BlockState above = chunk.at(x, y + 1, z);
        if (above == null || !above.isAir()) return;
        int root = y;
        while (chunk.at(x, root - 1, z) instanceof BlockState below && (below.is(Blocks.BAMBOO) || below.is(Blocks.BAMBOO_SAPLING))) root--;
        out.add(new Mark(Plant.BAMBOO, BlockVolume.index(x, root, z), 0, y - root, true));
    }

    /** The top of a stalactite, when there's a block over it with a spring of water on that: only then does it grow. */
    private static void dripstone(ChunkCapture chunk, BlockState state, int x, int y, int z, List<Mark> out) {
        if (state.getValue(PointedDripstoneBlock.TIP_DIRECTION) != Direction.DOWN) return;
        BlockState rock = chunk.at(x, y + 1, z), water = chunk.at(x, y + 2, z);
        if (rock == null || !rock.is(Blocks.DRIPSTONE_BLOCK) || water == null || !water.is(Blocks.WATER) || !water.getFluidState().isSource()) return;
        int tip = y;
        while (chunk.at(x, tip - 1, z) instanceof BlockState below && below.is(Blocks.POINTED_DRIPSTONE) && below.getValue(PointedDripstoneBlock.TIP_DIRECTION) == Direction.DOWN) tip--;
        BlockState under = chunk.at(x, tip - 1, z);
        out.add(new Mark(Plant.DRIPSTONE, BlockVolume.index(x, y, z), -1, y - tip + 1, under != null && under.isAir()));
    }

    /** Sugar cane and cactus: only the top block counts. */
    private static void stalk(ChunkCapture chunk, Plant plant, BlockState state, int x, int y, int z, List<Mark> out) {
        BlockState above = chunk.at(x, y + 1, z);
        if (above != null && above.is(state.getBlock())) return;
        int tall = 1;
        while (tall < 4 && chunk.at(x, y - tall, z) instanceof BlockState below && below.is(state.getBlock())) tall++;
        int age = plant == Plant.CACTUS ? state.getValue(CactusBlock.AGE) : state.getValue(SugarCaneBlock.AGE);
        // Cane three high has stopped, with an age that says nothing. Its height still counts between visits.
        boolean done = plant == Plant.CANE && tall >= 3;
        out.add(new Mark(plant, BlockVolume.index(x, y - tall + 1, z), done ? -1 : age, done ? 32 : (tall - 1) * 16 + age, above == null || above.isAir()));
    }
}
