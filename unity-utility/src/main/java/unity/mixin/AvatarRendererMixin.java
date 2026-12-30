package unity.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.UnityClient;
import unity.modules.render.GlassSkin;
import unity.players.moves.Figure;

/** Glass Skin, and Emotes and Walk Style: what your figure does in this frame, and what all of it does at once, such as jumping. */
@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"))
    private void unity$look(Avatar avatar, AvatarRenderState state, float partial, CallbackInfo ci) {
        Figure.look(state);
        if (UnityClient.ready()) UnityClient.get().modules.get(GlassSkin.class).wear((Entity) (Object) avatar, state);
    }

    @ModifyVariable(method = "renderHand", at = @At("HEAD"), argsOnly = true)
    private Identifier unity$arm(Identifier skin) {
        return UnityClient.ready() ? UnityClient.get().modules.get(GlassSkin.class).arm(skin) : skin;
    }

    @Inject(method = "scale(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V", at = @At("TAIL"))
    private void unity$stand(AvatarRenderState state, PoseStack pose, CallbackInfo ci) {
        Figure.stand(state, pose);
    }
}
