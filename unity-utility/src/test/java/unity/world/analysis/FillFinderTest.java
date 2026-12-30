package unity.world.analysis;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;
import unity.world.analysis.FillFinder.Fill;
import unity.world.analysis.FillFinder.Kind;

/** Cells count from the bottom of the world at -64: rock is deepslate up to there and stone above. */
class FillFinderTest {
    private static final int BOTTOM = -64, HEIGHT = 128;
    private final Map<Integer, String> put = new HashMap<>();

    private void fill(int x0, int y0, int z0, int x1, int y1, int z1, String block) {
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) put.put(key(x, y - BOTTOM, z), block);
    }

    private static int key(int x, int y, int z) {
        return y << 12 | (x + 8) << 6 | z + 8;
    }

    private Kind at(int x, int y, int z) {
        String b = put.getOrDefault(key(x, y, z), y + BOTTOM < 0 ? "deepslate" : "stone");
        return b.equals("air") ? null : Kind.of(b);
    }

    private List<Fill> find() {
        return FillFinder.find(this::at, BOTTOM, HEIGHT);
    }

    @Test
    void cobbleFromTheTopDownIntoTheDeepslate() {
        fill(5, -20, 5, 5, 40, 5, "cobblestone");
        List<Fill> found = find();
        assertEquals(1, found.size());
        Fill f = found.getFirst();
        assertEquals(61, f.depth());
        assertEquals("1\u00d71", f.size());
        assertEquals("cobblestone", f.block());
        assertTrue(f.made());
    }

    @Test
    void wideOnesAndStoneInDeepslate() {
        fill(3, -30, 4, 4, -10, 6, "stone");
        List<Fill> found = find();
        assertEquals(1, found.size());
        assertEquals("2\u00d73", found.getFirst().size());
        assertFalse(found.getFirst().made());
    }

    @Test
    void aMixOfBlocksIsStillOneHole() {
        fill(8, 0, 8, 8, 20, 8, "cobblestone");
        fill(8, 6, 8, 8, 9, 8, "oak_planks");
        assertEquals(1, find().size());
        assertEquals("cobblestone", find().getFirst().block());
    }

    @Test
    void naturesOwnShapesAreLeftAlone() {
        // A short tail of dirt, a vein that bulges, a room somebody built, and a shaft that's still open.
        fill(2, 20, 2, 2, 25, 2, "dirt");
        fill(6, 10, 6, 6, 24, 6, "granite");
        for (int y = 12; y < 24; y += 3) fill(7, y, 6, 7, y, 6, "granite");
        fill(10, 0, 10, 15, 10, 15, "cobblestone");
        fill(2, 0, 12, 2, 30, 12, "air");
        assertEquals(List.of(), find());
    }

    @Test
    void besideOpenSpaceNothingIsClaimed() {
        fill(5, 0, 5, 5, 20, 5, "cobblestone");
        fill(6, 0, 5, 6, 20, 5, "air");
        assertEquals(List.of(), find());
    }

    @Test
    void whatTheServerStrewsAboutIsRock() {
        Random random = new Random(3);
        for (int i = 0; i < 6000; i++) put.put(key(random.nextInt(16), 1 + random.nextInt(60), random.nextInt(16)), "mossy_cobblestone");
        var strewn = FillFinder.strewn(this::at, BOTTOM, 62);
        assertTrue(strewn.contains(Kind.of("mossy_cobblestone")));
        assertEquals(List.of(), FillFinder.find(FillFinder.without(this::at, strewn), BOTTOM, HEIGHT));
        // Something that isn't strewn still shows.
        fill(5, 5, 5, 5, 30, 5, "cobblestone");
        assertEquals(1, FillFinder.find(FillFinder.without(this::at, strewn), BOTTOM, HEIGHT).size());
    }
}
