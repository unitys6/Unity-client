package unity.rendering;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.nio.ByteBuffer;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import unity.UnityClient;

/**
 * Many faces that stay as they are for a while, kept on the graphics card: drawing them is one call,
 * however many there are. They show through blocks. For the render thread.
 */
public final class WorldMesh {
    private static final RenderPipeline OVER = pipeline("world_mesh", DepthTestFunction.NO_DEPTH_TEST), BEHIND = pipeline("world_mesh_behind", DepthTestFunction.GREATER_DEPTH_TEST);

    private static RenderPipeline pipeline(String name, DepthTestFunction depth) {
        return RenderPipeline.builder(RenderPipelines.MATRICES_PROJECTION_SNIPPET)
            .withLocation(UnityClient.id("pipeline/" + name))
            .withVertexShader("core/position_color")
            .withFragmentShader("core/position_color")
            .withBlend(BlendFunction.TRANSLUCENT)
            .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS)
            .withDepthTestFunction(depth)
            .withDepthWrite(false)
            .withCull(false)
            .build();
    }

    private final boolean behind;
    private GpuBuffer corners;
    private int faces;
    private double x, y, z;

    public WorldMesh() {
        this(false);
    }

    /** @param behind only what blocks hide from the camera; what's in plain sight is left alone */
    public WorldMesh(boolean behind) {
        this.behind = behind;
    }

    /** @param data four corners a face, each three floats and four bytes of colour, relative to {@code x, y, z} */
    public void set(ByteBuffer data, int faces, double x, double y, double z) {
        clear();
        if (faces == 0) return;
        corners = RenderSystem.getDevice().createBuffer(() -> "Unity world mesh", GpuBuffer.USAGE_VERTEX, data);
        this.faces = faces;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public int faces() {
        return faces;
    }

    /** @param strength 0 to 1 */
    public void draw(Vec3 camera, float strength) {
        if (corners == null || strength <= 0) return;
        Matrix4f view = new Matrix4f(RenderSystem.getModelViewMatrix()).translate((float) (x - camera.x), (float) (y - camera.y), (float) (z - camera.z));
        var numbers = RenderSystem.getDynamicUniforms().writeTransform(view, new Vector4f(1, 1, 1, strength), new Vector3f(), new Matrix4f());
        var order = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
        GpuBuffer index = order.getBuffer(faces * 6);
        var over = RenderSystem.outputColorTextureOverride;
        var depth = RenderSystem.outputDepthTextureOverride;
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Unity world mesh",
            over != null ? over : UnityClient.mc().getMainRenderTarget().getColorTextureView(), OptionalInt.empty(), behind ? depth != null ? depth : UnityClient.mc().getMainRenderTarget().getDepthTextureView() : null, OptionalDouble.empty())) {
            pass.setPipeline(behind ? BEHIND : OVER);
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("DynamicTransforms", numbers);
            pass.setVertexBuffer(0, corners);
            pass.setIndexBuffer(index, order.type());
            pass.drawIndexed(0, 0, faces * 6, 1);
        }
    }

    public void clear() {
        if (corners != null) corners.close();
        corners = null;
        faces = 0;
    }
}
