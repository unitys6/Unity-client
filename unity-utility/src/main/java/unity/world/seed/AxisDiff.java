package unity.world.seed;

import java.util.Arrays;
import java.util.BitSet;
import unity.world.analysis.Masking;
import unity.world.chunks.BlockVolume;

/** Compare only known deepslate in both volumes. Reject bulk rotation in substituted terrain. */
public final class AxisDiff {
    private AxisDiff() {}

    public static int[] changed(BlockVolume land, BlockVolume now, Masking mask) {
        if (land.minY != now.minY || land.height != now.height || now.turned().length > 128) return new int[0];
        BitSet natural = new BitSet();
        for (int cell : land.turned()) natural.set(cell);
        return Arrays.stream(now.turned())
            .filter(i -> !mask.notOpen(i) && !mask.swapped(i) && !natural.get(i))
            .filter(i -> "minecraft:deepslate".equals(land.palette()[land.cells()[i]])
                && "minecraft:deepslate".equals(now.palette()[now.cells()[i]]))
            .toArray();
    }
}
