package unity.mixin;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import unity.UnityClient;
import unity.modules.render.NameTags;

/** Hides Minecraft's own name label where NameTags draws one. */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
    @Inject(method = "getNameTag", at = @At("HEAD"), cancellable = true)
    private void unity$replaceNameTag(Entity entity, CallbackInfoReturnable<Component> cir) {
        if (UnityClient.ready() && UnityClient.get().modules.get(NameTags.class).replaces(entity)) cir.setReturnValue(null);
    }
}
