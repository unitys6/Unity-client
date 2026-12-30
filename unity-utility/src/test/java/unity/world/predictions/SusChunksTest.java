package unity.world.predictions;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import unity.world.analysis.ChunkAnalyzer;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Masking;
import unity.world.analysis.Structures;
import unity.world.chunks.BlockVolume;
import unity.world.growth.Exposure;
import unity.world.growth.Growth;
import unity.world.growth.GrowthClock;
import unity.world.growth.GrowthClockTest;
import unity.world.growth.Plant;
import unity.world.predictions.SusChunks.Mark;
import unity.world.predictions.SusChunks.Want;
import unity.world.predictions.SusChunks.Why;
import unity.world.underground.ChunkExtras;

class SusChunksTest {
    private static final int REACH = 10;
    private static final Set<Plant> ALL = EnumSet.allOf(Plant.class);

    private static Want want() {
        return new Want(ALL, true, true, true, false, false, 20 * 60, 35, true, true, REACH);
    }

    private static BlockVolume.Builder ground() {
        return new BlockVolume.Builder(-16, 80).fill(0, -16, 0, 15, 0, 15, "minecraft:deepslate").fill(0, 1, 0, 15, 40, 15, "minecraft:stone");
    }

    private static ChunkReport report(int x, int z, BlockVolume v, Exposure grown, List<Structures> near, List<ChunkExtras.Orphan> listed) {
        return ChunkAnalyzer.analyze(x, z, 1000, v, null, 0, grown, Masking.of(v), near, listed);
    }

    /** Land where some of the chunks have plants, and what was within reach of somebody has grown for a while. */
    private static List<ChunkReport> land(Random r, int half, double plants, int[][] people, double seconds, double before) {
        BlockVolume v = ground().build();
        Plant[] kinds = {Plant.KELP, Plant.CAVE_VINES, Plant.AMETHYST, Plant.VINES, Plant.CANE};
        List<ChunkReport> out = new ArrayList<>();
        for (int x = -half; x <= half; x++) {
            for (int z = -half; z <= half; z++) {
                Exposure e = Exposure.UNKNOWN;
                if (r.nextDouble() < plants) {
                    double t = before * r.nextDouble();
                    for (int[] p : people) if (Math.abs(p[0] - x) <= REACH && Math.abs(p[1] - z) <= REACH) t += seconds;
                    Growth g = GrowthClockTest.grow(r, kinds[r.nextInt(kinds.length)], 6 + r.nextInt(40), t, 0.1);
                    e = GrowthClock.read(g, 3);
                }
                out.add(report(x, z, v, e, List.of(), List.of()));
            }
        }
        return out;
    }

    @Test
    void holesCountOnlyAwayFromStructures() {
        Want dug = new Want(ALL, false, false, false, true, false, 20 * 60, 35, true, true, REACH);
        BlockVolume filled = ground().fill(5, -12, 5, 5, 20, 5, "minecraft:tuff_bricks").build(), shaft = ground().fill(5, -12, 5, 5, 40, 5, "minecraft:air").build();
        assertEquals(1, SusChunks.pick(List.of(report(0, 0, filled, Exposure.UNKNOWN, List.of(), List.of())), dug).size());
        assertEquals(List.of(), SusChunks.pick(List.of(report(0, 0, filled, Exposure.UNKNOWN, List.of(Structures.TRIAL_CHAMBER), List.of())), dug));
        assertEquals(List.of(), SusChunks.pick(List.of(report(0, 0, shaft, Exposure.UNKNOWN, List.of(), List.of())), dug));
    }

    @Test
    void untouchedLandHasNone() {
        for (int seed = 0; seed < 4; seed++) assertEquals(List.of(), SusChunks.pick(land(new Random(seed), 14, 0.5, new int[0][], 0, 0), want()));
        // Nor does land that people only pass through.
        for (int seed = 0; seed < 4; seed++) assertEquals(List.of(), SusChunks.pick(land(new Random(seed), 14, 0.5, new int[0][], 0, 600), want()));
    }

    @Test
    void theMiddleOfWhatGrewIsWhereSomebodyLives() {
        int close = 0, runs = 20, chunks = 0;
        for (int seed = 0; seed < runs; seed++) {
            Random r = new Random(100 + seed);
            int bx = r.nextInt(9) - 4, bz = r.nextInt(9) - 4;
            List<Mark> marks = SusChunks.pick(land(r, 16, 0.35, new int[][] {{bx, bz}}, 5 * 3600, 300), want());
            chunks += marks.size();
            if (marks.stream().anyMatch(m -> m.why() == Why.MIDDLE && Math.abs(m.report().x - bx) <= 1 && Math.abs(m.report().z - bz) <= 1)) close++;
        }
        System.out.println("sus chunks: the base is under or beside a red chunk in " + close + " of " + runs + ", with " + chunks / runs + " red chunks out of 1089");
        assertTrue(close >= runs * 0.85, close + " of " + runs);
        assertTrue(chunks / runs < 25, chunks / runs + " red chunks for one base");
    }

