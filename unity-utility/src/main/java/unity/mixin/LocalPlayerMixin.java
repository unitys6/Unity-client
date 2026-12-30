package unity.mixin;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import unity.UnityClient;
import unity.modules.movement.SafeWalk;

/** SafeWalk: Minecraft's own edge check, which sneaking uses, also runs while walking. */
@Mixin(Player.class)
public abstract class LocalPlayerMixin {
    @Inject(method = "isStayingOnGroundSurface", at = @At("HEAD"), cancellable = true)
    private void unity$safeWalk(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof LocalPlayer && UnityClient.ready() && UnityClient.get().modules.get(SafeWalk.class).holdsEdges()) cir.setReturnValue(true);
    }
}
