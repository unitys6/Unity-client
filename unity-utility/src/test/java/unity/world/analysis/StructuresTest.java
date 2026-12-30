package unity.world.analysis;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import unity.world.chunks.BlockVolume;
import unity.world.growth.Exposure;
import unity.world.underground.ChunkExtras;

class StructuresTest {
    private static final String AIR = "minecraft:air", STONE = "minecraft:stone";

    private static ChunkReport analyze(BlockVolume.Builder b, Collection<Structures> near) {
        BlockVolume v = b.build();
        return ChunkAnalyzer.analyze(0, 0, 1000, v, null, 0, Exposure.UNKNOWN, Masking.of(v), near, List.of());
    }

    /** The outer end of a mineshaft: a few supports, none of the cobwebs or rails in the chunks next to it. */
    private static BlockVolume.Builder shaftEnd() {
        BlockVolume.Builder b = ChunkAnalyzerTest.nature(5);
        for (int x = 2; x < 14; x += 4) b.fill(x, 20, 6, x, 21, 6, "minecraft:oak_fence").fill(x, 20, 8, x, 21, 8, "minecraft:oak_fence").fill(x, 22, 6, x, 22, 8, "minecraft:oak_planks");
        return b;
    }

    private static ChunkExtras.Orphan at(int x, int y, int z, String type) {
        return new ChunkExtras.Orphan(x, y, z, type);
    }

    /** Containers in a row, listed without their blocks, in a chunk whose ground is hidden. */
    private static List<ChunkExtras.Orphan> row(int n, String type) {
        List<ChunkExtras.Orphan> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(at(3 + i, -30, 6, type));
        return out;
    }

    private static ChunkReport hidden(List<ChunkExtras.Orphan> listed, Collection<Structures> near) {
        BlockVolume v = ChunkAnalyzerTest.nature(9).fill(0, -64, 0, 15, 8, 15, STONE).build();
        return ChunkAnalyzer.analyze(0, 0, 1000, v, null, 0, Exposure.UNKNOWN, Masking.of(v), near, listed);
    }

    private static boolean packed(ChunkReport r) {
        return r.evidence.stream().anyMatch(e -> e.title().endsWith("containers side by side"));
    }

    @Test
    void aStorageNextToATrialChamberIsSomebodys() {
        ChunkReport base = hidden(row(5, "barrel"), Set.of(Structures.TRIAL_CHAMBER)), chamber = hidden(row(4, "barrel"), Set.of(Structures.TRIAL_CHAMBER));
        assertTrue(packed(base) && base.score >= Classifier.REVIEW, "scored " + base.score);
        assertEquals(5, base.spots.size());
        assertFalse(packed(chamber));
        assertTrue(chamber.score < Classifier.REVIEW, "scored " + chamber.score);
        // The same with blocks that were sent.
        assertTrue(packed(analyze(ChunkAnalyzerTest.nature(9).fill(3, 0, 6, 7, 0, 6, "minecraft:barrel"), Set.of(Structures.TRIAL_CHAMBER))));
    }

    @Test
    void aSmallBaseIsEnoughWhereNoStructureIsNear() {
        ChunkReport r = hidden(row(3, "chest"), Set.of());
        assertTrue(packed(r) && r.score >= Classifier.REVIEW, "scored " + r.score);
        assertFalse(packed(hidden(row(2, "chest"), Set.of())));
    }

    @Test
    void scatteredLootIsATrialChambers() {
        List<ChunkExtras.Orphan> loot = List.of(at(1, -30, 1, "vault"), at(8, -30, 1, "trial_spawner"), at(2, -30, 14, "barrel"), at(7, -34, 7, "chest"), at(8, -34, 7, "chest"), at(13, -28, 3, "hopper"), at(13, -29, 3, "dispenser"),
            at(1, -22, 8, "barrel"), at(12, -36, 13, "dispenser"), at(5, -26, 11, "decorated_pot"));
        // Its own vault is all there is to know it by.
        ChunkReport r = hidden(loot, Set.of());
        assertTrue(r.signs.contains(Structures.TRIAL_CHAMBER));
        assertTrue(r.score < Classifier.REVIEW && r.spots.isEmpty(), "scored " + r.score + " " + r.spots);
        // Also where not a single block of ground was sent.
        BlockVolume nothing = new BlockVolume.Builder(-64, 384).build();
        ChunkReport bare = ChunkAnalyzer.analyze(0, 0, 1, nothing, null, 0, Exposure.UNKNOWN, Masking.of(nothing), Set.of(), loot);
        assertTrue(bare.score < Classifier.REVIEW && bare.spots.isEmpty(), "scored " + bare.score + " " + bare.spots);
    }

