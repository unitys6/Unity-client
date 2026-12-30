package unity.rendering;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import unity.rendering.camera.Orbit;

class OrbitTest {
    private static final Vec3 CENTRE = new Vec3(10.5, 64.5, -3.5);

    @Test
    void startsWhereTheCameraIs() {
        Vec3 from = new Vec3(20, 70, -9);
        Orbit o = new Orbit(CENTRE, "Stone", from);
        assertEquals(0, o.position().distanceTo(from), 1e-6);
    }

    @Test
    void alwaysLooksAtTheMiddle() {
        Orbit o = new Orbit(CENTRE, "Stone", new Vec3(2, 80, 14));
        for (int i = 0; i < 50; i++) {
            o.move(17, i % 7 - 3, i % 2 == 0 ? 1.1 : 0.95);
            Vec3 at = o.position(), ahead = at.add(Vec3.directionFromRotation(o.pitch(), o.yaw()).scale(o.distance()));
            assertEquals(0, ahead.distanceTo(CENTRE), 0.02, "step " + i);
        }
    }

    @Test
    void staysWithinItsLimits() {
        Orbit o = new Orbit(CENTRE, "Stone", CENTRE);
        assertEquals(Orbit.NEAREST, o.distance());
        o.move(0, 500, 500);
        assertEquals(Orbit.FURTHEST, o.distance());
        assertTrue(o.pitch() < 90);
    }
}
