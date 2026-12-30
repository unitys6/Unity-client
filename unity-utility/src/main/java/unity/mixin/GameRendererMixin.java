package unity.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import unity.UnityClient;
import unity.modules.render.AspectRatio;
import unity.modules.render.ClearView;
import unity.modules.render.ColorGrading;
import unity.modules.render.Glow;
import unity.modules.render.MirrorGround;
import unity.modules.render.Shaders;
import unity.rendering.camera.CameraRig;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    /** Zoom. {@code world}: false for the hands, which keep their size. */
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void unity$zoom(Camera camera, float partial, boolean world, CallbackInfoReturnable<Float> cir) {
        CameraRig rig = CameraRig.get();
        if (rig == null || !world) return;
        float fov = rig.fov(cir.getReturnValueF());
        if (fov != cir.getReturnValueF()) cir.setReturnValue(fov);
    }

    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
    private void unity$steady(PoseStack pose, float partial, CallbackInfo ci) {
        if (ClearView.hides(ClearView.TILT)) ci.cancel();
    }

    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void unity$noHands(float partial, boolean sleeping, Matrix4f view, CallbackInfo ci) {
        CameraRig rig = CameraRig.get();
        if (rig != null && rig.hidesHands()) ci.cancel();
    }

    @Inject(method = "getProjectionMatrix(F)Lorg/joml/Matrix4f;", at = @At("RETURN"))
    private void unity$aspect(float fov, CallbackInfoReturnable<Matrix4f> cir) {
        AspectRatio.apply(cir.getReturnValue());
    }

    /** Right before the hands: the world is on the screen and nothing else. */
    @Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/Camera;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z)V", shift = At.Shift.AFTER))
    private void unity$gradeWorld(DeltaTracker delta, CallbackInfo ci) {
        if (!UnityClient.ready()) return;
        // Shade lies on the ground, which is then mirrored with it.
        UnityClient.get().modules.get(Shaders.class).apply();
        UnityClient.get().modules.get(MirrorGround.class).apply();
        UnityClient.get().modules.get(ColorGrading.class).apply(false);
    }

    @Inject(method = "renderItemInHand", at = @At("TAIL"))
    private void unity$glow(float partial, boolean sleeping, Matrix4f view, CallbackInfo ci) {
        if (UnityClient.ready()) UnityClient.get().modules.get(Glow.class).afterHands(sleeping);
    }
}
