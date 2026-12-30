package unity.world.analysis;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import unity.world.analysis.NameLog.Named;
import unity.world.chunks.BlockVolume;

class NameLogTest {
    private static final Named HOPPER = new Named(3, "hopper"), BOX = new Named(3, "purple_shulker_box");

    private static long key(int x, int z) {
        return ChunkReport.key(x, z);
    }

    /** Chunks from a square, all but those near the middle, which have nothing odd on their lists. */
    private static NameLog land(List<Named> each) {
        NameLog log = new NameLog();
        for (int x = -10; x <= 10; x++) for (int z = -10; z <= 10; z++) if (Math.max(Math.abs(x), Math.abs(z)) > 1) log.put(key(x, z), each);
        return log;
    }

    @Test
    void keysGoBothWays() {
        assertEquals(-7, ChunkReport.keyX(key(-7, 12)));
        assertEquals(12, ChunkReport.keyZ(key(-7, 12)));
        assertEquals(-3, ChunkReport.keyZ(key(5, -3)));
    }

    @Test
    void aHiddenStorageRoomStandsOut() {
        NameLog log = land(List.of(new Named(2, "coal_ore"), new Named(4, "glow_lichen")));
        assertTrue(log.put(key(0, 0), List.of(HOPPER, BOX, new Named(3, "torch"))).isEmpty());
        assertEquals(List.of(HOPPER, BOX), log.strange(key(0, 0)));
        assertEquals(List.of(), log.strange(key(5, 5)));
    }

    @Test
    void whatTheServerNamesEverywhereSaysNothing() {
        NameLog log = land(List.of(HOPPER));
        log.put(key(0, 0), List.of(HOPPER, BOX));
        assertEquals(List.of(BOX), log.strange(key(0, 0)));
        assertEquals(List.of(), log.strange(key(5, 5)));
        assertEquals(Set.of("hopper"), log.usual());
        // The same through half of a chunk.
        List<Named> deep = new ArrayList<>();
        for (int s = 0; s < 6; s++) deep.add(new Named(s, "observer"));
        log.put(key(1, 0), deep);
        assertEquals(List.of(), log.strange(key(1, 0)));
    }

    @Test
    void nothingIsSaidTooEarlyAndThoseAreLookedAtAgain() {
        NameLog log = new NameLog();
        assertTrue(log.put(key(0, 0), List.of(HOPPER)).isEmpty());
        assertEquals(List.of(), log.strange(key(0, 0)));
        Set<Long> again = Set.of();
        for (int i = 1; i < NameLog.ENOUGH; i++) again = log.put(key(i, 20), List.of());
        assertEquals(Set.of(key(0, 0)), again);
        assertEquals(List.of(HOPPER), log.strange(key(0, 0)));
        // Sent once more, and it isn't named any longer.
        log.put(key(0, 0), List.of());
        assertEquals(List.of(), log.strange(key(0, 0)));
    }

    @Test
    void aTrialChamberHasHoppersOfItsOwn() {
        NameLog log = land(List.of());
        log.put(key(0, 0), List.of(HOPPER));
        assertEquals(1, log.strange(key(0, 0)).size());
        log.put(key(1, 1), List.of(new Named(3, "trial_spawner"), new Named(3, "vault"), new Named(3, "tuff_bricks"), new Named(3, "waxed_copper_bulb")));
        assertEquals(List.of(), log.strange(key(0, 0)));
    }

    @Test
    void itBecomesAClue() {
        BlockVolume.Builder land = new BlockVolume.Builder(-64, 384).fill(0, -64, 0, 15, 60, 15, "minecraft:stone");
        ChunkReport plain = report(land.build(), List.of()), odd = report(land.build(), List.of(HOPPER, BOX));
        assertTrue(plain.evidence.stream().noneMatch(e -> e.kind() == Evidence.Kind.PLACED_BLOCKS));
        Evidence e = odd.evidence.stream().filter(o -> o.kind() == Evidence.Kind.PLACED_BLOCKS).findFirst().orElseThrow();
        assertArrayEquals(new int[] {0, -16, 0, 15, -1, 15}, e.box());
        assertTrue(e.detail().contains("hopper, purple shulker box"), e.detail());
        // One that's in plain sight is no riddle.
        ChunkReport seen = report(land.fill(4, -10, 4, 4, -10, 4, "minecraft:hopper").build(), List.of(HOPPER));
        assertTrue(seen.evidence.stream().noneMatch(o -> o.title().contains("isn't shown")));
    }

    private static ChunkReport report(BlockVolume v, List<Named> named) {
        return ChunkAnalyzer.analyze(0, 0, 1, v, null, 0, null, Masking.of(v), Set.of(), List.of(), null, named);
    }
}
