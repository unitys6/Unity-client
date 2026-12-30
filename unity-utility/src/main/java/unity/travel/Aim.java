package unity.travel;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Looks at things the way you would, and says what's in the crosshair then. */
public final class Aim {
    /** A little less than how far you can reach, so that a step back doesn't matter. */
    public static final double REACH = 4.2;
    private static final Minecraft mc = Minecraft.getInstance();

    private Aim() {}

    /** Turns towards a point, at most so many degrees a tick. */
    public static void at(Vec3 point, float speed) {
        Vec3 d = point.subtract(mc.player.getEyePosition());
        View.toward(Math.toDegrees(Math.atan2(-d.x, d.z)), -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z))), speed);
    }

    /** The block in the crosshair, or null. */
    public static BlockHitResult block() {
        return mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK ? hit : null;
    }

    /** Turns towards a block. Whether it's in the crosshair. */
    public static boolean on(BlockPos p, float speed) {
        at(Vec3.atCenterOf(p), speed);
        return block() != null && block().getBlockPos().equals(p);
    }

    public static boolean inReach(Vec3 point) {
        return mc.player.getEyePosition().distanceToSqr(point) < REACH * REACH;
    }
}
