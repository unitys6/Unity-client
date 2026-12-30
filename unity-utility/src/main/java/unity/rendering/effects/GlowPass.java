package unity.rendering.effects;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import unity.gui.themes.Theme;

/**
 * Light around shapes: a crisp line along the edge and a soft glow outside of it.
 *
 * <p>The shapes come from what Minecraft has drawn anyway. Right after your hands are drawn, the depth buffer holds
 * nothing but them; entities that glow are drawn once more, in one colour each, into Minecraft's outline picture.
 * That is shrunk to half size, blurred along both axes and laid over the world.
 */
public final class GlowPass {
    /**
     * @param color of the light; for entities white, as each has its own
     * @param second the colour it flows into, or the same for a steady one
     * @param line width of the edge line in pixels on a 1080p screen
     * @param size how far the glow reaches, likewise
     * @param strength of the glow, 0 to 1
     * @param fill how strongly the shape itself is tinted, 0 to 1
     */
    public record Look(int color, int second, float line, float size, float strength, float fill) {}

    private static final RenderPipeline
        HANDS = Passes.pipeline("glow_hands", "glow_shape").withShaderDefine("DEPTH").withSampler("ShapeSampler").build(),
        ENTITIES = Passes.pipeline("glow_entities", "glow_shape").withSampler("ShapeSampler").build(),
        BLUR = Passes.pipeline("glow_blur", "glow_blur").withSampler("InSampler").build(),
        LIGHT_HANDS = Passes.pipeline("glow_light_hands", "glow_light").withShaderDefine("DEPTH").withSampler("ShapeSampler").withSampler("GlowSampler").withBlend(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA).build(),
        LIGHT_ENTITIES = Passes.pipeline("glow_light_entities", "glow_light").withSampler("ShapeSampler").withSampler("GlowSampler").withBlend(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA).build();
    private static final Vector4f WHITE = new Vector4f(1);
    private static TextureTarget one, two;

    private GlowPass() {}

    /** Around what's in the depth buffer; for the moment the hands are the only thing in there. */
    public static void hands(Look look) {
        light(HANDS, LIGHT_HANDS, new Passes.In("ShapeSampler", Passes.main().getDepthTextureView(), false), look);
    }

    /** Around the shapes in a picture, each in its own colour. */
    public static void entities(RenderTarget shapes, Look look) {
        light(ENTITIES, LIGHT_ENTITIES, new Passes.In("ShapeSampler", shapes.getColorTextureView(), false), look);
    }

    private static void light(RenderPipeline shape, RenderPipeline light, Passes.In shapes, Look look) {
        RenderTarget main = Passes.main();
        float px = Math.max(0.6f, main.height / 1080f);
        one = Passes.target(one, "Unity glow 1", main.width / 2, main.height / 2);
        two = Passes.target(two, "Unity glow 2", main.width / 2, main.height / 2);
        Matrix4f none = new Matrix4f();
        if (look.strength > 0 && look.size > 0) {
            // Half the pixels, so half the distance.
            float reach = look.size * px / 2;
            Passes.run(shape, one.getColorTextureView(), Passes.numbers(WHITE, new Vector3f(), none), shapes);
            Passes.run(BLUR, two.getColorTextureView(), Passes.numbers(WHITE, new Vector3f(reach / one.width, 0, 0), none), new Passes.In("InSampler", one.getColorTextureView(), true));
            Passes.run(BLUR, one.getColorTextureView(), Passes.numbers(WHITE, new Vector3f(0, reach / one.height, 0), none), new Passes.In("InSampler", two.getColorTextureView(), true));
        }
        Vector4f second = Passes.color(look.second);
        // Second colour, then: seconds for the flow, whether there is one, the picture's shape.
        Matrix4f more = new Matrix4f().setColumn(0, second).setColumn(1, new Vector4f((System.currentTimeMillis() % 100_000) / 1000f, look.second == look.color ? 0 : 1, (float) main.width / main.height, 0));
        Passes.run(light, main.getColorTextureView(), Passes.numbers(Passes.color(look.color), new Vector3f(look.line * px, look.size > 0 ? look.strength : 0, look.fill), more), shapes, new Passes.In("GlowSampler", one.getColorTextureView(), true));
    }

    /** The ordinary look: the theme's light blue. */
    public static Look plain() {
        return new Look(Theme.accent2(), Theme.accent2(), 2, 14, 0.8f, 0);
    }
}
