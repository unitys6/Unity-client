package unity.pets;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;

/** Moves a home-made pet: it walks, sits down, looks around, dances, and does what it's known for when it's stroked. */
final class Puppet {
    /** How long a stroke with the bat takes, and how many there are: tung, tung, tung. */
    static final int KNOCK = 9, KNOCKS = 3;
    private static final float QUARTER = (float) (Math.PI / 2);

    private final PetKind kind;
    private final Shape shape;
    private float sat, sitting, joy, joyBefore, spun, spinning;
    private boolean dances;
    private int knock = -1;

    Puppet(PetKind kind, String name) {
        this.kind = kind;
        shape = Shape.of(name);
    }

    // ------------------------------------------------------------ every tick

    /** Starts what it's known for. */
    void act() {
        knock = 0;
    }

    /** @return whether the bat comes down in this tick */
    boolean tick(boolean sits, boolean dances, boolean glad) {
        sat = sitting;
        sitting = Math.clamp(sitting + (sits && knock < 0 ? 0.12f : -0.2f), 0, 1);
        joyBefore = joy;
        joy += ((glad || dances ? 1 : 0) - joy) * 0.25f;
        spun = spinning;
        spinning += joy;
        this.dances = dances;
        if (knock < 0) return false;
        boolean hit = knock % KNOCK == KNOCK / 2;
        if (++knock >= KNOCK * KNOCKS) knock = -1;
        return hit;
    }

    // ------------------------------------------------------------ drawing

