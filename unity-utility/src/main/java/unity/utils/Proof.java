package unity.utils;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import unity.UnityClient;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Evidence;

/**
 * How sure it is that somebody has a base at a place, going by blocks the server really sent. What's only listed or only
 * looks odd never makes it certain.
 *
 * @param part 0 to 1, where 1 is certain
 * @param real how many blocks somebody must have placed have been seen there
 * @param what them in words, or ""
 */
public record Proof(double part, int real, String what) {
    /** Blocks that settle it by themselves, and how far around the place they count. */
    private static final int ENOUGH = 6, NEAR = 24;
    /** What people keep in a base. Only asked about places no structure accounts for. */
    private static final Set<String> KEPT = Set.of("chest", "trapped_chest", "ender_chest", "barrel", "shulker_box", "furnace", "blast_furnace", "smoker", "hopper", "dropper", "dispenser", "brewing_stand", "enchanting_table", "beacon",
        "crafting_table", "anvil", "smithing_table", "crafter", "respawn_anchor", "lodestone", "conduit", "lectern", "jukebox");

    public static Proof at(int x, int y, int z) {
        Map<String, Integer> kinds = new HashMap<>();
        Set<BlockPos> seen = new HashSet<>();
        double doubt = 1;
        var level = Minecraft.getInstance().level;
        for (int cx = (x >> 4) - 2; cx <= (x >> 4) + 2; cx++) for (int cz = (z >> 4) - 2; cz <= (z >> 4) + 2; cz++) {
            ChunkReport r = UnityClient.get().world.report(cx, cz);
            if (r != null) for (ChunkReport.Spot s : r.spots) if (near(s.x(), s.y(), s.z(), x, y, z) && seen.add(new BlockPos(s.x(), s.y(), s.z()))) kinds.merge(s.block().replace('_', ' '), 1, Integer::sum);
            if (r != null && Math.abs(cx - (x >> 4)) <= 1 && Math.abs(cz - (z >> 4)) <= 1) for (Evidence e : r.evidence) if (e.weight() > 0 && e.kind() != Evidence.Kind.ACTIVITY && e.kind() != Evidence.Kind.HISTORY && e.kind() != Evidence.Kind.TERRAIN) doubt *= 1 - 0.5 * e.weight() * e.confidence();
            if (level == null || !level.getChunkSource().hasChunk(cx, cz)) continue;
            LevelChunk chunk = level.getChunk(cx, cz);
            for (Map.Entry<BlockPos, BlockEntity> e : chunk.getBlockEntities().entrySet()) {
                BlockPos p = e.getKey();
                if (!near(p.getX(), p.getY(), p.getZ(), x, y, z)) continue;
                // Listed only: the block that belongs to it isn't there.
                BlockState there = chunk.getBlockState(p);
                String name = name(there.getBlock());
                if (!there.hasBlockEntity()) doubt *= 0.85;
                else if (KEPT.contains(name) && seen.add(p.immutable())) kinds.merge(name.replace('_', ' '), 1, Integer::sum);
            }
        }
        int real = seen.size();
        double part = real >= ENOUGH || real >= 4 && kinds.size() >= 3 ? 1 : Math.min(0.95, 1 - doubt * Math.pow(0.6, real));
        return new Proof(part, real, kinds.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(5).map(e -> e.getValue() + " " + e.getKey()).collect(Collectors.joining(", ")));
    }

    private static String name(Block block) {
        String id = BuiltInRegistries.BLOCK.getKey(block).getPath();
        return id.endsWith("shulker_box") ? "shulker_box" : id.endsWith("anvil") ? "anvil" : id;
    }

    private static boolean near(int x, int y, int z, int ox, int oy, int oz) {
        return Math.abs(x - ox) <= NEAR && Math.abs(z - oz) <= NEAR && Math.abs(y - oy) <= NEAR;
    }

    public boolean certain() {
        return part >= 1;
    }

    public int percent() {
        return (int) Math.floor(part * 100);
    }
}
