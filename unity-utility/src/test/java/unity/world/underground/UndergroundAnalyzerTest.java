package unity.world.underground;

import static org.junit.jupiter.api.Assertions.*;

import java.util.BitSet;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import unity.world.analysis.ChunkAnalyzer;
import unity.world.analysis.ChunkComparison;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Evidence;
import unity.world.analysis.Masking;
import unity.world.chunks.BlockVolume;

class UndergroundAnalyzerTest {
    private static final String WORLD = "minecraft:overworld";

    /** Ground up to y 63 with a sprinkle of ore, on a bedrock floor. */
    private static BlockVolume.Builder ground() {
        BlockVolume.Builder b = new BlockVolume.Builder(-64, 384);
        b.fill(0, -64, 0, 15, 63, 15, "minecraft:stone").fill(0, -64, 0, 15, -1, 15, "minecraft:deepslate");
        Random random = new Random(1);
        for (int i = 0; i < 600; i++) b.set(random.nextInt(16), random.nextInt(-60, 60), random.nextInt(16), "minecraft:iron_ore");
        return b.fill(0, -64, 0, 15, -64, 15, "minecraft:bedrock");
    }

    private static UndergroundReport analyze(BlockVolume v, ChunkExtras extras) {
        return UndergroundAnalyzer.analyze(0, 0, 1, WORLD, v, Masking.of(v), extras, null, id -> id.equals("minecraft:torch") || id.equals("minecraft:lava"));
    }

    /** Dark everywhere, then light spreading from the given spots as Minecraft would, through anything. */
    private static ChunkExtras lit(int[]... sources) {
        byte[][] light = new byte[24][2048];
        for (int y = 0; y < 384; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int best = 0;
            for (int[] s : sources) best = Math.max(best, s[3] - Math.abs(s[0] - x) - Math.abs(s[1] + 64 - y) - Math.abs(s[2] - z));
            int i = (y & 15) << 8 | z << 4 | x;
            light[y >> 4][i >> 1] |= (byte) (best << ((i & 1) * 4));
        }
        return new ChunkExtras(light, new boolean[24], null, List.of());
    }

    @Test
    void ordinaryGroundIsAllReceived() {
        UndergroundReport r = analyze(ground().build(), lit());
        for (Section s : r.sections()) assertEquals(s.minY() < 64 ? Availability.BLOCKS : Availability.AIR, s.availability(), "at " + s.minY());
        assertTrue(r.clues().isEmpty() && r.evidence().isEmpty());
        assertEquals(0, r.floorHoles());
        assertTrue(r.sections().get(2).deepslate() > 0.9);
        assertEquals(256, r.sections().getFirst().bedrock());
    }

    @Test
    void missingContentIsNeverCalledEmpty() {
        // Air down to the bottom, under solid ground.
        UndergroundReport r = analyze(ground().fill(0, -64, 0, 15, -17, 15, "minecraft:air").build(), lit());
        for (int i = 0; i < 3; i++) assertEquals(Availability.BLANK, r.sections().get(i).availability());
        assertEquals(Availability.BLOCKS, r.sections().get(3).availability());
        assertEquals(-1, r.floorHoles(), "a floor that wasn't sent can't have holes");
        // The same rock throughout.
        assertEquals(Availability.BLANK, analyze(ground().fill(0, -48, 0, 15, -33, 15, "minecraft:deepslate").build(), lit()).sections().get(1).availability());
        // A chunk without anything in it.
        assertEquals(Availability.BLANK, analyze(new BlockVolume.Builder(-64, 384).build(), lit()).sections().getFirst().availability());
    }

    @Test
    void whatWasHeldBackIsNoRoomAndNoChange() {
        BlockVolume whole = ground().build(), cut = ground().fill(0, -64, 0, 15, -17, 15, "minecraft:air").build();
        assertEquals(0, whole.blankLayers());
        assertEquals(48, cut.blankLayers());
        ChunkReport.Changes changes = ChunkComparison.changes(0, 0, 1, whole, cut);
        assertEquals(0, changes.total());
        ChunkReport r = ChunkAnalyzer.analyze(0, 0, 1, cut, changes, 0);
        assertTrue(r.evidence.stream().noneMatch(e -> e.kind() == Evidence.Kind.ROOM), r.evidence.toString());
        assertEquals(0, r.caves);
        // The snapshot keeps what was once seen there.
        BlockVolume kept = cut.filledFrom(whole);
        for (int y = 0; y < 384; y += 5) assertEquals(whole.block(3, y, 9), kept.block(3, y, 9));
        assertSame(whole, whole.filledFrom(cut));
    }

