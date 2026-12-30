package unity.rendering.camera;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** A camera going round a point and always facing it. */
public final class Orbit {
    public static final double NEAREST = 2, FURTHEST = 96;
    /** Straight above it there's no round to go. In degrees. */
    private static final double STEEPEST = 85;

    public final Vec3 centre;
    public final String name;
    /** The angle it's at and how far above the horizon, in degrees. */
    private double angle, lift, distance;

    /** Begins where the camera is, so nothing jumps but the direction it looks in. */
    public Orbit(Vec3 centre, String name, Vec3 from) {
        this.centre = centre;
        this.name = name;
        Vec3 d = from.subtract(centre);
        double flat = Math.hypot(d.x, d.z);
        angle = flat < 1e-3 ? 0 : Math.toDegrees(Math.atan2(d.z, d.x));
        lift = Mth.clamp(Math.toDegrees(Math.atan2(d.y, flat)), -STEEPEST, STEEPEST);
        distance = Mth.clamp(d.length(), NEAREST, FURTHEST);
    }

    /** @param round degrees further round @param up degrees higher @param away times as far */
    public void move(double round, double up, double away) {
        angle = Mth.wrapDegrees(angle + round);
        lift = Mth.clamp(lift + up, -STEEPEST, STEEPEST);
        distance = Mth.clamp(distance * away, NEAREST, FURTHEST);
    }

    public Vec3 position() {
        double a = Math.toRadians(angle), l = Math.toRadians(lift);
        return centre.add(Math.cos(a) * Math.cos(l) * distance, Math.sin(l) * distance, Math.sin(a) * Math.cos(l) * distance);
    }

    /** In Minecraft's terms: 0 is south, 90 west. */
    public float yaw() {
        return (float) Mth.wrapDegrees(angle + 90);
    }

    public float pitch() {
        return (float) lift;
    }

    public double distance() {
        return distance;
    }
}
