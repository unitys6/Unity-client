package unity.players.moves;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import org.joml.Quaternionf;
import unity.UnityClient;
import unity.modules.render.Emotes;
import unity.modules.render.WalkStyle;

/**
 * Moves your own figure on your own screen: it's handed to Minecraft's model after Minecraft has posed it, so armour,
 * capes and whatever is in the hands go along. Nobody else sees any of it, as nothing is sent.
 */
public final class Figure {
    /** One thing the figure does, and how much of it: movements begin and end gradually. {@code looking} keeps the head's own turns. */
    public record Layer(Posture posture, float share, boolean looking) {}

    private static final RenderStateDataKey<List<Layer>> LAYERS = RenderStateDataKey.create(() -> "unityutility figure");

    private Figure() {}

    /** Called when Minecraft has looked at a player for this frame. */
    public static void look(AvatarRenderState state) {
        var mc = UnityClient.mc();
        if (!UnityClient.ready() || mc.player == null || state.id != mc.player.getId()) {
            state.setData(LAYERS, null);
            return;
        }
        List<Layer> layers = new ArrayList<>(2);
        if (upright(state)) {
            Layer walk = UnityClient.get().modules.get(WalkStyle.class).layer(state);
            if (walk != null) layers.add(walk);
            Layer emote = UnityClient.get().modules.get(Emotes.class).layer();
            if (emote != null) layers.add(emote);
        }
        state.setData(LAYERS, layers.isEmpty() ? null : layers);
    }

    /** Has the figure do just this, as in the wheel. */
    public static void show(AvatarRenderState state, Posture posture) {
        state.setData(LAYERS, List.of(new Layer(posture, 1, true)));
    }

    public static List<Layer> of(AvatarRenderState state) {
        List<Layer> layers = state.getData(LAYERS);
        return layers == null ? List.of() : layers;
    }

    private static boolean upright(AvatarRenderState s) {
        return !s.isPassenger && !s.isFallFlying && !s.isVisuallySwimming && s.swimAmount <= 0 && !s.isAutoSpinAttack && s.deathTime <= 0 && (s.pose == Pose.STANDING || s.pose == Pose.CROUCHING);
    }

    /** Called when Minecraft has posed a model for this player: its body, its armour or its cape. */
    public static void pose(HumanoidModel<?> model, AvatarRenderState state) {
        List<Layer> layers = state.getData(LAYERS);
        if (layers == null) return;
        for (Layer layer : layers) {
            Posture p = layer.posture;
            float share = layer.share;
            if (p.set[Posture.HEAD]) head(model.head, p.part[Posture.HEAD], share, layer.looking);
            if (p.set[Posture.BODY]) part(model.body, p.part[Posture.BODY], share);
            if (p.set[Posture.RIGHT_ARM] && free(state, HumanoidArm.RIGHT)) part(model.rightArm, p.part[Posture.RIGHT_ARM], share);
            if (p.set[Posture.LEFT_ARM] && free(state, HumanoidArm.LEFT)) part(model.leftArm, p.part[Posture.LEFT_ARM], share);
            if (p.set[Posture.RIGHT_LEG]) part(model.rightLeg, p.part[Posture.RIGHT_LEG], share);
            if (p.set[Posture.LEFT_LEG]) part(model.leftLeg, p.part[Posture.LEFT_LEG], share);
        }
    }

    /** An arm that hits, draws a bow, eats or blocks goes on doing that. */
    private static boolean free(AvatarRenderState s, HumanoidArm arm) {
        if (s.attackTime > 0 && s.attackArm == arm) return false;
        HumanoidModel.ArmPose mine = arm == HumanoidArm.RIGHT ? s.rightArmPose : s.leftArmPose, other = arm == HumanoidArm.RIGHT ? s.leftArmPose : s.rightArmPose;
        return !mine.isTwoHanded() && !other.isTwoHanded() && (mine == HumanoidModel.ArmPose.EMPTY || mine == HumanoidModel.ArmPose.ITEM);
    }

    private static void head(ModelPart part, float[] to, float share, boolean looking) {
        // Looking about goes on, but not so far up or down that the neck would break.
        float x = to[3], y = to[4];
        if (looking) {
            x += part.xRot * 0.5f;
            y += part.yRot;
        }
        place(part, to, share);
        part.xRot += (x - part.xRot) * share;
        part.yRot += (y - part.yRot) * share;
        part.zRot += (to[5] - part.zRot) * share;
    }

    private static void part(ModelPart part, float[] to, float share) {
        place(part, to, share);
        part.xRot += (to[3] - part.xRot) * share;
        part.yRot += (to[4] - part.yRot) * share;
        part.zRot += (to[5] - part.zRot) * share;
    }

    private static void place(ModelPart part, float[] to, float share) {
        PartPose usual = part.getInitialPose();
        part.x += (usual.x() + to[0] - part.x) * share;
        part.y += (usual.y() + to[1] - part.y) * share;
        part.z += (usual.z() + to[2] - part.z) * share;
    }

    /** Moves everything at once. {@code pose} is where Minecraft has turned the player's figure upside down, at its feet. */
    public static void stand(AvatarRenderState state, PoseStack pose) {
        List<Layer> layers = state.getData(LAYERS);
        if (layers == null) return;
        for (Layer layer : layers) if (layer.posture.set[Posture.ALL]) {
            pose.translate(0, -1.501f, 0);
            turn(pose, layer.posture.part[Posture.ALL], layer.share);
            pose.translate(0, 1.501f, 0);
        }
    }

    /** What hangs on the back without being part of the body: an elytra. */
    public static void back(AvatarRenderState state, PoseStack pose) {
        List<Layer> layers = state.getData(LAYERS);
        if (layers != null) for (Layer layer : layers) if (layer.posture.set[Posture.BODY]) turn(pose, layer.posture.part[Posture.BODY], layer.share);
    }

    private static void turn(PoseStack pose, float[] by, float share) {
        pose.translate(by[0] * share / 16, by[1] * share / 16, by[2] * share / 16);
        pose.mulPose(new Quaternionf().rotationZYX(by[5] * share, by[4] * share, by[3] * share));
    }
}
