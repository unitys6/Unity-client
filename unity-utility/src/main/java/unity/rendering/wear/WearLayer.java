package unity.rendering.wear;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import unity.UnityClient;
import unity.modules.render.Cape;
import unity.modules.render.Wings;

/** Puts your own cape and wings on your figure's back. They're on your screen only. */
public final class WearLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    private static final int COLUMNS = 8, SPANS = 12, CHORDS = 6;
    private static final float PIXEL = 1 / 16f, WIDE = 10, THICK = 0.18f;

    private WearLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
        super(parent);
    }

    public static void register() {
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof AvatarRenderer<?> players) helper.register(new WearLayer(players));
        });
        // One cape is enough.
        LivingEntityFeatureRenderEvents.ALLOW_CAPE_RENDER.register(state -> !own(state) || !UnityClient.get().modules.get(Cape.class).isEnabled());
    }

    private static boolean own(AvatarRenderState state) {
        var player = UnityClient.mc().player;
        return UnityClient.ready() && player != null && state.id == player.getId();
    }

    /** Whether Minecraft should leave the elytra on this back out, as there are wings already. */
    public static boolean covers(AvatarRenderState state) {
        return own(state) && UnityClient.get().modules.get(Wings.class).covers();
    }

    public static boolean elytra(ItemStack chest) {
        return chest.has(DataComponents.GLIDER);
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector out, int light, AvatarRenderState state, float yaw, float pitch) {
        if (!own(state) || state.isInvisible || state.isSpectator) return;
        Cape cape = UnityClient.get().modules.get(Cape.class);
        Wings wings = UnityClient.get().modules.get(Wings.class);
        if (!cape.isEnabled() && !wings.isEnabled()) return;
        pose.pushPose();
        getParentModel().root().translateAndRotate(pose);
        getParentModel().body.translateAndRotate(pose);
        boolean armour = !state.chestEquipment.isEmpty() && !elytra(state.chestEquipment);
        // Out of the way of a chestplate, as Minecraft does it.
        if (armour) pose.translate(0, -0.053125f, 0.06875f);
        Cape.Look worn = elytra(state.chestEquipment) ? null : cape.look(getParentModel().body.xRot, Math.max(getParentModel().rightLeg.xRot, getParentModel().leftLeg.xRot));
        if (worn != null) cape(worn, pose, out, light);
        Wings.Look spread = wings.look();
        if (spread != null) wings(spread, pose, out, spread.bright() ? LightTexture.FULL_BRIGHT : light);
        pose.popPose();
    }

    // ------------------------------------------------------------ the cape

    private static void cape(Cape.Look look, PoseStack pose, SubmitNodeCollector out, int light) {
        Vector3f[][] at = sheet(look.cloth());
        Vector3f[][] normals = normals(at);
        // The painted cloth, and in its place an animation where there is one.
        RenderType paint = RenderTypes.entityCutout(look.paint());
        if (look.moving() == null) out.submitCustomGeometry(pose, paint, (p, to) -> side(at, normals, p, to, true, 0, 0, 0.5f, 1, light));
        else out.submitCustomGeometry(pose, RenderTypes.entityCutout(look.moving()), (p, to) -> side(at, normals, p, to, true, look.u0(), look.v0(), 1 - look.u0(), 1 - look.v0(), light));
        out.submitCustomGeometry(pose, paint, (p, to) -> {
            side(at, normals, p, to, false, 1, 0, 0.5f, 1, light);
            edges(at, normals, p, to, light);
        });
        if (look.glow() != null) out.order(1).submitCustomGeometry(pose, RenderTypes.eyes(look.glow()), (p, to) -> side(at, normals, p, to, true, 0, 0, 0.5f, 1, LightTexture.FULL_BRIGHT));
    }

    /** The places of the cloth, row by row: the strip's own, and small waves across it that grow with how far it's lifted. */
    private static Vector3f[][] sheet(Cloth cloth) {
        int rows = Cloth.ROWS;
        float length = 0;
        for (int i = 1; i <= rows; i++) length += (float) Math.hypot(cloth.y(i) - cloth.y(i - 1), cloth.z(i) - cloth.z(i - 1));
        float lifted = Math.clamp(cloth.z(rows) / Math.max(1, length), 0, 1), time = cloth.time();
        Vector3f[][] at = new Vector3f[rows + 1][COLUMNS + 1];
        for (int i = 0; i <= rows; i++) {
            int a = Math.max(0, i - 1), b = Math.min(rows, i + 1);
            float ty = cloth.y(b) - cloth.y(a), tz = cloth.z(b) - cloth.z(a), l = Math.max(1e-3f, (float) Math.hypot(ty, tz)), ny = -tz / l, nz = ty / l, down = i / (float) rows;
            for (int j = 0; j <= COLUMNS; j++) {
                float across = (j / (float) COLUMNS - 0.5f), wave = (0.12f + 1.15f * lifted) * down * ((float) Math.sin(across * 7.5 + down * 3 - time * 5.2) + 0.45f * (float) Math.sin(across * 14 - down * 4 + time * 3.7));
                // Never into the back.
                float off = Math.max(wave, 0.15f - cloth.z(i) * 0.8f);
                at[i][j] = new Vector3f(cloth.x(i) + across * WIDE, cloth.y(i) + ny * off, 2 + THICK + cloth.z(i) + nz * off).mul(PIXEL);
            }
        }
        return at;
    }

    /** Which way each place faces, outwards. */
    private static Vector3f[][] normals(Vector3f[][] at) {
        int n = at.length - 1, m = at[0].length - 1;
        Vector3f[][] out = new Vector3f[n + 1][m + 1];
        Vector3f down = new Vector3f(), across = new Vector3f();
        for (int i = 0; i <= n; i++) for (int j = 0; j <= m; j++) {
            at[Math.min(n, i + 1)][j].sub(at[Math.max(0, i - 1)][j], down);
            at[i][Math.min(m, j + 1)].sub(at[i][Math.max(0, j - 1)], across);
            out[i][j] = across.cross(down, new Vector3f()).normalize();
        }
        return out;
    }

    private static void side(Vector3f[][] at, Vector3f[][] normals, PoseStack.Pose p, VertexConsumer to, boolean outer, float u0, float v0, float u1, float v1, int light) {
        int n = at.length - 1, m = at[0].length - 1;
        for (int i = 0; i < n; i++) for (int j = 0; j < m; j++) for (int c = 0; c < 4; c++) {
            // Round the other way for the lining, so that each is seen from its own side.
            int k = outer ? 3 - c : c, a = i + (k == 1 || k == 2 ? 1 : 0), b = j + (k >= 2 ? 1 : 0);
            put(p, to, at[a][b], normals[a][b], outer ? THICK * PIXEL : -THICK * PIXEL, outer ? 1 : -1, u0 + (u1 - u0) * (1 - b / (float) m), v0 + (v1 - v0) * a / n, light);
        }
    }

    /** The narrow rims to the left, the right and below. */
    private static void edges(Vector3f[][] at, Vector3f[][] normals, PoseStack.Pose p, VertexConsumer to, int light) {
        int n = at.length - 1, m = at[0].length - 1;
        for (int i = 0; i < n; i++) for (int j = 0; j <= m; j += m) {
            float u = j == 0 ? 0.495f : 0.005f, d = THICK * PIXEL * (j == 0 ? 1 : -1);
            put(p, to, at[i][j], normals[i][j], d, 1, u, i / (float) n, light);
            put(p, to, at[i][j], normals[i][j], -d, 1, u, i / (float) n, light);
            put(p, to, at[i + 1][j], normals[i + 1][j], -d, 1, u, (i + 1) / (float) n, light);
            put(p, to, at[i + 1][j], normals[i + 1][j], d, 1, u, (i + 1) / (float) n, light);
        }
        for (int j = 0; j < m; j++) {
            float d = THICK * PIXEL, a = 0.5f * (1 - j / (float) m), b = 0.5f * (1 - (j + 1) / (float) m);
            put(p, to, at[n][j], normals[n][j], d, 1, a, 0.996f, light);
            put(p, to, at[n][j], normals[n][j], -d, 1, a, 0.996f, light);
            put(p, to, at[n][j + 1], normals[n][j + 1], -d, 1, b, 0.996f, light);
            put(p, to, at[n][j + 1], normals[n][j + 1], d, 1, b, 0.996f, light);
        }
    }

    private static void put(PoseStack.Pose p, VertexConsumer to, Vector3f at, Vector3f normal, float off, float faces, float u, float v, int light) {
        to.addVertex(p, at.x + normal.x * off, at.y + normal.y * off, at.z + normal.z * off).setColor(-1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, normal.x * faces, normal.y * faces, normal.z * faces);
    }

    // ------------------------------------------------------------ the wings

    private static void wings(Wings.Look look, PoseStack pose, SubmitNodeCollector out, int light) {
        WingKind kind = look.kind();
        for (int side : new int[] {-1, 1}) {
            Vector3f[][] at = wing(kind, look.flight(), look.size(), side);
            if (kind == WingKind.CRYSTAL) {
                shards(at, look, pose, out, side);
                continue;
            }
            Vector3f[][] normals = normals(at);
            RenderType paint = kind.glows ? RenderTypes.eyes(look.paint()) : RenderTypes.entityCutout(look.paint());
            out.submitCustomGeometry(pose, paint, (p, to) -> {
                // Once for each side.
                for (int way = 0; way < 2; way++) for (int i = 0; i < CHORDS; i++) for (int j = 0; j < SPANS; j++) for (int c = 0; c < 4; c++) {
                    int k = way == 0 ? c : 3 - c, a = i + (k == 1 || k == 2 ? 1 : 0), b = j + (k >= 2 ? 1 : 0);
                    // Light falls on them from above as well, as it shines through a little.
                    Vector3f n = new Vector3f(normals[a][b]).mul((way == 0) == (side > 0) ? -0.6f : 0.6f).add(0, -0.8f, 0).normalize();
                    put(p, to, at[a][b], n, 0, 1, b / (float) SPANS, a / (float) CHORDS, light);
                }
            });
        }
    }

    /** The places of a wing's picture in space, row by row from its front edge. {@code side} is 1 for the left one. */
    private static Vector3f[][] wing(WingKind kind, Flight flight, float size, int side) {
        Vector3f[][] at = new Vector3f[CHORDS + 1][SPANS + 1];
        float step = kind.span * size / SPANS, raised = flight.raised();
        for (int i = 0; i <= CHORDS; i++) {
            float down = i / (float) CHORDS - kind.root, x = 0.7f, z = 0.35f;
            for (int j = 0; j <= SPANS; j++) {
                float along = j / (float) SPANS;
                at[i][j] = new Vector3f(side * x, 3.5f + down * kind.chord * size - raised * along * kind.span * size, 2 + z).mul(PIXEL);
                float turn = flight.turn(along, down);
                x += (float) Math.cos(turn) * step;
                z += Math.max(0, (float) Math.sin(turn)) * step + Math.min(0, (float) Math.sin(turn)) * step * 0.8f;
            }
        }
        return at;
    }

    /** Where the shards are on the wing, how long they are and which way they point, in the wing's own plane: along, down, length, turn. */
    private static final float[][] SHARDS = {
        {0.13f, 0.40f, 5.5f, -0.75f}, {0.30f, 0.24f, 8.5f, -0.42f}, {0.52f, 0.14f, 10.5f, -0.12f}, {0.80f, 0.13f, 9.5f, 0.12f}, {0.28f, 0.44f, 7.5f, 0.12f}, {0.52f, 0.36f, 9.5f, 0.32f}, {0.76f, 0.36f, 7.5f, 0.45f},
        {0.22f, 0.63f, 7.0f, 0.72f}, {0.42f, 0.62f, 8.0f, 0.72f}, {0.13f, 0.80f, 5.5f, 1.15f}, {0.58f, 0.60f, 5.5f, 0.75f}};

    private static void shards(Vector3f[][] at, Wings.Look look, PoseStack pose, SubmitNodeCollector out, int side) {
        out.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(look.paint(), false), (p, to) -> {
            Vector3f middle = new Vector3f(), along = new Vector3f(), down = new Vector3f(), axis = new Vector3f(), wide = new Vector3f(), flat = new Vector3f();
            for (int s = 0; s < SHARDS.length; s++) {
                float[] d = SHARDS[s];
                float bob = 0.35f * (float) Math.sin(look.time() * 1.7f + s * 2.1f) * PIXEL, long2 = d[2] * look.size() * PIXEL / 2, half = long2 * 0.24f;
                on(at, d[0], d[1], middle);
                on(at, Math.min(1, d[0] + 0.06f), d[1], along).sub(on(at, Math.max(0, d[0] - 0.06f), d[1], new Vector3f())).normalize();
                down.set(0, 1, 0);
                axis.set(along).mul((float) Math.cos(d[3])).add(down.mul((float) Math.sin(d[3]))).normalize();
                along.cross(0, 1, 0, flat).normalize();
                flat.cross(axis, wide).normalize();
                middle.y += bob;
                shard(p, to, middle, axis, wide, flat, long2, half, half * 0.55f);
            }
        });
    }

    /** A place on the wing between the points of its net. */
    private static Vector3f on(Vector3f[][] at, float along, float down, Vector3f out) {
        float a = down * CHORDS, b = along * SPANS;
        int i = Math.min((int) a, CHORDS - 1), j = Math.min((int) b, SPANS - 1);
        return out.set(at[i][j]).lerp(at[i][j + 1], b - j).lerp(new Vector3f(at[i + 1][j]).lerp(at[i + 1][j + 1], b - j), a - i);
    }

    /** Eight faces between two points and a belt of four, a little nearer to the inner one. */
    private static void shard(PoseStack.Pose p, VertexConsumer to, Vector3f middle, Vector3f axis, Vector3f wide, Vector3f flat, float length, float w, float t) {
        Vector3f[] belt = new Vector3f[4];
        for (int i = 0; i < 4; i++) {
            float a = i == 0 ? 1 : i == 2 ? -1 : 0, b = i == 1 ? 1 : i == 3 ? -1 : 0;
            belt[i] = new Vector3f(middle).fma(a * w, wide).fma(b * t, flat).fma(-0.25f * length, axis);
        }
        for (int end = -1; end <= 1; end += 2) {
            Vector3f tip = new Vector3f(middle).fma(end * length, axis);
            for (int i = 0; i < 4; i++) {
                Vector3f a = belt[i], b = belt[(i + 1) % 4], n = new Vector3f(a).sub(tip).cross(new Vector3f(b).sub(tip)).normalize();
                if (n.dot(new Vector3f(a).sub(middle)) < 0) n.negate();
                float u = i * 0.25f, v = end < 0 ? 0 : 1;
                put(p, to, tip, n, 0, 1, u + 0.125f, v, LightTexture.FULL_BRIGHT);
                put(p, to, a, n, 0, 1, u, 0.4f, LightTexture.FULL_BRIGHT);
                put(p, to, b, n, 0, 1, u + 0.25f, 0.4f, LightTexture.FULL_BRIGHT);
                put(p, to, tip, n, 0, 1, u + 0.125f, v, LightTexture.FULL_BRIGHT);
            }
        }
    }
}
