package unity.modules.world;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.rendering.WorldMesh;
import unity.world.analysis.ChunkReport;
import unity.world.mapping.ChunkMap;
import unity.world.mapping.LightMesh;
import unity.world.underground.LitSpace;

/** Keeps the lit caves around the camera ready to be drawn, and rebuilds them on a worker when something moved or changed. */
final class LightCaves {
    /** The camera may move this far before the caves are fetched anew. */
    private static final int STEP = 16;

    /** Space whose blocks were sent is in plain sight wherever nothing is in front of it. The rest never is. */
    private final WorldMesh sent = new WorldMesh(true), held = new WorldMesh();
    private long made;
    private boolean working;
    /** Goes up when what a worker is busy with isn't wanted any more. */
    private int turn;
    private int cells, own, unsent;
    private double millis;
    private Map<Long, BitSet> somebodys = Map.of();

    /**
     * Every few ticks: starts a rebuild if there's a reason to.
     *
     * @param lamps lights that are likely somebody's
     * @param all   whether caves lit by nature are wanted too
     */
    void update(Vec3 camera, int range, List<int[]> lamps, boolean all, LightMesh.Colors colors) {
        if (working) return;
        int x = Math.floorDiv((int) Math.floor(camera.x), STEP) * STEP + STEP / 2, y = Math.floorDiv((int) Math.floor(camera.y), STEP) * STEP, z = Math.floorDiv((int) Math.floor(camera.z), STEP) * STEP + STEP / 2;
        var client = UnityClient.get();
        List<LightMesh.Column> columns = new ArrayList<>();
        long now = 31 * (31 * (31 * (31 * (31L * x + y) + z) + range) + colors.hashCode()) + (all ? 1 : 0);
        int reach = range / 16 + 1, cx = x >> 4, cz = z >> 4;
        for (int i = cx - reach; i <= cx + reach; i++) {
            for (int k = cz - reach; k <= cz + reach; k++) {
                double dx = i * 16 + 8 - x, dz = k * 16 + 8 - z;
                if (dx * dx + dz * dz > (range + 12.0) * (range + 12.0)) continue;
                ChunkMap map = client.world.map(i, k);
                LitSpace light = client.underground.light(i, k);
                if (map == null || map.historical || light == null || !client.underground.loaded(i, k)) continue;
                columns.add(new LightMesh.Column(map, light));
                now = now * 31 + System.identityHashCode(light);
            }
        }
        for (int[] l : lamps) now = now * 31 + java.util.Arrays.hashCode(l);
        if (now == made) return;
        columns.sort(Comparator.comparingInt(c -> (c.light().x - cx) * (c.light().x - cx) + (c.light().z - cz) * (c.light().z - cz)));
        long key = now;
        int mine = turn;
        working = true;
        client.workers.analysis(() -> {
            long start = System.nanoTime();
            LightMesh built = null;
            try {
                built = LightMesh.build(columns, lamps, all, x, y, z, range, colors);
            } finally {
                LightMesh done = built;
                double took = (System.nanoTime() - start) / 1e6;
                UnityClient.mc().execute(() -> {
                    working = false;
                    if (mine != turn) return;
                    made = key;
                    if (done == null) return;
                    Map<Long, BitSet> marks = done.somebodys();
                    // The same as before stays the same object, so the maps needn't be painted anew.
                    marks.replaceAll((chunk, cells) -> cells.equals(somebodys.get(chunk)) ? somebodys.get(chunk) : cells);
                    somebodys = marks;
                    sent.set(done.sentData(), done.sentFaces(), done.x, done.y, done.z);
                    held.set(done.heldData(), done.heldFaces(), done.x, done.y, done.z);
                    cells = done.cells;
                    own = done.own;
                    unsent = done.unsent;
                    millis = took;
                });
            }
        });
    }

    void draw(Vec3 camera, float strength) {
        sent.draw(camera, strength);
        held.draw(camera, strength);
    }

    void clear() {
        turn++;
        made = 0;
        cells = own = unsent = 0;
        somebodys = Map.of();
        sent.clear();
        held.clear();
    }

    /** The cells of a chunk that somebody's light reaches, or null. */
    BitSet somebodys(int cx, int cz) {
        return somebodys.get(ChunkReport.key(cx, cz));
    }

    /** Blocks of lit cave: all of them, those lit by somebody's light, those that weren't sent. Then faces, and the last rebuild's milliseconds. */
    double[] measures() {
        return new double[] {cells, own, unsent, sent.faces() + held.faces(), millis};
    }
}
