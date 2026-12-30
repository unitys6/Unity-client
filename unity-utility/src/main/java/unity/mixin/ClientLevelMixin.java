package unity.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.UnityClient;
import unity.events.Events;
import unity.modules.render.BreakAnimation;

@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin {
    @Inject(method = "setServerVerifiedBlockState", at = @At("HEAD"))
    private void unity$blockChange(BlockPos pos, BlockState after, int flags, CallbackInfo ci) {
        if (!UnityClient.ready()) return;
        if (UnityClient.get().events.hasListeners(Events.BlockSent.class)) UnityClient.get().events.post(new Events.BlockSent(pos.immutable(), after));
        if (!UnityClient.get().events.hasListeners(Events.BlockChange.class)) return;
        BlockState before = ((ClientLevel) (Object) this).getBlockState(pos);
        if (before != after) UnityClient.get().events.post(new Events.BlockChange(pos.immutable(), before, after));
    }

    @Inject(method = "addDestroyBlockEffect", at = @At("HEAD"), cancellable = true)
    private void unity$break(BlockPos pos, BlockState state, CallbackInfo ci) {
        if (UnityClient.ready() && UnityClient.get().modules.get(BreakAnimation.class).broke(pos, state)) ci.cancel();
    }

    @Inject(method = "removeEntity", at = @At("HEAD"))
    private void unity$entityRemoved(int id, Entity.RemovalReason reason, CallbackInfo ci) {
        if (!UnityClient.ready()) return;
        Entity entity = ((ClientLevel) (Object) this).getEntity(id);
        if (entity != null) UnityClient.get().events.post(new Events.EntityRemoved(entity));
    }
}
