package unity.world.analysis;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import unity.world.analysis.Masking.Filler;
import unity.world.analysis.Masking.Ground;
import unity.world.chunks.BlockVolume;
import unity.world.underground.ServerView;

class MaskingTest {
    private static final String ROCK = "minecraft:deepslate", AIR = "minecraft:air";
    private static final String[] ORES = {"minecraft:diamond_ore", "minecraft:gold_ore", "minecraft:redstone_ore", "minecraft:obsidian", "minecraft:iron_ore"};

    /** Everything up to y 9 sent as plain rock, bedrock left as it is. */
    private static BlockVolume.Builder plain(long seed) {
        BlockVolume.Builder b = ChunkAnalyzerTest.nature(seed).fill(0, -64, 0, 15, -1, 15, ROCK).fill(0, 0, 0, 15, 9, 15, "minecraft:stone").fill(0, -64, 0, 15, -64, 15, "minecraft:bedrock");
        Random random = new Random(seed);
        for (int i = 0; i < 300; i++) b.set(random.nextInt(16), -63 + random.nextInt(4), random.nextInt(16), "minecraft:bedrock");
        // Natural rock right above the cut, so where it ends is plain.
        for (int i = 0; i < 30; i++) b.set(random.nextInt(16), 10, random.nextInt(16), "minecraft:andesite");
        return b;
    }

    /** Swaps what's buried up to y 47, the way servers do. */
    private static BlockVolume swapped(BlockVolume real, long seed, boolean air) {
        Random random = new Random(seed);
        BlockVolume.Builder b = new BlockVolume.Builder(-64, 384);
        for (int y = 0; y < 384; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            boolean buried = y < 112;
            for (int[] s : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) {
                int nx = x + s[0], ny = y + s[1], nz = z + s[2];
                if (nx >= 0 && nx < 16 && nz >= 0 && nz < 16 && ny >= 0 && ny < 384) buried &= BlockTraits.of(real.block(nx, ny, nz)).space() == BlockTraits.Space.SOLID;
            }
            String is = real.block(x, y, z);
            int pick = random.nextInt(ORES.length + (air ? 1 : 0));
            b.set(x, y - 64, z, buried && BlockTraits.of(is).host() ? pick == ORES.length ? AIR : ORES[pick] : is);
        }
        return b.build();
    }

    private static BlockVolume room(long seed) {
        return ChunkAnalyzerTest.nature(seed).fill(1, -34, 1, 14, -24, 14, ROCK).fill(3, -30, 3, 11, -27, 11, AIR).set(4, -30, 4, "minecraft:ender_chest").build();
    }

    @Test
    void ordinaryGroundIsTakenAsItIs() {
        for (int seed = 0; seed < 30; seed++) {
            Masking m = Masking.of(ChunkAnalyzerTest.nature(seed).build());
            assertEquals(0, m.held);
            assertFalse(m.faked());
            assertEquals(Filler.NONE, m.summary.filler());
            assertFalse(m.summary.bare());
        }
        // The same ground without its ores.
        BlockVolume real = ChunkAnalyzerTest.nature(1).build();
        BlockVolume.Builder bare = new BlockVolume.Builder(-64, 384);
        for (int y = 0; y < 384; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) bare.set(x, y - 64, z, real.block(x, y, z).endsWith("_ore") ? "minecraft:stone" : real.block(x, y, z));
        assertTrue(Masking.of(bare.build()).summary.bare());
    }

    @Test
    void otherChunksSayWhatSoilHides() {
        // Nothing but soil at the top of what's swapped, with a chest and some air made up in it.
        BlockVolume.Builder soil = new BlockVolume.Builder(-64, 384);
        BlockVolume fake = swapped(ChunkAnalyzerTest.nature(3).build(), 3, false);
        for (int y = 0; y < 384; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) soil.set(x, y - 64, z, y >= 96 && y < 112 ? "minecraft:dirt" : fake.block(x, y, z));
        BlockVolume v = soil.set(5, 40, 5, "minecraft:chest").build();
        int chest = BlockVolume.index(5, 104, 5);
        assertEquals(96, Masking.of(v).own);
        assertFalse(Masking.of(v).swapped(chest));
        assertEquals(96, Masking.of(v, Masking.Ground.FLOORED, 112).own);
        assertTrue(Masking.of(v, Masking.Ground.FLOORED, 112).swapped(chest));
        // Real ground stays real, whatever the others are like.
        assertFalse(Masking.of(ChunkAnalyzerTest.nature(1).build(), Masking.Ground.FLOORED, 112).faked());
    }

