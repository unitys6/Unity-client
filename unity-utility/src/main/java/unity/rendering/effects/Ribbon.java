package unity.rendering.effects;

import java.util.ArrayDeque;
import java.util.Iterator;
import net.minecraft.world.phys.Vec3;
import unity.gui.themes.Theme;
import unity.rendering.Projector;
import unity.rendering.WorldCanvas;

/** Light left behind by something that flies: wide and bright where it is, thin and gone where it was. */
public final class Ribbon {
    private static final double SECONDS = 0.9, STEP = 0.12;

    private record Knot(Vec3 at, long time) {}

    private final ArrayDeque<Knot> knots = new ArrayDeque<>();

    /** Where it is now. */
    public void add(Vec3 at) {
        if (knots.isEmpty() || knots.getLast().at.distanceToSqr(at) > STEP * STEP) knots.addLast(new Knot(at, System.nanoTime()));
    }

    /** Draws it, and says whether there's anything left. */
    public boolean draw(WorldCanvas c, int color, double wide) {
        long now = System.nanoTime();
        while (!knots.isEmpty() && now - knots.getFirst().time > SECONDS * 1e9) knots.removeFirst();
        if (knots.isEmpty()) return false;
        c.throughWalls(false);
        Iterator<Knot> all = knots.iterator();
        Knot last = all.next();
        Vec3 lastSide = null;
        while (all.hasNext()) {
            Knot next = all.next();
            Vec3 side = next.at.subtract(last.at).cross(next.at.subtract(Projector.camera()));
            side = side.lengthSqr() < 1e-9 ? Vec3.ZERO : side.normalize();
            if (lastSide == null) lastSide = side;
            float a = life(last, now), b = life(next, now);
            // A soft band with a bright line in its middle.
            band(c, last.at, lastSide.scale(wide * a), Theme.fade(color, 0.55f * a), next.at, side.scale(wide * b), Theme.fade(color, 0.55f * b));
            band(c, last.at, lastSide.scale(wide * 0.3 * a), Theme.fade(0xFFFFFFFF, 0.8f * a), next.at, side.scale(wide * 0.3 * b), Theme.fade(0xFFFFFFFF, 0.8f * b));
            last = next;
            lastSide = side;
        }
        return true;
    }

    private static float life(Knot k, long now) {
        return (float) Math.clamp(1 - (now - k.time) / 1e9 / SECONDS, 0, 1);
    }

    /** Between two points, brightest along the middle. */
    private static void band(WorldCanvas c, Vec3 a, Vec3 sideA, int colorA, Vec3 b, Vec3 sideB, int colorB) {
        for (int s = -1; s <= 1; s += 2) c.quad(a.x, a.y, a.z, colorA, a.x + sideA.x * s, a.y + sideA.y * s, a.z + sideA.z * s, colorA & 0xFFFFFF, b.x + sideB.x * s, b.y + sideB.y * s, b.z + sideB.z * s, colorB & 0xFFFFFF, b.x, b.y, b.z, colorB);
    }
}
