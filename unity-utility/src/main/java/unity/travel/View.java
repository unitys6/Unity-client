package unity.travel;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/**
 * Turns your view for the modules that do so. Minecraft draws your own view only as it is on each tick, because the mouse
 * moves it between them; anything turned by a program would jump twenty times a second. So what was turned on a tick is
 * drawn little by little until the next one, and turns gather speed and slow down instead of starting at once.
 */
public final class View {
    private static float yaw, pitch, fastYaw, fastPitch;
    /** The tick of the last turn, and of the last one towards something. */
    private static int turned = -9, aimed = -9;

    private View() {}

    /** Turns towards an angle, at most so many degrees a tick. */
    public static void toward(double yaw, double pitch, float most) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me.tickCount - aimed > 2 || me.tickCount < aimed) fastYaw = fastPitch = 0;
        aimed = me.tickCount;
        fastYaw = speed(Mth.wrapDegrees((float) yaw - me.getYRot()), fastYaw, most);
        fastPitch = speed(Mth.clamp((float) pitch, -90, 90) - me.getXRot(), fastPitch, most);
        by(fastYaw, fastPitch);
    }

    /** Turns by so much, right now. */
    public static void by(float yaw, float pitch) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me.tickCount != turned) View.yaw = View.pitch = 0;
        turned = me.tickCount;
        float from = me.getXRot();
        me.setYRot(me.getYRot() + yaw);
        me.setXRot(Mth.clamp(from + pitch, -90, 90));
        View.yaw += yaw;
        View.pitch += me.getXRot() - from;
    }

    /** How fast to turn next: as fast as is left to turn calls for, but never much faster or slower than just now. */
    static float speed(float left, float now, float most) {
        if (Math.abs(left) < 0.5f && Math.abs(now) < 1.5f) return left;
        float push = Math.max(1.5f, most * 0.35f);
        return Mth.clamp(Mth.clamp(left * 0.4f, -most, most), now - push, now + push);
    }

    /** What of this tick's turn isn't to be seen yet, part of the way to the next one. */
    public static float yaw(LocalPlayer me, float partial) {
        return me.tickCount == turned ? yaw * (1 - partial) : 0;
    }

    public static float pitch(LocalPlayer me, float partial) {
        return me.tickCount == turned ? pitch * (1 - partial) : 0;
    }
}
