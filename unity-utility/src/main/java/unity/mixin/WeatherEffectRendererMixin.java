package unity.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import unity.modules.render.Atmosphere;

/** Atmosphere: the rain you see and hear. The world itself keeps its weather, so a riptide trident still works by the real one. */
@Mixin(WeatherEffectRenderer.class)
public abstract class WeatherEffectRendererMixin {
    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getRainLevel(F)F"))
    private float unity$drops(Level level, float partial, Operation<Float> original) {
        return Atmosphere.rain(original.call(level, partial));
    }

    @WrapOperation(method = "tickRainParticles", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getRainLevel(F)F"))
    private float unity$splashes(ClientLevel level, float partial, Operation<Float> original) {
        return Atmosphere.rain(original.call(level, partial));
    }
}
