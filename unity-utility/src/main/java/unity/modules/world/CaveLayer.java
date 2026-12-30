package unity.modules.world;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.rendering.WorldMesh;
import unity.world.mapping.CaveMesh;
import unity.world.mapping.ChunkMap;
import unity.world.underground.Availability;
import unity.world.underground.UndergroundReport;

/** Keeps the caves around the camera ready to be drawn, and rebuilds them on a worker when something moved or changed. */
final class CaveLayer {
    /** The camera may move this far before the caves are fetched anew. */
    private static final int STEP = 8, RISE = 4;

    private final WorldMesh mesh = new WorldMesh();
    private long made;
    private boolean working;
    /** Goes up when what a worker is busy with isn't wanted any more. */
    private int turn;
    private int floors;
    private double millis;

    /** Every few ticks: starts a rebuild if there's a reason to. */
    void update(Vec3 camera, int range, int depth, int color) {
        if (working) return;
        int x = Math.floorDiv((int) Math.floor(camera.x), STEP) * STEP + STEP / 2, y = Math.floorDiv((int) Math.floor(camera.y), RISE) * RISE, z = Math.floorDiv((int) Math.floor(camera.z), STEP) * STEP + STEP / 2;
        var client = UnityClient.get();
        List<CaveMesh.Column> columns = new ArrayList<>();
        long now = 31 * (31 * (31 * (31 * (31L * x + y) + z) + range) + depth) + color;
        int reach = range / 16 + 1, cx = x >> 4, cz = z >> 4;
        for (int i = cx - reach; i <= cx + reach; i++) {
            for (int k = cz - reach; k <= cz + reach; k++) {
                double dx = i * 16 + 8 - x, dz = k * 16 + 8 - z;
                if (dx * dx + dz * dz > (range + 12.0) * (range + 12.0)) continue;
                ChunkMap map = client.world.map(i, k);
                UndergroundReport report = client.underground.report(i, k);
                // Only what's loaded and has been looked at. Anything else stays blank, not empty.
                if (map == null || map.historical || report == null || report.remembered() || !client.underground.loaded(i, k)) continue;
                boolean[] certain = new boolean[report.sections().size()];
                for (int s = 0; s < certain.length; s++) certain[s] = report.sections().get(s).availability().certain();
                columns.add(new CaveMesh.Column(map, certain));
                now = now * 31 + System.identityHashCode(map);
                now = now * 31 + report.time();
            }
        }
        if (now == made) return;
        long key = now;
        int mine = turn;
        working = true;
        client.workers.analysis(() -> {
            long start = System.nanoTime();
            CaveMesh built = null;
            try {
                built = CaveMesh.build(columns, x, y, z, range, depth, color);
            } finally {
                CaveMesh done = built;
                double took = (System.nanoTime() - start) / 1e6;
                UnityClient.mc().execute(() -> {
                    working = false;
                    if (mine != turn) return;
                    made = key;
                    if (done == null) return;
                    mesh.set(done.data(), done.faces(), done.x, done.y, done.z);
                    floors = done.floors;
                    millis = took;
                });
            }
        });
    }

    void draw(Vec3 camera, float strength) {
        mesh.draw(camera, strength);
    }

    void clear() {
        turn++;
        made = 0;
        floors = 0;
        mesh.clear();
    }

    int faces() {
        return mesh.faces();
    }

    /** Blocks of cave floor in the picture. */
    int floors() {
        return floors;
    }

    /** What the last rebuild took on its worker. */
    double millis() {
        return millis;
    }
}
