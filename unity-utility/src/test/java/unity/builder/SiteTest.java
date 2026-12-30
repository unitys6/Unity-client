package unity.builder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class SiteTest {
    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Design sample() {
        Design.Maker m = new Design.Maker(3, 1, 2);
        m.fill(0, 0, 0, 2, 0, 1, Blocks.STONE.defaultBlockState());
        m.set(2, 0, 0, Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH));
        return m.make("x", "");
    }

    @Test
    void turnsItsBlocksAlong() {
        BlockPos c = new BlockPos(10, 64, -20);
        Site s = new Site(sample(), c, 1, false);
        assertEquals(2, s.wide);
        assertEquals(3, s.deep);
        // North-east becomes south-east, and what looked north looks east.
        BlockState stairs = s.piece(c.offset(1, 0, 2)).want();
        assertTrue(stairs.is(Blocks.OAK_STAIRS));
        assertEquals(Direction.EAST, stairs.getValue(StairBlock.FACING));
        Site half = new Site(sample(), c, 2, false);
        assertEquals(Direction.SOUTH, half.piece(c.offset(0, 0, 1)).want().getValue(StairBlock.FACING));
        Site mirror = new Site(sample(), c, 0, true);
        assertTrue(mirror.piece(c).want().is(Blocks.OAK_STAIRS));
        assertEquals(null, s.piece(c.offset(2, 0, 0)));
        for (int i = 0; i < s.size(); i++) assertEquals(i, s.index(s.pos(i)));
    }

    @Test
    void whatCountsAsTheSame() {
        BlockState stairs = Blocks.OAK_STAIRS.defaultBlockState(), slab = Blocks.OAK_SLAB.defaultBlockState(), candle = Blocks.CANDLE.defaultBlockState();
        assertEquals(Match.FREE, Match.of(Blocks.AIR.defaultBlockState(), stairs));
        assertEquals(Match.FREE, Match.of(Blocks.SHORT_GRASS.defaultBlockState(), stairs));
        assertEquals(Match.OTHER, Match.of(Blocks.STONE.defaultBlockState(), stairs));
        assertEquals(Match.SAME, Match.of(stairs.setValue(StairBlock.SHAPE, net.minecraft.world.level.block.state.properties.StairsShape.INNER_LEFT), stairs));
        assertEquals(Match.OTHER, Match.of(stairs.setValue(StairBlock.FACING, Direction.SOUTH), stairs));
        assertEquals(Match.PART, Match.of(slab, slab.setValue(SlabBlock.TYPE, SlabType.DOUBLE)));
        assertEquals(Match.OTHER, Match.of(slab.setValue(SlabBlock.TYPE, SlabType.TOP), slab));
        assertEquals(Match.PART, Match.of(candle, candle.setValue(CandleBlock.CANDLES, 3)));
        assertEquals(Match.OTHER, Match.of(candle.setValue(CandleBlock.CANDLES, 3), candle));
        assertEquals(Match.SAME, Match.of(Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.DIRT.defaultBlockState()));
        BlockState sign = Blocks.OAK_SIGN.defaultBlockState();
        assertEquals(Match.SAME, Match.of(sign.setValue(BlockStateProperties.ROTATION_16, 15), sign.setValue(BlockStateProperties.ROTATION_16, 1)));
        assertEquals(Match.OTHER, Match.of(sign.setValue(BlockStateProperties.ROTATION_16, 8), sign));
        assertTrue(Match.helps(slab, slab.setValue(SlabBlock.TYPE, SlabType.DOUBLE), slab.setValue(SlabBlock.TYPE, SlabType.DOUBLE)));
        assertFalse(Match.helps(slab, slab, slab.setValue(SlabBlock.TYPE, SlabType.DOUBLE)));
    }

    @Test
    void countsWhatItTakes() {
        Design.Maker m = new Design.Maker(4, 2, 1);
        m.set(0, 0, 0, Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE));
        m.set(1, 0, 0, Blocks.OAK_SLAB.defaultBlockState());
        BlockState door = Blocks.OAK_DOOR.defaultBlockState();
        m.set(2, 0, 0, door);
        m.set(2, 1, 0, door.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        m.set(3, 0, 0, Blocks.WATER.defaultBlockState());
        Site s = new Site(m.make("x", ""), BlockPos.ZERO, 0, false);
        var bill = Bill.of(s, i -> i == s.index(1, 0, 0), item -> item == Items.OAK_DOOR ? 1 : 0);
        assertEquals(2, bill.size());
        assertEquals(Items.OAK_SLAB, bill.getFirst().item());
        assertEquals(3, bill.getFirst().need());
        assertEquals(2, bill.getFirst().missing());
        assertEquals(1, bill.getLast().need());
        assertEquals(0, bill.getLast().missing());
        assertEquals(Piece.Kind.NEVER, s.piece(new BlockPos(3, 0, 0)).kind());
        assertEquals(Piece.Kind.ITSELF, s.piece(new BlockPos(2, 1, 0)).kind());
    }

    @Test
    void theStartersCanBeBuiltByHand() {
        for (Design d : Starters.all()) {
            Site s = new Site(d, BlockPos.ZERO, 0, false);
            for (int i = 0; i < s.size(); i++) assertFalse(s.piece(i).kind() == Piece.Kind.NEVER, d.name() + ": " + s.piece(i).want());
        }
    }
}