    @Test
    void aSunkenRuinIsKnownWithoutItsGravel() {
        Map<String, Integer> ruin = Map.of("water", 3000, "stone", 9000, "mossy_stone_bricks", 4, "stone_bricks", 2, "cracked_stone_bricks", 1, "chiseled_stone_bricks", 1);
        assertTrue(Structures.in(ruin).contains(Structures.OCEAN_RUIN));
        // On land they're somebody's, and so are they with a beacon.
        Map<String, Integer> dry = new java.util.HashMap<>(ruin), base = new java.util.HashMap<>(ruin);
        dry.remove("water");
        base.put("beacon", 1);
        assertFalse(Structures.in(dry).contains(Structures.OCEAN_RUIN));
        assertFalse(Structures.in(base).contains(Structures.OCEAN_RUIN));
    }

    @Test
    void tentsAreNoBase() {
        BlockVolume.Builder b = ChunkAnalyzerTest.nature(9);
        int top = 200;
        BlockVolume plain = ChunkAnalyzerTest.nature(9).build();
        while (!plain.block(8, top + 64, 8).equals("minecraft:grass_block")) top--;
        int y = top + 12;
        ChunkReport camp = analyze(b.fill(4, y, 4, 8, y + 2, 8, "minecraft:red_wool").set(4, y - 1, 4, "minecraft:spruce_fence").set(8, y - 1, 8, "minecraft:spruce_fence").set(6, y - 1, 6, "minecraft:crafting_table")
            .set(10, y - 1, 6, "minecraft:campfire").set(5, y - 1, 6, "minecraft:chest").set(5, y - 1, 7, "minecraft:barrel"), Set.of());
        assertTrue(camp.signs.contains(Structures.CAMP));
        assertTrue(camp.score < Classifier.REVIEW && camp.spots.isEmpty(), "scored " + camp.score + " " + camp.evidence);
        // With an ender chest and an enchanting table somebody lives there.
        assertFalse(Structures.in(Map.of("red_wool", 60, "spruce_fence", 2, "ender_chest", 1, "enchanting_table", 1)).contains(Structures.CAMP));
    }

    @Test
    void anAnchorIsNoBase() {
        ChunkReport r = analyze(ChunkAnalyzerTest.nature(9).set(4, -30, 4, "minecraft:respawn_anchor").set(6, -30, 4, "minecraft:respawn_anchor"), Set.of());
        assertTrue(r.spots.isEmpty() && r.score < Classifier.REVIEW, "scored " + r.score);
    }

    @Test
    void aMansionHasStorageRooms() {
        ChunkReport r = hidden(row(12, "chest"), Set.of(Structures.MANSION));
        assertFalse(packed(r));
    }

    @Test
    void theEndOfAMineshaftIsAMineshaft() {
        ChunkReport r = analyze(shaftEnd(), Set.of());
        assertTrue(r.structures.contains(Structures.MINESHAFT));
        assertFalse(r.has(Evidence.Kind.PLACED_BLOCKS), r.explanation);
        assertTrue(r.score < Classifier.REVIEW, "scored " + r.score);
    }

    @Test
    void somebodyLivingInAMineshaftStillShows() {
        ChunkReport r = analyze(shaftEnd().fill(4, 20, 10, 6, 20, 10, "minecraft:furnace").fill(8, 20, 10, 9, 20, 10, "minecraft:ender_chest").set(11, 20, 10, "minecraft:enchanting_table").set(12, 20, 10, "minecraft:white_shulker_box"), Set.of(Structures.MINESHAFT));
        assertTrue(r.has(Evidence.Kind.PLACED_BLOCKS), "nothing found");
        assertTrue(r.score >= Classifier.REVIEW, "scored " + r.score);
    }

