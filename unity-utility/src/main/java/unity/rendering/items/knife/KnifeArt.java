package unity.rendering.items.knife;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import unity.UnityClient;
import unity.modules.render.GlassSkin;
import unity.modules.render.Knives;
import unity.rendering.pictures.Painted;

/** Draws the knives in the place of Minecraft's swords, and keeps the pictures they're painted with. */
public final class KnifeArt implements SpecialModelRenderer<KnifeArt.Look> {
    /** @param kills what the counter shows, or -1 without one */
    public record Look(KnifeShape shape, Identifier paint, int kills, int accent, boolean shine) {}

    private record Display(int kills, int accent) {}

    private static final int MOST = 12;
    private static final KnifeArt INSTANCE = new KnifeArt();
    private static final Painted<KnifeSkin.Wish> PAINTED = new Painted<>("knife", MOST, wish -> new Painted.Pixels(KnifeSkin.SIZE, KnifeSkin.SIZE, KnifeSkin.paint(wish)));
    private static final Painted<Display> DISPLAYS = new Painted<>("knife", MOST, d -> new Painted.Pixels(KnifeSkin.DISPLAY_WIDTH, KnifeSkin.DISPLAY_HEIGHT, KnifeSkin.display(d.kills, d.accent)));
    private static final Painted<Integer> REFLECTION = new Painted<>("knife", 1, size -> new Painted.Pixels(size, size, KnifeSkin.reflection(size)));
    private static final Map<KnifeShape, Map<KnifeMoves.Place, Vector3fc[]>> BOUNDS = new EnumMap<>(KnifeShape.class);
    private static ModelPart wide, slim;

    private KnifeArt() {}

    // ------------------------------------------------------------ pictures

    /** The picture for a knife. Until it's painted the last one is used, or null. */
    public static Identifier paint(KnifeSkin.Wish wish) {
        Identifier done = PAINTED.get(wish);
        return done != null ? done : PAINTED.like(other -> other.shape() == wish.shape());
    }

    // ------------------------------------------------------------ as an item

    public static void add(ItemStackRenderState state, Look look, ItemDisplayContext context) {
        state.appendModelIdentityElement(look);
        ItemStackRenderState.LayerRenderState layer = state.newLayer();
        layer.setUsesBlockLight(true);
        layer.setExtents(() -> bounds(look.shape, place(context)));
        layer.setupSpecialModel(INSTANCE, look);
    }

    private static KnifeMoves.Place place(ItemDisplayContext context) {
        return switch (context) {
            case GROUND -> KnifeMoves.Place.GROUND;
            case FIXED, ON_SHELF -> KnifeMoves.Place.FRAME;
            case HEAD -> KnifeMoves.Place.HEAD;
            case THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND -> KnifeMoves.Place.THIRD;
            default -> KnifeMoves.Place.ICON;
        };
    }

    /** The corners of the box around it, which Minecraft wants to know for items that lie about. */
    private static Vector3fc[] bounds(KnifeShape shape, KnifeMoves.Place place) {
        return BOUNDS.computeIfAbsent(shape, k -> new HashMap<>()).computeIfAbsent(place, p -> {
            Matrix4f m = KnifeMoves.placed(new Matrix4f(), shape, p, false);
            Vector3f least = new Vector3f(9), most = new Vector3f(-9), at = new Vector3f();
            for (Mesh mesh : shape.parts) for (int f = 0; f < mesh.faces(); f++) for (int c = 0; c < 4; c++) {
                m.transformPosition(at.set(mesh.at(f, c, 0), mesh.at(f, c, 1), mesh.at(f, c, 2)));
                least.min(at);
                most.max(at);
            }
            return new Vector3fc[] {least, most};
        });
    }

