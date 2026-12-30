package unity.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.modules.render.ClearView;

/** Clear View: what Minecraft lays over the whole view. */
@Mixin(ScreenEffectRenderer.class)
public abstract class ScreenEffectMixin {
    @Inject(method = "renderTex", at = @At("HEAD"), cancellable = true)
    private static void unity$block(TextureAtlasSprite sprite, PoseStack pose, MultiBufferSource buffers, CallbackInfo ci) {
        if (ClearView.hides(ClearView.BLOCKS)) ci.cancel();
    }

    @Inject(method = "renderWater", at = @At("HEAD"), cancellable = true)
    private static void unity$water(Minecraft mc, PoseStack pose, MultiBufferSource buffers, CallbackInfo ci) {
        if (ClearView.hides(ClearView.WATER)) ci.cancel();
    }

    @Inject(method = "renderFire", at = @At("HEAD"), cancellable = true)
    private static void unity$noFire(PoseStack pose, MultiBufferSource buffers, TextureAtlasSprite sprite, CallbackInfo ci) {
        if (ClearView.fire() <= 0) ci.cancel();
    }

    @WrapOperation(method = "renderFire", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V"))
    private static void unity$lowFire(PoseStack pose, float x, float y, float z, Operation<Void> original) {
        original.call(pose, x, y - (1 - ClearView.fire()) * 0.5f, z);
    }

    @Inject(method = "renderItemActivationAnimation", at = @At("HEAD"), cancellable = true)
    private void unity$totem(PoseStack pose, float partial, SubmitNodeCollector collector, CallbackInfo ci) {
        if (ClearView.hides(ClearView.TOTEM)) ci.cancel();
    }
}
