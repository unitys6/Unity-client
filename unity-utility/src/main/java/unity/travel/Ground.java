package unity.travel;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import unity.world.chunks.ChunkCapture;

/**
 * Copies of the received chunks around the way, for planning in the background. Copying is spread over ticks and a copy
 * is kept until something in its chunk changes. Client thread only.
 */
final class Ground {
    private static final long SLICE = 1_500_000;
    private final Long2ObjectOpenHashMap<ChunkCapture> copies = new Long2ObjectOpenHashMap<>();
    private final ArrayDeque<Long> waiting = new ArrayDeque<>();
    /** Goes up with every chunk that arrives. */
    private int arrivals;

    /** What a planning job gets. Nobody changes it any more. */
    record Snapshot(Long2ObjectOpenHashMap<ChunkCapture> chunks, int minY, int height) {
        Terrain terrain() {
            return new Copied(this);
        }
    }

    private static final class Copied implements Terrain {
        private final Snapshot from;
        private ChunkCapture last;

        Copied(Snapshot from) {
            this.from = from;
        }

        @Override
        public int cell(int x, int y, int z) {
            int cx = x >> 4, cz = z >> 4;
            ChunkCapture c = last;
            if (c == null || c.x != cx || c.z != cz) {
                c = from.chunks.get(ChunkPos.asLong(cx, cz));
                if (c == null) return Cells.UNKNOWN;
                last = c;
            }
            if (y < from.minY) return Planner.VOID;
            BlockState state = c.at(x & 15, y - from.minY, z & 15);
            return state == null ? Cells.AIR : Cells.of(state);
        }
    }

    /** The world as it is right now, for looking at the next few steps. */
    static Terrain live() {
        Minecraft mc = Minecraft.getInstance();
        int bottom = mc.level.getMinY();
        return new Terrain() {
            private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            private LevelChunk last;

            @Override
            public int cell(int x, int y, int z) {
                int cx = x >> 4, cz = z >> 4;
                if (last == null || last.getPos().x != cx || last.getPos().z != cz) {
                    last = received(cx, cz);
                    if (last == null) return Cells.UNKNOWN;
                }
                return y < bottom ? Planner.VOID : Cells.of(last.getBlockState(at.set(x, y, z)));
            }
        };
    }

    static LevelChunk received(int cx, int cz) {
        return (LevelChunk) Minecraft.getInstance().level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
    }

    /** Lists the chunks to have copies of: around you, and in a strip toward the target. */
    void want(BlockPos from, BlockPos target) {
        waiting.clear();
        int view = Math.min(16, Minecraft.getInstance().options.getEffectiveRenderDistance() + 1);
        int cx = SectionPos.blockToSectionCoord(from.getX()), cz = SectionPos.blockToSectionCoord(from.getZ());
        double tx = (target.getX() - from.getX()) / 16.0, tz = (target.getZ() - from.getZ()) / 16.0, length = Math.max(1e-6, Math.hypot(tx, tz));
        List<int[]> wanted = new ArrayList<>();
        for (int x = -view; x <= view; x++) for (int z = -view; z <= view; z++) {
            double along = (x * tx + z * tz) / length, aside = Math.abs(x * tz - z * tx) / length;
            if (Math.max(Math.abs(x), Math.abs(z)) > 5 && (along < 0 || aside > 5)) continue;
            if (!copies.containsKey(ChunkPos.asLong(cx + x, cz + z))) wanted.add(new int[] {cx + x, cz + z, x * x + z * z});
        }
        wanted.sort(Comparator.comparingInt(c -> c[2]));
        for (int[] c : wanted) waiting.add(ChunkPos.asLong(c[0], c[1]));
    }

    /** Copies for a moment. @return true once everything wanted that was received is there */
    boolean copy() {
        long until = System.nanoTime() + SLICE;
        while (!waiting.isEmpty()) {
            long key = waiting.poll();
            LevelChunk chunk = received(ChunkPos.getX(key), ChunkPos.getZ(key));
            if (chunk != null) copies.put(key, ChunkCapture.take(chunk));
            if (System.nanoTime() > until) return waiting.isEmpty();
        }
        return true;
    }

    Snapshot snapshot() {
        Minecraft mc = Minecraft.getInstance();
        return new Snapshot(copies.clone(), mc.level.getMinY(), mc.level.getHeight());
    }

    void changed(int cx, int cz) {
        copies.remove(ChunkPos.asLong(cx, cz));
    }

    void arrived(int cx, int cz) {
        changed(cx, cz);
        arrivals++;
    }

    int arrivals() {
        return arrivals;
    }

    void clear() {
        copies.clear();
        copies.trim();
        waiting.clear();
    }
}
