package unity.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.environment.AtmosphericFogEnvironment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import unity.modules.render.Atmosphere;

/** Atmosphere: fog as thick and as dark as its weather makes it. */
@Mixin(AtmosphericFogEnvironment.class)
public abstract class AtmosphericFogMixin {
    @WrapOperation(method = {"getBaseColor", "updateRainFogState"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getRainLevel(F)F"))
    private float unity$rain(ClientLevel level, float partial, Operation<Float> original) {
        return Atmosphere.rain(original.call(level, partial));
    }

    @WrapOperation(method = "getBaseColor", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getThunderLevel(F)F"))
    private float unity$thunder(ClientLevel level, float partial, Operation<Float> original) {
        return Atmosphere.thunder(original.call(level, partial));
    }
}
