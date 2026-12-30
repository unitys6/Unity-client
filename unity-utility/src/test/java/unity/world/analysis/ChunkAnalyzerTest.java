package unity.world.analysis;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import unity.world.chunks.BlockVolume;
import unity.world.mapping.ChunkMap;

class ChunkAnalyzerTest {
    @org.junit.jupiter.api.BeforeEach
    void everyHeightCounts() {
        Depth.line = 320;
    }

    @org.junit.jupiter.api.AfterEach
    void asInTheGame() {
        Depth.line = 0;
    }

    @Test
    void changesAboveTheLineDoNotCount() {
        Depth.line = 0;
        BlockVolume before = nature(7).build();
        assertEquals(0, ChunkComparison.changes(0, 0, 1, before, nature(7).fill(3, 5, 3, 3, 8, 3, "minecraft:gold_block").build()).deep());
        assertEquals(4, ChunkComparison.changes(0, 0, 1, before, nature(7).fill(3, -8, 3, 3, -5, 3, "minecraft:gold_block").build()).deep());
    }

    private static final String STONE = "minecraft:stone", AIR = "minecraft:air", CAVE_AIR = "minecraft:cave_air";

    /** Rolling ground around y 70 with noise caves: nothing anyone built. */
    static BlockVolume.Builder nature(long seed) {
        Random random = new Random(seed);
        BlockVolume.Builder b = new BlockVolume.Builder(-64, 384);
        b.fill(0, -64, 0, 15, 319, 15, "minecraft:air");
        double phase = random.nextDouble() * 6;
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int top = 70 + (int) Math.round(3 * Math.sin(phase + x * 0.3) + 2 * Math.cos(phase * 2 + z * 0.25));
                b.fill(x, -64, z, x, top - 4, z, STONE);
                b.fill(x, top - 3, z, x, top - 1, z, "minecraft:dirt");
                b.set(x, top, z, "minecraft:grass_block");
            }
        }
        // Blobby caves: spheres of different sizes.
        for (int i = 0; i < 9; i++) {
            double cx = random.nextInt(16), cy = -40 + random.nextInt(80), cz = random.nextInt(16), r = 2 + random.nextDouble() * 3;
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = (int) (cy - r); y <= cy + r; y++) {
                if ((x - cx) * (x - cx) + (y - cy) * (y - cy) * 1.4 + (z - cz) * (z - cz) < r * r) b.set(x, y, z, AIR);
            }
        }
        for (int i = 0; i < 160; i++) b.set(random.nextInt(16), -60 + random.nextInt(100), random.nextInt(16), "minecraft:coal_ore");
        return b;
    }

    static ChunkReport analyze(BlockVolume.Builder b) {
        return ChunkAnalyzer.analyze(3, -2, 1000, b.build(), null, 0);
    }

    @Test
    void leavesNatureAlone() {
        for (int seed = 0; seed < 40; seed++) {
            ChunkReport r = analyze(nature(seed));
            assertTrue(r.score < Classifier.REVIEW, "seed " + seed + " scored " + r.score + ": " + r.explanation);
            assertFalse(r.obfuscated);
        }
    }

    @Test
    void measuresTheGround() {
        ChunkReport r = analyze(new BlockVolume.Builder(-64, 384).fill(0, -64, 0, 15, 319, 15, "minecraft:air").fill(0, -64, 0, 15, 49, 15, STONE));
        assertEquals(49, r.surface.min());
        assertEquals(49, r.surface.max());
        assertEquals(49, r.surface.mean(), 1e-9);
        assertEquals(0, r.surface.roughness(), 1e-9);
        assertEquals(0, r.caves, 1e-9);
    }

    @Test
    void listsLightsSomebodyBrought() {
        BlockVolume.Builder b = nature(5).set(4, 20, 6, "minecraft:wall_torch").set(9, -30, 9, "minecraft:soul_lantern").set(3, 12, 3, "minecraft:glow_lichen").set(3, 13, 3, "minecraft:lava").set(5, 90, 5, "minecraft:torch");
        // Lichen and lava are nature's, and the torch at y 90 stands on something above the ground.
        assertEquals(List.of(new ChunkReport.Spot(57, -30, -23, "soul_lantern"), new ChunkReport.Spot(52, 20, -26, "wall_torch")), analyze(b).lights);
    }

    @Test
    void takesAMineshaftsTorchesForItsOwn() {
        ChunkReport r = analyze(nature(5).set(4, 20, 6, "minecraft:wall_torch").fill(4, 21, 6, 8, 21, 6, "minecraft:cobweb").set(6, 20, 6, "minecraft:lantern"));
        assertEquals(List.of(Structures.MINESHAFT), r.structures);
        assertEquals(List.of("lantern"), r.lights.stream().map(ChunkReport.Spot::block).toList());
    }

    @Test
    void findsATunnel() {
        BlockVolume.Builder b = nature(1).fill(0, 10, 0, 15, 14, 15, STONE).fill(0, 11, 7, 15, 12, 7, AIR);
        ChunkReport r = analyze(b);
        Evidence e = r.evidence.stream().filter(x -> x.kind() == Evidence.Kind.TUNNEL).findFirst().orElseThrow();
        assertArrayEquals(new int[] {48, 11, -25, 63, 12, -25}, e.box());
        assertTrue(r.score >= Classifier.UNUSUAL);
    }

    @Test
    void findsAShaft() {
        ChunkReport r = analyze(nature(2).fill(3, -20, 3, 7, 60, 7, STONE).fill(5, -20, 5, 5, 60, 5, AIR));
        assertTrue(r.has(Evidence.Kind.SHAFT));
    }

    @Test
    void findsADugOutRoom() {
        ChunkReport r = analyze(nature(3).fill(1, 18, 1, 14, 28, 14, STONE).fill(4, 20, 4, 11, 23, 11, AIR));
        assertTrue(r.has(Evidence.Kind.ROOM));
    }

    @Test
    void openSkyUnderAnOverhangIsNoRoom() {
        // A ledge at y 80 with nothing but air around it.
        ChunkReport r = analyze(new BlockVolume.Builder(-64, 384).fill(0, -64, 0, 15, 319, 15, "minecraft:air").fill(0, -64, 0, 15, 60, 15, STONE).fill(6, 80, 6, 9, 80, 9, STONE));
        assertFalse(r.has(Evidence.Kind.ROOM));
    }

    @Test
    void iceIsNotGround() {
        ChunkReport r = analyze(new BlockVolume.Builder(-64, 384).fill(0, -64, 0, 15, 319, 15, "minecraft:air").fill(0, -64, 0, 15, 40, 15, STONE).fill(0, 41, 0, 15, 61, 15, "minecraft:water").fill(0, 62, 0, 15, 62, 15, "minecraft:ice"));
        assertEquals(40, r.surface.max());
        assertTrue(r.score < Classifier.UNUSUAL, "scored " + r.score);
    }

    @Test
    void natureChangingIsNotActivity() {
        assertFalse(ChunkComparison.matters("minecraft:water", "minecraft:ice"));
        assertFalse(ChunkComparison.matters("minecraft:oak_leaves", "minecraft:air"));
        assertFalse(ChunkComparison.matters("minecraft:grass_block", "minecraft:dirt"));
        assertTrue(ChunkComparison.matters("minecraft:stone", "minecraft:air"));
        assertTrue(ChunkComparison.matters("minecraft:air", "minecraft:chest"));
    }

    @Test
    void findsPlacedBlocks() {
        BlockVolume.Builder b = nature(4).fill(2, 75, 2, 9, 75, 9, "minecraft:oak_planks").set(4, 76, 4, "minecraft:chest").set(5, 76, 4, "minecraft:crafting_table").set(6, 76, 4, "minecraft:furnace");
        ChunkReport r = analyze(b);
        assertTrue(r.has(Evidence.Kind.PLACED_BLOCKS));
        assertTrue(r.score >= Classifier.REVIEW, "scored " + r.score);
        assertFalse(r.explanation.isBlank());
    }

    @Test
    void countsOresByHeight() {
        BlockVolume.Builder b = new BlockVolume.Builder(-64, 384).fill(0, -64, 0, 15, 319, 15, "minecraft:air").fill(0, -64, 0, 15, 60, 15, STONE);
        b.set(1, -59, 1, "minecraft:deepslate_diamond_ore").set(2, -59, 1, "minecraft:deepslate_diamond_ore").set(3, 20, 3, "minecraft:diamond_ore").set(4, 20, 4, "minecraft:iron_ore");
        ChunkReport r = analyze(b);
        assertEquals(3, r.ore("diamond"));
        assertEquals(2, r.ores.get("diamond")[0]);
        assertEquals(1, r.ores.get("diamond")[(20 + 64) / ChunkReport.BIN]);
        assertEquals(1, r.ore("iron"));
        assertEquals(4, r.oreTotal());
        assertEquals(0, r.ore("emerald"));
    }

    @Test
    void noticesFakedOres() {
        BlockVolume.Builder b = nature(5);
        Random random = new Random(5);
        String[] ores = {"minecraft:diamond_ore", "minecraft:gold_ore", "minecraft:redstone_ore"};
        for (int i = 0; i < 9000; i++) b.set(random.nextInt(16), -60 + random.nextInt(110), random.nextInt(16), ores[i % 3]);
        ChunkReport r = analyze(b);
        assertTrue(r.obfuscated);
        assertTrue(r.score < Classifier.REVIEW, "faked ores aren't a sign of digging");
    }

    @Test
    void busyChunksAreHighActivity() {
        ChunkReport r = ChunkAnalyzer.analyze(0, 0, 0, nature(6).build(), null, Classifier.BUSY + 5);
        assertEquals(Classification.HIGH_ACTIVITY, r.classification);
    }

    @Test
    void comparesVisits() {
        BlockVolume before = nature(7).build(), after = nature(7).set(4, 40, 4, "minecraft:cobblestone").set(5, 90, 5, "minecraft:torch").fill(8, 30, 8, 8, 32, 8, AIR).build();
        ChunkReport.Changes c = ChunkComparison.changes(3, -2, 1, before, after);
        assertTrue(c.total() >= 4, "found " + c.total());
        assertTrue(c.removed() >= 1);
        assertEquals(0, ChunkComparison.changes(3, -2, 1, before, nature(7).build()).total());
        ChunkReport r = ChunkAnalyzer.analyze(3, -2, 2, after, c, 0);
        assertTrue(r.has(Evidence.Kind.HISTORY));
    }

    @Test
    void onlyChangesUndergroundCount() {
        BlockVolume before = nature(7).build();
        int top = 319;
        while (!before.block(3, top + 64, 3).equals("minecraft:grass_block")) top--;
        // A house on it.
        BlockVolume house = nature(7).fill(0, 100, 0, 9, 105, 9, "minecraft:oak_planks").set(3, top - 4, 3, "minecraft:gold_block").build();
        ChunkReport.Changes above = ChunkComparison.changes(0, 0, 1, before, house);
        assertTrue(above.total() >= 600, "found " + above.total());
        assertEquals(0, above.deep());
        assertFalse(ChunkAnalyzer.analyze(0, 0, 2, house, above, 0).has(Evidence.Kind.HISTORY));
        // Five below the top is underground.
        BlockVolume dug = nature(7).fill(3, top - 6, 3, 3, top - 3, 3, "minecraft:gold_block").build();
        ChunkReport.Changes below = ChunkComparison.changes(0, 0, 1, before, dug);
        assertEquals(4, below.total());
        assertEquals(2, below.deep());
        assertTrue(ChunkAnalyzer.analyze(0, 0, 2, dug, below, 0).has(Evidence.Kind.HISTORY));
        assertEquals(2, above.plus(below).deep());
    }

    @Test
    void ignoresWhatChangesByItself() {
        BlockVolume before = nature(8).build(), after = nature(8).set(3, 90, 3, "minecraft:water").set(4, 90, 3, "minecraft:oak_leaves").set(5, 90, 3, "minecraft:short_grass").build();
        assertEquals(0, ChunkComparison.changes(0, 0, 1, before, after).total());
    }

    @Test
    void lavaMeetingWaterIsNoBuilder() {
        BlockVolume before = nature(8).fill(4, -40, 4, 9, -38, 9, AIR).build();
        BlockVolume cooled = nature(8).fill(4, -40, 4, 9, -38, 9, AIR).set(5, -40, 5, "minecraft:cobblestone").set(6, -40, 5, "minecraft:water").build();
        BlockVolume built = nature(8).fill(4, -40, 4, 9, -38, 9, AIR).set(5, -40, 5, "minecraft:cobblestone").build();
        assertEquals(0, ChunkComparison.changes(0, 0, 1, before, cooled).total());
        assertEquals(1, ChunkComparison.changes(0, 0, 1, before, built).placed());
    }

    @Test
    void comparesTwoChunks() {
        ChunkReport a = analyze(nature(9)), b = analyze(nature(9).fill(0, -60, 0, 15, 0, 15, "minecraft:deepslate"));
        assertEquals(1, ChunkComparison.compare(a, a).similarity(), 1e-9);
        double s = ChunkComparison.compare(a, b).similarity();
        assertTrue(s > 0.2 && s < 0.9, "similarity " + s);
    }

    @Test
    void joinsTunnelsAcrossChunks() {
        List<ChunkReport> reports = new java.util.ArrayList<>();
        for (int cx = 0; cx < 4; cx++) reports.add(ChunkAnalyzer.analyze(cx, 0, 0, nature(20 + cx).fill(0, 10, 0, 15, 14, 15, STONE).fill(0, 11, 7, 15, 12, 7, AIR).build(), null, 0));
        List<RegionAnalyzer.Finding> tunnels = tunnels(reports, java.util.Map.of());
        assertEquals(1, tunnels.size());
        assertEquals(4, tunnels.getFirst().chunks());
        assertEquals(0, tunnels.getFirst().box()[0]);
        assertEquals(63, tunnels.getFirst().box()[3]);
    }

    private static List<RegionAnalyzer.Finding> tunnels(List<ChunkReport> reports, java.util.Map<Long, ChunkMap> maps) {
        return RegionAnalyzer.analyse(reports, maps::get).findings().stream().filter(f -> f.kind() == Evidence.Kind.TUNNEL).toList();
    }

    @Test
    void corridorsMinecraftMadeAreNotDug() {
        // The same tunnel, room and shaft as above, but filled with the air only world generation places.
        for (BlockVolume.Builder b : List.of(nature(1).fill(0, 10, 0, 15, 14, 15, STONE).fill(0, 11, 7, 15, 12, 7, CAVE_AIR), nature(2).fill(3, -20, 3, 7, 60, 7, STONE).fill(5, -20, 5, 5, 60, 5, CAVE_AIR),
            nature(3).fill(1, 18, 1, 14, 28, 14, STONE).fill(4, 20, 4, 11, 23, 11, CAVE_AIR), nature(4).fill(0, 10, 0, 15, 18, 15, STONE).fill(0, 12, 6, 15, 14, 8, CAVE_AIR))) {
            assertEquals(List.of(), analyze(b).digs);
        }
    }

    private static Dig only(ChunkReport r) {
        assertEquals(1, r.digs.size(), () -> "found " + r.digs.stream().map(Dig::words).toList());
        return r.digs.getFirst();
    }

    @Test
    void findsWideTunnels() {
        for (int[] size : new int[][] {{3, 3}, {2, 2}, {1, 3}, {5, 4}, {2, 3}}) {
            for (boolean alongX : new boolean[] {true, false}) {
                BlockVolume.Builder b = nature(11).fill(0, 5, 0, 15, 25, 15, STONE);
                if (alongX) b.fill(2, 12, 6, 13, 11 + size[1], 5 + size[0], AIR);
                else b.fill(6, 12, 2, 5 + size[0], 11 + size[1], 13, AIR);
                Dig d = only(analyze(b));
                assertEquals(12, d.length());
                assertEquals(size[0], d.wide());
                assertEquals(size[1], d.tall());
                assertEquals(alongX, d.alongX());
                assertEquals(size[0] >= 3 && size[1] >= 3 ? Dig.Type.DRILLED : Dig.Type.TUNNEL, d.type());
            }
        }
    }

    @Test
    void findsStaircases() {
        for (int rise : new int[] {1, -1}) {
            for (boolean alongX : new boolean[] {true, false}) {
                BlockVolume.Builder b = nature(12).fill(0, 0, 0, 15, 40, 15, STONE);
                for (int a = 2; a < 13; a++) {
                    int y = rise > 0 ? 8 + a : 30 - a;
                    if (alongX) b.fill(a, y, 5, a, y + 2, 5, AIR);
                    else b.fill(5, y, a, 5, y + 2, a, AIR);
                }
                ChunkReport r = analyze(b);
                Dig d = r.digs.stream().filter(x -> x.type() == Dig.Type.STAIRS).findFirst().orElseThrow();
                assertEquals(11, d.length());
                assertEquals(rise, d.rise());
                assertEquals(alongX, d.alongX());
                assertTrue(r.has(Evidence.Kind.STAIRS));
            }
        }
    }

    @Test
    void findsWideShafts() {
        Dig d = only(analyze(nature(13).fill(2, 0, 2, 12, 40, 12, STONE).fill(5, 10, 5, 7, 35, 6, AIR)));
        assertEquals(Dig.Type.SHAFT, d.type());
        assertEquals(26, d.length());
        assertEquals(3, d.wide());
        assertEquals(2, d.tall());
    }

    private static ChunkMap map(int cx, int cz, BlockVolume v) {
        return new ChunkMap(cx, cz, v, new int[v.palette().length], false);
    }

    @Test
    void settlesTunnelsAlongTheEdge() {
        // One block inside the chunk's edge: its wall is in the next chunk.
        BlockVolume here = nature(14).fill(0, 8, 0, 15, 16, 15, STONE).fill(0, 11, 15, 15, 12, 15, AIR).build(), wall = nature(15).fill(0, 8, 0, 15, 16, 15, STONE).build(),
            cave = nature(16).fill(0, 8, 0, 15, 16, 15, STONE).fill(0, 9, 0, 15, 14, 5, AIR).build();
        ChunkReport r = ChunkAnalyzer.analyze(0, 0, 0, here, null, 0);
        assertFalse(r.has(Evidence.Kind.TUNNEL), "a chunk can't know this by itself");
        assertEquals(0, tunnels(List.of(r), java.util.Map.of()).size());
        assertEquals(1, tunnels(List.of(r), java.util.Map.of(ChunkReport.key(0, 1), map(0, 1, wall))).size());
        assertEquals(0, tunnels(List.of(r), java.util.Map.of(ChunkReport.key(0, 1), map(0, 1, cave))).size(), "the rim of a cave isn't a tunnel");
    }

    @Test
    void joinsTheHalvesOfATunnelOnTheBorder() {
        BlockVolume left = nature(17).fill(0, 8, 0, 15, 18, 15, STONE).fill(15, 11, 0, 15, 13, 15, AIR).build(), right = nature(18).fill(0, 8, 0, 15, 18, 15, STONE).fill(0, 11, 0, 1, 13, 15, AIR).build();
        var maps = java.util.Map.of(ChunkReport.key(0, 0), map(0, 0, left), ChunkReport.key(1, 0), map(1, 0, right));
        List<Dig> digs = RegionAnalyzer.analyse(List.of(ChunkAnalyzer.analyze(0, 0, 0, left, null, 0), ChunkAnalyzer.analyze(1, 0, 0, right, null, 0)), maps::get).digs();
        assertEquals(1, digs.size(), digs.stream().map(Dig::words).toList().toString());
        assertEquals(3, digs.getFirst().wide());
        assertEquals(Dig.Type.DRILLED, digs.getFirst().type());
        assertArrayEquals(new int[] {15, 11, 0, 17, 13, 15}, digs.getFirst().box());
    }

    @Test
    void gathersPlaces() {
        List<ChunkReport> reports = new java.util.ArrayList<>();
        for (int cx = 0; cx < 3; cx++) reports.add(ChunkAnalyzer.analyze(cx, 0, 5 + cx, nature(20 + cx).fill(0, 10, 0, 15, 14, 15, STONE).fill(0, 11, 7, 15, 12, 7, AIR).build(), null, 0));
        reports.add(ChunkAnalyzer.analyze(20, 20, 9, nature(30).fill(3, 20, 3, 12, 28, 12, STONE).fill(4, 21, 4, 9, 23, 9, AIR).set(5, 21, 5, "minecraft:beacon").set(6, 21, 5, "minecraft:ender_chest").set(7, 21, 5, "minecraft:purple_shulker_box").set(8, 21, 5, "minecraft:red_shulker_box").build(), null, 0));
        reports.add(ChunkAnalyzer.analyze(-20, 3, 9, nature(31).build(), null, 0));
        List<Site> sites = RegionAnalyzer.analyse(reports, k -> null).sites();
        assertEquals(2, sites.size(), sites.toString());
        Site base = sites.stream().filter(s -> s.kind() == Site.Kind.BASE).findFirst().orElseThrow(), dug = sites.stream().filter(s -> s.kind() == Site.Kind.CAVE).findFirst().orElseThrow();
        assertEquals("shulker box +2", base.tags().getFirst());
        assertTrue(Math.abs(base.x() - 326) < 4 && base.y() == 21, base.x() + ", " + base.y());
        assertEquals(3, dug.chunks());
        assertEquals("Cave area", dug.title());
        assertTrue(dug.tags().contains("tunnel 48 m"), dug.tags().toString());
        assertEquals(7, dug.time());
        assertTrue(base.score() > 50 && dug.score() > 40, base.score() + " and " + dug.score());
    }

    @Test
    void timeSpentNearbyIsNoSignOfDigging() {
        var full = new unity.world.growth.Exposure(7200, 9000, 30, unity.world.growth.Plant.AMETHYST, 0, 20, 2, new int[] {1, 2, 3}, new unity.world.growth.Exposure.Since(5, 3600, 12), unity.world.growth.Growth.Tended.NONE, null);
        ChunkReport with = ChunkAnalyzer.analyze(0, 0, 0, nature(33).build(), null, 0, full), without = ChunkAnalyzer.analyze(0, 0, 0, nature(33).build(), null, 0);
        assertEquals(without.score, with.score);
        assertEquals(2, with.evidence.stream().filter(e -> e.kind() == Evidence.Kind.GROWTH).count(), with.evidence.toString());
        assertTrue(with.evidence.stream().anyMatch(e -> e.title().equals("Kept loaded for 2 h or more")), with.evidence.toString());
    }

    /** Asked for: a geode with nothing but full crystals took somebody hours, so that one does count. */
    @Test
    void aGrownGeodeCounts() {
        var grown = new unity.world.growth.Exposure(7200, 9000, 30, unity.world.growth.Plant.AMETHYST, 0, 20, 20, new int[] {1, 2, 3}, null, unity.world.growth.Growth.Tended.NONE, null);
        ChunkReport with = ChunkAnalyzer.analyze(0, 0, 0, nature(33).build(), null, 0, grown), without = ChunkAnalyzer.analyze(0, 0, 0, nature(33).build(), null, 0);
        assertTrue(with.score > without.score, with.score + " and " + without.score);
        assertTrue(with.evidence.stream().anyMatch(e -> e.title().equals("Grown amethyst")), with.evidence.toString());
    }

    /** Found at the edge of sunken ruins: their pillars stand in the ground like a hole somebody filled in. */
    @Test
    void ruinsAreNoFilledHoles() {
        ChunkReport ruin = ChunkAnalyzer.analyze(0, 0, 0, nature(33).fill(5, 20, 5, 5, 26, 5, "minecraft:mossy_stone_bricks").build(), null, 0, null, Masking.of(nature(33).build()), java.util.Set.of(Structures.OCEAN_RUIN), List.of());
        assertFalse(ruin.has(Evidence.Kind.FILLED), ruin.evidence.toString());
        ChunkReport hole = ChunkAnalyzer.analyze(0, 0, 0, nature(33).fill(5, 5, 5, 5, 30, 5, "minecraft:cobblestone").build(), null, 0);
        assertTrue(hole.has(Evidence.Kind.FILLED), hole.evidence.toString());
        assertTrue(hole.score >= 35, "score " + hole.score);
    }

    private static ChunkReport tended(int bamboo, int planted, int picked) {
        var t = new unity.world.growth.Growth.Tended(bamboo, planted, picked, BlockVolume.index(3, 130, 7));
        return ChunkAnalyzer.analyze(4, -2, 0, nature(33).build(), null, 0, new unity.world.growth.Exposure(0, Double.POSITIVE_INFINITY, 5, null, 0, 0, 0, null, null, t, null));
    }

    @Test
    void plantsSomebodyCutOrPlantedCount() {
        int none = ChunkAnalyzer.analyze(4, -2, 0, nature(33).build(), null, 0).score;
        assertTrue(tended(1, 0, 0).score > none && tended(1, 0, 0).score < 25, "one stalk: " + tended(1, 0, 0).score);
        assertTrue(tended(30, 0, 0).score > 45, "a field of them: " + tended(30, 0, 0).score);
        assertTrue(tended(0, 12, 0).score > 35, "a berry farm: " + tended(0, 12, 0).score);
        assertEquals(none, tended(0, 0, 3).score, "a few picked ones are a fox's");
        assertTrue(tended(0, 0, 40).score < 20, "many picked ones: " + tended(0, 0, 40).score);
        Evidence e = tended(2, 1, 0).evidence.stream().filter(x -> x.kind() == Evidence.Kind.TENDED).findFirst().orElseThrow();
        assertEquals("3 plants somebody cut or planted", e.title());
        assertEquals(4 * 16 + 3, e.box()[0]);
        assertEquals(-2 * 16 + 7, e.box()[2]);
    }

    @Test
    void isFastEnough() {
        BlockVolume v = nature(10).build();
        for (int i = 0; i < 30; i++) ChunkAnalyzer.analyze(0, 0, 0, v, null, 0);
        long start = System.nanoTime();
        for (int i = 0; i < 50; i++) ChunkAnalyzer.analyze(0, 0, 0, v, null, 0);
        double each = (System.nanoTime() - start) / 50e6;
        assertTrue(each < 40, "takes " + each + " ms a chunk");
    }

    @Test
    void addsUpToTheWholeChunk() {
        ChunkReport r = analyze(nature(5).fill(2, 71, 2, 4, 80, 4, "minecraft:beacon"));
        int[] sum = new int[ChunkReport.Part.ALL.length];
        for (short[] layer : r.layers) {
            int all = 0;
            for (int i = 0; i < layer.length; i++) {
                all += layer[i];
                sum[i] += layer[i];
            }
            assertEquals(4096, all);
        }
        assertEquals(24, r.layers.length);
        assertEquals(r.oreTotal(), sum[ChunkReport.Part.ORE.ordinal()]);
        assertEquals(90, sum[ChunkReport.Part.BUILT.ordinal()]);
    }

    @Test
    void countsOresBetweenHeightsAndInCaveWalls() {
        ChunkReport r = analyze(new BlockVolume.Builder(-64, 384).fill(0, -64, 0, 15, 319, 15, AIR).fill(0, -64, 0, 15, 60, 15, STONE).fill(4, -10, 4, 6, -8, 6, CAVE_AIR)
            .set(5, -11, 5, "minecraft:deepslate_diamond_ore").set(3, -9, 5, "minecraft:diamond_ore").set(12, -40, 12, "minecraft:diamond_ore").set(12, 30, 12, "minecraft:diamond_ore"));
        assertEquals(4, r.ore("diamond"));
        assertEquals(2, r.showing.get("diamond"));
        assertEquals(3, r.ore("diamond", -64, -1));
        assertEquals(2, r.ore("diamond", -16, -1));
        assertEquals(1, r.ore("diamond", 24, 319));
        assertEquals(0, r.ore("emerald", -64, 319));
    }

    @Test
    void saysWhichOresAreGone() {
        BlockVolume before = nature(3).set(8, -50, 8, "minecraft:deepslate_diamond_ore").set(8, -50, 9, "minecraft:deepslate_diamond_ore").set(2, 20, 2, "minecraft:gold_ore").build();
        BlockVolume after = nature(3).set(8, -50, 8, AIR).set(8, -50, 9, "minecraft:cobbled_deepslate").set(2, 20, 2, "minecraft:gold_ore").build();
        ChunkReport.Changes changes = ChunkComparison.changes(0, 0, 1, before, after);
        assertEquals(java.util.Map.of("diamond", 2), changes.mined());
        assertEquals("2 diamond", ChunkAnalyzer.mined(changes.mined()));
        assertEquals("12 coal, 3 iron", ChunkAnalyzer.mined(java.util.Map.of("iron", 3, "coal", 12)));
    }

    @Test
    void keepsOreCountsByDay(@org.junit.jupiter.api.io.TempDir java.nio.file.Path folder) {
        OreLog log = new OreLog(folder.resolve("ores.json"));
        ChunkReport r = analyze(nature(1));
        log.count(r);
        log.count(analyze(nature(2)));
        log.save();
        OreLog again = new OreLog(folder.resolve("ores.json"));
        again.open();
        assertEquals(1, again.days().size());
        OreLog.Day day = again.days().getFirst();
        assertEquals(2, day.chunks());
        assertEquals((r.ore("coal") + analyze(nature(2)).ore("coal")) / 2.0, day.perChunk("coal"), 1e-9);
        assertEquals(0, day.perChunk("diamond"));
    }
}