    @Test
    void allThatGrewShowsWhenAskedFor() {
        Want all = new Want(ALL, true, true, true, false, false, 20 * 60, 35, false, false, REACH);
        List<Mark> marks = SusChunks.pick(land(new Random(5), 14, 0.35, new int[][] {{0, 0}}, 5 * 3600, 0), all);
        assertTrue(marks.size() > 60, marks.size() + " red chunks");
        for (Mark m : marks) {
            assertEquals(Why.GROWN, m.why());
            assertTrue(Math.abs(m.report().x) <= REACH && Math.abs(m.report().z) <= REACH, "one out of reach: " + m.report().x + " " + m.report().z);
        }
        assertEquals(List.of(), SusChunks.pick(marks.stream().map(Mark::report).toList(), new Want(Set.of(), true, true, true, false, false, 1200, 35, false, false, REACH)), "with the plants off");
    }

    @Test
    void whereEverythingWasLoadedOnlyTheLongestCounts() {
        List<ChunkReport> busy = land(new Random(9), 14, 0.6, new int[][] {{-8, -8}, {8, 8}, {-8, 8}, {8, -8}, {0, 0}}, 6 * 3600, 3 * 3600);
        int some = SusChunks.pick(busy, new Want(ALL, true, true, true, false, false, 1200, 35, true, false, REACH)).size(), all = SusChunks.pick(busy, new Want(ALL, true, true, true, false, false, 1200, 35, false, false, REACH)).size();
        long known = busy.stream().filter(r -> r.exposure.known()).count();
        assertTrue(all > known * 0.6 && some <= known / 4, some + " with it, " + all + " without, of " + known);
    }

    @Test
    void hiddenBlocksDeepDownAreEnough() {
        BlockVolume v = ground().build();
        List<ChunkReport> all = new ArrayList<>();
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) all.add(report(x, z, v, Exposure.UNKNOWN, List.of(), x == 0 && z == 0 ? List.of(new ChunkExtras.Orphan(5, -10, 5, "shulker_box")) : List.of()));
        List<Mark> marks = SusChunks.pick(all, want());
        assertEquals(1, marks.size());
        assertEquals(Why.BLOCKS, marks.getFirst().why());
        assertTrue(marks.getFirst().words().equals("1 shulker box"), marks.getFirst().words());
        assertEquals(List.of(), SusChunks.pick(all, new Want(ALL, false, true, true, false, false, 1200, 35, true, true, REACH)), "with them off");
        // Where the land around hasn't come yet, it may be a structure's.
        assertEquals(List.of(), SusChunks.pick(all.stream().filter(r -> r.x < 2).toList(), want()));
    }

    @Test
    void deepslateOnItsSideIsSomebodys() {
        BlockVolume v = ground().turned(BlockVolume.index(3, 4, 7)).build();
        ChunkReport r = report(2, -1, v, Exposure.UNKNOWN, List.of(), List.of());
        List<Mark> marks = SusChunks.pick(List.of(r), want());
        assertEquals(1, marks.size());
        assertEquals("1 deepslate on its side", marks.getFirst().words());
        assertArrayEquals(new int[] {35, -12, -9, 35, -12, -9}, r.evidence.stream().filter(e -> e.kind() == unity.world.analysis.Evidence.Kind.TURNED).findFirst().orElseThrow().box());
        assertEquals(List.of(), SusChunks.pick(List.of(r), new Want(ALL, true, false, false, false, false, 1200, 35, true, true, REACH)), "with it off");
        // An ancient city has some of its own.
        assertEquals(List.of(), SusChunks.pick(List.of(report(2, -1, v, Exposure.UNKNOWN, List.of(Structures.ANCIENT_CITY), List.of())), want()));
        // A server that turns its made-up rock at random.
        BlockVolume.Builder mad = ground();
        for (int i = 0; i < 17 * 256; i += 3) mad.turned(i);
        assertEquals(List.of(), SusChunks.pick(List.of(report(2, -1, mad.build(), Exposure.UNKNOWN, List.of(), List.of())), want()));
    }

    @Test
    void soilDeepDownIsSomebodys() {
        ChunkReport r = report(2, -1, new BlockVolume.Builder(-64, 128).fill(0, -64, 0, 15, 0, 15, "minecraft:deepslate").fill(0, 1, 0, 15, 40, 15, "minecraft:stone").fill(2, -50, 2, 5, -20, 5, "minecraft:tuff").fill(8, -40, 3, 14, -40, 9, "minecraft:dirt").build(), Exposure.UNKNOWN, List.of(), List.of());
        List<Mark> marks = SusChunks.pick(List.of(r), want());
        assertEquals(1, marks.size());
        assertEquals("Dirt deep in the deepslate", marks.getFirst().words());
        assertEquals(List.of(), SusChunks.pick(List.of(r), new Want(ALL, true, true, false, false, false, 1200, 35, true, true, REACH)), "with it off");
    }

    @Test
    void anUprightOneIsNobodys() {
        assertEquals(0, ground().build().turned().length);
        assertEquals(List.of(), SusChunks.pick(List.of(report(0, 0, ground().build(), Exposure.UNKNOWN, List.of(), List.of())), want()));
    }
}