    /** The server cuts at y 9, in the middle of a section. */
    private static BlockVolume.Builder cutAtNine() {
        return ground().fill(0, -64, 0, 15, 9, 15, "minecraft:air");
    }

    @Test
    void aCutInTheMiddleOfASectionIsNoRoom() {
        // One block came through later.
        BlockVolume v = cutAtNine().set(5, -30, 5, "minecraft:obsidian").build();
        assertEquals(74, v.blankLayers());
        assertTrue(ChunkAnalyzer.analyze(0, 0, 1, v, null, 0).evidence.stream().noneMatch(e -> e.kind() == Evidence.Kind.ROOM));
        UndergroundReport r = analyze(v, lit());
        for (int i = 0; i < 5; i++) assertEquals(Availability.BLANK, r.sections().get(i).availability(), "section " + i);
        assertEquals(Availability.BLOCKS, r.sections().get(5).availability());
        assertEquals(-1, r.floorHoles());
    }

    @Test
    void whatWasSentAboveTheCutCounts() {
        // A shaft walled in stone, through a wide cave that begins right above the cut.
        BlockVolume v = cutAtNine().fill(0, 10, 0, 15, 17, 15, "minecraft:cave_air").fill(6, 10, 6, 8, 45, 8, "minecraft:stone").fill(7, 10, 7, 7, 45, 7, "minecraft:air").build();
        assertEquals(74, v.blankLayers());
        Evidence shaft = ChunkAnalyzer.analyze(0, 0, 1, v, null, 0).evidence.stream().filter(e -> e.kind() == Evidence.Kind.SHAFT).findFirst().orElseThrow();
        assertArrayEquals(new int[] {7, 10, 7, 7, 45, 7}, shaft.box());
    }

    @Test
    void aCaveCutOffByTheServerIsNotDug() {
        // What's left of a cave: flat at the bottom because the rest wasn't sent, and straight for a while.
        BlockVolume.Builder cave = cutAtNine().fill(0, 10, 7, 15, 11, 8, "minecraft:air"), whole = ground().fill(0, 10, 7, 15, 11, 8, "minecraft:air");
        assertTrue(ChunkAnalyzer.analyze(0, 0, 1, cave.build(), null, 0).digs.isEmpty());
        assertFalse(ChunkAnalyzer.analyze(0, 0, 1, whole.build(), null, 0).digs.isEmpty());
    }

    /** Light from one source in a box of open space {x0, y0, z0, x1, y1, z1}, with solid blocks around. */
    private static ChunkExtras litSpace(int[] space, int... source) {
        byte[][] light = new byte[24][2048];
        for (int y = space[1]; y <= space[4]; y++) for (int z = space[2]; z <= space[5]; z++) for (int x = space[0]; x <= space[3]; x++) {
            int level = Math.max(0, source[3] - Math.abs(source[0] - x) - Math.abs(source[1] - y) - Math.abs(source[2] - z)), i = (y + 64 & 15) << 8 | z << 4 | x;
            light[y + 64 >> 4][i >> 1] |= (byte) (level << ((i & 1) * 4));
        }
        return new ChunkExtras(light, new boolean[24], null, List.of());
    }

    @Test
    void aLightKeepsItsFirstVerdict() {
        // A lava spring as it was sent, and what Minecraft makes of it later on.
        UndergroundReport first = analyze(cutAtNine().build(), litSpace(new int[] {7, -30, 7, 8, -30, 7}, 7, -30, 7, 15)), later = analyze(cutAtNine().build(), litSpace(new int[] {4, -30, 4, 10, -27, 10}, 7, -30, 7, 15));
        assertEquals(0.1f, first.clues().getFirst().confidence());
        assertEquals(0.5f, later.clues().getFirst().confidence());
        UndergroundReport kept = later.withLightOf(first, 9, new BitSet());
        assertEquals(first.clues(), kept.clues());
        assertTrue(kept.evidence().stream().noneMatch(e -> e.title().equals(UndergroundAnalyzer.LIT_ROOM)));
        // Unless the server sent the light of that section again.
        BitSet relit = new BitSet();
        relit.set((-30 + 64 >> 4) + 1);
        assertEquals(later.clues(), later.withLightOf(first, 9, relit).clues());
        // Above the line the later look is the better one.
        assertEquals(later.clues(), later.withLightOf(first, -60, new BitSet()).clues());
    }

