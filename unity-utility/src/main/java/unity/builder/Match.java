package unity.builder;

import java.util.Set;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Whether what's there is what the design wants. Only what you decide by placing a block counts, not what follows by itself. */
public enum Match {
    /** Nothing's there that would be in the way. */
    FREE,
    /** The right block, but more of it goes in there: half a double slab, one candle of three. */
    PART,
    SAME,
    /** Another block, or the right one turned the wrong way. */
    OTHER;

    /** What you choose with where you click and which way you look. Fences joining up or a lamp being lit isn't among it, nor which way a door opens: its neighbours can decide that. */
    private static final Set<String> CHOSEN = Set.of("axis", "facing", "half", "type", "face", "hanging", "vertical_direction", "orientation", "part", "rotation");
    /** How many of them are in one block. */
    static final Set<String> COUNTS = Set.of("layers", "candles", "pickles", "eggs", "flower_amount", "segment_amount");
    /** Signs, heads and banners turn in sixteenths. So far off still looks right. */
    private static final int LEANING = 2;

    public static Match of(BlockState have, BlockState want) {
        if (have == want) return SAME;
        if (!have.is(want.getBlock())) {
            if (earth(have) && earth(want)) return SAME;
            return have.canBeReplaced() ? FREE : OTHER;
        }
        boolean part = false;
        for (Property<?> p : want.getProperties()) {
            String name = p.getName();
            if (COUNTS.contains(name) && p instanceof IntegerProperty n) {
                int has = have.getValue(n), wants = want.getValue(n);
                if (has > wants) return OTHER;
                part |= has < wants;
            } else if (CHOSEN.contains(name) && !have.getValue(p).equals(want.getValue(p))) {
                if (want.getBlock() instanceof ChestBlock && name.equals("type")) continue;
                if (name.equals("type") && want.getValue(p) == SlabType.DOUBLE) {
                    part = true;
                    continue;
                }
                if (p == BlockStateProperties.ROTATION_16) {
                    int off = Math.floorMod(have.getValue(BlockStateProperties.ROTATION_16) - want.getValue(BlockStateProperties.ROTATION_16), 16);
                    if (Math.min(off, 16 - off) <= LEANING) continue;
                }
                return OTHER;
            }
        }
        return part ? PART : SAME;
    }

    /** Whether that would be a step to the block that's wanted, coming from what's there. */
    public static boolean helps(BlockState now, BlockState next, BlockState want) {
        Match after = of(next, want);
        return after == SAME || after == PART && (of(now, want) != PART || amount(next) > amount(now));
    }

    /** How many items are in a block like that. */
    public static int amount(BlockState s) {
        for (Property<?> p : s.getProperties()) {
            if (COUNTS.contains(p.getName()) && p instanceof IntegerProperty n) return s.getValue(n);
            if (p.getName().equals("type") && s.getValue(p) == SlabType.DOUBLE) return 2;
        }
        return 1;
    }

    /** Grass grows over dirt, and dies under blocks, all by itself. */
    static boolean earth(BlockState s) {
        Block b = s.getBlock();
        return b == Blocks.DIRT || b == Blocks.GRASS_BLOCK;
    }
}
