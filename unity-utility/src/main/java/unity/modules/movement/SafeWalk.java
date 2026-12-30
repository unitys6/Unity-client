package unity.modules.movement;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.BoolSetting;
import unity.setting.ModeSetting;
import unity.utils.Keys;

/**
 * Two ways to stay on: really sneaking for the moment at the edge, which every server knows, or Minecraft's edge check
 * without sneaking. A server that works out movement itself expects somebody who doesn't sneak to walk off, and puts
 * them there: with Grim the second way throws you down.
 */
@ModuleInfo(id = "safe-walk", name = "SafeWalk", category = Category.MOVEMENT, icon = "footprints", shelved = true, description = "Stops you at the edges of blocks. It sneaks for you just at the edge, or holds you there at full speed.")
public final class SafeWalk extends Module {
    public enum How { SNEAK, FULL_SPEED }

    /** How far down still counts as ground: a step, as Minecraft has it for sneaking. */
    private static final double STEP = 0.6;
    /** Below this many blocks a tick somebody stands. */
    private static final double SLOWEST = 0.003;

    private final ModeSetting<How> how = add(new ModeSetting<>("How", "Sneak presses the sneak key just at the edge and works on every server. Full speed holds you without sneaking; servers with Grim or a similar anti-cheat push you off the edge for it.", How.SNEAK));
    private final BoolSetting sprinting = add(new BoolSetting("While sprinting", "Off lets you run off edges on purpose.", true));
    private final BoolSetting jump = add(new BoolSetting("Let go while jumping", "Holding jump takes you over the edge.", true));
    /** Whether the sneak key is down because of this. */
    private boolean sneaking;

    public SafeWalk() {
        on(Events.WorldChange.class, e -> sneaking = false);
        on(Events.Tick.class, e -> {
            boolean edge = how.get() == How.SNEAK && wanted() && mc.screen == null && edgeAhead(mc.player);
            if (edge == sneaking) {
                if (edge) Keys.set(mc.options.keyShift, true);
                return;
            }
            if (edge) Keys.set(mc.options.keyShift, sneaking = true);
            else letGo();
        });
    }

    private boolean wanted() {
        return mc.player != null && (sprinting.get() || !mc.player.isSprinting()) && !(jump.get() && mc.options.keyJump.isDown());
    }

    /** Asked by Minecraft's own movement code whenever the player is about to step. */
    public boolean holdsEdges() {
        return isEnabled() && how.get() == How.FULL_SPEED && wanted();
    }

    /** Whether the next steps, by the keys or by the speed there already is, lead to where there's nothing to stand on. */
    private static boolean edgeAhead(LocalPlayer me) {
        if (!me.onGround() || me.isPassenger() || me.getAbilities().flying || me.isInWater() || me.isInLava()) return false;
        Vec3 speed = me.getDeltaMovement();
        double fast = Math.hypot(speed.x, speed.z);
        Vec2 keys = me.input.getMoveVector();
        double turn = me.getYRot() * Mth.DEG_TO_RAD, x = keys.x * Math.cos(turn) - keys.y * Math.sin(turn), z = keys.y * Math.cos(turn) + keys.x * Math.sin(turn);
        // Without a key it only matters how far the speed still carries. Minecraft drops what's slower than that.
        return nothingAt(me, x, z, 0.2 + 2 * fast) || fast >= SLOWEST && nothingAt(me, speed.x, speed.z, 0.01 + 2.3 * fast);
    }

    private static boolean nothingAt(LocalPlayer me, double x, double z, double reach) {
        double length = Math.hypot(x, z);
        if (length < 1e-3) return false;
        AABB box = me.getBoundingBox().move(x / length * reach, 0, z / length * reach);
        return me.level().noCollision(me, new AABB(box.minX, box.minY - STEP, box.minZ, box.maxX, box.minY, box.maxZ));
    }

    private void letGo() {
        if (!sneaking) return;
        sneaking = false;
        if (mc.screen == null) Keys.set(mc.options.keyShift, Keys.held(mc.options.keyShift));
    }

    @Override
    protected void onDisable() {
        letGo();
    }
}
