package unity.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.UnityClient;
import unity.hud.HudRenderer;

/** The HUD's lower layer. The upper one is in {@link GuiRendererMixin}. */
@Mixin(value = GameRenderer.class, priority = 9000)
public abstract class HudMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void unity$frame(DeltaTracker delta, boolean world, CallbackInfo ci) {
        if (UnityClient.ready()) HudRenderer.frame(delta, world);
    }

    /** Not required: another mod may have put something else in place of this call. The upper layer then has it all. */
    @Inject(method = "render", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V", shift = At.Shift.AFTER))
    private void unity$under(DeltaTracker delta, boolean world, CallbackInfo ci, @Local GuiGraphics g) {
        if (UnityClient.ready()) HudRenderer.layer(g, false);
    }
}
