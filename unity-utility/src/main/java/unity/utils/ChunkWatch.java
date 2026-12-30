package unity.utils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import unity.UnityClient;
import unity.events.Events;

/**
 * Looks through a chunk once when it arrives and again when something in it changes, never for long at a time. For
 * things that take a while to look for; {@link ChunkSweep} is for what's quick.
 */
public final class ChunkWatch<T> {
    /** Time each tick, and how long a chunk that couldn't be judged yet waits, in ticks. */
    private static final long BUDGET = 700_000;
    private static final int LATER = 20;

    private final Function<LevelChunk, List<T>> look;
    private final boolean beside;
    private final Map<Long, List<T>> found = new HashMap<>();
    private final Set<Long> due = new LinkedHashSet<>(), later = new LinkedHashSet<>();
    private int clock, version;

    /**
     * @param look   what's in a chunk, or null when that can't be told yet
     * @param beside whether what's in a chunk depends on the ones around it
     */
    public ChunkWatch(Function<LevelChunk, List<T>> look, boolean beside) {
        this.look = look;
        this.beside = beside;
    }

    /** Forgets everything and starts over with the chunks that are there. */
    public void restart() {
        clear();
        var mc = UnityClient.mc();
        if (mc.level == null || mc.player == null) return;
        int reach = mc.options.getEffectiveRenderDistance() + 3, cx = mc.player.chunkPosition().x, cz = mc.player.chunkPosition().z;
        for (int r = 0; r <= reach; r++) for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            if (Math.max(Math.abs(x), Math.abs(z)) == r && mc.level.getChunkSource().hasChunk(cx + x, cz + z)) due.add(ChunkPos.asLong(cx + x, cz + z));
        }
    }

    public void clear() {
        found.clear();
        due.clear();
        later.clear();
        version++;
    }

    public void on(Events.ChunkLoad e) {
        int x = e.chunk().getPos().x, z = e.chunk().getPos().z;
        for (int i = beside ? -1 : 0; i <= (beside ? 1 : 0); i++) for (int k = beside ? -1 : 0; k <= (beside ? 1 : 0); k++) due.add(ChunkPos.asLong(x + i, z + k));
    }

    public void on(Events.ChunkUnload e) {
        long key = e.chunk().getPos().toLong();
        due.remove(key);
        later.remove(key);
        if (found.remove(key) != null) version++;
    }

    public void on(Events.BlockChange e) {
        int x = e.pos().getX(), z = e.pos().getZ();
        due.add(ChunkPos.asLong(x >> 4, z >> 4));
        if (beside) for (int i = -1; i <= 1; i++) for (int k = -1; k <= 1; k++) due.add(ChunkPos.asLong(x + i * 5 >> 4, z + k * 5 >> 4));
    }

    /** Looks at a chunk again, as something else is known about it now. */
    public void again(int x, int z) {
        due.add(ChunkPos.asLong(x, z));
    }

    public void tick() {
        var mc = UnityClient.mc();
        if (++clock % LATER == 0 && !later.isEmpty()) {
            due.addAll(later);
            later.clear();
        }
        long start = System.nanoTime();
        for (Iterator<Long> it = due.iterator(); it.hasNext() && System.nanoTime() - start < BUDGET; ) {
            long key = it.next();
            it.remove();
            LevelChunk chunk = mc.level.getChunkSource().getChunk(ChunkPos.getX(key), ChunkPos.getZ(key), ChunkStatus.FULL, false);
            List<T> here = chunk == null ? List.of() : look.apply(chunk);
            if (here == null) {
                later.add(key);
                continue;
            }
            List<T> before = here.isEmpty() ? found.remove(key) : found.put(key, here);
            if (!here.equals(before == null ? List.of() : before)) version++;
        }
    }

    public List<T> all() {
        List<T> out = new ArrayList<>();
        found.values().forEach(out::addAll);
        return out;
    }

    /** Goes up whenever {@link #all} changes. */
    public int version() {
        return version;
    }

    /** Chunks still to look through. */
    public int waiting() {
        return due.size() + later.size();
    }
}