    @Test
    void aNewLightIsNews() {
        UndergroundReport none = analyze(cutAtNine().build(), lit()), spring = analyze(cutAtNine().build(), litSpace(new int[] {7, 0, 7, 8, 0, 7}, 7, 0, 7, 15));
        UndergroundReport torch = analyze(cutAtNine().build(), litSpace(new int[] {4, -30, 4, 10, -27, 10}, 7, -30, 7, 14));
        for (UndergroundReport first : List.of(none, spring)) {
            UndergroundReport both = torch.withLightOf(first, 9, new BitSet());
            assertTrue(both.clues().containsAll(torch.clues()) && both.clues().containsAll(first.clues()));
            assertEquals(1, both.evidence().stream().filter(e -> e.title().equals(UndergroundAnalyzer.LIT_ROOM)).count());
        }
    }

    @Test
    void lavaDoesNotCrowdOutANewTorch() {
        ChunkExtras springs = lit();
        for (int i = 0; i < 6; i++) add(springs, litSpace(new int[] {7, -60 + 10 * i, 7, 8, -60 + 10 * i, 7}, 7, -60 + 10 * i, 7, 15));
        UndergroundReport first = analyze(cutAtNine().build(), springs);
        assertEquals(6, first.clues().size());
        add(springs, litSpace(new int[] {2, -37, 11, 5, -34, 14}, 3, -37, 12, 14));
        UndergroundReport kept = analyze(cutAtNine().build(), springs).withLightOf(first, 9, new BitSet());
        assertEquals(6, kept.clues().size());
        assertTrue(kept.clues().stream().anyMatch(c -> c.y() == -37 && c.confidence() == 0.8f), kept.clues().toString());
    }

    private static void add(ChunkExtras to, ChunkExtras more) {
        for (int s = 0; s < 24; s++) for (int i = 0; i < 2048; i++) to.blockLight()[s][i] |= more.blockLight()[s][i];
    }

    @Test
    void lightGivesTheShapeOfAHiddenRoom() {
        UndergroundReport r = analyze(cutAtNine().build(), litSpace(new int[] {4, -30, 4, 10, -27, 10}, 7, -30, 7, 14));
        assertEquals(0.8f, r.clues().getFirst().confidence());
        Evidence room = r.evidence().stream().filter(e -> e.title().contains("outlined")).findFirst().orElseThrow();
        assertArrayEquals(new int[] {4, -30, 4, 10, -27, 10}, room.box());
    }

    @Test
    void hiddenNatureIsNoBase() {
        BlockVolume v = cutAtNine().build();
        int[] cave = {1, -40, 1, 14, -20, 14};
        // Glow lichen says nothing, and glow berries hanging in the air next to nothing.
        assertTrue(analyze(v, litSpace(cave, 7, -30, 7, 7)).clues().isEmpty());
        UndergroundReport berries = analyze(v, litSpace(cave, 7, -30, 7, 14));
        assertEquals(0.1f, berries.clues().getFirst().confidence());
        assertTrue(berries.evidence().isEmpty(), "the light runs out before it reaches the walls");
        // Two lava blocks side by side.
        assertTrue(analyze(v, lit(new int[] {7, -30, 7, 15}, new int[] {8, -30, 7, 15})).clues().isEmpty());
        // The chests of a monster room.
        ChunkExtras dungeon = new ChunkExtras(new byte[24][], new boolean[24], null, List.of(new ChunkExtras.Orphan(1, -20, 1, "mob_spawner"), new ChunkExtras.Orphan(3, -20, 1, "chest"), new ChunkExtras.Orphan(1, -20, 3, "chest")));
        assertTrue(hidden(v, dungeon.orphans(), List.of()).stream().allMatch(c -> c.confidence() <= 0.1f));
    }

    private static List<Clue> hidden(BlockVolume v, List<ChunkExtras.Orphan> listed, java.util.Collection<unity.world.analysis.Structures> near) {
        ChunkReport r = ChunkAnalyzer.analyze(0, 0, 1, v, null, 0, null, Masking.of(v), near, listed);
        return UndergroundAnalyzer.analyze(0, 0, 1, "minecraft:overworld", v, Masking.of(v), new ChunkExtras(new byte[24][], new boolean[24], null, listed), r, id -> false).clues();
    }

