package unity.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.TotemParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import unity.UnityClient;
import unity.modules.render.CustomTotems;

/** Custom Totems: Minecraft's own particles in the colours of the totem. */
@Mixin(TotemParticle.Provider.class)
public abstract class TotemParticleMixin {
    @Inject(method = "createParticle(Lnet/minecraft/core/particles/SimpleParticleType;Lnet/minecraft/client/multiplayer/ClientLevel;DDDDDDLnet/minecraft/util/RandomSource;)Lnet/minecraft/client/particle/Particle;", at = @At("RETURN"), cancellable = true)
    private void unity$color(SimpleParticleType type, ClientLevel level, double x, double y, double z, double dx, double dy, double dz, RandomSource random, CallbackInfoReturnable<Particle> cir) {
        if (!UnityClient.ready()) return;
        CustomTotems totems = UnityClient.get().modules.get(CustomTotems.class);
        if (totems.noParticles()) {
            cir.setReturnValue(null);
            return;
        }
        int color = totems.particle(random.nextDouble());
        if (color >= 0 && cir.getReturnValue() instanceof SingleQuadParticle p) p.setColor((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f);
    }
}
