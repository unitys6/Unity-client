package unity.rendering;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import unity.UnityClient;
import unity.rendering.fonts.FontAtlas;

/**
 * A run of {@link Canvas} drawing, handed to Minecraft as one GUI element. Shapes, icons and text share
 * a pipeline and texture, so however much a screen draws, it's one draw call per batch and paint order
 * is exactly call order. Batches are recycled after each frame.
 */
final class CanvasBatch implements GuiElementRenderState {
    private static final VertexFormat FORMAT = VertexFormat.builder()
        .add("Position", VertexFormatElement.POSITION)
        .add("UV0", VertexFormatElement.UV0)
        .add("Color", VertexFormatElement.COLOR)
        .add("UV1", VertexFormatElement.UV1)
        .add("UV2", VertexFormatElement.UV2)
        .add("LineWidth", VertexFormatElement.LINE_WIDTH)
        .build();
    static final RenderPipeline PIPELINE = RenderPipeline.builder(RenderPipelines.MATRICES_PROJECTION_SNIPPET, RenderPipelines.GLOBALS_SNIPPET)
        .withLocation(UnityClient.id("pipeline/ui"))
        .withVertexShader(UnityClient.id("core/ui"))
        .withFragmentShader(UnityClient.id("core/ui"))
        .withSampler("Sampler0")
        .withSampler("Sampler1")
        .withBlend(BlendFunction.TRANSLUCENT)
        .withVertexFormat(FORMAT, VertexFormat.Mode.QUADS)
        .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
        .withDepthWrite(false)
        .withCull(false)
        .build();

    private static final List<CanvasBatch> FREE = new ArrayList<>();
    private static final List<CanvasBatch> USED = new ArrayList<>();

    /** Per vertex: x, y (GUI units), u, v, colour bits. */
    float[] vertices = new float[5 * 4 * 256];
    /** Per quad: half width, half height, two parameters (all in eighths of a pixel), mode. */
    short[] shapes = new short[5 * 256];
    int quads;
    /** Whether anything in it shows the blurred world. */
    boolean glass;
    private float minX, minY, maxX, maxY;
    private ScreenRectangle bounds;
    private TextureSetup texture;

    static CanvasBatch take() {
        CanvasBatch batch = FREE.isEmpty() ? new CanvasBatch() : FREE.removeLast();
        USED.add(batch);
        batch.quads = 0;
        batch.glass = false;
        batch.minX = batch.minY = Float.MAX_VALUE;
        batch.maxX = batch.maxY = -Float.MAX_VALUE;
        return batch;
    }

    /** Minecraft has drawn the frame: every batch can be used again. */
    static void recycle() {
        FREE.addAll(USED);
        USED.clear();
        while (FREE.size() > 24) FREE.removeLast();
    }

    /** Starts a quad with its shape; four {@link #vertex} calls must follow. */
    void quad(int halfW, int halfH, int p0, int p1, int mode) {
        if (quads * 5 + 5 > shapes.length) {
            shapes = Arrays.copyOf(shapes, shapes.length * 2);
            vertices = Arrays.copyOf(vertices, vertices.length * 2);
        }
        int o = quads * 5;
        shapes[o] = (short) halfW;
        shapes[o + 1] = (short) halfH;
        shapes[o + 2] = (short) p0;
        shapes[o + 3] = (short) p1;
        shapes[o + 4] = (short) mode;
        quads++;
    }

    void vertex(int corner, float x, float y, float u, float v, int color) {
        int o = ((quads - 1) * 4 + corner) * 5;
        vertices[o] = x;
        vertices[o + 1] = y;
        vertices[o + 2] = u;
        vertices[o + 3] = v;
        vertices[o + 4] = Float.intBitsToFloat(color);
        minX = Math.min(minX, x);
        minY = Math.min(minY, y);
        maxX = Math.max(maxX, x);
        maxY = Math.max(maxY, y);
    }

    void finish() {
        texture = FontAtlas.texture(glass ? Backdrop.view() : null);
        int x = (int) Math.floor(minX), y = (int) Math.floor(minY);
        bounds = new ScreenRectangle(x, y, Math.max(1, (int) Math.ceil(maxX) - x), Math.max(1, (int) Math.ceil(maxY) - y));
    }

    @Override
    public void buildVertices(VertexConsumer out) {
        for (int q = 0; q < quads; q++) {
            int s = q * 5;
            for (int i = 0; i < 4; i++) {
                int o = (q * 4 + i) * 5;
                out.addVertex(vertices[o], vertices[o + 1], 0).setUv(vertices[o + 2], vertices[o + 3]).setColor(Float.floatToRawIntBits(vertices[o + 4]))
                    .setUv1(shapes[s], shapes[s + 1]).setUv2(shapes[s + 2], shapes[s + 3]).setLineWidth(shapes[s + 4]);
            }
        }
    }

    @Override
    public RenderPipeline pipeline() {
        return PIPELINE;
    }

    @Override
    public TextureSetup textureSetup() {
        return texture;
    }

    @Override
    public ScreenRectangle scissorArea() {
        return null;
    }

    @Override
    public ScreenRectangle bounds() {
        return bounds;
    }
}