    @Test
    void plainRockIsHeldBackGround() {
        Masking m = Masking.of(plain(1).build());
        assertEquals(74, m.held);
        assertEquals(Filler.ROCK, m.summary.filler());
        assertEquals(9, m.summary.top());
        assertTrue(m.summary.hides(9) && !m.summary.hides(10));
        // Lava that starts to flow where nobody can see it comes through all the same.
        BlockVolume.Builder flowing = plain(1).fill(2, -40, 2, 9, -36, 9, "minecraft:lava").set(3, -41, 3, "minecraft:obsidian");
        assertEquals(74, Masking.of(flowing.build()).held);
        // A cave that takes up a whole section is sent as it is, in the middle of it all. One right above the line isn't part of it.
        assertEquals(74, Masking.of(plain(1).fill(0, -48, 0, 15, -33, 15, "minecraft:air").build()).held);
        assertEquals(74, Masking.of(plain(1).fill(0, 10, 0, 15, 20, 15, "minecraft:air").build()).held);
        // So do bubbles over magma, through every layer, again and again.
        assertEquals(74, Masking.of(plain(1).fill(5, -60, 5, 5, 30, 5, "minecraft:bubble_column").fill(9, -20, 9, 10, 30, 9, "minecraft:bubble_column").build()).held);
        // In a flat world the layers are real.
        assertEquals(0, Masking.of(plain(1).build(), Ground.LAYERED).held);
        // And under the End there's just nothing.
        Masking end = Masking.of(new BlockVolume.Builder(0, 256).fill(0, 40, 0, 15, 60, 15, "minecraft:end_stone").build(), Ground.VOID);
        assertEquals(Filler.NONE, end.summary.filler());
        assertFalse(end.summary.hides(10));
    }

    /** Everything up to y 15 made up from the rocks of the area, four by four by four blocks at a time. */
    private static BlockVolume patched(long seed) {
        BlockVolume.Builder b = ChunkAnalyzerTest.nature(seed);
        String[] rocks = {ROCK, ROCK, ROCK, ROCK, "minecraft:tuff", "minecraft:clay", "minecraft:gravel", "minecraft:moss_block"};
        Random random = new Random(seed);
        for (int y = -64; y < 16; y += 4) for (int z = 0; z < 16; z += 4) for (int x = 0; x < 16; x += 4) b.fill(x, y, z, x + 3, y + 3, z + 3, rocks[random.nextInt(rocks.length)]);
        for (int i = 0; i < 300; i++) b.set(random.nextInt(16), -64 + random.nextInt(5), random.nextInt(16), "minecraft:bedrock");
        for (int i = 0; i < 30; i++) b.set(random.nextInt(16), 16, random.nextInt(16), "minecraft:andesite");
        return b.build();
    }

    @Test
    void rockMadeUpInPatchesIsHeldBackGround() {
        for (int seed = 0; seed < 20; seed++) {
            BlockVolume v = patched(seed);
            Masking m = Masking.of(v);
            assertEquals(80, m.held, "seed " + seed);
            assertEquals(Filler.ROCK, m.summary.filler());
            assertFalse(m.summary.bare());
            assertTrue(m.summary.reveals(-20, "minecraft:gravel", AIR), "what's shown of it later is no news");
            // A straight column of clay in there isn't a hole that somebody filled.
            ChunkReport r = ChunkAnalyzer.analyze(0, 0, 0, v, null, 0);
            assertTrue(r.evidence.stream().allMatch(e -> e.weight() * e.confidence() <= 0), "seed " + seed + ": " + r.evidence);
        }
    }

    @Test
    void digsAreFoundAmongSwappedBlocks() {
        for (boolean air : new boolean[] {false, true}) {
            BlockVolume sent = swapped(room(3), 9, air);
            Masking m = Masking.of(sent);
            assertTrue(m.faked());
            assertEquals(air, m.summary.air());
            assertEquals(112, m.summary.faked());
            ChunkReport r = ChunkAnalyzer.analyze(0, 0, 1, sent, null, 0);
            assertTrue(r.has(Evidence.Kind.ROOM), "air " + air + ": " + r.evidence);
            assertEquals(List.of("ender_chest"), r.spots.stream().map(ChunkReport.Spot::block).toList());
            // Only what's real counts: the obsidian among the swapped blocks doesn't.
            assertFalse(r.blocks.getOrDefault("obsidian", 0) > 0, "obsidian counted");
        }
    }

    @Test
    void swappedBlocksAloneAreNoSign() {
        for (int seed = 0; seed < 20; seed++) for (boolean air : new boolean[] {false, true}) {
            ChunkReport r = ChunkAnalyzer.analyze(0, 0, 1, swapped(ChunkAnalyzerTest.nature(seed).build(), seed, air), null, 0);
            assertTrue(r.score < Classifier.REVIEW, "seed " + seed + " scored " + r.score + ": " + r.evidence);
        }
    }

