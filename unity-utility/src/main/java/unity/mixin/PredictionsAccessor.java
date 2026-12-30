package unity.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Where Minecraft keeps the blocks it shows although the server hasn't answered yet. Only read. */
@Mixin(ClientLevel.class)
public interface PredictionsAccessor {
    @Accessor("blockStatePredictionHandler")
    BlockStatePredictionHandler unity$predictions();
}
