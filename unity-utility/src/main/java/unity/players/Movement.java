package unity.players;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;

/** How your own body moves from frame to frame, for what hangs on it. */
public final class Movement {
    /** In the body's own directions, in blocks a second: to its left, down and backwards. {@code turning} is in radians a second. */
    public record Now(float left, float down, float back, float turning, float dt) {}

    private Vec3 at;
    private float yaw;
    private long last;

    /** Since the last time this was asked; null if that's too long ago, or if you were put somewhere else. */
    public Now next() {
        var mc = UnityClient.mc();
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        long now = System.nanoTime();
        Vec3 here = mc.player.getPosition(partial);
        float turned = Mth.rotLerp(partial, mc.player.yBodyRotO, mc.player.yBodyRot), dt = (now - last) / 1e9f;
        Vec3 before = at;
        float was = yaw;
        // Drawn twice in one frame, as with the inventory open: nothing has moved in between.
        if (before != null && dt < 0.002f) return new Now(0, 0, 0, 0, 0);
        at = here;
        yaw = turned;
        last = now;
        if (before == null || dt > 0.5f || before.distanceToSqr(here) > 64) return null;
        double a = Math.toRadians(turned), sin = Math.sin(a), cos = Math.cos(a), x = (here.x - before.x) / dt, y = (here.y - before.y) / dt, z = (here.z - before.z) / dt;
        return new Now((float) (x * cos + z * sin), (float) -y, (float) (x * sin - z * cos), (float) Math.toRadians(Mth.wrapDegrees(turned - was)) / dt, dt);
    }
}
