package unity.rendering.items;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.world.InteractionHand;

/** The item in your main hand held up and shown off, for whoever asks for it: Inspect and View Model. */
public final class Showing {
    /** How it's turned: once around, first one side and then the other, thrown up and caught, or over like a wheel. */
    public enum Style { TURN, SIDES, TOSS, WHEEL }

    private static Style style = Style.TURN;
    private static double seconds = 2.6;
    private static long begun;

    private Showing() {}

    /** Begins, unless one is still going on. */
    public static void start(Style how, double length) {
        if (busy()) return;
        style = how;
        seconds = length;
        begun = System.nanoTime();
    }

    public static boolean busy() {
        return begun != 0 && time() < 1;
    }

    /** From 0 at the beginning to 1 at the end. */
    private static double time() {
        return (System.nanoTime() - begun) / 1e9 / seconds;
    }

    private static double smooth(double t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** How far the item is held up, 0 to 1. */
    private static double up(InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || !busy()) return 0;
        double t = time();
        return smooth(Math.min(t, 1 - t) / 0.18);
    }

    /** Moves the hand. {@code side} is 1 for the right and -1 for the left. */
    public static void place(PoseStack pose, InteractionHand hand, int side) {
        double up = up(hand);
        if (up <= 0) return;
        pose.translate(-side * 0.42 * up, 0.18 * up, 0.05 * up);
        if (style == Style.TOSS) {
            double t = flight();
            pose.translate(0, 1.5 * t * (1 - t), 0);
        }
    }

    /** How far through the air it is after it was let go of, 0 to 1. */
    private static double flight() {
        return Math.clamp((time() - 0.22) / 0.5, 0, 1);
    }

    /** Turns the item in its place. */
    public static void turn(PoseStack pose, InteractionHand hand, int side) {
        double up = up(hand);
        if (up <= 0) return;
        double t = time();
        pose.mulPose(Axis.XP.rotationDegrees((float) (12 * up)));
        switch (style) {
            case TURN -> pose.mulPose(Axis.YP.rotationDegrees((float) (side * 360 * smooth(t))));
            case SIDES -> {
                // To one side, a moment to look at it, to the other, and back.
                double way = smooth(t / 0.28) - 2 * smooth((t - 0.42) / 0.2) + smooth((t - 0.78) / 0.22);
                pose.mulPose(Axis.YP.rotationDegrees((float) (side * 62 * way)));
                pose.mulPose(Axis.ZP.rotationDegrees((float) (side * 24 * way)));
            }
            case TOSS -> pose.mulPose(Axis.XP.rotationDegrees((float) (-720 * flight())));
            case WHEEL -> pose.mulPose(Axis.ZP.rotationDegrees((float) (-side * 360 * smooth(t))));
        }
    }
}
