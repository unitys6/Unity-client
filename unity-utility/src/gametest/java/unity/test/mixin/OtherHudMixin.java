package unity.test.mixin;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.test.Meddling;

/** Replaces Minecraft's HUD with nothing. */
@Mixin(Gui.class)
abstract class OtherHudMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void test$cancel(GuiGraphics g, DeltaTracker delta, CallbackInfo ci) {
        if (Meddling.cancel) ci.cancel();
    }
}