    void submit(LivingEntityRenderState s, float partial, PoseStack pose, SubmitNodeCollector out) {
        float sit = ease(Mth.lerp(partial, sat, sitting)), lower = pose(s, partial, sit);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180 - s.bodyRot));
        pose.scale(-s.scale, -s.scale, s.scale);
        pose.translate(0, -1.5f + lower / 16, 0);
        out.submitModelPart(shape.root, pose, shape.clear ? RenderTypes.entityTranslucent(shape.paint) : RenderTypes.entityCutoutNoCull(shape.paint), s.lightCoords, OverlayTexture.NO_OVERLAY, null);
        if (shape.glow != null) out.order(1).submitModelPart(shape.root, pose, RenderTypes.eyes(shape.glow), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, null);
        pose.popPose();
    }

    /** Puts every part where it belongs. @return how far it all sinks, in sixteenths of a block */
    private float pose(LivingEntityRenderState s, float partial, float sit) {
        shape.parts.values().forEach(ModelPart::resetPose);
        float t = s.ageInTicks, at = s.walkAnimationPos * 0.6662f, fast = s.walkAnimationSpeed * (1 - sit), yaw = s.yRot * Mth.DEG_TO_RAD, up = s.xRot * Mth.DEG_TO_RAD, glad = Mth.lerp(partial, joyBefore, joy), spin = Mth.lerp(partial, spun, spinning);
        float swing = Mth.cos(at) * fast, breath = Mth.sin(t * 0.09f);

        ModelPart body = part("body"), head = part("head");
        if (head != null) {
            head.yRot += yaw;
            head.xRot += up;
        } else {
            // One piece: it all leans to where it looks.
            body.yRot += yaw * 0.45f;
            body.xRot += up * 0.25f;
        }
        body.zRot += swing * 0.05f;

        float legs = 0;
        for (String leg : new String[] {"right_leg", "left_leg", "right_back_leg", "left_back_leg", "back_leg"}) {
            ModelPart p = part(leg);
            if (p == null) continue;
            boolean back = leg.contains("back");
            float beat = leg.equals("back_leg") ? Mth.sin(at) * fast : leg.startsWith("right") != back ? swing : -swing;
            // Sitting: the front ones straight ahead, the ones behind to the back.
            p.xRot += beat * 1.1f * (1 - sit) + (back ? 1 : -1) * QUARTER * 0.94f * sit;
            legs = 24 - p.y;
        }
        ModelPart right = part("right_arm"), left = part("left_arm");
        if (right != null && left != null) {
            right.xRot -= swing * 0.7f;
            left.xRot += swing * 0.7f;
            right.zRot += 0.04f + breath * 0.04f;
            left.zRot -= 0.04f + breath * 0.04f;
        }
        switch (kind) {
            case TUNG_TUNG_TUNG_SAHUR -> {
                if (knock >= 0) {
                    // Up slowly, down fast.
                    float k = ((knock + partial) % KNOCK) / KNOCK, high = k < 0.5f ? Mth.sin(k * 2 * QUARTER) : k < 0.62f ? 1 - (k - 0.5f) / 0.12f : 0;
                    right.xRot -= 0.3f + high * 1.9f;
                    body.xRot += 0.10f - high * 0.16f;
                    part("right_brow").y -= high;
                    part("left_brow").y -= high;
                } else if (dances) right.xRot -= 1.4f + Mth.sin(t * 0.7f) * 0.5f;
                left.zRot -= glad * 0.9f;
                body.zRot += Mth.sin(t * 0.35f) * 0.16f * glad;
            }
            case TRALALERO_TRALALA -> {
                float wag = Mth.sin(at * 1.3f) * fast * 0.5f + Mth.sin(t * 0.08f) * 0.08f + Mth.sin(t * 0.8f) * 0.35f * glad;
                part("tail").yRot += wag;
                part("tail_end").yRot += wag * 1.2f;
                part("jaw").xRot += 0.10f + breath * 0.05f + (0.25f + 0.2f * Mth.sin(t * 0.9f)) * glad;
                part("right_fin").zRot += breath * 0.08f + Mth.sin(t * 0.6f) * 0.4f * glad;
                part("left_fin").zRot -= breath * 0.08f + Mth.sin(t * 0.6f) * 0.4f * glad;
            }
            case BALLERINA_CAPPUCCINA -> {
                // On one leg, once around in a second.
                float whirl = spin * 0.32f;
                body.yRot += whirl;
                part("right_leg").yRot += whirl;
                ModelPart leg = part("left_leg");
                leg.yRot += whirl;
                leg.xRot += 0.9f * glad;
                right.zRot += 0.5f * glad + breath * 0.05f;
                left.zRot -= 0.5f * glad + breath * 0.05f;
                part("tutu").y += Mth.sin(t * 0.5f) * 0.25f * (fast + glad);
                part("tutu").xScale = part("tutu").zScale = 1 + 0.12f * glad;
            }
            case CAPYBARA -> {
                ModelPart orange = part("orange");
                float jump = Math.abs(Mth.sin(t * 0.35f)) * glad;
                orange.y -= jump * 5;
                orange.yRot += spin * 0.3f;
                orange.zRot += swing * 0.12f;
                // Asleep, nearly.
                head.xRot += sit * 0.12f + breath * 0.03f;
            }
            case ROBOT -> {
                part("aerial").zRot += Mth.sin(t * 0.25f) * 0.08f + Mth.sin(t * 0.9f) * 0.35f * glad - swing * 0.2f;
                right.xRot -= glad * 2.6f;
                left.xRot -= glad * 2.6f;
                right.zRot += Mth.sin(t * 0.7f) * 0.35f * glad;
                left.zRot += Mth.sin(t * 0.7f) * 0.35f * glad;
                head.zRot += Mth.sin(t * 0.35f) * 0.18f * glad;
            }
            case GHOST -> {
                body.yRot += spin * 0.25f;
                body.xRot += Math.min(0.5f, s.walkAnimationSpeed * 0.5f);
                right.xRot -= 0.5f + breath * 0.2f + glad;
                left.xRot -= 0.5f - breath * 0.2f + glad;
                for (int i = 0; i < 8; i++) {
                    ModelPart rag = part("rag_" + i);
                    rag.xRot += Mth.sin(t * 0.14f + i * 1.9f) * 0.22f + s.walkAnimationSpeed * 0.5f;
                    rag.zRot += Mth.cos(t * 0.12f + i * 2.3f) * 0.18f;
                }
            }
            case UFO -> {
                part("saucer").yRot += t * 0.06f + spin * 0.25f;
                part("alien").yRot += yaw * 0.6f;
                part("alien").y -= Math.abs(Mth.sin(t * 0.4f)) * glad;
                body.xRot += Math.min(0.35f, s.walkAnimationSpeed * 0.4f);
                body.zRot += Mth.sin(t * 0.07f) * 0.05f;
                for (int i = 0; i < 8; i++) {
                    ModelPart lamp = part("lamp_" + i);
                    lamp.xScale = lamp.yScale = lamp.zScale = 1 + 0.35f * Mth.sin(t * 0.3f - i * QUARTER / 2);
                }
            }
            default -> { }
        }
        return Math.max(0, legs - 1.2f) * sit;
    }

    private ModelPart part(String name) {
        return shape.parts.get(name);
    }

    private static float ease(float t) {
        return t * t * (3 - 2 * t);
    }
}
