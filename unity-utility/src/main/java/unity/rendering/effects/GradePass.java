package unity.rendering.effects;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Changes the colours of what's on the screen so far. */
public final class GradePass {
    private static final RenderPipeline GRADE = Passes.pipeline("grade", "grade").withSampler("InSampler").build();
    private static TextureTarget copy;

    private GradePass() {}

    /**
     * @param tint laid over everything, as strongly as its alpha
     * @param tone saturation, contrast and brightness, 1 for unchanged
     * @param more in its first column: warmth (-1 to 1), then how dark the corners get (0 to 1)
     */
    public static void apply(Vector4f tint, Vector3f tone, Matrix4f more) {
        RenderTarget main = Passes.main();
        copy = Passes.target(copy, "Unity grading", main.width, main.height);
        RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(main.getColorTexture(), copy.getColorTexture(), 0, 0, 0, 0, 0, main.width, main.height);
        Passes.run(GRADE, main.getColorTextureView(), Passes.numbers(tint, tone, more), new Passes.In("InSampler", copy.getColorTextureView(), false));
    }
}
