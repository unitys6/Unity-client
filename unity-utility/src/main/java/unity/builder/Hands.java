package unity.builder;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import unity.utils.Keys;

/**
 * The keys it holds down. It only lets go of what it pressed itself; what you hold stays held. Minecraft lets go of all of
 * them when a window opens, so they're pressed again each time.
 */
final class Hands {
    private static final Minecraft mc = Minecraft.getInstance();
    private boolean attacks, sneaks, jumps, walks;

    void sneak(boolean on) {
        if (sneaks == on && !on) return;
        sneaks = on;
        hold(mc.options.keyShift, on);
    }

    void jump(boolean on) {
        if (jumps == on && !on) return;
        jumps = on;
        hold(mc.options.keyJump, on);
    }

    void attack(boolean on) {
        if (attacks == on && !on) return;
        attacks = on;
        hold(mc.options.keyAttack, on);
    }

    /** Walks toward a side with whichever of the four keys fit the way you're looking, or stands with null. */
    void walk(Direction to) {
        if (to == null && !walks) return;
        walks = to != null;
        var o = mc.options;
        int eighth = to == null ? -1 : Math.floorMod(Math.round(Mth.wrapDegrees(to.toYRot() - mc.player.getYRot()) / 45), 8);
        hold(o.keyUp, eighth == 0 || eighth == 1 || eighth == 7);
        hold(o.keyRight, eighth >= 1 && eighth <= 3);
        hold(o.keyDown, eighth >= 3 && eighth <= 5);
        hold(o.keyLeft, eighth >= 5);
    }

    void use() {
        Keys.click(mc.options.keyUse);
    }

    void letGo() {
        sneak(false);
        jump(false);
        attack(false);
        walk(null);
    }

    /** Whether you're pressing something yourself. In a window the keys mean something else. */
    static boolean yours() {
        if (mc.screen != null) return false;
        var o = mc.options;
        for (KeyMapping k : new KeyMapping[] {o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyAttack, o.keyUse}) if (Keys.held(k)) return true;
        return false;
    }

    private static void hold(KeyMapping key, boolean on) {
        Keys.set(key, on || mc.screen == null && Keys.held(key));
    }
}
