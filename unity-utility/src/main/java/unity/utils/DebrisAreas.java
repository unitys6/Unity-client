package unity.utils;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;

/**
 * Where ancient debris must be when the server doesn't say which block it is. It sends every sixteen blocks of a chunk
 * with a list of the kinds of blocks in it. A server that swaps debris for netherrack often leaves it in that list. So
 * it's somewhere in there, in rock that nothing open touches: anything else would have been sent as it is.
 */
public final class DebrisAreas {
    /** Above this layer only a seventh of all sections has any. Where most of them list it, the server lists it everywhere. */
    private static final int THIN = 32, ENOUGH = 60;

    /** @param box all the cells it may be in */
    public record Area(SectionPos section, AABB box) {}

    private final Map<Long, Area> areas = new HashMap<>();
    /** Sections in which a piece was seen since. */
    private final Set<Long> solved = new HashSet<>();
    private int looked, listed;

    public void clear() {
        areas.clear();
        solved.clear();
        looked = listed = 0;
    }

    /** Whether the lists say anything here. */
    public boolean telling() {
        return looked < ENOUGH || listed * 2 < looked;
    }

    /** A piece was seen there, so that's what the list was about. */
    public void solve(BlockPos piece) {
        long key = SectionPos.asLong(piece);
        solved.add(key);
        areas.remove(key);
    }

    public void forget(int chunkX, int chunkZ) {
        areas.keySet().removeIf(k -> SectionPos.x(k) == chunkX && SectionPos.z(k) == chunkZ);
    }

    /** @param pieces how many are in it for all to see */
    public void look(LevelChunk chunk, int index, int pieces) {
        LevelChunkSection section = chunk.getSection(index);
        SectionPos at = SectionPos.of(chunk.getPos(), chunk.getSectionYFromSectionIndex(index));
        long key = at.asLong();
        boolean lists = !section.hasOnlyAir() && section.maybeHas(b -> b.is(Blocks.ANCIENT_DEBRIS));
        if (at.minBlockY() >= THIN && at.minBlockY() < 112) {
            looked++;
            if (lists && pieces == 0) listed++;
        }
        AABB box = lists && pieces == 0 && !solved.contains(key) ? around(chunk, section, at) : null;
        if (box == null) areas.remove(key);
        else areas.put(key, new Area(at, box));
    }

    /** All the rock in a section that nothing open touches, or null when there is none. */
    private static AABB around(LevelChunk chunk, LevelChunkSection section, SectionPos at) {
        int x0 = 16, y0 = 16, z0 = 16, x1 = -1, y1 = -1, z1 = -1;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 4096; i++) {
            int x = i & 15, y = i >> 8, z = i >> 4 & 15;
            // Nothing outside of what's known already can be ruled in or out by a cell inside of it.
            if (x >= x0 && x <= x1 && y >= y0 && y <= y1 && z >= z0 && z <= z1 || !section.getBlockState(x, y, z).is(Blocks.NETHERRACK)) continue;
            boolean closed = true;
            for (Direction d : Direction.values()) {
                if (!closed) break;
                p.set(at.minBlockX() + x + d.getStepX(), at.minBlockY() + y + d.getStepY(), at.minBlockZ() + z + d.getStepZ());
                BlockState beside = chunk.getLevel().getChunkSource().hasChunk(p.getX() >> 4, p.getZ() >> 4) ? chunk.getLevel().getBlockState(p) : null;
                closed = beside == null || beside.canOcclude();
            }
            if (!closed) continue;
            x0 = Math.min(x0, x);
            y0 = Math.min(y0, y);
            z0 = Math.min(z0, z);
            x1 = Math.max(x1, x);
            y1 = Math.max(y1, y);
            z1 = Math.max(z1, z);
        }
        return x1 < 0 ? null : new AABB(at.minBlockX() + x0, at.minBlockY() + y0, at.minBlockZ() + z0, at.minBlockX() + x1 + 1, at.minBlockY() + y1 + 1, at.minBlockZ() + z1 + 1);
    }

    public List<Area> all() {
        return telling() ? List.copyOf(areas.values()) : List.of();
    }
}
