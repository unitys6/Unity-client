package unity.rendering;

import java.util.List;
import net.minecraft.world.phys.Vec3;
import unity.gui.animations.Anim;

/** The way ahead of somebody flying, kept smooth between ticks. How it looks is up to its two kinds. */
public abstract class FlightPath {
    /** Points ahead, and blocks between two of them. */
    public static final int POINTS = 37;
    protected static final double APART = 2;

    /** From you to each point: what's drawn, and where it's going. Relative to you it keeps still in level flight. */
    protected final double[][] now = new double[POINTS][3], next = new double[POINTS][3];
    protected int known;
    /** How visible it is, and how many points of it there are, both on their way to where they should be. */
    protected float there, length;
    protected double flown;
    private Vec3 last;

    /** Every tick: the way from where you are now, a point every two blocks, or nothing to let it fade. */
    public void way(List<Vec3> points) {
        if (points.size() < 4) {
            known = 0;
            return;
        }
        Vec3 from = points.getFirst();
        for (int i = 0; i < POINTS; i++) {
            Vec3 p = points.get(Math.min(i, points.size() - 1));
            next[i][0] = p.x - from.x;
            next[i][1] = p.y - from.y;
            next[i][2] = p.z - from.z;
            if (there < 0.02f) now[i] = next[i].clone();
        }
        known = Math.min(POINTS, points.size());
        if (there < 0.02f) length = known;
    }

    public void clear() {
        known = 0;
        there = 0;
        last = null;
    }

    /** How visible it is, 0 to 1. */
    public float shown() {
        return there;
    }

    /** Where it ends, as seen from you. */
    public Vec3 end() {
        double[] e = now[POINTS - 1];
        return new Vec3(e[0], e[1], e[2]);
    }

    /** Moves everything on by a frame. */
    protected void step(Vec3 me, float dt) {
        there = Anim.approach(there, known > 0 ? 1 : 0, known > 0 ? 5 : 9, dt);
        double ease = 1 - Math.exp(-dt * 9);
        for (int i = 0; i < POINTS; i++) for (int k = 0; k < 3; k++) now[i][k] += (next[i][k] - now[i][k]) * ease;
        if (known > 0) length += (float) ((known - length) * ease);
        if (last != null && last.distanceToSqr(me) < 100) flown += last.distanceTo(me);
        last = me;
    }

    /** One coordinate of a point of the way; between two of them in between. */
    protected double at(double i, int k) {
        double j = Math.clamp(i, 0, POINTS - 1.001);
        int low = (int) j;
        return now[low][k] + (now[low + 1][k] - now[low][k]) * (j - low);
    }
}
