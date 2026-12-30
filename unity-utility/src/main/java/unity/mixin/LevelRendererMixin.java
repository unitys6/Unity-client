package unity.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Set;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.LevelRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.UnityClient;
import unity.modules.render.BlockHighlight;
import unity.modules.render.Esp;
import unity.modules.render.Pet;
import unity.modules.render.PlayerGlow;
import unity.rendering.Projector;
import unity.rendering.camera.CameraRig;

/** Notes the frame's matrices, so labels land exactly on what they name. */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @Shadow private RenderTarget entityOutlineTarget;

    @Shadow protected abstract boolean shouldShowEntityOutlines();

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void unity$matrices(GraphicsResourceAllocator allocator, DeltaTracker delta, boolean outline, Camera camera, Matrix4f view,
                                Matrix4f projection, Matrix4f culling, GpuBufferSlice fog, Vector4f fogColor, boolean sky, CallbackInfo ci) {
        Projector.capture(view, projection, camera.position(), fogColor);
    }

    /** ESP's glow: the entity is also drawn into Minecraft's outline picture, in its colour. */
    @WrapOperation(method = "extractVisibleEntities", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;extractEntity(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;"))
    private EntityRenderState unity$glowing(LevelRenderer self, Entity entity, float partial, Operation<EntityRenderState> original) {
        EntityRenderState state = original.call(self, entity, partial);
        if (UnityClient.ready()) {
            UnityClient.get().modules.get(Esp.class).glow(entity, state);
            UnityClient.get().modules.get(PlayerGlow.class).glow(entity, state);
        }
        return state;
    }

    /** The pet isn't in the world, so nothing but this draws it. */
    @Inject(method = "extractVisibleEntities", at = @At("TAIL"))
    private void unity$pet(Camera camera, Frustum frustum, DeltaTracker delta, LevelRenderState state, CallbackInfo ci) {
        if (UnityClient.ready()) UnityClient.get().modules.get(Pet.class).extract(delta.getGameTimeDeltaPartialTick(true));
    }

    @Inject(method = "submitEntities", at = @At("TAIL"))
    private void unity$pet(PoseStack pose, LevelRenderState state, SubmitNodeCollector out, CallbackInfo ci) {
        if (UnityClient.ready()) UnityClient.get().modules.get(Pet.class).submit(pose, state.cameraRenderState, out);
    }

    @Unique
    private static boolean unity$own() {
        return UnityClient.get().modules.get(Esp.class).glows() || UnityClient.get().modules.get(PlayerGlow.class).glows();
    }

    /** Unity's own light goes around the shapes, so Minecraft's outline isn't made. */
    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ShaderManager;getPostChain(Lnet/minecraft/resources/Identifier;Ljava/util/Set;)Lnet/minecraft/client/renderer/PostChain;"))
    private PostChain unity$noOutline(ShaderManager shaders, Identifier id, Set<Identifier> targets, Operation<PostChain> original) {
        return UnityClient.ready() && unity$own() ? null : original.call(shaders, id, targets);
    }

    @Inject(method = "doEntityOutline", at = @At("HEAD"), cancellable = true)
    private void unity$light(CallbackInfo ci) {
        if (!UnityClient.ready() || !unity$own()) return;
        ci.cancel();
        if (!shouldShowEntityOutlines()) return;
        // One picture holds everything that glows, so ESP's light goes around you as well.
        Esp esp = UnityClient.get().modules.get(Esp.class);
        if (esp.glows()) esp.light(entityOutlineTarget);
        else UnityClient.get().modules.get(PlayerGlow.class).light(entityOutlineTarget);
    }

    @Inject(method = "renderBlockOutline", at = @At("HEAD"), cancellable = true)
    private void unity$ownHighlight(MultiBufferSource.BufferSource buffers, PoseStack pose, boolean translucent, LevelRenderState state, CallbackInfo ci) {
        if (UnityClient.ready() && UnityClient.get().modules.get(BlockHighlight.class).replaces()) ci.cancel();
    }

    /** A camera that can be inside of blocks needs the world drawn the way a spectator gets it. */
    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isSpectator()Z"))
    private boolean unity$insideBlocks(LocalPlayer player, Operation<Boolean> original) {
        CameraRig rig = CameraRig.get();
        return original.call(player) || rig != null && rig.insideBlocks();
    }
}
