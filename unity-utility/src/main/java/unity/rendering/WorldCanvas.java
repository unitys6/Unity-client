package unity.rendering;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.Set;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import unity.UnityClient;
import unity.gui.themes.Theme;
import unity.modules.render.LinesOff;

/**
 * Unity's drawing in the world: soft-edged lines of constant width on screen, and flat faces. Everything
 * in a frame goes into two meshes (hidden by blocks, or seen through them), each drawn once.
 *
 * <p>Positions are world coordinates. Lines are quads turned to face the camera, so they look the same
 * on every graphics driver.
 */
public final class WorldCanvas {
    private static final class Layer {
        private final RenderType type;
        private final ByteBufferBuilder memory = new ByteBufferBuilder(64 * 1024);
        private BufferBuilder builder;

        /** @param solid whether what's drawn hides what is behind it, also within the layer */
        Layer(String name, DepthTestFunction depth, boolean solid) {
            RenderPipeline pipeline = RenderPipeline.builder(RenderPipelines.MATRICES_PROJECTION_SNIPPET)
                .withLocation(UnityClient.id("pipeline/world_" + name))
                .withVertexShader("core/position_color")
                .withFragmentShader("core/position_color")
                .withBlend(BlendFunction.TRANSLUCENT)
                .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS)
                .withDepthTestFunction(depth)
                .withDepthWrite(solid)
                .withCull(false)
                .build();
            type = RenderType.create("unity_" + name, RenderSetup.builder(pipeline).createRenderSetup());
        }

        void vertex(float x, float y, float z, int color) {
            if (builder == null) builder = new BufferBuilder(memory, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            builder.addVertex(x, y, z).setColor(color);
        }

        void draw() {
            if (builder == null) return;
            MeshData mesh = builder.build();
            builder = null;
            if (mesh != null) type.draw(mesh);
        }

        void drop() {
            if (builder == null) return;
            MeshData mesh = builder.build();
            builder = null;
            if (mesh != null) mesh.close();
        }
    }

    private static WorldCanvas instance;
    /** Pieces of blocks, lit and in fog like the world itself. */
    @SuppressWarnings("deprecation")
    private static final class Textured {
        private final RenderType type = RenderType.create("unity_pieces", RenderSetup.builder(RenderPipelines.OPAQUE_PARTICLE).withTexture("Sampler0", TextureAtlas.LOCATION_BLOCKS).useLightmap().createRenderSetup());
        private final ByteBufferBuilder memory = new ByteBufferBuilder(16 * 1024);
        private BufferBuilder builder;

        void vertex(float x, float y, float z, float u, float v, int color, int light) {
            if (builder == null) builder = new BufferBuilder(memory, VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
            builder.addVertex(x, y, z).setUv(u, v).setColor(color).setLight(light);
        }

        void draw() {
            if (builder == null) return;
            MeshData mesh = builder.build();
            builder = null;
            if (mesh != null) type.draw(mesh);
        }
    }

    private final Layer shapes = new Layer("shapes", DepthTestFunction.LEQUAL_DEPTH_TEST, true);
    private final Layer solid = new Layer("depth", DepthTestFunction.LEQUAL_DEPTH_TEST, false);
    private final Layer through = new Layer("through", DepthTestFunction.NO_DEPTH_TEST, false);
    private final Layer veil = new Layer("veil", DepthTestFunction.NO_DEPTH_TEST, false);
    private final Textured pieces = new Textured();
    private Layer layer = through;
    /** What the player has put away for now, see {@link LinesOff}. */
    private Set<String> away = Set.of();
    private double camX, camY, camZ;
    private float fx, fy, fz;
    private final Vector3f up = new Vector3f(), left = new Vector3f();
    /** World size of one pixel at a distance of one block. */
    private float pixel;

    private WorldCanvas() {}

    public static WorldCanvas get() {
        if (instance == null) instance = new WorldCanvas();
        return instance;
    }

    public void begin(Camera camera) {
        Vec3 position = camera.position();
        camX = position.x;
        camY = position.y;
        camZ = position.z;
        Vector3fc forward = camera.forwardVector();
        fx = forward.x();
        fy = forward.y();
        fz = forward.z();
        up.set(camera.upVector());
        left.set(camera.leftVector());
        pixel = 2 * Projector.tanHalfFov() / Math.max(1, UnityClient.mc().getWindow().getHeight());
        // Line widths are given for a 1080p screen.
        pixel *= Math.max(0.75f, UnityClient.mc().getWindow().getHeight() / 1080f);
        layer = through;
        away = LinesOff.away();
    }

