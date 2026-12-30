package unity.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.nio.ByteBuffer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.world.level.material.FogType;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import unity.rendering.effects.Fog;

/** Colour and distance of the fog, for Atmosphere, Custom Sky and Clear View. */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
    @Shadow
    private FogType getFogType(Camera camera) {
        throw new AssertionError();
    }

    @Inject(method = "computeFogColor", at = @At("RETURN"), cancellable = true)
    private void unity$color(Camera camera, float partial, ClientLevel level, int distance, float darken, CallbackInfoReturnable<Vector4f> cir) {
        cir.setReturnValue(Fog.color(cir.getReturnValue(), getFogType(camera)));
    }

    @WrapOperation(method = "setupFog", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/fog/FogRenderer;updateBuffer(Ljava/nio/ByteBuffer;ILorg/joml/Vector4f;FFFFFF)V"))
    private void unity$distance(FogRenderer self, ByteBuffer buffer, int at, Vector4f color, float start, float end, float edgeStart, float edgeEnd, float sky, float clouds, Operation<Void> original, @Local(argsOnly = true) Camera camera) {
        float[] d = Fog.distances(getFogType(camera), start, end, edgeStart, edgeEnd, sky, clouds);
        original.call(self, buffer, at, color, d[0], d[1], d[2], d[3], d[4], d[5]);
    }
}
