package unity.world.growth;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Random;
import java.util.function.DoubleUnaryOperator;
import org.junit.jupiter.api.Test;
import unity.world.growth.Freshness.State;

class TrailTest {
    /** A strip along x whose middle runs along a line, so many chunks to either side. Some chunks say nothing, and a few are wrong. */
    private static Trail.Chunks strip(DoubleUnaryOperator middle, int half, double silent, double wrong, int end) {
        return (x, z) -> {
            Random r = new Random(x * 341873128712L ^ z * 132897987541L);
            r.nextInt();
            if (r.nextDouble() < silent) return State.UNKNOWN;
            boolean old = x < end && Math.abs(z - middle.applyAsDouble(x)) <= half;
            return old ^ r.nextDouble() < wrong ? State.OLD : State.NEW;
        };
    }

    /** Flies along it and says how far from its middle it got at the most. */
    private static double fly(Trail.Chunks chunks, DoubleUnaryOperator middle, double z, int length, int reach) {
        double x = 0, yaw = -90, most = 0;
        for (int i = 0; i < length * 2; i++) {
            Trail.Way w = Trail.ahead(chunks, x, z, yaw, reach);
            if (w.sure()) yaw = Trail.turn(yaw, w.yaw(), 12);
            x += -Math.sin(Math.toRadians(yaw)) * 0.5;
            z += Math.cos(Math.toRadians(yaw)) * 0.5;
            if (i > 20) most = Math.max(most, Math.abs(z - middle.applyAsDouble(x)));
        }
        assertTrue(x > length * 0.7, "got only to " + x);
        return most;
    }

    @Test
    void staysOnAStraightOne() {
        assertTrue(fly(strip(x -> 0, 5, 0.6, 0, 9999), x -> 0, 3, 200, 9) < 3);
    }

    @Test
    void followsCurvesThoughMostChunksSayNothing() {
        DoubleUnaryOperator bends = x -> 18 * Math.sin(x / 25);
        for (double silent : new double[] {0, 0.5, 0.75}) {
            double off = fly(strip(bends, 6, silent, 0.03, 9999), bends, 0, 200, 10);
            assertTrue(off < 9, "with " + silent + " silent it was " + off + " chunks off");
        }
    }

    /** The land ahead comes late, and later on one side than on the other. */
    @Test
    void goesOnWhileTheLandAheadIsStillComing() {
        DoubleUnaryOperator bends = x -> 14 * Math.sin(x / 20);
        Trail.Chunks strip = strip(bends, 4, 0.65, 0.02, 9999);
        for (double near : new double[] {6, 7, 8, 10}) {
            double x = 0, z = 0, yaw = -90, most = 0;
            for (int i = 0; i < 260; i++) {
                double cx = x, cz = z;
                Trail.Way w = Trail.ahead((a, b) -> Math.hypot(a + 0.5 - cx, b + 0.5 - cz) + (b > cz ? 1.5 : 0) > near ? null : strip.at(a, b), x, z, yaw, 10);
                if (w.sure()) yaw = Trail.turn(yaw, w.yaw(), 12);
                x += -Math.sin(Math.toRadians(yaw)) * 0.8;
                z += Math.cos(Math.toRadians(yaw)) * 0.8;
                most = Math.max(most, Math.abs(z - bends.applyAsDouble(x)));
            }
            assertTrue(x > 120, "with " + near + " chunks in sight it got only to " + x);
            assertTrue(most < 8, "with " + near + " chunks in sight it was " + most + " off");
        }
    }

    /** A server that can't keep up: only what's beside and behind you is there, for a while. */
    @Test
    void waitsForLateLandInsteadOfTurningToWhatsThere() {
        for (int wide : new int[] {5, 8, 11}) {
            Trail.Chunks strip = (a, b) -> Math.abs(b) <= wide ? State.OLD : State.NEW;
            for (double from : new double[] {0, 3, -3}) {
                double x = 0, z = from, yaw = -90, most = 0;
                for (int i = 0; i < 200; i++) {
                    double cx = x, cz = z, front = i % 40 < 20 ? 1.5 : 7;
                    Trail.Way w = Trail.ahead((a, b) -> a + 0.5 - cx > front || Math.hypot(a + 0.5 - cx, b + 0.5 - cz) > 8 ? null : strip.at(a, b), x, z, yaw, 10);
                    if (w.sure()) yaw = Trail.turn(yaw, w.yaw(), 12);
                    x += -Math.sin(Math.toRadians(yaw)) * 0.8;
                    z += Math.cos(Math.toRadians(yaw)) * 0.8;
                    most = Math.max(most, Math.abs(Trail.turn(0, yaw + 90, 180)));
                }
                assertTrue(x > 125 && most < 50, "with " + wide + " to each side, from " + from + ": turned " + most + ", got to " + x + " " + z);
            }
        }
    }

    @Test
    void aStripWiderThanTheViewIsStraightOn() {
        Trail.Way w = Trail.ahead((x, z) -> State.OLD, 0.5, 0.5, 40, 8);
        assertEquals(40, w.yaw(), 4);
        assertTrue(w.sure());
    }

    @Test
    void knowsWhenItEnds() {
        Trail.Chunks chunks = strip(x -> 0, 5, 0.3, 0, 100);
        assertFalse(Trail.ahead(chunks, 80, 0, -90, 9).over());
        assertTrue(Trail.ahead(chunks, 102, 0, -90, 9).over());
        // Nothing that says one or the other is no end.
        Trail.Way none = Trail.ahead((x, z) -> null, 0, 0, 10, 9);
        assertFalse(none.over() || none.sure());
        assertEquals(10, none.yaw());
    }

