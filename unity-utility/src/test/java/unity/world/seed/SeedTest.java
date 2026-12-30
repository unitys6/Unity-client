package unity.world.seed;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Held against Minecraft's own classes. */
class SeedTest {
    private static final long SEED = -6187623940126457871L;

    @BeforeAll
    static void registries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static SeedSolver.Start start(long seed, Landmark kind, int chunkX, int chunkZ) {
        ChunkPos p = new RandomSpreadStructurePlacement(32, 8, RandomSpreadType.LINEAR, kind.salt).getPotentialStructureChunk(seed, chunkX, chunkZ);
        return new SeedSolver.Start(kind, p.x, p.z);
    }

    private static List<SeedSolver.Start> starts(long seed, int n) {
        List<SeedSolver.Start> out = new ArrayList<>();
        Random random = new Random(5);
        while (out.size() < n) {
            SeedSolver.Start s = start(seed, Landmark.values()[random.nextInt(4)], random.nextInt(1200) - 600, random.nextInt(1200) - 600);
            if (out.stream().noneMatch(s::clashes)) out.add(s);
        }
        return out;
    }

    @Test
    void theHashIsMinecrafts() {
        SeedHash own = new SeedHash();
        for (long seed : new long[] {0, 1, -1, SEED, Long.MIN_VALUE}) assertEquals(BiomeManager.obfuscateSeed(seed), own.of(seed));
    }

    @Test
    void placesAreMinecrafts() {
        for (Placement p : Placement.values()) {
            if (p == Placement.SLIME) continue;
            var own = new RandomSpreadStructurePlacement(p.spacing, p.separation, p.middle ? RandomSpreadType.TRIANGULAR : RandomSpreadType.LINEAR, p.salt);
            for (int i = -500; i < 500; i += 37) {
                ChunkPos at = own.getPotentialStructureChunk(SEED, i, 3 * i + 11);
                assertEquals(new Placement.Spot(p, at.x, at.z), p.in(SEED, i, 3 * i + 11));
            }
        }
        for (int i = -5000; i < 5000; i += 7) assertEquals(WorldgenRandom.seedSlimeChunk(i, 3 - 2 * i, SEED, 987234911L).nextInt(10) == 0, Placement.slime(SEED, i, 3 - 2 * i));
    }

    @Test
    void sevenBuildingsGiveTheSeed() {
        long began = System.nanoTime();
        SeedSolver.Result r = SeedSolver.solve(starts(SEED, 7), BiomeManager.obfuscateSeed(SEED), () -> false, p -> {});
        System.out.printf("seed from %d starts: %s, %d fitting, %.1f s%n", r.used(), r.outcome(), r.fitting(), (System.nanoTime() - began) / 1e9);
        assertEquals(SeedSolver.Outcome.FOUND, r.outcome());
        assertEquals(SEED, r.seed());
    }

    @Test
    void aMadeUpHashIsSaid() {
        SeedSolver.Result few = SeedSolver.solve(starts(SEED, 8), 12345, () -> false, p -> {}), many = SeedSolver.solve(starts(SEED, 80), 12345, () -> false, p -> {});
        assertEquals(SeedSolver.Outcome.MANY, few.outcome());
        assertEquals(SeedSolver.Outcome.PLACEMENT, many.outcome());
        assertEquals(SEED & SeedSolver.MASK, many.seed());
        assertEquals(SeedSolver.Outcome.TOO_FEW, SeedSolver.solve(starts(SEED, 4), 1, () -> false, p -> {}).outcome());
        assertEquals(SeedSolver.Outcome.CANCELLED, SeedSolver.solve(starts(SEED, 7), 1, () -> true, p -> {}).outcome());
    }

    @Test
    void oneCopiedByHandIsLeftOut() {
        List<SeedSolver.Start> all = starts(SEED, 9);
        all.set(3, new SeedSolver.Start(all.get(3).kind(), all.get(3).x() ^ 1, all.get(3).z()));
        SeedSolver.Result r = SeedSolver.solve(all, BiomeManager.obfuscateSeed(SEED), () -> false, p -> {});
        assertEquals(SEED, r.seed());
        assertEquals(8, r.used());
    }

    /** Read out of generated worlds, as seen facing each way. */
    @Test
    void buildingsAreToldFromTheirBlocks() {
        assertEquals(Landmark.SWAMP_HUT, read("crafting_table@3,65,2 cauldron@4,65,2 potted_red_mushroom@1,66,3"));
        assertEquals(Landmark.SWAMP_HUT, read("crafting_table@3,67,6 cauldron@4,67,6 potted_red_mushroom@1,68,5"));
        assertEquals(Landmark.JUNGLE_TEMPLE, read("lever@2,68,8 chiseled_stone_bricks@3,68,8 lever@2,68,9 chiseled_stone_bricks@3,68,9 lever@2,68,10 chiseled_stone_bricks@3,68,10"));
        assertEquals(Landmark.JUNGLE_TEMPLE, read("chiseled_stone_bricks@8,83,11 chiseled_stone_bricks@9,83,11 chiseled_stone_bricks@10,83,11 lever@8,83,12 lever@9,83,12 lever@10,83,12"));
        assertEquals(Landmark.IGLOO, read("red_bed@2,88,3 red_bed@3,88,3 furnace@1,88,7 redstone_torch@2,88,7 crafting_table@3,88,7"));
        assertEquals(Landmark.IGLOO, read("red_bed@1,73,5 crafting_table@5,73,5 red_bed@1,73,6 redstone_torch@5,73,6 furnace@5,73,7"));
        assertEquals(Landmark.IGLOO, read("crafting_table@3,86,3 redstone_torch@4,86,3 furnace@5,86,3 red_bed@3,86,7 red_bed@4,86,7"));
        String floor = " orange_terracotta@10,83,7 orange_terracotta@10,83,8 orange_terracotta@9,83,9 orange_terracotta@11,83,9 orange_terracotta@7,83,10 orange_terracotta@8,83,10 orange_terracotta@12,83,10"
            + " orange_terracotta@13,83,10 orange_terracotta@9,83,11 orange_terracotta@11,83,11 orange_terracotta@10,83,12 orange_terracotta@10,83,13";
        assertEquals(Landmark.DESERT_PYRAMID, read("blue_terracotta@10,83,10" + floor));
        // One block to the side, it was built by hand.
        assertNull(read("blue_terracotta@11,83,10" + floor));
        assertNull(read("crafting_table@4,65,2 cauldron@5,65,2 potted_red_mushroom@2,66,3"));
    }

    private static Landmark read(String blocks) {
        List<Landmark.Cell> out = new ArrayList<>();
        for (String b : blocks.split(" ")) {
            String[] p = b.split("[@,]");
            out.add(new Landmark.Cell(Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]), p[0]));
        }
        return Landmark.of(out);
    }
}
