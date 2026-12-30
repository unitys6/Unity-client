package unity.world.seed;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import unity.world.analysis.ChunkAnalyzer;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Evidence;
import unity.world.analysis.Masking;
import unity.world.chunks.BlockVolume;

class SeedDiffTest {
    /** Deepslate and stone with a cave, a lake of lava, ore, a dungeon and grass on top at y 70. */
    private static BlockVolume.Builder land() {
        BlockVolume.Builder b = new BlockVolume.Builder(-64, 384).fill(0, -64, 0, 15, -64, 15, "minecraft:bedrock").fill(0, -63, 0, 15, 0, 15, "minecraft:deepslate").fill(0, 1, 0, 15, 66, 15, "minecraft:stone")
            .fill(0, 67, 0, 15, 69, 15, "minecraft:dirt").fill(0, 70, 0, 15, 70, 15, "minecraft:grass_block").fill(1, -20, 1, 13, -15, 6, "minecraft:cave_air").fill(2, -54, 2, 8, -53, 8, "minecraft:lava")
            .fill(3, 10, 10, 4, 11, 11, "minecraft:diamond_ore").fill(8, 30, 8, 12, 33, 12, "minecraft:air").set(9, 30, 9, "minecraft:chest").set(10, 30, 10, "minecraft:spawner").set(5, 40, 5, "minecraft:gravel");
        // Without anything in it, rock looks like what servers send in place of hidden ground.
        for (int y = -60; y < 60; y += 4) b.set(15, y, 15, "minecraft:tuff");
        return b;
    }

    private static BlockVolume with(Consumer<BlockVolume.Builder> work) {
        BlockVolume.Builder b = land();
        work.accept(b);
        return b.build();
    }

    private static SeedDiff.Result compare(BlockVolume now) {
        return SeedDiff.compare(3, -2, land().build(), now, Masking.of(now));
    }

    @Test
    void untouchedLandHasNoSpots() {
        SeedDiff.Result r = compare(land().build());
        assertTrue(r.spots().isEmpty());
        assertFalse(r.foreign());
        assertEquals(0, r.off());
        assertEquals(Map.of((30 + 64) << 8 | 9 << 4 | 9, "chest", (30 + 64) << 8 | 10 << 4 | 10, "spawner"), r.kept());
    }

    @Test
    void findsATunnelAndWhatIsInIt() {
        SeedDiff.Result r = compare(with(b -> b.fill(0, -30, 7, 15, -29, 7, "minecraft:air").set(4, -30, 7, "minecraft:chest").set(5, -29, 7, "minecraft:torch")));
        assertEquals(1, r.spots().size());
        SeedDiff.Spot s = r.spots().getFirst();
        assertEquals(30, s.gone());
        assertEquals(2, s.built());
        assertTrue(s.deep());
        assertEquals(List.of(48, -30, -25, 63, -29, -25), List.of(s.x0(), s.y0(), s.z0(), s.x1(), s.y1(), s.z1()));
        assertEquals("30 blocks dug, 2 placed", s.words());
        assertEquals("1 chest, 1 torch", s.what(3));
    }

    @Test
    void leavesOutWhatTheWorldDoesByItself() {
        SeedDiff.Result r = compare(with(b -> b.set(5, 40, 5, "minecraft:air").set(5, 14, 5, "minecraft:gravel")
            // Lava that ran on and met water, water in a cave, a vein that grew other ore, a tree, a crater's grass.
            .set(9, -54, 4, "minecraft:cobblestone").fill(2, -20, 2, 4, -20, 4, "minecraft:water").set(3, 10, 10, "minecraft:deepslate_iron_ore").fill(7, 71, 7, 7, 75, 7, "minecraft:oak_log")
            .fill(5, 74, 5, 9, 76, 9, "minecraft:oak_leaves").set(1, 70, 1, "minecraft:dirt").set(2, -15, 2, "minecraft:pointed_dripstone").set(3, 70, 3, "minecraft:farmland")));
        assertTrue(r.spots().isEmpty(), r.spots().toString());
    }

    /** Seen in a real world: something else stood in its way when the land was made again. */
    @Test
    void aDungeonTheSeedDoesntHaveIsStillNatural() {
        java.util.Random random = new java.util.Random(7);
        Consumer<BlockVolume.Builder> dungeon = b -> {
            b.fill(3, -39, 3, 11, -35, 9, "minecraft:cobblestone").fill(4, -38, 4, 10, -35, 8, "minecraft:cave_air").set(5, -38, 4, "minecraft:chest").set(7, -38, 6, "minecraft:spawner");
            for (int x = 3; x <= 11; x++) for (int z = 3; z <= 9; z++) if (random.nextInt(4) != 0) b.set(x, -39, z, "minecraft:mossy_cobblestone");
        };
        SeedDiff.Result r = compare(with(dungeon));
        assertTrue(r.spots().isEmpty(), r.spots().toString());
        assertTrue(r.natural((-37 + 64) << 8 | 5 << 4 | 5));
        // Somebody dug their way in and left a torch, which joins it.
        SeedDiff.Result entered = compare(with(dungeon.andThen(b -> b.fill(11, -38, 6, 15, -37, 6, "minecraft:air").set(12, -37, 6, "minecraft:torch"))));
        assertEquals(1, entered.spots().size());
        // Cobblestone with moss anywhere in it is somebody's wall.
        assertEquals(1, compare(with(b -> b.fill(3, -39, 3, 11, -35, 3, "minecraft:cobblestone").set(5, -36, 3, "minecraft:mossy_cobblestone").set(7, -39, 3, "minecraft:mossy_cobblestone"))).spots().size());
    }

