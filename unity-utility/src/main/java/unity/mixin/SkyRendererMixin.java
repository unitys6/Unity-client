package unity.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.world.level.MoonPhase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.UnityClient;
import unity.modules.render.Atmosphere;
import unity.modules.render.CustomSky;

/** Custom Sky paints over the place where Minecraft's sky would be; Atmosphere decides about its rain. */
@Mixin(SkyRenderer.class)
public abstract class SkyRendererMixin {
    @Unique
    private static CustomSky unity$sky() {
        if (!UnityClient.ready()) return null;
        CustomSky sky = UnityClient.get().modules.get(CustomSky.class);
        return sky.isEnabled() ? sky : null;
    }

    @Inject(method = {"renderSkyDisc", "renderEndSky"}, at = @At("HEAD"), cancellable = true)
    private void unity$sky(CallbackInfo ci) {
        CustomSky sky = unity$sky();
        if (sky == null) return;
        sky.paint();
        ci.cancel();
    }

    @Inject(method = {"renderSunriseAndSunset", "renderDarkDisc"}, at = @At("HEAD"), cancellable = true)
    private void unity$nothing(CallbackInfo ci) {
        if (unity$sky() != null) ci.cancel();
    }

    @Inject(method = "renderSunMoonAndStars", at = @At("HEAD"), cancellable = true)
    private void unity$bodies(PoseStack pose, float sun, float moon, float star, MoonPhase phase, float rain, float brightness, CallbackInfo ci) {
        CustomSky sky = unity$sky();
        if (sky != null && !sky.keepsBodies()) ci.cancel();
    }

    /** The painted sky has stars of its own. */
    @ModifyVariable(method = "renderSunMoonAndStars", at = @At("HEAD"), argsOnly = true, ordinal = 4)
    private float unity$stars(float brightness) {
        return unity$sky() == null ? brightness : 0;
    }

    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getRainLevel(F)F"))
    private float unity$rain(ClientLevel level, float partial, Operation<Float> original) {
        return Atmosphere.rain(original.call(level, partial));
    }
}
