package unity.rendering;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import java.util.OptionalInt;
import net.minecraft.client.renderer.RenderPipelines;
import unity.UnityClient;

/**
 * The world behind the interface, blurred, for {@link Canvas#glass}. Made at most once a frame, before anything
 * of the interface is drawn, and only for frames with glass in them.
 *
 * <p>The picture is halved four times and grown back twice ("dual Kawase"): a wide, smooth blur for a few
 * texture reads on a fraction of the screen's pixels.
 */
public final class Backdrop {
    private static final int LEVELS = 4, RESULT = 1;
    private static final RenderPipeline DOWN = pass("backdrop_down"), UP = pass("backdrop_up");
    private static final TextureTarget[] TARGETS = new TextureTarget[LEVELS];
    private static int width, height;
    private static boolean wanted;

    private Backdrop() {}

    private static RenderPipeline pass(String shader) {
        return RenderPipeline.builder(RenderPipelines.POST_PROCESSING_SNIPPET)
            .withLocation(UnityClient.id("pipeline/" + shader))
            .withVertexShader("core/screenquad")
            .withFragmentShader(UnityClient.id("core/" + shader))
            .withSampler("InSampler")
            .build();
    }

    /** Whether glass is see-through. Without the blur it's drawn as a plain, nearly solid panel. */
    static boolean on() {
        return UnityClient.get().options.blur.get();
    }

    /** The texture to read from, and a request to have it filled in this frame. */
    static GpuTextureView view() {
        RenderTarget main = UnityClient.mc().getMainRenderTarget();
        if (TARGETS[0] == null || main.width != width || main.height != height) {
            width = main.width;
            height = main.height;
            for (int i = 0; i < LEVELS; i++) {
                int w = Math.max(1, width >> i + 1), h = Math.max(1, height >> i + 1);
                if (TARGETS[i] == null) TARGETS[i] = new TextureTarget("Unity backdrop " + i, w, h, false);
                else TARGETS[i].resize(w, h);
            }
        }
        wanted = true;
        return TARGETS[RESULT].getColorTextureView();
    }

    /** Fills the texture. Called when the world is drawn and the interface isn't yet. */
    public static void update() {
        if (!wanted) return;
        wanted = false;
        GpuTextureView from = UnityClient.mc().getMainRenderTarget().getColorTextureView();
        for (int i = 0; i < LEVELS; i++) from = run(DOWN, from, TARGETS[i]);
        for (int i = LEVELS - 2; i >= RESULT; i--) from = run(UP, from, TARGETS[i]);
    }

    private static GpuTextureView run(RenderPipeline pipeline, GpuTextureView from, TextureTarget to) {
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Unity backdrop", to.getColorTextureView(), OptionalInt.empty())) {
            pass.setPipeline(pipeline);
            RenderSystem.bindDefaultUniforms(pass);
            pass.bindTexture("InSampler", from, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(0, 3);
        }
        return to.getColorTextureView();
    }
}
