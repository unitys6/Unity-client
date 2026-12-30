package unity.utils;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class FlightTest {
    /** Flat ground at a height, and water below another. */
    private static Flight.Surroundings ground(double floor, double sea) {
        return new Flight.Surroundings() {
            @Override
            public boolean water(Vec3 at) {
                return at.y < sea;
            }

            @Override
            public HitResult hit(Vec3 from, Vec3 to, int tick) {
                if (to.y > floor) return null;
                Vec3 at = from.lerp(to, (from.y - floor) / (from.y - to.y));
                return new BlockHitResult(at, Direction.UP, BlockPos.containing(at), false);
            }
        };
    }

    @Test
    void aimsLikeTheGame() {
        Vec3 south = Flight.aim(0, 0, 0, 1.5), down = Flight.aim(90, 0, 0, 2), up = Flight.aim(0, -90, -20, 1);
        assertEquals(1.5, south.z, 1e-4);
        assertEquals(0, south.y, 1e-6);
        assertEquals(-2, down.y, 1e-4);
        // Potions go up a little even when you look straight ahead.
        assertTrue(up.y > 0.3 && up.x > 0.9);
        assertEquals(1, up.length(), 1e-6);
    }

    @Test
    void slowsDownAndFallsInTheGamesOrder() {
        Vec3 from = new Vec3(0, 100, 0), speed = new Vec3(0, 0, 1);
        Flight.Path pearl = Flight.of(Flight.Kind.THROWN, from, speed, 2, ground(0, -1)), arrow = Flight.of(Flight.Kind.ARROW, from, speed, 2, ground(0, -1));
        // Thrown things first fall and slow down, then move.
        assertEquals(new Vec3(0, 100 - 0.0297, 0.99), pearl.points().get(1));
        assertEquals(0.99 + 0.9801, pearl.points().get(2).z, 1e-9);
        // Arrows move first.
        assertEquals(new Vec3(0, 100, 1), arrow.points().get(1));
        assertEquals(100 - 0.05, arrow.points().get(2).y, 1e-9);
        assertEquals(1.99, arrow.points().get(2).z, 1e-9);
        assertNull(pearl.end());
    }

    @Test
    void landsWhereItHitsAndSaysWhen() {
        Flight.Path p = Flight.of(Flight.Kind.THROWN, new Vec3(0, 65.52, 0), Flight.aim(-45, 0, 0, 1.5), 300, ground(64, -100));
        assertInstanceOf(BlockHitResult.class, p.end());
        assertEquals(64, p.last().y, 1e-6);
        assertEquals(p.ticks() + 1, p.points().size());
        // A pearl thrown at 45 degrees goes a bit over fifty metres.
        assertTrue(p.last().z > 45 && p.last().z < 60, "lands at " + p.last().z);
    }

    @Test
    void waterStopsArrowsButHardlyTridents() {
        Vec3 from = new Vec3(0, 60, 0), speed = new Vec3(0, 0, 2.5);
        double arrow = Flight.of(Flight.Kind.ARROW, from, speed, 20, ground(-100, 63)).last().z, trident = Flight.of(Flight.Kind.TRIDENT, from, speed, 20, ground(-100, 63)).last().z;
        assertTrue(arrow < 4 && trident > 40, arrow + " and " + trident);
    }

    @Test
    void windChargesGoStraightOn() {
        Flight.Path p = Flight.of(Flight.Kind.WIND, Vec3.ZERO, new Vec3(1.5, 0, 0), 100, ground(-10, -20));
        assertEquals(new Vec3(150, 0, 0), p.last());
    }
}
