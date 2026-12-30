package unity.modules.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import unity.UnityClient;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.items.Gloves;
import unity.rendering.items.Grip;
import unity.setting.BoolSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;

/** Your own arms, holding what Minecraft lets float in front of you. */
@ModuleInfo(id = "real-hands", name = "Real Hands", category = Category.RENDER, icon = "hand", since = "2.1", description = "Your hands hold every item: gloved or bare, with fingers that close around the handle, and both of them at a bow.")
public final class RealHands extends Module {
    /** What your hands look like. */
    public enum Style { FINGERS, BLOCKY }

    private final ModeSetting<Style> style = add(new ModeSetting<>("Style", "Fingers close around what you hold. Blocky: your arm the way Minecraft draws it.", Style.FINGERS));
    private final ModeSetting<Gloves.Look> gloves = add(Setting.when(() -> style.get() == Style.FINGERS, new ModeSetting<>("Gloves", "Bare is without any, in the colour of your skin.", Gloves.Look.MIDNIGHT)));
    private final BoolSetting empty = add(Setting.when(() -> style.get() == Style.FINGERS, new BoolSetting("Empty hand", "Also when there's nothing in it.", true)));
    private final BoolSetting both = add(new BoolSetting("Draw with both", "The other hand pulls the string of a bow or a crossbow.", true));
    private final NumberSetting lift = add(new NumberSetting("Into view", "Holds things higher, so that the hand on them shows. 0 leaves them where Minecraft has them.", 100, 0, 100, 5, "%"));
    private final BoolSetting sleeves = add(new BoolSetting("Sleeves", "The second layer of your skin.", true));
    private final NumberSetting size = add(new NumberSetting("Arm size", "How thick your arms are.", 100, 60, 140, 5, "%"));
    private final ItemStackRenderState seen = new ItemStackRenderState(), mine = new ItemStackRenderState();
    /** Where the view was before Minecraft moved the hand. */
    private final Matrix4f view = new Matrix4f();
    private ModelPart wide, slim;

    /** Before the hand is moved to its place. */
    public void begin(PoseStack pose) {
        if (isEnabled()) view.set(pose.last().pose());
    }

    /** Draws the arms for an item that's about to be drawn. */
    public void hold(AbstractClientPlayer player, ItemStack item, ItemDisplayContext context, PoseStack pose, SubmitNodeCollector out, int light) {
        // Maps have hands already, and knives their own.
        Knives knives = UnityClient.get().modules.get(Knives.class);
        if (!isEnabled() || player.isInvisible() || item.isEmpty() || item.has(DataComponents.MAP_ID) || knives.isEnabled() && knives.knife(item)) return;
        boolean left = context == ItemDisplayContext.FIRST_PERSON_LEFT_HAND, thin = player.getSkin().model() == PlayerModelType.SLIM;
        var models = mc.getItemModelResolver();
        models.updateForTopItem(mine, item, context, player.level(), player, player.getId() + context.ordinal());
        models.updateForTopItem(seen, item, left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, player.level(), player, player.getId() + context.ordinal());
        if (mine.isEmpty()) return;
        ItemTransform first = mine.layers[0].transform, third = seen.isEmpty() ? ItemTransform.NO_TRANSFORM : seen.layers[0].transform;
        Matrix4f where = Grip.hold(first, third, Grip.handle(mine.getModelBoundingBox(), left), left, thin, size.f() / 100);
        Vector3f string = player.isUsingItem() && player.getUseItem() == item ? string(player, item) : null;
        // The item itself is drawn right after this, in the same place. A bow that's drawn is in the middle of the view already.
        if (string == null) pose.last().pose().mulLocal(new Matrix4f(view).invert().translateLocal(Grip.show(where, left, thin).mul(lift.f() / 100)).mulLocal(view));
        arm(player, left, thin, where, handled(item) ? Gloves.Fingers.GRIP : Gloves.Fingers.CARRY, pose, out, light);
        if (!both.get() || string == null) return;
        // To where the string is in the view, whichever way the bow is held.
        Matrix4f back = new Matrix4f(pose.last().pose()).invert().mul(view);
        Vector3f at = new Matrix4f(back).invert().mul(Grip.item(first, left)).transformPosition(string);
        arm(player, !left, thin, back.mul(Grip.pull(at, !left, thin, size.f() / 100)), Gloves.Fingers.PULL, pose, out, light);
    }

