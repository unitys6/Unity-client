package unity.test.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.test.Meddling;

/** Draws over everything right before the interface goes to the screen. */
@Mixin(value = GameRenderer.class, priority = 20000)
abstract class OtherModMixin {
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;render(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;)V"))
    private void test$cover(DeltaTracker delta, boolean world, CallbackInfo ci, @Local GuiGraphics g) {
        if (!Meddling.cover) return;
        g.nextStratum();
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), 0xFFFF0000);
    }
}
