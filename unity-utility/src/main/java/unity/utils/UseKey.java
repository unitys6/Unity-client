package unity.utils;

import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import unity.rendering.camera.CameraRig;

/**
 * Minecraft's own use key, held for the player so that what's in the hand is used. A chest or a door in the crosshair
 * would be opened instead, so for a block it sneaks for a moment first, as you would.
 */
public final class UseKey {
    private boolean pressed, sneaking;

    /** Whether the player's hands are free for this at all: no screen, nothing being used, the camera at home. */
    public static boolean handsFree() {
        return Minecraft.getInstance().screen == null && handsFreeBehind();
    }

    /** The same for what needs none of your own keys, so that it can go on behind some windows. */
    public static boolean handsFreeBehind() {
        Minecraft mc = Minecraft.getInstance();
        CameraRig rig = CameraRig.get();
        return !Behind.busy() && mc.getOverlay() == null && mc.player.isAlive() && !mc.player.isSpectator() && !mc.player.isHandsBusy() && !mc.player.isUsingItem() && (rig == null || !rig.handsOff());
    }

    /**
     * Whether pressing the key now would use the item. Call it again the next tick when not: it may have started to sneak.
     *
     * @param through what may be in the crosshair without getting the click
     */
    public boolean aim(Predicate<Entity> through) {
        Minecraft mc = Minecraft.getInstance();
        HitResult hit = mc.hitResult;
        if (hit instanceof EntityHitResult e) return through.test(e.getEntity());
        if (!(hit instanceof BlockHitResult b) || hit.getType() == HitResult.Type.MISS || mc.player.isShiftKeyDown()) return true;
        if (mc.player.isPassenger()) {
            // Sneaking would get you out.
            BlockPos pos = b.getBlockPos();
            return !mc.level.getBlockState(pos).hasBlockEntity() && mc.level.getBlockState(pos).getMenuProvider(mc.level, pos) == null;
        }
        sneaking = true;
        Keys.set(mc.options.keyShift, true);
        return false;
    }

    public void press() {
        pressed = true;
        Keys.set(Minecraft.getInstance().options.keyUse, true);
    }

    /** Stands up again. The item is in use, so the block no longer matters. */
    public void stand() {
        Minecraft mc = Minecraft.getInstance();
        if (sneaking && !Keys.held(mc.options.keyShift)) Keys.set(mc.options.keyShift, false);
        sneaking = false;
    }

    /** Lets go of everything this has pressed, but nothing you're holding down yourself. */
    public void release() {
        Minecraft mc = Minecraft.getInstance();
        if (pressed && !Keys.held(mc.options.keyUse)) Keys.set(mc.options.keyUse, false);
        pressed = false;
        stand();
    }

    public boolean pressed() {
        return pressed;
    }
}
