package unity.rendering.effects;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import unity.rendering.Projector;

/**
 * Draws a whole sky, in every direction, before anything else of the world.
 *
 * <p>The clouds are costly to calculate and soft, so they're drawn at half size (540 lines at most) and enlarged.
 * Stars and the haze along the horizon are added at full size.
 */
public final class SkyPainter {
    private static final RenderPipeline CLOUDS = Passes.pipeline("sky_clouds", "sky_clouds").build(), SKY = Passes.pipeline("sky", "sky").withSampler("CloudSampler").build();
    private static TextureTarget clouds;

    private SkyPainter() {}

    /**
     * @param style 0 midnight, 1 aurora, 2 galaxy, 3 storm
     * @param haze the colour the world ends in, with how much of it lies along the horizon as its opacity
     * @param seconds how far the sky has moved
     * @param dark black below the horizon
     * @param planets how large they are, 1 for usual and 0 for none
     * @param falling whether stars fall
     */
    public static void paint(int style, int color, int second, int haze, float seconds, float brightness, float stars, boolean dark, float planets, boolean falling) {
        RenderTarget main = Passes.main();
        int lines = Math.min(540, main.height / 2);
        clouds = Passes.target(clouds, "Unity clouds", Math.round((float) lines * main.width / main.height), lines);
        Matrix4f back = Projector.back(), more = new Matrix4f().setColumn(0, Passes.color(second)).setColumn(1, Passes.color(haze)).setColumn(2, new Vector4f(seconds, brightness, stars, style)).setColumn(3, new Vector4f(planets, falling ? 1 : 0, 0, 0));
        Vector4f tone = Passes.color(color);
        Passes.run(CLOUDS, clouds.getColorTextureView(), numbers(back, tone, clouds.height, dark, more));
        Passes.run(SKY, main.getColorTextureView(), numbers(back, tone, main.height, dark, more), new Passes.In("CloudSampler", clouds.getColorTextureView(), true));
    }

    private static GpuBufferSlice numbers(Matrix4f back, Vector4f color, int height, boolean dark, Matrix4f more) {
        return Passes.numbers(back, color, new Vector3f(2 * Projector.tanHalfFov() / Math.max(1, height), dark ? 1 : 0, 0), more);
    }
}