    @Test
    void aTrialChamberIsNobodysAndAStorageRoomIs() {
        BlockVolume v = cutAtNine().build();
        List<ChunkExtras.Orphan> chamber = List.of(new ChunkExtras.Orphan(2, -30, 2, "barrel"), new ChunkExtras.Orphan(3, -30, 2, "hopper"), new ChunkExtras.Orphan(4, -30, 2, "dispenser"), new ChunkExtras.Orphan(5, -30, 2, "decorated_pot"), new ChunkExtras.Orphan(6, -30, 2, "bed"));
        // The vaults are in the chunk next to it.
        assertTrue(hidden(v, chamber, List.of(unity.world.analysis.Structures.TRIAL_CHAMBER)).stream().allMatch(c -> c.confidence() <= UndergroundAnalyzer.NATURAL));
        List<ChunkExtras.Orphan> store = new java.util.ArrayList<>(chamber);
        for (int i = 0; i < 20; i++) store.add(new ChunkExtras.Orphan(i % 10, -34 + i / 10, 9, "chest"));
        store.add(new ChunkExtras.Orphan(12, -34, 9, "ender_chest"));
        // Next to a chamber it still counts.
        List<Clue> clues = hidden(v, store, List.of(unity.world.analysis.Structures.TRIAL_CHAMBER));
        assertEquals(20, clues.stream().filter(c -> c.confidence() == 0.8f).count());
        assertEquals(1, clues.stream().filter(c -> c.confidence() == 0.9f).count());
        ChunkReport r = ChunkAnalyzer.analyze(0, 0, 1, v, null, 0, null, Masking.of(v), List.of(unity.world.analysis.Structures.TRIAL_CHAMBER), store);
        assertTrue(r.classification != unity.world.analysis.Classification.NORMAL && r.classification != unity.world.analysis.Classification.UNUSUAL, r.score + " " + r.evidence);
    }

    /** A light of level 15 at 7 -30 7 in solid rock, with a small cave touching it on one side. */
    private static float besideACave(int... cave) {
        ChunkExtras both = litSpace(cave, 7, -30, 7, 15), source = litSpace(new int[] {7, -30, 7, 7, -30, 7}, 7, -30, 7, 15);
        add(both, source);
        return analyze(cutAtNine().build(), both).clues().getFirst().confidence();
    }

    @Test
    void aLavaSpringIsNoLantern() {
        // Generation leaves a spring one open side in the rock, and never the top or the bottom.
        assertEquals(0.1f, besideACave(8, -32, 4, 12, -27, 10));
        assertEquals(0.1f, besideACave(3, -31, 3, 11, -29, 6));
        // Once it flows the light gets worked out again through the hidden rock. Measured in the game.
        assertEquals(0.1f, blurred(14, 11, 13, 12, 12, 14));
        // It can come out on two sides and at the bottom, but there's rock on top.
        assertEquals(0.1f, blurred(14, 12, 14, 10, 12, 14));
        // A lantern that stands in a corner has the open space above it, one that hangs has it all around.
        assertEquals(0.5f, blurred(14, 11, 0, 14, 12, 14));
        assertEquals(0.5f, blurred(14, 14, 14, 11, 14, 14));
        // Glowstone set into a floor, or into a ceiling.
        assertEquals(0.5f, besideACave(4, -29, 4, 10, -26, 10));
        assertEquals(0.5f, besideACave(4, -34, 4, 10, -31, 10));
        // A lantern on the floor of a room, and one in a tunnel a block wide.
        assertEquals(0.5f, analyze(cutAtNine().build(), litSpace(new int[] {4, -30, 4, 10, -27, 10}, 7, -30, 7, 15)).clues().getFirst().confidence());
        assertEquals(0.5f, analyze(cutAtNine().build(), litSpace(new int[] {1, -30, 7, 14, -29, 7}, 7, -30, 7, 15)).clues().getFirst().confidence());
    }

    @Test
    void whatIsLeftOfALightIsNone() {
        // Measured in the game: nothing but deepslate for blocks around.
        assertEquals(0.1f, beside(10, 9, 9, 6, 9, 9, 9));
        assertEquals(0.1f, beside(11, 10, 10, 9, 10, 9, 9));
        assertEquals(0.1f, beside(10, 9, 9, 8, 9, 9, 9));
        // A soul torch on the floor, a soul lantern that hangs, and a furnace in a wall.
        assertEquals(0.5f, beside(10, 9, 9, 0, 9, 9, 9));
        assertEquals(0.5f, beside(10, 9, 9, 9, 0, 9, 9));
        assertEquals(0.5f, beside(13, 0, 0, 0, 0, 12, 0));
    }

    private static float blurred(int west, int east, int down, int up, int north, int south) {
        return beside(15, west, east, down, up, north, south);
    }

