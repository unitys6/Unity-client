package unity.world.underground;

import java.util.List;

/**
 * What comes with a chunk besides its blocks, copied on the client thread.
 *
 * @param blockLight per section 4096 nibbles in Minecraft's layout; empty when it's dark, null when nothing was sent
 * @param skyLight   per section, whether sky light data is there
 * @param heights    the world-surface height map (first free y, 16 x 16, x fastest), or null when it wasn't sent
 * @param orphans    chests and the like the server listed at places where the block sent is something else
 */
public record ChunkExtras(byte[][] blockLight, boolean[] skyLight, int[] heights, List<Orphan> orphans) {
    public record Orphan(int x, int y, int z, String type) {}

    static ChunkExtras none(int sections) {
        return new ChunkExtras(new byte[sections][], new boolean[sections], null, List.of());
    }
}