    public void end() {
        pieces.draw();
        shapes.draw();
        solid.draw();
        if (away.contains(LinesOff.BOXES)) through.drop();
        through.draw();
    }

    /** Lays a colour over the whole view at once, under everything else that's drawn here. */
    public void veil(int color) {
        if (color >>> 24 == 0) return;
        // A square just in front of the camera, wide enough for any screen.
        float reach = 4 * Projector.tanHalfFov(), x = fx * 0.5f, y = fy * 0.5f, z = fz * 0.5f;
        float ux = up.x() * reach, uy = up.y() * reach, uz = up.z() * reach, lx = left.x() * reach, ly = left.y() * reach, lz = left.z() * reach;
        veil.vertex(x + ux + lx, y + uy + ly, z + uz + lz, color);
        veil.vertex(x + ux - lx, y + uy - ly, z + uz - lz, color);
        veil.vertex(x - ux - lx, y - uy - ly, z - uz - lz, color);
        veil.vertex(x - ux + lx, y - uy + ly, z - uz + lz, color);
        veil.draw();
    }

    /** Whether what follows shows through blocks. */
    public void throughWalls(boolean on) {
        layer = on ? through : solid;
    }

    /** What follows are solid bodies: hidden by blocks, and hiding one another as they should. Only for opaque colours. */
    public void bodies() {
        layer = shapes;
    }

    /** One corner of a piece of a block; four make a face, counter-clockwise from outside. The colour multiplies the block atlas' picture. */
    public void piece(double x, double y, double z, float u, float v, int color, int light) {
        pieces.vertex((float) (x - camX), (float) (y - camY), (float) (z - camZ), u, v, color, light);
    }

    /** Upwards and to the left as the viewer sees it, for flat things that face them. */
    public Vector3f up() {
        return up;
    }

    public Vector3f left() {
        return left;
    }

    /** World size of a pixel (on a 1080p screen) at a point. */
    public double pixelAt(double x, double y, double z) {
        return pixel * Math.max(0.05, (x - camX) * fx + (y - camY) * fy + (z - camZ) * fz);
    }

    public Vec3 camera() {
        return new Vec3(camX, camY, camZ);
    }

    /** A point just in front of the camera, for lines that start from the crosshair. */
    public Vec3 eye() {
        return new Vec3(camX + fx * 0.6, camY + fy * 0.6, camZ + fz * 0.6);
    }

    /** Where the camera is. */
    public Vec3 eyes() {
        return new Vec3(camX, camY, camZ);
    }

    public void line(double ax, double ay, double az, double bx, double by, double bz, float width, int color) {
        line(ax, ay, az, bx, by, bz, width, color, color);
    }

    public void line(double ax, double ay, double az, double bx, double by, double bz, float width, int from, int to) {
        if ((from | to) >>> 24 == 0) return;
        float x0 = (float) (ax - camX), y0 = (float) (ay - camY), z0 = (float) (az - camZ);
        float x1 = (float) (bx - camX), y1 = (float) (by - camY), z1 = (float) (bz - camZ);
        // Cut off what's behind the camera, where "facing the camera" has no meaning.
        final float near = 0.08f;
        float d0 = x0 * fx + y0 * fy + z0 * fz, d1 = x1 * fx + y1 * fy + z1 * fz;
        if (d0 < near && d1 < near) return;
        if (d0 < near || d1 < near) {
            float t = (near - d0) / (d1 - d0);
            float x = x0 + (x1 - x0) * t, y = y0 + (y1 - y0) * t, z = z0 + (z1 - z0) * t;
            if (d0 < near) {
                x0 = x;
                y0 = y;
                z0 = z;
                d0 = near;
            } else {
                x1 = x;
                y1 = y;
                z1 = z;
                d1 = near;
            }
        }
        // Across the line, as seen from the camera.
        float sx = y0 * z1 - z0 * y1, sy = z0 * x1 - x0 * z1, sz = x0 * y1 - y0 * x1;
        float length = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (length < 1e-6f) return;
        sx /= length;
        sy /= length;
        sz /= length;
        float w0 = Math.max(1, width) * 0.5f * pixel * d0, w1 = Math.max(1, width) * 0.5f * pixel * d1;
        float e0 = w0 + pixel * d0, e1 = w1 + pixel * d1;
        int clearFrom = from & 0xFFFFFF, clearTo = to & 0xFFFFFF;
        band(x0, y0, z0, x1, y1, z1, sx, sy, sz, -w0, w0, -w1, w1, from, from, to, to);
        band(x0, y0, z0, x1, y1, z1, sx, sy, sz, w0, e0, w1, e1, from, clearFrom, to, clearTo);
        band(x0, y0, z0, x1, y1, z1, sx, sy, sz, -e0, -w0, -e1, -w1, clearFrom, from, clearTo, to);
    }

