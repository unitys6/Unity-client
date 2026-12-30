package unity.rendering.items;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import unity.UnityClient;

/** A small figure with a player's skin, in the place of an item. */
public final class Doll implements SpecialModelRenderer<Doll.Look> {
    public enum Pose { TOTEM, STANDING, FLYING }

    /** What makes two of them look the same. */
    public record Look(PlayerSkin skin, Pose pose, float head) {}

    private static final Doll INSTANCE = new Doll();
    private static ModelPart wide, slim;

    private Doll() {}

    public static void add(ItemStackRenderState state, Look look, ItemDisplayContext context, boolean foil) {
        state.appendModelIdentityElement(look);
        ItemStackRenderState.LayerRenderState layer = state.newLayer();
        if (foil) {
            layer.setFoilType(ItemStackRenderState.FoilType.STANDARD);
            state.setAnimated();
            state.appendModelIdentityElement(ItemStackRenderState.FoilType.STANDARD);
        }
        layer.setUsesBlockLight(true);
        layer.setExtents(() -> {
            Set<Vector3fc> out = new HashSet<>();
            PoseStack pose = new PoseStack();
            place(pose, look);
            part(look).getExtentsForGui(pose, v -> out.add(new Vector3f(v)));
            return out.toArray(new Vector3fc[0]);
        });
        layer.setupSpecialModel(INSTANCE, look);
        layer.setTransform(where(context));
    }

    private static ItemTransform where(ItemDisplayContext context) {
        return switch (context) {
            case GUI -> ItemLooks.at(8, 24, 0, 0, 0, 0, 0.98f);
            case GROUND -> ItemLooks.at(0, 0, 0, 0, 3, 0, 0.55f);
            case FIRST_PERSON_RIGHT_HAND, FIRST_PERSON_LEFT_HAND -> ItemLooks.at(0, 14, 4, 1.7f, 2.4f, 0.8f, 0.44f);
            case THIRD_PERSON_RIGHT_HAND, THIRD_PERSON_LEFT_HAND -> ItemLooks.at(0, 0, 0, 0, 3.5f, 1, 0.6f);
            case HEAD -> ItemLooks.at(0, 180, 0, 0, 14, 0, 1);
            case FIXED, ON_SHELF -> ItemLooks.at(0, 180, 0, 0, 0, 0, 0.95f);
            default -> ItemTransform.NO_TRANSFORM;
        };
    }

    private static ModelPart part(Look look) {
        if (wide == null) {
            var models = UnityClient.mc().getEntityModels();
            wide = models.bakeLayer(ModelLayers.PLAYER);
            slim = models.bakeLayer(ModelLayers.PLAYER_SLIM);
        }
        ModelPart root = look.skin.model() == PlayerModelType.SLIM ? slim : wide, right = root.getChild("right_arm"), left = root.getChild("left_arm"), head = root.getChild("head");
        root.getAllParts().forEach(ModelPart::resetPose);
        head.xScale = head.yScale = head.zScale = look.head;
        switch (look.pose) {
            // Arms spread, as the totem has them.
            case TOTEM -> {
                right.zRot = 1.15f;
                left.zRot = -1.15f;
                root.getChild("right_leg").zRot = 0.05f;
                root.getChild("left_leg").zRot = -0.05f;
            }
            case STANDING -> {
                right.zRot = 0.08f;
                left.zRot = -0.08f;
            }
            case FLYING -> {
                right.zRot = 2.75f;
                left.zRot = -0.35f;
                root.getChild("right_leg").xRot = 0.25f;
                root.getChild("left_leg").xRot = -0.1f;
            }
        }
        return root;
    }

    /** From the model's space, upside down and looking away, to the cube an item fills. */
    private static void place(PoseStack pose, Look look) {
        pose.translate(0.5f, 0.5f, 0.5f);
        pose.mulPose(Axis.YP.rotationDegrees(180));
        // From the feet to the top of the head, in sixteenths.
        float high = 24.5f + 8 * look.head, k = 16 / high;
        pose.scale(-k, -k, k);
        // The feet are at 24 sixteenths, the head's top above 0.
        pose.translate(0, -(24 - high / 2) / 16, 0);
    }

    @Override
    public void submit(Look look, ItemDisplayContext context, PoseStack pose, SubmitNodeCollector out, int light, int overlay, boolean foil, int outline) {
        if (look == null) return;
        pose.pushPose();
        place(pose, look);
        out.submitModelPart(part(look), pose, RenderTypes.entityTranslucent(look.skin.body().texturePath()), light, overlay, null, false, foil, -1, null, outline);
        pose.popPose();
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
