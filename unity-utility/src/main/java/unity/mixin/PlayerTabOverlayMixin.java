package unity.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.hud.PlayerListArea;

/** Notes where the list of players is, so that the HUD isn't drawn over it. */
@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void unity$begin(GuiGraphics g, int width, Scoreboard scoreboard, Objective objective, CallbackInfo ci) {
        PlayerListArea.begin();
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;fill(IIIII)V"))
    private void unity$box(GuiGraphics g, int x1, int y1, int x2, int y2, int color, Operation<Void> original) {
        PlayerListArea.box(x1, y1, x2, y2);
        original.call(g, x1, y1, x2, y2, color);
    }
}
