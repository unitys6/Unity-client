package unity.rendering.effects;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import unity.rendering.Projector;

/** Shade in corners, the sun's shadows, and light from bright surfaces, worked out from the picture and its depth. */
public final class BouncePass {
    private static final RenderPipeline LIGHT = Passes.pipeline("bounce", "bounce").withSampler("InSampler").withSampler("DepthSampler").build();
    private static final RenderPipeline LAY = Passes.pipeline("bounced", "bounced").withSampler("InSampler").withSampler("LightSampler").withSampler("DepthSampler").build();
    private static TextureTarget copy, light;

    private BouncePass() {}

    /**
     * @param corners how dark corners get, 0 to 1
     * @param shadows how dark what stands in the sun's way makes things, 0 to 1
     * @param bounce  how much light bright surfaces pass on
     * @param reach   how far around each place it looks, in blocks
     * @param sun     towards it, or 0 0 0 when it doesn't shine
     */
    public static void apply(float corners, float shadows, float bounce, float reach, Vector3f sun) {
        RenderTarget main = Passes.main();
        copy = Passes.target(copy, "Unity light source", main.width, main.height);
        light = Passes.target(light, "Unity light", (main.width + 1) / 2, (main.height + 1) / 2);
        RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(main.getColorTexture(), copy.getColorTexture(), 0, 0, 0, 0, 0, main.width, main.height);
        Matrix4f back = Projector.back();
        var numbers = Passes.numbers(back, new Vector4f(corners, shadows, bounce, reach), sun, Projector.matrix());
        Passes.In depth = new Passes.In("DepthSampler", main.getDepthTextureView(), false), color = new Passes.In("InSampler", copy.getColorTextureView(), true);
        Passes.run(LIGHT, light.getColorTextureView(), numbers, color, depth);
        Passes.run(LAY, main.getColorTextureView(), numbers, color, new Passes.In("LightSampler", light.getColorTextureView(), false), depth);
    }
}