    @Test
    void railsTheMineshaftPutElsewhereAreNobodys() {
        Consumer<BlockVolume.Builder> shaft = b -> b.fill(0, 0, 5, 15, 2, 7, "minecraft:cave_air");
        BlockVolume.Builder made = land(), sent = land(), more = land();
        shaft.accept(made);
        shaft.accept(sent);
        shaft.accept(more);
        BlockVolume seeded = made.fill(10, 0, 6, 12, 0, 6, "minecraft:rail").build(), now = sent.fill(4, 0, 6, 6, 0, 6, "minecraft:rail").build();
        SeedDiff.Result r = SeedDiff.compare(3, -2, seeded, now, Masking.of(now));
        assertTrue(r.spots().isEmpty());
        assertTrue(r.natural(64 << 8 | 6 << 4 | 5));
        // One more than the seed has, or something mineshafts don't have.
        BlockVolume track = more.fill(3, 0, 6, 6, 0, 6, "minecraft:rail").build();
        assertEquals(1, SeedDiff.compare(3, -2, seeded, track, Masking.of(track)).spots().size());
        BlockVolume chest = sent.set(5, 0, 5, "minecraft:chest").build();
        assertEquals(1, SeedDiff.compare(3, -2, seeded, chest, Masking.of(chest)).spots().size());
    }

    @Test
    void plantsThatCameWithTheirGroundAreNoHoles() {
        assertTrue(compare(with(b -> b.fill(3, -40, 3, 9, -40, 6, "minecraft:big_dripleaf_stem").fill(3, 20, 3, 3, 26, 5, "minecraft:cave_vines_plant"))).spots().isEmpty());
        assertEquals(1, compare(with(b -> b.fill(3, -40, 3, 9, -40, 6, "minecraft:air"))).spots().size());
        // The edge of a pool.
        BlockVolume pool = land().fill(3, -40, 3, 9, -40, 6, "minecraft:clay").build(), now = land().fill(3, -40, 3, 9, -40, 6, "minecraft:air").build();
        assertTrue(SeedDiff.compare(3, -2, pool, now, Masking.of(now)).spots().isEmpty());
    }

    @Test
    void anotherWorldIsNobodysWork() {
        SeedDiff.Result r = compare(with(b -> b.fill(0, -40, 0, 11, 20, 15, "minecraft:air")));
        assertTrue(r.foreign(), r.off() + " cells off");
        assertTrue(r.spots().isEmpty());
        assertFalse(r.natural(5));
    }

    @Test
    void saysNothingAboutHiddenGround() {
        BlockVolume now = with(b -> b.fill(0, -64, 0, 15, -1, 15, "minecraft:air").fill(4, 20, 4, 4, 21, 12, "minecraft:air"));
        SeedDiff.Result r = compare(now);
        assertFalse(r.foreign());
        assertEquals(1, r.spots().size(), r.spots().toString());
        assertEquals(20, r.spots().getFirst().y0());
        assertTrue(r.brings((30 + 64) << 8 | 9 << 4 | 9, "chest"));
        assertTrue(r.brings((30 + 64) << 8 | 10 << 4 | 10, "mob_spawner"));
        assertFalse(r.brings((30 + 64) << 8 | 9 << 4 | 10, "chest"));
    }

    @Test
    void settlesWhatTheAnalysisWouldHaveToGuess() {
        // A straight corridor that came with the land, and one like it that didn't.
        BlockVolume land = land().fill(0, 20, 3, 15, 21, 3, "minecraft:air").set(9, 21, 3, "minecraft:hopper").build();
        BlockVolume same = land().fill(0, 20, 3, 15, 21, 3, "minecraft:air").set(9, 21, 3, "minecraft:hopper").build();
        ChunkReport before = ChunkAnalyzer.analyze(3, -2, 0, same, null, 0), after = report(land, same);
        assertTrue(before.score > 40, "without the seed it's " + before.score);
        assertEquals(0, after.score, after.evidence.toString());
        assertTrue(after.digs.isEmpty() && after.spots.isEmpty());
        BlockVolume dug = land().fill(0, 20, 3, 15, 21, 3, "minecraft:air").set(9, 21, 3, "minecraft:hopper").fill(0, 50, 12, 15, 51, 12, "minecraft:air").set(3, 50, 12, "minecraft:ender_chest").build();
        ChunkReport other = report(land, dug);
        assertTrue(other.score > 80, "score " + other.score);
        assertEquals(1, other.spots.size());
        assertEquals(1, other.digs.size());
        assertTrue(other.has(Evidence.Kind.SEED) && other.has(Evidence.Kind.TUNNEL));
    }

    private static ChunkReport report(BlockVolume land, BlockVolume now) {
        Masking m = Masking.of(now);
        return ChunkAnalyzer.analyze(3, -2, 0, now, null, 0, null, m, Set.of(), List.of(), SeedDiff.compare(3, -2, land, now, m));
    }
}
