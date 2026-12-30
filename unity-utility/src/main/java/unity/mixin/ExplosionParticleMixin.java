package unity.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ExplosionParticleInfo;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.modules.render.ClearView;

/** Clear View: no white clouds from crystals, anchors, beds and TNT. The blast itself, its sound and its damage stay. */
@Mixin(ClientLevel.class)
public abstract class ExplosionParticleMixin {
    @Inject(method = "doAddParticle", at = @At("HEAD"), cancellable = true)
    private void unity$noCloud(ParticleOptions particle, boolean always, boolean minimal, double x, double y, double z, double dx, double dy, double dz, CallbackInfo ci) {
        if ((particle.getType() == ParticleTypes.EXPLOSION || particle.getType() == ParticleTypes.EXPLOSION_EMITTER) && ClearView.hides(ClearView.EXPLOSION)) ci.cancel();
    }

    /** The smoke and dust off the blocks that broke. */
    @Inject(method = "trackExplosionEffects", at = @At("HEAD"), cancellable = true)
    private void unity$noDust(Vec3 center, float radius, int blocks, WeightedList<ExplosionParticleInfo> particles, CallbackInfo ci) {
        if (ClearView.hides(ClearView.EXPLOSION)) ci.cancel();
    }
}
