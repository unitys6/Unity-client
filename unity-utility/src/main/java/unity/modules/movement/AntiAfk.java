package unity.modules.movement;

import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.*;
import unity.utils.*;

@ModuleInfo(id = "anti-afk", name = "Anti-AFK", category = Category.MOVEMENT, icon = "hourglass", shelved = true, description = "Makes small ordinary movements after you've been idle, so you aren't kicked for it. Some servers forbid this.")
public final class AntiAfk extends Module {
    private final NumberSetting idle = add(new NumberSetting("Start after", "How long you have to be idle first.", 60, 5, 600, 5, " s"));
    private final NumberSetting every = add(new NumberSetting("Every", "Time between movements, varied by up to a third.", 20, 3, 120, 1, " s"));
    private final BoolSetting look = add(new BoolSetting("Look around", "Turns the view a little and back.", true));
    private final BoolSetting jump = add(new BoolSetting("Jump", "A single jump.", true));
    private final BoolSetting swing = add(new BoolSetting("Swing", "Swings your arm.", true));
    private final BoolSetting step = add(new BoolSetting("Step", "One step to the side and one back, unless there's a drop.", false));
    private Vec3 last = Vec3.ZERO;
    private float yaw, pitch;
    private int still, next, acting = -1;
    private int actions;

    public AntiAfk() {
        on(Events.Click.class, e -> still = 0);
        on(Events.Tick.class, e -> {
            if (acting >= 0) {
                act();
                return;
            }
            boolean moved = mc.player.position().distanceToSqr(last) > 1e-4 || mc.player.getYRot() != yaw || mc.player.getXRot() != pitch;
            remember();
            still = moved ? 0 : still + 1;
            if (still == 0) next = idle.i() * 20;
            if (still >= next && !Behind.busy()) acting = 0;
        });
    }

    private void act() {
        int t = acting++;
        if (look.get() && t < 20) mc.player.setYRot(mc.player.getYRot() + (t < 10 ? 2 : -2));
        if (jump.get()) Keys.set(mc.options.keyJump, t == 4);
        if (swing.get() && t == 8) mc.player.swing(InteractionHand.MAIN_HAND);
        if (step.get()) {
            Keys.set(mc.options.keyLeft, t >= 20 && t < 23 && ground(-1));
            Keys.set(mc.options.keyRight, t >= 26 && t < 29);
        }
        if (t < 32) return;
        stop();
        actions++;
        remember();
        next = still + (int) (every.get() * 20 * ThreadLocalRandom.current().nextDouble(0.67, 1.33));
    }

    /** Whether there's floor a block to the side. */
    private static boolean ground(int side) {
        Vec3 left = Vec3.directionFromRotation(0, mc.player.getYRot() + 90 * side);
        return !mc.level.noCollision(mc.player, mc.player.getBoundingBox().move(left.x, -0.6, left.z));
    }

    private void remember() {
        last = mc.player.position();
        yaw = mc.player.getYRot();
        pitch = mc.player.getXRot();
    }

    private void stop() {
        if (acting >= 0) {
            Keys.set(mc.options.keyJump, false);
            Keys.set(mc.options.keyLeft, false);
            Keys.set(mc.options.keyRight, false);
        }
        acting = -1;
    }

    /** Rounds of movement made so far. */
    public int actions() {
        return actions;
    }

    @Override
    public String status() {
        return acting >= 0 ? "moving" : still >= 100 ? "idle " + still / 20 + " s" : null;
    }

    @Override
    protected void onEnable() {
        still = 0;
        next = idle.i() * 20;
    }

    @Override
    protected void onDisable() {
        if (mc.player != null) stop();
    }
}
