package unity.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.WingsLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.players.moves.Figure;
import unity.rendering.wear.WearLayer;

/** Emotes and Walk Style: an elytra leans with the back it's on. Wings: they can take its place. */
@Mixin(WingsLayer.class)
public abstract class WingsLayerMixin {
    @Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/HumanoidRenderState;FF)V", at = @At("HEAD"), cancellable = true)
    private void unity$covered(PoseStack pose, SubmitNodeCollector out, int light, HumanoidRenderState state, float yaw, float pitch, CallbackInfo ci) {
        if (state instanceof AvatarRenderState player && WearLayer.covers(player)) ci.cancel();
    }

    @Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/HumanoidRenderState;FF)V",
        at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER))
    private void unity$back(PoseStack pose, SubmitNodeCollector out, int light, HumanoidRenderState state, float yaw, float pitch, CallbackInfo ci) {
        if (state instanceof AvatarRenderState player) Figure.back(player, pose);
    }
}
