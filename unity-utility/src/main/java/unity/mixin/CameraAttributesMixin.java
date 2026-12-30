package unity.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import unity.UnityClient;
import unity.modules.render.Atmosphere;

/** What the camera asks about light, sky and fog is answered for Atmosphere's time and weather. Clocks and everything else keep the real ones. */
@Mixin(targets = "net.minecraft.world.attribute.EnvironmentAttributeProbe$ValueProbe")
public abstract class CameraAttributesMixin {
    @WrapOperation(method = "getValueFromLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;environmentAttributes()Lnet/minecraft/world/attribute/EnvironmentAttributeSystem;"))
    private EnvironmentAttributeSystem unity$own(Level level, Operation<EnvironmentAttributeSystem> original) {
        EnvironmentAttributeSystem real = original.call(level);
        return level instanceof ClientLevel client && UnityClient.ready() ? UnityClient.get().modules.get(Atmosphere.class).attributes(client, real) : real;
    }
}
