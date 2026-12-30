package unity.travel;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BinaryOperator;
import net.minecraft.world.phys.Vec3;

/** How an elytra flies, as Minecraft works it out each tick. For telling where one will be. */
public final class Glide {
    private Glide() {}

    /** The speed after a tick of gliding while looking that way, with a rocket pushing or without. */
    public static Vec3 next(Vec3 v, double yaw, double pitch, boolean boost, double gravity) {
        Vec3 look = Vec3.directionFromRotation((float) pitch, (float) yaw);
        double up = Math.toRadians(pitch), flat = Math.hypot(look.x, look.z), speed = Math.hypot(v.x, v.z), lift = Math.cos(up) * Math.cos(up);
        double x = v.x, y = v.y + gravity * (-1 + lift * 0.75), z = v.z;
        if (y < 0 && flat > 0) {
            double by = y * -0.1 * lift;
            x += look.x * by / flat;
            y += by;
            z += look.z * by / flat;
        }
        if (up < 0 && flat > 0) {
            double by = speed * -Math.sin(up) * 0.04;
            x -= look.x * by / flat;
            y += by * 3.2;
            z -= look.z * by / flat;
        }
        if (flat > 0) {
            x += (look.x / flat * speed - x) * 0.1;
            z += (look.z / flat * speed - z) * 0.1;
        }
        x *= 0.99;
        y *= 0.98;
        z *= 0.99;
        if (!boost) return new Vec3(x, y, z);
        return new Vec3(x + look.x * 0.1 + (look.x * 1.5 - x) * 0.5, y + look.y * 0.1 + (look.y * 1.5 - y) * 0.5, z + look.z * 0.1 + (look.z * 1.5 - z) * 0.5);
    }

    /**
     * Where you'd glide if you kept looking the way you do: a point every so many blocks.
     *
     * @param push  ticks a rocket still pushes for
     * @param stops where something is in the way between two places, or null
     */
    public static List<Vec3> ahead(Vec3 at, Vec3 v, double yaw, double pitch, int push, double gravity, double apart, int points, BinaryOperator<Vec3> stops) {
        List<Vec3> out = new ArrayList<>(points);
        out.add(at);
        double gone = 0;
        for (int t = 0; t < 240 && out.size() < points; t++) {
            v = next(v, yaw, pitch, t < push, gravity);
            Vec3 to = at.add(v), hit = stops.apply(at, to);
            if (hit != null) to = hit;
            double step = at.distanceTo(to);
            while (step > 1e-6 && gone + step >= apart && out.size() < points) {
                Vec3 p = at.lerp(to, (apart - gone) / step);
                out.add(p);
                at = p;
                step = at.distanceTo(to);
                gone = 0;
            }
            gone += step;
            at = to;
            if (hit != null) {
                if (out.size() < points) out.add(hit);
                break;
            }
        }
        return out;
    }
}