    @Override
    public void submit(Look look, ItemDisplayContext context, PoseStack pose, SubmitNodeCollector out, int light, int overlay, boolean foil, int outline) {
        if (look == null) return;
        boolean first = context.firstPerson(), left = context.leftHand(), icon = context == ItemDisplayContext.GUI;
        KnifeMoves.Frame frame = KnifeMoves.Frame.REST;
        pose.pushPose();
        if (first) {
            // From the cube around the item to the hand.
            pose.translate(0.5f, 0.5f, 0.5f);
            Knives knives = UnityClient.get().modules.get(Knives.class);
            LocalPlayer player = UnityClient.mc().player;
            boolean main = player == null || left == (player.getMainArm() == HumanoidArm.LEFT);
            if (main) frame = knives.frame();
            if (knives.hand() && player != null && !player.isInvisible()) hand(player, look.shape, frame, left, pose, out, light, overlay);
            pose.mulPose(KnifeMoves.held(new Matrix4f(), look.shape, frame, knives.size(), left));
        } else pose.mulPose(KnifeMoves.placed(new Matrix4f(), look.shape, place(context), left));

        RenderType paint = RenderTypes.entityCutoutNoCull(look.paint);
        for (int i = 0; i < look.shape.parts.size(); i++) {
            pose.pushPose();
            pose.mulPose(KnifeMoves.part(new Matrix4f(), look.shape, i, frame));
            draw(look.shape.parts.get(i), pose, out, paint, light, overlay, look.shine, icon);
            if (look.kills >= 0 && i == look.shape.counterOn) {
                draw(look.shape.counter, pose, out, paint, light, overlay, look.shine, icon);
                plain(look.shape.display, pose, out, RenderTypes.entityCutoutNoCull(DISPLAYS.now(new Display(look.kills, look.accent & 0xFFFFFF))), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            }
            pose.popPose();
        }
        pose.popPose();
    }

    private static void hand(LocalPlayer player, KnifeShape shape, KnifeMoves.Frame frame, boolean left, PoseStack pose, SubmitNodeCollector out, int light, int overlay) {
        var real = UnityClient.get().modules.get(unity.modules.render.RealHands.class);
        if (real.fingers()) {
            pose.pushPose();
            pose.mulPose(KnifeMoves.arm(new Matrix4f(), shape, frame, left));
            real.fingers(player, left, pose, out, light, overlay);
            pose.popPose();
            return;
        }
        if (wide == null) {
            var models = UnityClient.mc().getEntityModels();
            wide = models.bakeLayer(ModelLayers.PLAYER);
            slim = models.bakeLayer(ModelLayers.PLAYER_SLIM);
        }
        var skin = player.getSkin();
        ModelPart arm = (skin.model() == PlayerModelType.SLIM ? slim : wide).getChild(left ? "left_arm" : "right_arm");
        arm.resetPose();
        arm.x = arm.y = arm.z = 0;
        pose.pushPose();
        pose.mulPose(KnifeMoves.arm(new Matrix4f(), shape, frame, left));
        out.submitModelPart(arm, pose, RenderTypes.entityTranslucent(UnityClient.get().modules.get(GlassSkin.class).arm(skin.body().texturePath())), light, overlay, null);
        pose.popPose();
    }

    private static void draw(Mesh mesh, PoseStack pose, SubmitNodeCollector out, RenderType paint, int light, int overlay, boolean glint, boolean icon) {
        plain(mesh, pose, out, paint, light, overlay);
        Identifier reflection = REFLECTION.now(128);
        // As bright as it is around it: what's reflected comes from there.
        float bright = Math.max(LightTexture.block(light) / 15f, LightTexture.sky(light) / 15f * day());
        OrderedSubmitNodeCollector above = out.order(1);
        above.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(reflection, false), (at, to) -> shine(mesh, at, to, 0.12f + 0.73f * bright, icon));
        if (glint) out.order(2).submitCustomGeometry(pose, RenderTypes.entityGlint(), (at, to) -> put(mesh, at, to, -1, light, overlay, 1.5f));
    }

    private static float day() {
        var level = UnityClient.mc().level;
        return level == null ? 1 : 1 - Math.clamp(level.getSkyDarken(), 0, 15) / 15f;
    }

    private static void plain(Mesh mesh, PoseStack pose, SubmitNodeCollector out, RenderType paint, int light, int overlay) {
        out.submitCustomGeometry(pose, paint, (at, to) -> put(mesh, at, to, -1, light, overlay, 1));
    }

    private static void put(Mesh mesh, PoseStack.Pose at, VertexConsumer to, int color, int light, int overlay, float tiles) {
        for (int f = 0; f < mesh.faces(); f++) for (int c = 0; c < 4; c++) {
            to.addVertex(at, mesh.at(f, c, 0), mesh.at(f, c, 1), mesh.at(f, c, 2)).setColor(tiles == 1 ? grey(mesh.light(f)) : color).setUv(mesh.at(f, c, 6) * tiles, mesh.at(f, c, 7) * tiles).setOverlay(overlay).setLight(light).setNormal(at, mesh.at(f, c, 3), mesh.at(f, c, 4), mesh.at(f, c, 5));
        }
    }

    private static int grey(float light) {
        int g = Math.round(255 * light);
        return 0xFF000000 | g << 16 | g << 8 | g;
    }

    /** The lamps and the sky in polished metal: which part of them is seen depends on where a face points. */
    private static void shine(Mesh mesh, PoseStack.Pose at, VertexConsumer to, float bright, boolean icon) {
        // The lamps go with whoever looks: the camera's own turn is in this matrix, in the world and in the hand. Icons are drawn upside down.
        Matrix3f turn = new Matrix3f(RenderSystem.getModelViewMatrix()).mul(at.normal());
        float up = icon ? 0.49f : -0.49f;
        Vector3f n = new Vector3f();
        for (int f = 0; f < mesh.faces(); f++) {
            int color = Math.round(255 * mesh.shine(f) * bright) << 24 | 0xFFFFFF;
            if (color >>> 24 < 4) continue;
            for (int c = 0; c < 4; c++) {
                turn.transform(n.set(mesh.at(f, c, 3), mesh.at(f, c, 4), mesh.at(f, c, 5))).normalize();
                // The back of a face that's seen from behind reflects like its front.
                to.addVertex(at, mesh.at(f, c, 0), mesh.at(f, c, 1), mesh.at(f, c, 2)).setColor(color).setUv(0.5f + 0.49f * n.x, 0.5f + up * n.y).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(n.x, n.y, n.z);
            }
        }
    }

    @Override
    public void getExtents(Consumer<Vector3fc> out) {
        out.accept(new Vector3f());
        out.accept(new Vector3f(1, 1, 1));
    }

    @Override
    public Look extractArgument(ItemStack stack) {
        return null;
    }
}
