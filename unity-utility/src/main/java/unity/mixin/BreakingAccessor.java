package unity.mixin;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Which block you're breaking, and how far along it is. */
@Mixin(MultiPlayerGameMode.class)
public interface BreakingAccessor {
    @Accessor("destroyBlockPos")
    BlockPos unity$block();

    @Accessor("destroyProgress")
    float unity$progress();
}
