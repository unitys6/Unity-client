package unity.rendering.effects;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import java.util.OptionalInt;
import net.minecraft.client.renderer.RenderPipelines;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import unity.UnityClient;

/** What the full-screen effects have in common: one triangle over the whole picture and a handful of numbers for its shader. */
final class Passes {
    private Passes() {}

    /** A pipeline for a full-screen pass. The numbers arrive in Minecraft's own "DynamicTransforms" block. */
    static RenderPipeline.Builder pipeline(String name, String shader) {
        return RenderPipeline.builder(RenderPipelines.POST_PROCESSING_SNIPPET)
            .withLocation(UnityClient.id("pipeline/" + name))
            .withVertexShader("core/screenquad")
            .withFragmentShader(UnityClient.id("core/" + shader))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER);
    }

    /** Numbers for a shader: {@code first} is ModelViewMat, {@code color} ColorModulator, {@code three} ModelOffset, {@code last} TextureMat. */
    static GpuBufferSlice numbers(Matrix4f first, Vector4f color, Vector3f three, Matrix4f last) {
        return RenderSystem.getDynamicUniforms().writeTransform(first, color, three, last);
    }

    static GpuBufferSlice numbers(Vector4f color, Vector3f three, Matrix4f last) {
        return numbers(new Matrix4f(), color, three, last);
    }

    static Vector4f color(int argb) {
        return new Vector4f((argb >> 16 & 0xFF) / 255f, (argb >> 8 & 0xFF) / 255f, (argb & 0xFF) / 255f, (argb >>> 24) / 255f);
    }

    /** One texture to read, and how. */
    record In(String name, GpuTextureView view, boolean smooth) {}

    static void run(RenderPipeline pipeline, GpuTextureView to, GpuBufferSlice numbers, In... inputs) {
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Unity effect", to, OptionalInt.empty())) {
            pass.setPipeline(pipeline);
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("DynamicTransforms", numbers);
            for (In in : inputs) pass.bindTexture(in.name, in.view, RenderSystem.getSamplerCache().getClampToEdge(in.smooth ? FilterMode.LINEAR : FilterMode.NEAREST));
            pass.draw(0, 3);
        }
    }

    /** A picture of the given size to draw into, keeping the old one if it fits. */
    static TextureTarget target(TextureTarget old, String name, int width, int height) {
        width = Math.max(1, width);
        height = Math.max(1, height);
        if (old == null) return new TextureTarget(name, width, height, false);
        if (old.width != width || old.height != height) old.resize(width, height);
        return old;
    }

    static RenderTarget main() {
        return UnityClient.mc().getMainRenderTarget();
    }
}
