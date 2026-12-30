package unity.utils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import unity.UnityClient;

/** Looks through the chunks the server has sent, a few each tick and all of them every two seconds. */
public final class ChunkSweep<T> {
    private static final int SPREAD = 40;
    private final Function<LevelChunk, List<T>> look;
    private final Map<Long, List<T>> found = new HashMap<>();
    private int next;

    public ChunkSweep(Function<LevelChunk, List<T>> look) {
        this.look = look;
    }

    public void tick(int blocks) {
        var mc = UnityClient.mc();
        int reach = blocks / 16 + 1, side = reach * 2 + 1, all = side * side;
        for (int i = 0; i < (all + SPREAD - 1) / SPREAD; i++) {
            next = (next + 1) % all;
            int x = mc.player.chunkPosition().x - reach + next % side, z = mc.player.chunkPosition().z - reach + next / side;
            LevelChunk chunk = mc.level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
            List<T> here = chunk == null ? List.of() : look.apply(chunk);
            if (here.isEmpty()) found.remove(ChunkPos.asLong(x, z));
            else found.put(ChunkPos.asLong(x, z), here);
        }
        if (next < all / SPREAD + 1) found.keySet().removeIf(k -> !mc.level.getChunkSource().hasChunk(ChunkPos.getX(k), ChunkPos.getZ(k)));
    }

    public List<T> all() {
        List<T> out = new ArrayList<>();
        found.values().forEach(out::addAll);
        return out;
    }

    public void clear() {
        found.clear();
    }
}
