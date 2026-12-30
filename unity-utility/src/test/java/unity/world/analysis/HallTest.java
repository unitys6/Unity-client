package unity.world.analysis;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import unity.world.chunks.BlockVolume;
import unity.world.mapping.ChunkMap;

/** Halls on servers that send the same rock for every block: only the shape is there to go by. */
class HallTest {
    private static final String ROCK = "minecraft:deepslate", AIR = "minecraft:air";

    private interface Shape {
        /** Whether there's rock, or anything else that isn't air, at a place inside the hall. */
        boolean filled(int x, int y, int z);
    }

    /** Four by four chunks of natural ground with a hall in {@code box}, sent as shapes below y 0. */
    private static RegionAnalyzer.Result look(int[] box, Shape inside) {
        Map<Long, ChunkReport> reports = new HashMap<>();
        Map<Long, ChunkMap> maps = new HashMap<>();
        for (int cx = 0; cx < 4; cx++) for (int cz = 0; cz < 4; cz++) {
            BlockVolume real = ChunkAnalyzerTest.nature(cx * 31L + cz).build();
            BlockVolume.Builder sent = new BlockVolume.Builder(-64, 384);
            for (int y = -64; y < 320; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                int wx = cx * 16 + x, wz = cz * 16 + z;
                boolean in = box != null && wx >= box[0] && wx <= box[3] && y >= box[1] && y <= box[4] && wz >= box[2] && wz <= box[5];
                String is = in ? inside.filled(wx, y, wz) ? ROCK : AIR : real.block(x, y + 64, z);
                sent.set(x, y, z, y < 0 && !is.endsWith("air") ? ROCK : is);
            }
            BlockVolume v = sent.build();
            Masking m = Masking.of(v);
            ChunkReport r = ChunkAnalyzer.analyze(cx, cz, 0, v, null, 0, null, m, Set.of(), List.of());
            reports.put(r.key(), r);
            maps.put(r.key(), new ChunkMap(cx, cz, v, new int[v.palette().length], false, m));
        }
        return RegionAnalyzer.analyse(reports.values(), maps::get);
    }

    /** Rows of chests from the floor up with aisles between them, and a pillar here and there. */
    private static boolean storage(int x, int y, int z) {
        return z % 5 < 2 && y < -22 && x % 9 != 0 || x % 12 == 5 && z % 12 == 5;
    }

    private static long halls(RegionAnalyzer.Result r) {
        return r.digs().stream().filter(d -> d.type() == Dig.Type.HALL).count();
    }

    @Test
    void aHallFullOfChestsIsKnownByItsWalls() {
        RegionAnalyzer.Result r = look(new int[] {8, -30, 9, 50, -12, 47}, HallTest::storage);
        assertEquals(1, halls(r), "one hall, not a piece for every chunk");
        int[] b = r.digs().stream().filter(d -> d.type() == Dig.Type.HALL).findFirst().orElseThrow().box();
        assertTrue(Math.abs(b[0] - 8) <= 1 && Math.abs(b[3] - 50) <= 1 && Math.abs(b[2] - 9) <= 1 && Math.abs(b[5] - 47) <= 1, Arrays.toString(b));
        Site site = r.sites().stream().filter(s -> s.kind() == Site.Kind.BASE).findFirst().orElseThrow();
        assertEquals("Likely base", site.title());
        assertTrue(site.score() >= 80 && site.x() >= 8 && site.x() <= 50 && site.z() >= 9 && site.z() <= 47, site.toString());
        assertTrue(site.tags().stream().anyMatch(t -> t.startsWith("hall ")), site.tags().toString());
    }

    @Test
    void wallsOnTheEdgeOfAChunkCountToo() {
        // The rock is in the next chunk on every side.
        assertEquals(1, halls(look(new int[] {16, -30, 16, 47, -14, 47}, HallTest::storage)));
    }

    @Test
    void cavesAndSmallRoomsArentHalls() {
        assertEquals(0, halls(look(null, null)));
        // As large as a trial chamber's rooms get.
        assertEquals(0, halls(look(new int[] {20, -30, 20, 32, -23, 32}, HallTest::storage)));
        // Large, but round.
        assertEquals(0, halls(look(new int[] {8, -40, 8, 50, -10, 50}, (x, y, z) -> (x - 29) * (x - 29) + (y + 25) * (y + 25) * 2 + (z - 29) * (z - 29) > 400)));
    }
}