    @Test
    void anotherPickIsNoChangeButDiggingIs() {
        BlockVolume before = ChunkAnalyzerTest.nature(5).build();
        for (boolean air : new boolean[] {false, true}) assertEquals(0, ChunkComparison.changes(0, 0, 1, swapped(before, 1, air), swapped(before, 2, air)).total(), "air " + air);
        BlockVolume after = ChunkAnalyzerTest.nature(5).fill(1, -34, 1, 14, -24, 14, ROCK).fill(3, -30, 3, 11, -27, 11, AIR).build(), solid = ChunkAnalyzerTest.nature(5).fill(1, -34, 1, 14, -24, 14, ROCK).build();
        ChunkReport.Changes c = ChunkComparison.changes(0, 0, 1, swapped(solid, 1, false), swapped(after, 2, false));
        assertEquals(9 * 4 * 9, c.removed());
        assertTrue(c.mined().isEmpty(), "claims to know which ore was there: " + c.mined());
    }

    @Test
    void whatIsShownIsNoActivity() {
        Masking.Summary held = Masking.of(plain(1).build()).summary, swapped = Masking.of(swapped(room(3), 9, false)).summary, open = Masking.of(ChunkAnalyzerTest.nature(1).build()).summary;
        assertTrue(held.reveals(-30, ROCK, AIR));
        assertFalse(held.reveals(30, ROCK, AIR));
        assertTrue(swapped.reveals(-30, "minecraft:gold_ore", ROCK));
        // A block that goes was mined, whatever it was.
        assertFalse(swapped.reveals(-30, "minecraft:gold_ore", AIR));
        assertFalse(open.reveals(-30, "minecraft:gold_ore", ROCK));
    }

    @Test
    void sandThatFallsByItselfIsNoChange() {
        String sand = "minecraft:sand";
        BlockVolume hanging = ChunkAnalyzerTest.nature(6).fill(2, 20, 2, 12, 40, 12, "minecraft:stone").fill(4, 25, 4, 9, 27, 9, AIR).fill(4, 28, 4, 9, 30, 9, sand).build();
        BlockVolume fallen = ChunkAnalyzerTest.nature(6).fill(2, 20, 2, 12, 40, 12, "minecraft:stone").fill(4, 28, 4, 9, 30, 9, AIR).fill(4, 25, 4, 9, 27, 9, sand).build();
        BlockVolume gone = ChunkAnalyzerTest.nature(6).fill(2, 20, 2, 12, 40, 12, "minecraft:stone").fill(4, 25, 4, 9, 30, 9, AIR).build();
        assertEquals(0, ChunkComparison.changes(0, 0, 1, hanging, fallen).total());
        assertEquals(0, ChunkComparison.changes(0, 0, 1, hanging, gone).total());
        // Taken away where it lay on solid ground.
        assertEquals(108, ChunkComparison.changes(0, 0, 1, fallen, gone).total());
    }

    @Test
    void saysWhatTheServerSends() {
        Masking.Summary rock = Masking.of(plain(1).build()).summary, open = Masking.of(ChunkAnalyzerTest.nature(1).build()).summary, mixed = Masking.of(swapped(room(3), 9, false)).summary;
        List<ServerView.Chunk> all = new java.util.ArrayList<>();
        for (int i = 0; i < 40; i++) all.add(new ServerView.Chunk(i % 6, open));
        assertFalse(ServerView.of(all, 45, 6, 0).limited());
        assertEquals("No other player shown yet", ServerView.of(all, 45, 6, 0).players().title());
        assertEquals("Players shown up to 48 m away", ServerView.of(all, 45, 6, 48.2).players().title());
        all.replaceAll(c -> new ServerView.Chunk(c.distance(), c.distance() < 2 ? open : rock));
        ServerView near = ServerView.of(all, 45, 6, 0);
        assertEquals("Ground hidden up to y 9", near.ground().title());
        assertTrue(near.ground().detail().contains("Closer than 2 chunks"), near.ground().detail());
        all.replaceAll(c -> new ServerView.Chunk(c.distance(), mixed));
        assertEquals("Buried blocks swapped up to y 47", ServerView.of(all, 45, 6, 0).ground().title());
        assertEquals("Too early to say", ServerView.of(all.subList(0, 5), 45, 6, 0).ground().title());
    }

    /** Below y 0 every block sent as deepslate, and the air as it is: what some servers do so that caves still look right. */
    private static BlockVolume covered(BlockVolume real) {
        BlockVolume.Builder b = new BlockVolume.Builder(-64, 384);
        for (int y = 0; y < 384; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            String is = real.block(x, y, z);
            b.set(x, y - 64, z, y < 64 && !is.endsWith("air") ? ROCK : is);
        }
        return b.build();
    }

