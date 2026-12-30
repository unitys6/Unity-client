package unity.rendering.items;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import unity.UnityClient;
import unity.pets.Shape;

/** A hand with fingers at the end of your arm: gloved, or bare in the colour of your own skin. Its shape comes out of {@code art/hands.py}. */
public final class Gloves {
    /** What's on the hand. */
    public enum Look { MIDNIGHT, BLACK, CRIMSON, GOLD, SNOW, JUNGLE, AMETHYST, BARE }

    /** What the fingers do. */
    public enum Fingers {
        /** Closed around a handle. */
        GRIP(0, 0, 0, 0),
        /** Under and beside something wide. */
        CARRY(8, 46, 50, -26),
        /** At rest, half open. */
        REST(-4, 30, 26, -6),
        /** Two of them at a string. */
        PULL(0, 22, 12, 0);

        final float knuckle, middle, tip, thumb;

        Fingers(float knuckle, float middle, float tip, float thumb) {
            this.knuckle = knuckle;
            this.middle = middle;
            this.tip = tip;
            this.thumb = thumb;
        }
    }

    private static final Map<String, Integer> SKINS = new HashMap<>();
    /** The upper arm down to the cuff, with what the skin has there: in both widths, for both sides. */
    private static final ModelPart[] ARMS = new ModelPart[4];

    private Gloves() {}

    /** @param where the arm is in, as {@link Grip} has it */
    public static void draw(PoseStack pose, SubmitNodeCollector out, Look look, Fingers fingers, Identifier skin, boolean left, boolean slim, boolean sleeve, int light, int overlay) {
        ModelPart arm = arm(left, slim);
        arm.getChild("sleeve").visible = sleeve;
        out.submitModelPart(arm, pose, RenderTypes.entityTranslucent(skin), light, overlay, null);

        Shape hand = Shape.of("hand");
        for (int i = 0; i < 4; i++) {
            // The outer fingers let go first.
            float more = 1 + (i - 1.5f) * 0.12f;
            bend(hand, "finger_" + i, fingers.knuckle * more);
            bend(hand, "finger_" + i + "_b", fingers.middle * more);
            bend(hand, "finger_" + i + "_c", fingers.tip * more);
        }
        bend(hand, "thumb", fingers.thumb);
        pose.pushPose();
        if (left) pose.scale(-1, 1, 1);
        if (slim) pose.translate(0.5f / 16, 0, 0);
        Identifier paint = Identifier.fromNamespaceAndPath("unityutility", "textures/glove/" + look.name().toLowerCase(Locale.ROOT) + ".png");
        out.submitModelPart(hand.root, pose, RenderTypes.entityCutoutNoCull(paint), light, overlay, null, false, false, look == Look.BARE ? colour(skin, left) : -1, null, 0);
        pose.popPose();
    }

    private static void bend(Shape hand, String part, float degrees) {
        ModelPart p = hand.parts.get(part);
        p.resetPose();
        p.zRot += degrees * Mth.DEG_TO_RAD;
    }

    private static ModelPart arm(boolean left, boolean slim) {
        int i = (left ? 1 : 0) + (slim ? 2 : 0);
        if (ARMS[i] == null) {
            MeshDefinition mesh = new MeshDefinition();
            int wide = slim ? 3 : 4;
            float x = left ? -1 : 1 - wide;
            mesh.getRoot().addOrReplaceChild("arm", CubeListBuilder.create().texOffs(left ? 32 : 40, left ? 48 : 16).addBox(x, -2, -2, wide, 7.5f, 4), PartPose.ZERO);
            mesh.getRoot().addOrReplaceChild("sleeve", CubeListBuilder.create().texOffs(left ? 48 : 40, left ? 48 : 32).addBox(x, -2, -2, wide, 7, 4, new CubeDeformation(0.25f)), PartPose.ZERO);
            ARMS[i] = LayerDefinition.create(mesh, 64, 64).bakeRoot();
        }
        return ARMS[i];
    }

    /** What colour the hand has on a skin, going by its last two rows. */
    private static int colour(Identifier skin, boolean left) {
        return SKINS.computeIfAbsent(skin + (left ? " left" : " right"), k -> {
            try (InputStream in = UnityClient.mc().getResourceManager().open(skin); NativeImage image = NativeImage.read(in)) {
                return average(image, left);
            } catch (IOException | RuntimeException e) {
                NativeImage loaded = UnityClient.mc().getTextureManager().getTexture(skin) instanceof net.minecraft.client.renderer.texture.DynamicTexture t ? t.getPixels() : null;
                return loaded == null ? 0xFFE0AC8C : average(loaded, left);
            }
        });
    }

    static int average(NativeImage image, boolean left) {
        int r = 0, g = 0, b = 0, n = 0;
        int scale = Math.max(1, image.getWidth() / 64);
        for (int x = left ? 32 : 40; x < (left ? 46 : 54); x++) for (int y = left ? 62 : 30; y < (left ? 64 : 32); y++) {
            int c = image.getPixel(x * scale, y * scale);
            if ((c >>> 24) < 128) continue;
            r += c >> 16 & 255;
            g += c >> 8 & 255;
            b += c & 255;
            n++;
        }
        // The texture in greys is a little darker than white.
        return n == 0 ? 0xFFE0AC8C : 0xFF000000 | Math.min(255, r / n * 108 / 100) << 16 | Math.min(255, g / n * 108 / 100) << 8 | Math.min(255, b / n * 108 / 100);
    }
}
