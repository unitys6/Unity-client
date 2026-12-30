package unity.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** No creatures where there's no level for them: while the mod makes land from the seed. Without this it would be an error. */
@Mixin(EntityType.class)
public abstract class EntityTypeMixin {
    @Inject(method = "create(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/EntitySpawnReason;)Lnet/minecraft/world/entity/Entity;", at = @At("HEAD"), cancellable = true)
    private void unity$nowhere(Level level, EntitySpawnReason reason, CallbackInfoReturnable<Entity> cir) {
        if (level == null) cir.setReturnValue(null);
    }
}
