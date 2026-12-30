package unity.travel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class GlideTest {
    @Test
    void theLineAheadIsWhereYouReallyGet() {
        Vec3 at = new Vec3(100, 90, -40), v = new Vec3(0, -0.1, 1.1);
        java.util.List<Vec3> line = Glide.ahead(at, v, 0, 5, 20, 0.08, 4, 20, (a, b) -> null);
        assertEquals(20, line.size());
        assertEquals(at, line.getFirst());
        // The same flight, tick by tick: the line passes every place it comes through.
        Vec3 p = at;
        for (int t = 0; t < 30; t++) {
            v = Glide.next(v, 0, 5, t < 20, 0.08);
            p = p.add(v);
            Vec3 now = p;
            double off = Double.MAX_VALUE;
            for (int i = 1; i < line.size(); i++) {
                Vec3 a = line.get(i - 1), way = line.get(i).subtract(a);
                off = Math.min(off, a.add(way.scale(Math.clamp(now.subtract(a).dot(way) / way.lengthSqr(), 0, 1))).distanceTo(now));
            }
            assertTrue(off < 0.15, "tick " + t + " is " + off + " off the line");
        }
    }

    @Test
    void theLineAheadEndsWhereSomethingIsInTheWay() {
        java.util.List<Vec3> line = Glide.ahead(new Vec3(0, 80, 0), new Vec3(0, 0, 1), 0, 0, 0, 0.08, 3, 50, (a, b) -> b.z < 20 ? null : a.lerp(b, (20 - a.z) / (b.z - a.z)));
        assertEquals(20, line.getLast().z, 1e-6);
        for (int i = 2; i < line.size() - 1; i++) assertTrue(Math.abs(line.get(i).distanceTo(line.get(i - 1)) - 3) < 0.1, "uneven at " + i);
    }

    @Test
    void levelGlidingSinksSlowlyAndARocketPushes() {
        Vec3 v = new Vec3(0, 0, 1.2);
        for (int i = 0; i < 40; i++) v = Glide.next(v, 0, 0, false, 0.08);
        assertTrue(v.y < 0 && v.y > -0.4 && v.z > 0.5, "after two seconds " + v);
        for (int i = 0; i < 40; i++) v = Glide.next(v, 0, 0, true, 0.08);
        assertEquals(1.67, v.z, 0.05);
    }

    @Test
    void divingGainsSpeedAndClimbingGivesHeightForIt() {
        Vec3 v = new Vec3(0, 0, 0.8);
        for (int i = 0; i < 40; i++) v = Glide.next(v, 0, 39, false, 0.08);
        double fast = v.horizontalDistance();
        assertTrue(fast > 1.2, "dives at " + fast);
        for (int i = 0; i < 15; i++) v = Glide.next(v, 0, -40, false, 0.08);
        assertTrue(v.y > 0.2 && v.horizontalDistance() < fast, "climbs at " + v);
    }

    @Test
    void turnsStartAndEndGentlyAndArrive() {
        for (float most : new float[] {6, 12, 22, 35}) for (float far : new float[] {3, 20, 90, 180, -130}) {
            float left = far, now = 0, before = 0, over = 0;
            int ticks = 0;
            while (left != 0 && ticks++ < 200) {
                now = View.speed(left, before, most);
                assertTrue(Math.abs(now) <= most + 1e-3, "faster than it may");
                assertTrue(Math.abs(now - before) <= Math.max(1.5f, most * 0.35f) + 0.51f, "a jolt from " + before + " to " + now);
                left -= now;
                before = now;
                if (left * far < 0) over = Math.max(over, Math.abs(left));
            }
            assertEquals(0, left, 1e-3, far + " degrees at " + most);
            assertTrue(over < 1.5, "turns " + over + " too far of " + far + " at " + most);
            assertTrue(ticks < Math.abs(far) / most + 14, ticks + " ticks for " + far + " at " + most);
        }
    }
}