    @Test
    void aStructureExplainsWhatReachesIntoTheNextChunk() {
        BlockVolume.Builder b = ChunkAnalyzerTest.nature(7).fill(3, 20, 3, 9, 20, 9, "minecraft:tuff_bricks");
        assertTrue(analyze(b, Set.of()).has(Evidence.Kind.PLACED_BLOCKS));
        ChunkReport r = analyze(b, Set.of(Structures.TRIAL_CHAMBER));
        assertFalse(r.has(Evidence.Kind.PLACED_BLOCKS), r.explanation);
        assertTrue(r.structures.contains(Structures.TRIAL_CHAMBER));
        // What it only heard from its neighbours isn't passed on to the next ones.
        assertFalse(r.signs.contains(Structures.TRIAL_CHAMBER));
    }

    @Test
    void reachesOnlySoFar() {
        assertEquals(Set.of(Structures.TRIAL_CHAMBER), Structures.around((x, z) -> x == 5 && z == 0 ? List.of(Structures.TRIAL_CHAMBER) : null));
        assertEquals(Set.of(), Structures.around((x, z) -> x == 6 && z == 0 ? List.of(Structures.TRIAL_CHAMBER) : null));
    }

    @Test
    void aVillageDoesntExplainWhatIsDeepBelowIt() {
        BlockVolume.Builder b = ChunkAnalyzerTest.nature(9).fill(4, -20, 4, 9, -20, 9, "minecraft:oak_planks").fill(4, -19, 4, 6, -19, 4, "minecraft:furnace").fill(7, -19, 4, 9, -19, 4, "minecraft:barrel");
        assertTrue(analyze(b, Set.of(Structures.VILLAGE)).score >= Classifier.REVIEW);
    }

    /** Things far above the ground have nothing to do with a stronghold below it, and no structure has a storage room. */
    @Test
    void aStrongholdDoesntExplainWhatStandsAboveIt() {
        Set<Structures> near = Set.of(Structures.STRONGHOLD);
        assertTrue(analyze(ChunkAnalyzerTest.nature(9).fill(4, 120, 4, 5, 120, 9, "minecraft:chest"), near).has(Evidence.Kind.PLACED_BLOCKS), "above it");
        assertTrue(analyze(ChunkAnalyzerTest.nature(9).fill(4, 10, 4, 11, 10, 11, "minecraft:chest"), near).has(Evidence.Kind.PLACED_BLOCKS), "a storage room");
        assertFalse(analyze(ChunkAnalyzerTest.nature(9).fill(4, 10, 4, 5, 10, 4, "minecraft:chest"), near).has(Evidence.Kind.PLACED_BLOCKS), "its own two");
    }

    @Test
    void plainHousesAreNoStructure() {
        assertEquals(List.of(), Structures.in(Map.of("cobblestone", 40, "crafting_table", 1, "chest", 3, "torch", 6, "white_bed", 2)));
    }

    /** The Nether seen in one chunk: open from edge to edge, over lava, under a roof of bedrock. */
    @Test
    void theOpenNetherIsNoRoom() {
        BlockVolume.Builder b = new BlockVolume.Builder(0, 256).fill(0, 0, 0, 15, 255, 15, AIR).fill(0, 0, 0, 15, 20, 15, "minecraft:netherrack").fill(0, 21, 0, 15, 31, 15, "minecraft:lava").fill(0, 110, 0, 15, 126, 15, "minecraft:netherrack").fill(0, 127, 0, 15, 127, 15, "minecraft:bedrock");
        ChunkReport r = analyze(b, Set.of());
        assertFalse(r.has(Evidence.Kind.ROOM), r.explanation);
        assertFalse(r.has(Evidence.Kind.FLATTENED), r.explanation);
        assertEquals(Classification.NORMAL, r.classification);
    }

    @Test
    void aLowHallAcrossTheWholeChunkIsARoom() {
        BlockVolume.Builder b = ChunkAnalyzerTest.nature(3).fill(0, 16, 0, 15, 28, 15, STONE).fill(0, 20, 0, 15, 24, 15, AIR);
        assertTrue(analyze(b, Set.of()).has(Evidence.Kind.ROOM));
    }
}
