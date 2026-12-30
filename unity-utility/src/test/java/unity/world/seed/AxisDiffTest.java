package unity.world.seed;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import unity.world.analysis.Masking;
import unity.world.chunks.BlockVolume;

class AxisDiffTest {
    private static BlockVolume sample(boolean turned) {
        var b = new BlockVolume.Builder(-64, 16);
        short rock = b.id("minecraft:deepslate");
        for (int i = 0; i < 4096; i++) b.set(i, rock);
        if (turned) b.turned(521);
        return b.build();
    }

    @Test void excludesNaturalAndMissing() {
        var now = sample(true);
        var mask = Masking.of(now);
        assertArrayEquals(new int[]{521}, AxisDiff.changed(sample(false), now, mask));
        assertEquals(0, AxisDiff.changed(now, now, mask).length);
        assertEquals(0, AxisDiff.changed(new BlockVolume.Builder(-64, 16).build(), now, mask).length);
        assertEquals(0, AxisDiff.changed(new BlockVolume.Builder(0, 16).build(), now, mask).length);
        var cache = new BlockVolume(now.minY, now.height, now.cells(), now.palette(), now.turned());
        assertEquals(0, AxisDiff.changed(cache, now, mask).length);
    }
}
