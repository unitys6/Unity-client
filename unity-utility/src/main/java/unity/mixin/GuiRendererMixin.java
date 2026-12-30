package unity.mixin;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.gui.render.state.GuiRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.UnityClient;
import unity.hud.HudRenderer;
import unity.modules.render.ColorGrading;
import unity.rendering.Backdrop;
import unity.rendering.Canvas;

@Mixin(GuiRenderer.class)
public abstract class GuiRendererMixin {
    @Shadow
    @Final
    GuiRenderState renderState;

    /**
     * The HUD. By now every part of the interface is lined up to be drawn, Minecraft's and other mods', so whatever is
     * added here is above it. Late (a high order), after mods that do the same.
     */
    @Inject(method = "render", at = @At("HEAD"), order = 5000)
    private void unity$hud(GpuBufferSlice fog, CallbackInfo ci) {
        if (UnityClient.ready() && UnityClient.mc().gameRenderer != null) HudRenderer.layer(new GuiGraphics(UnityClient.mc(), renderState, -1, -1), true);
    }

    /** The world is on the screen, the interface isn't yet: the moment to blur a copy for its glass. */
    @Inject(method = "render", at = @At("HEAD"))
    private void unity$backdrop(GpuBufferSlice fog, CallbackInfo ci) {
        if (UnityClient.ready()) UnityClient.get().modules.get(ColorGrading.class).apply(true);
        Backdrop.update();
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void unity$recycle(GpuBufferSlice fog, CallbackInfo ci) {
        Canvas.frameDone();
    }
}