    /** As wide as what a server leaves behind: from its rounded end one can go round and back along the other edge. */
    @Test
    void aWideOneIsntFollowedBackFromItsEnd() {
        for (int wide : new int[] {5, 8, 11}) for (double from : new double[] {0, 3, -4}) {
            Trail.Chunks strip = (a, b) -> {
                double z = 12 * Math.sin(a / 22.0), dx = Math.max(0, a - 90);
                return Math.hypot(dx, b - (a > 90 ? 12 * Math.sin(90 / 22.0) : z)) <= wide ? State.OLD : State.NEW;
            };
            Trail.Path path = new Trail.Path();
            double x = 0, z = from, yaw = -90;
            double[] end = null;
            boolean over = false;
            for (int i = 0; i < 400 && end == null && !over; i++) {
                double cx = x, cz = z;
                Trail.Way w = Trail.ahead((a, b) -> Math.hypot(a + 0.5 - cx, b + 0.5 - cz) > 8 ? null : strip.at(a, b), x, z, yaw, 10);
                over = w.over();
                yaw = Trail.turn(yaw, w.yaw(), 12);
                x += -Math.sin(Math.toRadians(yaw)) * 0.8;
                z += Math.cos(Math.toRadians(yaw)) * 0.8;
                end = path.at(x, z, yaw);
            }
            String how = "with " + wide + " to each side, from " + from + ": ";
            assertTrue(over || end != null, how + "went on for ever, now at " + x + " " + z);
            assertEquals(90 + wide / 2.0, over ? x : end[0], 11, how + "where it ends");
        }
    }

    @Test
    void crossingItsOwnWayIsNoEnd() {
        Trail.Path path = new Trail.Path();
        double x = 0, z = 0, yaw = -90;
        for (int i = 0; i < 40; i++) assertNull(path.at(x += 1, z, yaw));
        // Round to the left through three quarters of a circle, then over the first stretch.
        for (int i = 0; i < 180; i++) {
            yaw -= 1.5;
            x += -Math.sin(Math.toRadians(yaw));
            z += Math.cos(Math.toRadians(yaw));
            assertNull(path.at(x, z, yaw), "after " + i);
        }
        for (int i = 0; i < 60; i++) {
            x += -Math.sin(Math.toRadians(yaw));
            z += Math.cos(Math.toRadians(yaw));
            assertNull(path.at(x, z, yaw), "straight on, after " + i);
        }
    }

    @Test
    void findsItBehindYou() {
        Trail.Chunks chunks = (x, z) -> x < 0 && Math.abs(z) < 5 ? State.OLD : State.NEW;
        Trail.Way w = Trail.start(chunks, 0, 0, -90, 9);
        assertTrue(w.sure());
        assertEquals(90, w.yaw(), 25);
    }

    /** Straight ahead, then off to the side at a right angle: whoever was too fast for that goes back and finds it. */
    @Test
    void aMissedBendIsFoundAgain() {
        for (int wide : new int[] {4, 6}) {
            Trail.Chunks chunks = (x, z) -> x <= 40 + wide && Math.abs(z) <= wide || Math.abs(x - 40) <= wide && z >= 0 ? State.OLD : State.NEW;
            Trail.Path path = new Trail.Path();
            for (int x = 0; x <= 55; x++) path.at(x, 0, -90);
            // Only what came into sight on the way is known.
            Trail.Chunks known = (x, z) -> Math.abs(z) <= 14 ? chunks.at(x, z) : null;
            double[] on = path.further(known, java.util.List.of());
            assertNotNull(on, "with " + wide + " to each side");
            assertTrue(on[1] > 6 && Math.abs(on[0] - 40) <= wide + 1, "goes on at " + on[0] + " " + on[1]);
            assertNull(path.further(known, java.util.List.of(on, new double[] {40, 10})), "the same place again");
            assertEquals(0, Trail.turn(0, path.back(on[0], on[1]), 180), 25, "which way it goes on from there");
            // And it's followed from there.
            double x = on[0], z = on[1], yaw = Trail.start(chunks, x, z, 0, 10).yaw();
            for (int i = 0; i < 100; i++) {
                Trail.Way w = Trail.ahead(chunks, x, z, yaw, 10);
                if (w.sure()) yaw = Trail.turn(yaw, w.yaw(), 12);
                x += -Math.sin(Math.toRadians(yaw)) * 0.8;
                z += Math.cos(Math.toRadians(yaw)) * 0.8;
            }
            assertTrue(z > 70 && Math.abs(x - 40) < wide, "with " + wide + " to each side it got to " + x + " " + z);
        }
    }

    @Test
    void landThatHasntComeIsNoEnd() {
        Trail.Chunks half = (x, z) -> x > 52 ? null : State.NEW;
        assertTrue(Trail.gaps(half, 50, 0, 7));
        assertFalse(Trail.gaps(half, 40, 0, 7));
        // A few at the corner don't matter.
        assertFalse(Trail.gaps((x, z) -> x > 5 && z > 5 ? null : State.NEW, 0, 0, 7));
        // Back on the way itself it goes on as it was going.
        Trail.Path path = new Trail.Path();
        for (int x = 0; x <= 30; x++) path.at(x, 0, -90);
        assertEquals(-90, path.back(30, 0.5), 0.01);
    }

    @Test
    void whereItReallyEndsThereIsNoOtherWay() {
        for (int wide : new int[] {4, 6, 8}) {
            Trail.Path path = new Trail.Path();
            for (int x = 0; x <= 55; x++) path.at(x, 0, -90);
            assertNull(path.further((x, z) -> x <= 45 && Math.abs(z) <= wide ? State.OLD : State.NEW, java.util.List.of()), "with " + wide + " to each side");
        }
    }
}