    /** What's said about a light with these six beside it. */
    private static float beside(int level, int west, int east, int down, int up, int north, int south) {
        int[][] seen = {{7, -30, 7, level}, {6, -30, 7, west}, {8, -30, 7, east}, {7, -30, 6, north}, {7, -30, 8, south}, {7, -31, 7, down}, {7, -29, 7, up}};
        byte[][] light = lit().blockLight();
        for (int[] s : seen) light[s[1] + 64 >> 4][(s[1] + 64 & 15) << 7 | s[2] << 3 | s[0] >> 1] |= (byte) (s[3] << ((s[0] & 1) * 4));
        return analyze(cutAtNine().build(), new ChunkExtras(light, new boolean[24], null, List.of())).clues().getFirst().confidence();
    }

    @Test
    void aCaveIsACave() {
        UndergroundReport r = analyze(ground().fill(0, -48, 0, 15, -33, 15, "minecraft:cave_air").build(), lit());
        assertEquals(Availability.AIR, r.sections().get(1).availability());
        r = analyze(ground().fill(0, -48, 0, 7, -41, 15, "minecraft:cave_air").build(), lit());
        assertEquals(0.25, r.sections().get(1).open(), 0.01);
        assertEquals(100, r.sections().get(1).alongX()[0]);
        assertEquals(0, r.sections().get(1).alongX()[3]);
        assertEquals(50, r.sections().get(1).alongZ()[0]);
    }

    @Test
    void lightNeedsASource() {
        BlockVolume.Builder b = ground().fill(4, -30, 4, 10, -26, 10, "minecraft:cave_air");
        assertTrue(analyze(b.set(7, -29, 7, "minecraft:torch").build(), lit(new int[] {7, -29, 7, 14})).clues().isEmpty());
        List<Clue> clues = analyze(ground().build(), lit(new int[] {7, -29, 7, 14})).clues();
        assertEquals(1, clues.size());
        assertEquals(Clue.Kind.LIGHT, clues.getFirst().kind());
        assertEquals("7 -29 7", clues.getFirst().x() + " " + clues.getFirst().y() + " " + clues.getFirst().z());
        // Light coming in from the next chunk has its source there, and isn't this chunk's.
        assertTrue(analyze(ground().build(), lit(new int[] {-3, -29, 7, 14})).clues().isEmpty());
        // Deep down that much light is probably lava.
        assertTrue(analyze(ground().build(), lit(new int[] {7, -56, 7, 15})).clues().getFirst().confidence() < 0.2);
    }

    @Test
    void lightWithoutDataSaysNothing() {
        ChunkExtras some = lit(new int[] {7, -32, 7, 14});
        some.blockLight()[1] = null;
        assertTrue(analyze(ground().build(), some).clues().isEmpty());
        assertEquals(-1, analyze(ground().build(), some).sections().get(1).blockLight());
    }

    @Test
    void seesHolesHeightsAndCarriedBlocks() {
        BlockVolume v = ground().fill(3, -64, 3, 4, -64, 3, "minecraft:air").fill(2, -40, 2, 5, -38, 5, "minecraft:cobblestone").build();
        int[] heights = new int[256];
        java.util.Arrays.fill(heights, 64);
        java.util.Arrays.fill(heights, 0, 40, 90);
        UndergroundReport r = analyze(v, new ChunkExtras(new byte[24][], new boolean[24], heights, List.of(new ChunkExtras.Orphan(1, -20, 1, "chest"))));
        assertEquals(2, r.floorHoles());
        assertEquals(40, r.mismatches());
        assertEquals(3, r.evidence().size(), r.evidence().toString());
        assertArrayEquals(new int[] {2, -40, 2, 5, -38, 5}, r.evidence().stream().filter(e -> e.title().contains("deep")).findFirst().orElseThrow().box());
        assertEquals(Clue.Kind.HIDDEN, r.clues().getFirst().kind());
    }

    @Test
    void theEndHasNoGroundToMiss() {
        BlockVolume v = new BlockVolume.Builder(0, 256).fill(0, 40, 0, 15, 60, 15, "minecraft:end_stone").build();
        UndergroundReport r = UndergroundAnalyzer.analyze(0, 0, 1, "minecraft:the_end", v, Masking.of(v, Masking.Ground.VOID), ChunkExtras.none(16), null, id -> false);
        assertTrue(r.sections().stream().noneMatch(s -> s.availability() == Availability.BLANK));
    }
}