    @Test
    void groundThatIsOnlySentAsAShapeIsRecognised() {
        for (int seed = 0; seed < 30; seed++) {
            BlockVolume real = ChunkAnalyzerTest.nature(seed).build();
            assertEquals(0, Masking.of(real).summary.cover(), "seed " + seed);
            Masking m = Masking.of(covered(real));
            assertEquals(64, m.summary.cover(), "seed " + seed);
            assertEquals(0, m.held, "its open space is real, so nothing is held back");
            assertFalse(m.faked());
            assertTrue(m.summary.covers(-1));
            assertFalse(m.summary.covers(0));
        }
        // Sent as nothing but rock, it's held back, and in the End there's nothing to go by.
        assertEquals(0, Masking.of(plain(1).build()).summary.cover());
        assertEquals(0, Masking.of(covered(ChunkAnalyzerTest.nature(1).build()), Ground.VOID).summary.cover());
    }

    @Test
    void whatRunsIntoCoveredGroundIsNobodysWork() {
        Masking.Summary m = Masking.of(covered(ChunkAnalyzerTest.nature(3).build())).summary;
        assertTrue(m.reveals(-20, AIR, ROCK), "water shows as rock there");
        assertFalse(m.reveals(20, AIR, "minecraft:stone"));
        BlockVolume real = ChunkAnalyzerTest.nature(3).build();
        // The same ground with its blocks sent this time: more is known, and nothing has happened.
        assertEquals(0, ChunkComparison.changes(0, 0, 0, covered(real), real).total());
        assertEquals(0, ChunkComparison.changes(0, 0, 0, real, covered(real)).total());
        // A tunnel dug between two visits shows in its shape.
        BlockVolume dug = covered(ChunkAnalyzerTest.nature(3).fill(0, -50, 6, 15, -49, 7, AIR).build());
        ChunkReport.Changes changes = ChunkComparison.changes(0, 0, 0, covered(real), dug);
        assertTrue(changes.removed() > 40 && changes.placed() == 0 && changes.deep() == changes.removed(), changes.toString());
        // And one that's gone may be full of water.
        assertEquals(0, ChunkComparison.changes(0, 0, 0, dug, covered(real)).total());
    }

    @Test
    void whatWasShownOnceIsKeptWhenOnlyShapesAreSentAgain() {
        BlockVolume real = ChunkAnalyzerTest.nature(5).fill(3, -40, 3, 12, -36, 12, AIR).fill(3, -40, 3, 12, -40, 5, "minecraft:chest").build();
        // Meanwhile a wall was dug out, and something stands where there was nothing.
        BlockVolume now = covered(ChunkAnalyzerTest.nature(5).fill(3, -40, 3, 13, -36, 12, AIR).fill(3, -40, 3, 12, -40, 5, "minecraft:chest").fill(8, -40, 8, 8, -39, 8, "minecraft:barrel").build());
        assertTrue(ChunkAnalyzer.analyze(0, 0, 0, now, null, 0).spots.isEmpty());
        Masking sent = Masking.of(now);
        BlockVolume both = now.recalling(real, sent.summary.cover(), 400);
        assertNotNull(both);
        assertEquals("minecraft:chest", both.block(4, 24, 4));
        assertEquals(AIR, both.block(13, 25, 8), "open space is as it is now");
        assertEquals("minecraft:deepslate", both.block(8, 24, 8), "nobody knows what stands there");
        assertEquals(now.block(5, 100, 5), both.block(5, 100, 5));
        ChunkReport r = ChunkAnalyzer.analyze(0, 0, 0, both, null, 0, null, Masking.of(both).recalled(sent.summary, 1), java.util.Set.of(), java.util.List.of());
        assertTrue(r.spots.size() >= 8, "the chests are still known");
        assertTrue(r.masked.covers(-10), "it's still known that the server hides them");
        assertTrue(r.evidence.stream().anyMatch(e -> e.title().equals("As last seen")));
        // What was dug since can still be told, and nothing else looks changed.
        assertEquals(50, ChunkComparison.changes(0, 0, 0, both, covered(ChunkAnalyzerTest.nature(5).fill(3, -40, 3, 14, -36, 12, AIR).fill(3, -40, 3, 12, -40, 5, "minecraft:chest").fill(8, -40, 8, 8, -39, 8, "minecraft:barrel").build())).removed());
        // Another place altogether has nothing to do with it.
        assertNull(covered(ChunkAnalyzerTest.nature(9).fill(0, -60, 0, 15, -50, 15, AIR).build()).recalling(real, 64, 400));
    }

    @Test
    void theServerIsSaidToSendOnlyShapes() {
        List<ServerView.Chunk> looked = new java.util.ArrayList<>();
        for (int i = 0; i < 40; i++) looked.add(new ServerView.Chunk(i / 8, Masking.of(covered(ChunkAnalyzerTest.nature(i).build())).summary));
        ServerView view = ServerView.of(looked, 40, 6, 0);
        assertTrue(view.limited());
        assertEquals("Only shapes sent up to y -1", view.ground().title());
    }
}