    /** Where the hand has the string, in the item's cube from 0 to 1, or null when there's nothing to pull. */
    private static Vector3f string(AbstractClientPlayer player, ItemStack item) {
        float used = item.getUseDuration(player) - player.getUseItemRemainingTicks() + mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        if (item.getItem() instanceof BowItem) {
            float drawn = Math.min(1, used / 20), at = 10.4f + 2.2f * Math.min(1, (drawn * drawn + drawn * 2) / 3);
            return new Vector3f(at / 16, 1 - at / 16, 0.5f);
        }
        if (item.getItem() instanceof CrossbowItem && !CrossbowItem.isCharged(item)) {
            float at = 9 + 3.2f * Math.min(1, used / Math.max(1, CrossbowItem.getChargeDuration(item, player)));
            return new Vector3f(at / 16, 1 - at / 16, 0.5f);
        }
        return null;
    }

    /** Whether there's something to close the fingers around, rather than a block or a plate. */
    private boolean handled(ItemStack item) {
        return mine.getModelBoundingBox().getXsize() < 0.3 || item.has(DataComponents.TOOL) || item.has(DataComponents.WEAPON);
    }

    /** Whether the hands have fingers now. */
    public boolean fingers() {
        return isEnabled() && style.get() == Style.FINGERS;
    }

    /** Draws one arm with a hand at its end, for a knife. */
    public void fingers(AbstractClientPlayer player, boolean left, PoseStack pose, SubmitNodeCollector out, int light, int overlay) {
        draw(player, left, player.getSkin().model() == PlayerModelType.SLIM, Gloves.Fingers.GRIP, pose, out, light, overlay);
    }

    /**
     * Draws a hand with nothing in it, in the place Minecraft has the arm.
     *
     * @return whether it did
     */
    public boolean empty(AbstractClientPlayer player, boolean left, PoseStack pose, SubmitNodeCollector out, int light) {
        if (!fingers() || !empty.get() || player.isInvisible()) return false;
        boolean thin = player.getSkin().model() == PlayerModelType.SLIM;
        pose.pushPose();
        // Where the shoulder is in Minecraft's own model, and how it turns the arm outwards a little.
        pose.translate((left ? 5 : -5) / 16f, 2 / 16f, 0);
        pose.mulPose(com.mojang.math.Axis.ZP.rotation(left ? -0.1f : 0.1f));
        draw(player, left, thin, Gloves.Fingers.REST, pose, out, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        return true;
    }

    private void draw(AbstractClientPlayer player, boolean left, boolean thin, Gloves.Fingers fingers, PoseStack pose, SubmitNodeCollector out, int light, int overlay) {
        Gloves.draw(pose, out, gloves.get(), fingers, UnityClient.get().modules.get(GlassSkin.class).arm(player.getSkin().body().texturePath()), left, thin,
            sleeves.get() && player.isModelPartShown(left ? PlayerModelPart.LEFT_SLEEVE : PlayerModelPart.RIGHT_SLEEVE), light, overlay);
    }

    private void arm(AbstractClientPlayer player, boolean left, boolean thin, Matrix4f where, Gloves.Fingers fingers, PoseStack pose, SubmitNodeCollector out, int light) {
        if (style.get() == Style.FINGERS) {
            pose.pushPose();
            pose.mulPose(where);
            draw(player, left, thin, fingers, pose, out, light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
            return;
        }
        if (wide == null) {
            wide = mc.getEntityModels().bakeLayer(ModelLayers.PLAYER);
            slim = mc.getEntityModels().bakeLayer(ModelLayers.PLAYER_SLIM);
        }
        ModelPart arm = (thin ? slim : wide).getChild(left ? "left_arm" : "right_arm");
        arm.resetPose();
        arm.x = arm.y = arm.z = 0;
        arm.getChild(left ? "left_sleeve" : "right_sleeve").visible = sleeves.get() && player.isModelPartShown(left ? PlayerModelPart.LEFT_SLEEVE : PlayerModelPart.RIGHT_SLEEVE);
        pose.pushPose();
        pose.mulPose(where);
        out.submitModelPart(arm, pose, RenderTypes.entityTranslucent(UnityClient.get().modules.get(GlassSkin.class).arm(player.getSkin().body().texturePath())), light, OverlayTexture.NO_OVERLAY, null);
        pose.popPose();
    }
}
