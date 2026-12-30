package unity.utils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import unity.world.analysis.BlockTraits;
import unity.world.analysis.ChunkReport;

/**
 * Tells blocks that are there from those a server mixes into the rock to hide its ores. Many such servers put chests and
 * ender chests in as well. A chest that's there comes with its data, and anything else is only sent as it is where it
 * touches open space.
 */
public final class Real {
    /** Made-up air comes in crumbs of a few blocks. */
    private static final int CAVE = 120;

    private Real() {}

    public static boolean block(LevelChunk chunk, ChunkReport report, BlockPos p, BlockState state) {
        if (!report.obfuscated || !report.masked.fakes(p.getY())) return true;
        if (state.hasBlockEntity()) return chunk.getBlockEntities().containsKey(p);
        return exposed(chunk.getLevel(), report, p);
    }

    /** Whether a block touches open space that's really there. Such a block is sent as it is. */
    public static boolean exposed(Level level, ChunkReport report, BlockPos p) {
        if (!report.masked.air()) return open(level, p);
        // With made-up air in the rock everything seems to. Water, lava and torches are never made up, and neither is a cave.
        for (Direction d : Direction.values()) {
            BlockPos beside = p.relative(d);
            BlockState state = state(level, beside);
            if (state == null || state.hasBlockEntity()) continue;
            if (state.isAir() ? cave(level, beside) : !state.canOcclude() && BlockTraits.of(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString()).space() != BlockTraits.Space.SOLID) return true;
        }
        return false;
    }

    /** Whether so much air hangs together that nobody made it up. */
    private static boolean cave(Level level, BlockPos start) {
        List<BlockPos> line = new ArrayList<>(List.of(start));
        Set<BlockPos> seen = new HashSet<>(line);
        for (int i = 0; i < line.size(); i++) {
            for (Direction d : Direction.values()) {
                BlockPos next = line.get(i).relative(d);
                BlockState state = state(level, next);
                if (state == null || !state.isAir() || !seen.add(next)) continue;
                line.add(next);
                if (line.size() >= CAVE) return true;
            }
        }
        return false;
    }

    private static BlockState state(Level level, BlockPos p) {
        return level.getChunkSource().getChunk(p.getX() >> 4, p.getZ() >> 4, ChunkStatus.FULL, false) instanceof LevelChunk there ? there.getBlockState(p) : null;
    }

    /** Whether a block touches open space. A made-up chest beside it doesn't count. */
    public static boolean open(Level level, BlockPos p) {
        for (Direction d : Direction.values()) {
            BlockPos beside = p.relative(d);
            if (!(level.getChunkSource().getChunk(beside.getX() >> 4, beside.getZ() >> 4, ChunkStatus.FULL, false) instanceof LevelChunk there)) continue;
            BlockState state = there.getBlockState(beside);
            if (!state.canOcclude() && !(state.hasBlockEntity() && !there.getBlockEntities().containsKey(beside))) return true;
        }
        return false;
    }
}
