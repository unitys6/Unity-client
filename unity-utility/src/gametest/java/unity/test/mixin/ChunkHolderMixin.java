package unity.test.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.BitSet;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import unity.test.Hiding;
import unity.test.StashSuite;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** While chunks are still on their way, the light of some is sent once more. What's held back stays held back there too. */
@Mixin(ChunkHolder.class)
abstract class ChunkHolderMixin {
    // A hidden floor also needs to stay hidden when lava flows after initial chunk delivery.
    @Inject(method = "blockChanged", at = @At("HEAD"), cancellable = true)
    private void unity$maskUpdates(BlockPos pos, CallbackInfoReturnable<Boolean> result) {
        if (StashSuite.maskingUpdates() && pos.getY() <= Hiding.TOP) result.setReturnValue(false);
    }

    @WrapOperation(method = "broadcastChanges", at = @At(value = "NEW", target = "(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/world/level/lighting/LevelLightEngine;Ljava/util/BitSet;Ljava/util/BitSet;)Lnet/minecraft/network/protocol/game/ClientboundLightUpdatePacket;"))
    private ClientboundLightUpdatePacket unity$hide(ChunkPos pos, LevelLightEngine light, BitSet sky, BitSet block, Operation<ClientboundLightUpdatePacket> original) {
        return original.call(pos, light, Hiding.light(light, sky), Hiding.light(light, block));
    }
}
