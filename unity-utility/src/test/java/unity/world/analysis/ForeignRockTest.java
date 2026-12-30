package unity.world.analysis;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import unity.world.analysis.Evidence.Kind;
import unity.world.chunks.BlockVolume;

class ForeignRockTest {
    private static final String[] DEEP = {"tuff", "clay", "gravel", "moss_block"};

    /** Stone above 0 and deepslate below, with veins of what belongs there. */
    private static BlockVolume.Builder ground(long seed) {
        Random random = new Random(seed);
        BlockVolume.Builder b = new BlockVolume.Builder(-64, 384).fill(0, -64, 0, 15, 319, 15, "minecraft:air").fill(0, -64, 0, 15, -1, 15, "minecraft:deepslate").fill(0, 0, 0, 15, 60, 15, "minecraft:stone");
        for (int i = 0; i < 40; i++) {
            int x = random.nextInt(13), y = -60 + random.nextInt(56), z = random.nextInt(13);
            b.fill(x, y, z, x + random.nextInt(3), y + random.nextInt(3), z + random.nextInt(3), "minecraft:" + DEEP[random.nextInt(DEEP.length)]);
        }
        for (int i = 0; i < 60; i++) b.set(random.nextInt(16), 16 + random.nextInt(40), random.nextInt(16), "minecraft:andesite");
        for (int i = 0; i < 9; i++) b.set(i, 16, i, "minecraft:andesite");
        // From above, reaching down a little.
        return b.fill(2, -12, 2, 9, 5, 9, "minecraft:granite").fill(10, -5, 10, 14, 4, 14, "minecraft:dirt").fill(0, -64, 0, 15, -64, 15, "minecraft:bedrock");
    }

    /** As a server sends it that hides everything up to y 15: whatever natural block each patch has the most of. */
    private static BlockVolume hidden(BlockVolume real) {
        Set<String> shown = Set.of("stone", "deepslate", "tuff", "andesite", "diorite", "granite", "dirt", "gravel", "moss_block", "clay");
        BlockVolume.Builder b = new BlockVolume.Builder(-64, 384);
        for (int y = 0; y < 384; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) b.set(x, y - 64, z, real.block(x, y, z));
        for (int y = 0; y < 80; y += 4) for (int z = 0; z < 16; z += 4) for (int x = 0; x < 16; x += 4) {
            java.util.Map<String, Integer> all = new java.util.TreeMap<>();
            for (int i = 0; i < 64; i++) {
                String is = real.block(x + (i & 3), y + (i >> 4), z + (i >> 2 & 3)).substring(10);
                if (shown.contains(is)) all.merge(is, 1, Integer::sum);
            }
            String most = all.entrySet().stream().max(java.util.Map.Entry.comparingByValue()).map(java.util.Map.Entry::getKey).orElse("deepslate");
            b.fill(x, y - 64, z, x + 3, y - 61, z + 3, "minecraft:" + most);
        }
        return b.build();
    }

    private static Evidence found(BlockVolume v, Structures... near) {
        return ChunkAnalyzer.analyze(2, -1, 0, v, null, 0, unity.world.growth.Exposure.UNKNOWN, Masking.of(v), List.of(near), List.of()).evidence.stream().filter(e -> e.kind() == Kind.FOREIGN).findFirst().orElse(null);
    }

    @Test
    void natureHasNone() {
        for (int seed = 0; seed < 30; seed++) {
            BlockVolume v = ground(seed).build();
            assertNull(found(v), "seed " + seed);
            assertEquals(80, Masking.of(hidden(v)).held);
            assertNull(found(hidden(v)), "hidden, seed " + seed);
        }
    }

    /** A field of wheat in a room of stone bricks. */
    private static BlockVolume.Builder base(long seed) {
        return ground(seed).fill(2, -44, 2, 13, -38, 13, "minecraft:stone_bricks").fill(3, -42, 3, 12, -39, 12, "minecraft:air").fill(3, -43, 3, 12, -43, 12, "minecraft:dirt").fill(3, -42, 3, 12, -42, 6, "minecraft:wheat").set(5, -42, 9, "minecraft:chest");
    }

    @Test
    void aFieldDeepDownIsSomebodys() {
        for (int seed = 0; seed < 10; seed++) {
            Evidence e = found(base(seed).build());
            assertNotNull(e);
            assertEquals("Dirt deep in the deepslate", e.title());
            assertArrayEquals(new int[] {35, -43, -13, 44, -43, -4}, e.box());
            // The room is left out of what's sent, and what's under the wheat isn't.
            BlockVolume sent = hidden(base(seed).build());
            Evidence h = found(sent);
            assertNotNull(h, "hidden, seed " + seed);
            assertTrue(h.title().startsWith("Dirt"), h.title());
            assertTrue(h.weight() * h.confidence() > 0.5, "weight " + h.weight());
            assertEquals(-44, h.box()[1]);
        }
    }

    @Test
    void cobbledDeepslateIsLeftBySomebodyWithAPickaxe() {
        BlockVolume v = ground(3).fill(4, -30, 4, 6, -29, 5, "minecraft:cobbled_deepslate").build();
        Evidence e = found(v);
        assertNotNull(e);
        assertEquals("Cobbled deepslate deep in the deepslate", e.title());
        assertTrue(e.weight() * e.confidence() >= 0.35, "weight " + e.weight());
        for (Structures s : new Structures[] {Structures.ANCIENT_CITY, Structures.TRIAL_CHAMBER}) assertNull(found(v, s), s.label);
        assertNull(found(ground(3).set(4, -30, 4, "minecraft:cobbled_deepslate").build()), "one block says nothing");
    }

    @Test
    void whatComesWithTheLandIsNobodys() {
        // A few blocks in a trial chamber, and stone where water met lava.
        assertNull(found(ground(1).fill(4, -30, 4, 5, -30, 5, "minecraft:dirt").fill(6, -55, 6, 9, -55, 9, "minecraft:stone").build()));
        // A big one, next to more of it.
        assertNull(found(ground(1).fill(4, -30, 4, 8, -30, 8, "minecraft:stone").build(), Structures.TRIAL_CHAMBER));
        // A server that fills every cave with stone.
        assertNull(found(ground(1).fill(0, -50, 0, 15, -20, 15, "minecraft:stone").build()));
        // Netherrack is what ruined portals are full of.
        assertNull(found(ground(1).fill(4, -30, 4, 9, -26, 9, "minecraft:netherrack").build()));
    }
}
