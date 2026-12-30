package unity.travel;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import unity.utils.Keys;

/** Works the ordinary keys and turns the view, and knows when you want them back. */
final class Hands {
    private static final Minecraft mc = Minecraft.getInstance();
    private boolean holding;
    /** How it left the view, and how far that has been turned by anything else since. */
    private float left = Float.NaN, turned;

    private static KeyMapping[] keys() {
        Options o = mc.options;
        return new KeyMapping[] {o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift, o.keySprint};
    }

    /** Whether you're pressing one of the movement keys yourself. In a screen they mean something else. */
    boolean yours() {
        if (mc.screen != null) return false;
        KeyMapping[] keys = keys();
        for (int i = 0; i < 6; i++) if (Keys.held(keys[i])) return true;
        return false;
    }

    /** Turns the view, at most so many degrees a tick and slower toward the end. */
    void look(double yaw, double pitch, float most) {
        LocalPlayer me = mc.player;
        if (!Float.isNaN(left)) turned += Mth.wrapDegrees(me.getYRot() - left);
        View.toward(yaw, pitch, most);
        left = me.getYRot();
    }

    /** Degrees the mouse has turned the view since this was last asked. */
    float turned() {
        float by = turned;
        turned = 0;
        return by;
    }

    static double yaw(Vec3 by) {
        return Math.toDegrees(Math.atan2(-by.x, by.z));
    }

    /** Walks in a direction with whichever of the four keys fit the way you're looking. */
    void walk(double yaw, boolean go, boolean jump, boolean sneak, boolean sprint) {
        holding = true;
        Options o = mc.options;
        int eighth = Math.floorMod(Math.round(Mth.wrapDegrees((float) yaw - mc.player.getYRot()) / 45), 8);
        Keys.set(o.keyUp, go && (eighth <= 1 || eighth == 7));
        Keys.set(o.keyRight, go && eighth >= 1 && eighth <= 3);
        Keys.set(o.keyDown, go && eighth >= 3 && eighth <= 5);
        Keys.set(o.keyLeft, go && eighth >= 5);
        Keys.set(o.keyJump, jump);
        Keys.set(o.keyShift, sneak);
        Keys.set(o.keySprint, go && sprint && eighth == 0);
    }

    void jump(boolean down) {
        holding = true;
        Keys.set(mc.options.keyJump, down);
    }

    /** Leaves the keys as you hold them yourself. */
    void release() {
        left = Float.NaN;
        turned = 0;
        if (!holding) return;
        holding = false;
        for (KeyMapping key : keys()) Keys.set(key, mc.screen == null && Keys.held(key));
    }
}