    private void band(float x0, float y0, float z0, float x1, float y1, float z1, float sx, float sy, float sz,
                      float a0, float b0, float a1, float b1, int ca0, int cb0, int ca1, int cb1) {
        layer.vertex(x0 + sx * a0, y0 + sy * a0, z0 + sz * a0, ca0);
        layer.vertex(x0 + sx * b0, y0 + sy * b0, z0 + sz * b0, cb0);
        layer.vertex(x1 + sx * b1, y1 + sy * b1, z1 + sz * b1, cb1);
        layer.vertex(x1 + sx * a1, y1 + sy * a1, z1 + sz * a1, ca1);
    }

    /** A line from the crosshair to something, solid all the way. Everything that points at a find uses this, so that one key can put them all away. */
    public void tracer(double x, double y, double z, float width, int color, float strength) {
        Vec3 eye = eye();
        tracer(eye, x, y, z, width, Theme.fade(color, 0.8f * strength), Theme.fade(color, strength));
    }

    public void tracer(Vec3 from, double x, double y, double z, float width, int near, int far) {
        if (!away.contains(LinesOff.LINES)) line(from.x, from.y, from.z, x, y, z, width, near, far);
    }

    public void edges(AABB b, float width, int color) {
        for (int i = 0; i < 4; i++) {
            boolean p = (i & 1) == 0, q = (i & 2) == 0;
            line(b.minX, p ? b.minY : b.maxY, q ? b.minZ : b.maxZ, b.maxX, p ? b.minY : b.maxY, q ? b.minZ : b.maxZ, width, color);
            line(p ? b.minX : b.maxX, b.minY, q ? b.minZ : b.maxZ, p ? b.minX : b.maxX, b.maxY, q ? b.minZ : b.maxZ, width, color);
            line(p ? b.minX : b.maxX, q ? b.minY : b.maxY, b.minZ, p ? b.minX : b.maxX, q ? b.minY : b.maxY, b.maxZ, width, color);
        }
    }

    /** Only the corners of a box, each arm {@code part} of its edge. */
    public void corners(AABB b, float part, float width, int color) {
        double lx = (b.maxX - b.minX) * part, ly = (b.maxY - b.minY) * part, lz = (b.maxZ - b.minZ) * part;
        for (int i = 0; i < 8; i++) {
            boolean px = (i & 1) == 0, py = (i & 2) == 0, pz = (i & 4) == 0;
            double x = px ? b.minX : b.maxX, y = py ? b.minY : b.maxY, z = pz ? b.minZ : b.maxZ;
            line(x, y, z, x + (px ? lx : -lx), y, z, width, color);
            line(x, y, z, x, y + (py ? ly : -ly), z, width, color);
            line(x, y, z, x, y, z + (pz ? lz : -lz), width, color);
        }
    }

    /** A box's faces, shaded from {@code bottom} to {@code top}. */
    public void fill(AABB b, int bottom, int top) {
        quad(b.minX, b.minY, b.minZ, bottom, b.minX, b.maxY, b.minZ, top, b.maxX, b.maxY, b.minZ, top, b.maxX, b.minY, b.minZ, bottom);
        quad(b.minX, b.minY, b.maxZ, bottom, b.minX, b.maxY, b.maxZ, top, b.maxX, b.maxY, b.maxZ, top, b.maxX, b.minY, b.maxZ, bottom);
        quad(b.minX, b.minY, b.minZ, bottom, b.minX, b.maxY, b.minZ, top, b.minX, b.maxY, b.maxZ, top, b.minX, b.minY, b.maxZ, bottom);
        quad(b.maxX, b.minY, b.minZ, bottom, b.maxX, b.maxY, b.minZ, top, b.maxX, b.maxY, b.maxZ, top, b.maxX, b.minY, b.maxZ, bottom);
        quad(b.minX, b.minY, b.minZ, bottom, b.maxX, b.minY, b.minZ, bottom, b.maxX, b.minY, b.maxZ, bottom, b.minX, b.minY, b.maxZ, bottom);
        quad(b.minX, b.maxY, b.minZ, top, b.maxX, b.maxY, b.minZ, top, b.maxX, b.maxY, b.maxZ, top, b.minX, b.maxY, b.maxZ, top);
    }

