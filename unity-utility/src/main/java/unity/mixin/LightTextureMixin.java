package unity.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.UnityClient;
import unity.modules.render.Fullbright;

/** Fullbright: the lightmap is drawn with a brighter Brightness than the slider allows. The option itself isn't touched. */
@Mixin(LightTexture.class)
public abstract class LightTextureMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow private boolean updateLightTexture;
    @Unique private double unity$shown = -1;

    @Inject(method = "updateLightTexture", at = @At("HEAD"))
    private void unity$redrawOnChange(float partialTick, CallbackInfo ci) {
        double wanted = unity$gamma();
        if (wanted != unity$shown) {
            unity$shown = wanted;
            updateLightTexture = true;
        }
    }

    @WrapOperation(method = "updateLightTexture", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;"))
    private Object unity$gamma(OptionInstance<?> option, Operation<Object> original) {
        double wanted = unity$gamma();
        return option == minecraft.options.gamma() && wanted >= 0 ? (Object) wanted : original.call(option);
    }

    /** The brightness to use, or -1 to leave it alone. */
    @Unique
    private static double unity$gamma() {
        return UnityClient.ready() ? UnityClient.get().modules.get(Fullbright.class).gamma() : -1;
    }
}
