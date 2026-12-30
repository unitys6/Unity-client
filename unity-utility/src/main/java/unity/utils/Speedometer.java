package unity.utils;

import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.core.EventManager;
import unity.events.Events;

/** How fast the player is really moving, whatever moves them, from where they were each tick. */
public final class Speedometer {
    private static final int SPAN = 10;
    private final double[] flat = new double[SPAN], up = new double[SPAN];
    private Vec3 last;
    private int count;
    private double top;

    public void start(EventManager events) {
        events.on(Events.WorldChange.class, e -> last = null);
        events.on(Events.Tick.class, e -> {
            Vec3 now = UnityClient.mc().player.position();
            if (last != null) {
                double moved = Math.hypot(now.x - last.x, now.z - last.z);
                // A teleport isn't a speed.
                if (moved < 20) {
                    flat[count % SPAN] = moved * 20;
                    up[count++ % SPAN] = (now.y - last.y) * 20;
                    top = Math.max(top, now());
                }
            }
            last = now;
        });
    }

    private double mean(double[] of) {
        int n = Math.min(count, SPAN);
        double sum = 0;
        for (int i = 0; i < n; i++) sum += of[i];
        return n == 0 ? 0 : sum / n;
    }

    /** Blocks a second over the ground, over the last half second. */
    public double now() {
        return mean(flat);
    }

    public double climb() {
        return mean(up);
    }

    public double top() {
        return top;
    }

    public void clearTop() {
        top = 0;
    }
}
