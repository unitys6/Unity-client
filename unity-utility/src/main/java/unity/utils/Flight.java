package unity.utils;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** How thrown and shot things fly, tick by tick and in the game's own order, but without the little bit of luck that it adds. */
public final class Flight {
    public enum Kind {
        /** Pearls, snowballs and eggs. */
        THROWN(0.03, 0.99, 0.8, true), POTION(0.05, 0.99, 0.8, true), BOTTLE(0.07, 0.99, 0.8, true),
        ARROW(0.05, 0.99, 0.6, false), TRIDENT(0.05, 0.99, 0.99, false), WIND(0, 1, 1, true);

        final double gravity, air, water;
        /** Whether it slows down and falls before it moves, or after. */
        final boolean first;

        Kind(double gravity, double air, double water, boolean first) {
            this.gravity = gravity;
            this.air = air;
            this.water = water;
            this.first = first;
        }
    }

    public interface Surroundings {
        boolean water(Vec3 at);

        /** What's hit on the way from one point to the other in this tick, or null. */
        HitResult hit(Vec3 from, Vec3 to, int tick);
    }

    /**
     * @param points where it is after each tick, the start and the end included
     * @param end    what it hits, or null if it's still flying
     * @param ticks  how long that takes
     */
    public record Path(List<Vec3> points, HitResult end, int ticks) {
        public Vec3 last() {
            return points.getLast();
        }
    }

    private Flight() {}

    /** The way something leaves the hand. @param lift degrees it's thrown higher than you look, negative as in the game */
    public static Vec3 aim(float pitch, float yaw, float lift, double speed) {
        float p = pitch * Mth.DEG_TO_RAD, y = yaw * Mth.DEG_TO_RAD;
        double x = -Mth.sin(y) * Mth.cos(p), up = -Mth.sin((pitch + lift) * Mth.DEG_TO_RAD), z = Mth.cos(y) * Mth.cos(p);
        return new Vec3(x, up, z).normalize().scale(speed);
    }

    public static Path of(Kind kind, Vec3 from, Vec3 speed, int most, Surroundings around) {
        List<Vec3> points = new ArrayList<>();
        points.add(from);
        Vec3 at = from, v = speed;
        for (int tick = 1; tick <= most; tick++) {
            boolean wet = around.water(at);
            if (kind.first) v = v.add(0, -kind.gravity, 0).scale(wet ? kind.water : kind.air);
            // An arrow is slowed down by water before it moves, and by air after.
            else if (wet) v = v.scale(kind.water);
            Vec3 to = at.add(v);
            HitResult hit = around.hit(at, to, tick);
            if (hit != null) {
                points.add(hit.getLocation());
                return new Path(points, hit, tick);
            }
            points.add(to);
            at = to;
            if (!kind.first) v = (around.water(at) ? v : v.scale(kind.air)).add(0, -kind.gravity, 0);
        }
        return new Path(points, null, most);
    }
}
