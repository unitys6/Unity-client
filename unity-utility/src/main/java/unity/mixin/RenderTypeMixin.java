package unity.mixin;

import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import unity.UnityClient;
import unity.modules.render.Glint;

@Mixin(RenderType.class)
abstract class RenderTypeMixin {
    /** The glint's shader multiplies its texture with this colour, which is always white otherwise. */
    @ModifyArg(method = "draw", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/DynamicUniforms;writeTransform(Lorg/joml/Matrix4fc;Lorg/joml/Vector4fc;Lorg/joml/Vector3fc;Lorg/joml/Matrix4fc;)Lcom/mojang/blaze3d/buffers/GpuBufferSlice;"), index = 1)
    private Vector4fc unity$glint(Vector4fc white) {
        if (((RenderType) (Object) this).pipeline() != RenderPipelines.GLINT || !UnityClient.ready()) return white;
        Vector4f tint = UnityClient.get().modules.get(Glint.class).tint();
        return tint == null ? white : tint;
    }
}
