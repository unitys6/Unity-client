package unity.rendering.items;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import unity.UnityClient;
import unity.rendering.pictures.Painted;

/** An item's own flat picture in other colours, as thick as Minecraft makes them. The picture comes from the resource pack in use. */
public final class Sprite implements SpecialModelRenderer<Sprite.Look> {
    /** @param item its texture @param bright whether it shines in the dark @param packs which resource packs are on */
    public record Look(Identifier item, Tone tone, boolean bright, int packs) {}

    private record Picture(int size, int[] argb) {}

    /** Enlarged so far that its dots stay sharp. */
    private static final int BIG = 128;
    private static final float THIN = 7.5f / 16, THICK = 8.5f / 16;
    private static final Sprite INSTANCE = new Sprite();
    private static final Map<Identifier, Picture> PICTURES = new HashMap<>();
    private static final Painted<Look> PAINTED = new Painted<>("sprite", 24, Sprite::paint);
    private static int packs;

    private Sprite() {}

    /** Puts the picture in the place of the model that Minecraft just set up, which keeps its place in the hand. */
    public static void restyle(ItemStackRenderState state, Identifier texture, Tone tone, boolean bright) {
        int now = UnityClient.mc().getResourcePackRepository().getSelectedIds().hashCode();
        if (now != packs) {
            packs = now;
            PICTURES.clear();
        }
        Look look = new Look(texture, tone, bright, now);
        if (state.isEmpty() || picture(texture) == null) return;
        state.appendModelIdentityElement(look);
        state.layers[0].setupSpecialModel(INSTANCE, look);
    }

    /** Null when a pack has none, or none that can be read. */
    private static Picture picture(Identifier texture) {
        return PICTURES.computeIfAbsent(texture, t -> {
            Identifier file = t.withPath(p -> "textures/" + p + ".png");
            try (InputStream in = UnityClient.mc().getResourceManager().open(file); NativeImage image = NativeImage.read(in)) {
                // One that moves has its pictures below each other. The first will do.
                int size = Math.min(image.getWidth(), image.getHeight());
                int[] argb = new int[size * size];
                for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) argb[y * size + x] = image.getPixel(x, y);
                return new Picture(size, argb);
            } catch (IOException e) {
                UnityClient.LOG.warn("Can't read {}", file, e);
                return new Picture(0, new int[0]);
            }
        }) instanceof Picture p && p.size > 0 ? PICTURES.get(texture) : null;
    }

    private static Painted.Pixels paint(Look look) {
        Picture p = picture(look.item);
        int[] small = look.tone.paint(p.argb, true);
        int size = Math.max(BIG, p.size), k = size / p.size;
        size = k * p.size;
        int[] big = new int[size * size];
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) big[y * size + x] = small[y / k * p.size + x / k];
        return new Painted.Pixels(size, size, big);
    }

    @Override
    public void submit(Look look, ItemDisplayContext context, PoseStack pose, SubmitNodeCollector out, int light, int overlay, boolean foil, int outline) {
        Picture p = look == null ? null : picture(look.item);
        if (p == null) return;
        int lit = look.bright ? LightTexture.FULL_BRIGHT : light;
        out.submitCustomGeometry(pose, RenderTypes.entityCutoutNoCull(PAINTED.now(look)), (at, to) -> put(p, at, to, lit, overlay));
        if (foil) out.order(1).submitCustomGeometry(pose, RenderTypes.entityGlint(), (at, to) -> put(p, at, to, lit, overlay));
    }

    private static void put(Picture p, PoseStack.Pose at, VertexConsumer to, int light, int overlay) {
        int n = p.size;
        face(at, to, light, overlay, 0, 0, 1, new float[] {0, 1, THICK, 0, 0, 0, 0, THICK, 0, 1, 1, 0, THICK, 1, 1, 1, 1, THICK, 1, 0});
        face(at, to, light, overlay, 0, 0, -1, new float[] {1, 1, THIN, 1, 0, 1, 0, THIN, 1, 1, 0, 0, THIN, 0, 1, 0, 1, THIN, 0, 0});
        // Its edge: a small face wherever a dot has none beside it.
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
            if (!solid(p, x, y)) continue;
            float u = (x + 0.5f) / n, v = (y + 0.5f) / n, x0 = (float) x / n, x1 = (x + 1f) / n, y1 = 1 - (float) y / n, y0 = 1 - (y + 1f) / n;
            if (!solid(p, x - 1, y)) face(at, to, light, overlay, -1, 0, 0, new float[] {x0, y1, THIN, u, v, x0, y0, THIN, u, v, x0, y0, THICK, u, v, x0, y1, THICK, u, v});
            if (!solid(p, x + 1, y)) face(at, to, light, overlay, 1, 0, 0, new float[] {x1, y1, THICK, u, v, x1, y0, THICK, u, v, x1, y0, THIN, u, v, x1, y1, THIN, u, v});
            if (!solid(p, x, y - 1)) face(at, to, light, overlay, 0, 1, 0, new float[] {x0, y1, THIN, u, v, x0, y1, THICK, u, v, x1, y1, THICK, u, v, x1, y1, THIN, u, v});
            if (!solid(p, x, y + 1)) face(at, to, light, overlay, 0, -1, 0, new float[] {x0, y0, THICK, u, v, x0, y0, THIN, u, v, x1, y0, THIN, u, v, x1, y0, THICK, u, v});
        }
    }

    private static boolean solid(Picture p, int x, int y) {
        return x >= 0 && y >= 0 && x < p.size && y < p.size && p.argb[y * p.size + x] >>> 24 > 25;
    }

    /** @param c x, y, z, u and v of each corner */
    private static void face(PoseStack.Pose at, VertexConsumer to, int light, int overlay, float nx, float ny, float nz, float[] c) {
        for (int i = 0; i < 20; i += 5) to.addVertex(at, c[i], c[i + 1], c[i + 2]).setColor(-1).setUv(c[i + 3], c[i + 4]).setOverlay(overlay).setLight(light).setNormal(at, nx, ny, nz);
    }

    @Override
    public void getExtents(Consumer<Vector3fc> out) {
        out.accept(new Vector3f(0, 0, THIN));
        out.accept(new Vector3f(1, 1, THICK));
    }

    @Override
    public Look extractArgument(ItemStack stack) {
        return null;
    }
}
