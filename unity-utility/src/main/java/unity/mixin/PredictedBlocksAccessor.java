package unity.mixin;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The places the server still has to answer about. Only read. */
@Mixin(BlockStatePredictionHandler.class)
public interface PredictedBlocksAccessor {
    @Accessor("serverVerifiedStates")
    Long2ObjectOpenHashMap<?> unity$waiting();
}
