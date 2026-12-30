package unity.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.UnityClient;
import unity.modules.player.Effects;
import unity.modules.render.ClearView;
import unity.modules.render.Crosshair;
import unity.modules.utility.FakeStats;

@Mixin(Gui.class)
public abstract class GuiMixin {
    @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true)
    private void unity$customCrosshair(GuiGraphics g, DeltaTracker delta, CallbackInfo ci) {
        if (UnityClient.ready() && (UnityClient.get().modules.get(Crosshair.class).isEnabled() || UnityClient.get().camera.besideYou())) ci.cancel();
    }

    @Inject(method = "renderTextureOverlay", at = @At("HEAD"), cancellable = true)
    private void unity$overlay(GuiGraphics g, Identifier texture, float strength, CallbackInfo ci) {
        if (ClearView.hides(texture.getPath().contains("powder_snow") ? ClearView.FROST : ClearView.PUMPKIN)) ci.cancel();
    }

    @Inject(method = "renderVignette", at = @At("HEAD"), cancellable = true)
    private void unity$vignette(GuiGraphics g, Entity viewer, CallbackInfo ci) {
        if (ClearView.hides(ClearView.VIGNETTE)) ci.cancel();
    }

    @Inject(method = {"renderPortalOverlay", "renderConfusionOverlay"}, at = @At("HEAD"), cancellable = true)
    private void unity$portal(GuiGraphics g, float strength, CallbackInfo ci) {
        if (ClearView.hides(ClearView.PORTAL)) ci.cancel();
    }

    /** Fake Stats: what's above the lines. */
    @ModifyExpressionValue(method = "displayScoreboardSidebar", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/scores/Objective;getDisplayName()Lnet/minecraft/network/chat/Component;"))
    private Component unity$title(Component real) {
        return FakeStats.title(real);
    }

    /** Fake Stats: a line of the sidebar, before it's measured and drawn. */
    @ModifyExpressionValue(method = "method_55439", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/scores/PlayerTeam;formatNameForTeam(Lnet/minecraft/world/scores/Team;Lnet/minecraft/network/chat/Component;)Lnet/minecraft/network/chat/MutableComponent;"))
    private MutableComponent unity$line(MutableComponent real) {
        Component shown = FakeStats.line(real);
        return shown == real ? real : (MutableComponent) shown;
    }

    @ModifyExpressionValue(method = "method_55439", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/scores/PlayerScoreEntry;formatValue(Lnet/minecraft/network/chat/numbers/NumberFormat;)Lnet/minecraft/network/chat/MutableComponent;"))
    private MutableComponent unity$number(MutableComponent real) {
        Component shown = FakeStats.number(real);
        return shown == real ? real : (MutableComponent) shown;
    }

    @Inject(method = "renderEffects", at = @At("HEAD"), cancellable = true)
    private void unity$ownEffects(GuiGraphics g, DeltaTracker delta, CallbackInfo ci) {
        if (UnityClient.ready() && UnityClient.get().modules.get(Effects.class).replaces()) ci.cancel();
    }
}