    public void quad(double ax, double ay, double az, int ca, double bx, double by, double bz, int cb,
                     double cx, double cy, double cz, int cc, double dx, double dy, double dz, int cd) {
        if ((ca | cb | cc | cd) >>> 24 == 0) return;
        layer.vertex((float) (ax - camX), (float) (ay - camY), (float) (az - camZ), ca);
        layer.vertex((float) (bx - camX), (float) (by - camY), (float) (bz - camZ), cb);
        layer.vertex((float) (cx - camX), (float) (cy - camY), (float) (cz - camZ), cc);
        layer.vertex((float) (dx - camX), (float) (dy - camY), (float) (dz - camZ), cd);
    }

    /** A flat square of light with an outline: chunks and other areas seen from above. */
    public void sheet(double x, double y, double z, double size, int color, int edge) {
        quad(x, y, z, color, x + size, y, z, color, x + size, y, z + size, color, x, y, z + size, color);
        line(x, y, z, x + size, y, z, 1.25f, edge);
        line(x + size, y, z, x + size, y, z + size, 1.25f, edge);
        line(x + size, y, z + size, x, y, z + size, 1.25f, edge);
        line(x, y, z + size, x, y, z, 1.25f, edge);
    }

    /** Whether something of {@link LinesOff}'s list is put away for now. */
    public boolean hides(String what) {
        return away.contains(what);
    }

    /** A column of light that fades out towards the sky. */
    public void beam(double x, double y, double z, double height, float width, int color, float strength) {
        if (away.contains(LinesOff.BEAMS)) return;
        line(x, y, z, x, y + height, z, width, Theme.fade(color, 0.85f * strength), Theme.fade(color, 0));
        line(x, y, z, x, y + height, z, width * 3.4f, Theme.fade(color, 0.2f * strength), Theme.fade(color, 0));
    }

    /** The four sides of an upright column without its ends, shaded from {@code bottom} to {@code top}. */
    public void column(double x, double z, double y0, double y1, double r, int bottom, int top) {
        quad(x - r, y0, z - r, bottom, x - r, y1, z - r, top, x + r, y1, z - r, top, x + r, y0, z - r, bottom);
        quad(x - r, y0, z + r, bottom, x - r, y1, z + r, top, x + r, y1, z + r, top, x + r, y0, z + r, bottom);
        quad(x - r, y0, z - r, bottom, x - r, y1, z - r, top, x - r, y1, z + r, top, x - r, y0, z + r, bottom);
        quad(x + r, y0, z - r, bottom, x + r, y1, z - r, top, x + r, y1, z + r, top, x + r, y0, z + r, bottom);
    }

    /** A flat circle on the ground made of dashes, for something that isn't certain. */
    public void groundDashes(double x, double y, double z, double radius, float width, int color) {
        int n = Math.max(12, Math.min(96, (int) Math.round(radius * 6.28 / 3)));
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n, b = a + Math.PI * 1.15 / n;
            line(x + Math.cos(a) * radius, y, z + Math.sin(a) * radius, x + Math.cos(b) * radius, y, z + Math.sin(b) * radius, width, color);
        }
    }

    /** A flat circle on the ground. */
    public void groundRing(double x, double y, double z, double radius, float width, int color) {
        final int n = 40;
        double px = x + radius, pz = z;
        for (int i = 1; i <= n; i++) {
            double a = i * Math.PI * 2 / n, qx = x + Math.cos(a) * radius, qz = z + Math.sin(a) * radius;
            line(px, y, pz, qx, y, qz, width, color);
            px = qx;
            pz = qz;
        }
    }
}
