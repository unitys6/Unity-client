package unity.world.predictions;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import unity.players.PlayerRecord;
import unity.players.Walk;

class PredictionTest {
    /** Chunks around a base, some with plants, each saying what growth clocks say: rough lower bounds and rarer upper ones. */
    private static List<Stays.Clock> clocks(Random random, int bx, int bz, double stayed, int reach, int seen, double plants) {
        List<Stays.Clock> out = new ArrayList<>();
        for (int x = -seen; x <= seen; x++) {
            for (int z = -seen; z <= seen; z++) {
                if (random.nextDouble() > plants) continue;
                boolean near = Math.max(Math.abs(x - bx), Math.abs(z - bz)) <= reach;
                // A third of the plants say next to nothing, whatever happened.
                double atLeast = near && random.nextDouble() > 0.35 ? stayed * (0.25 + 0.55 * random.nextDouble()) : 0;
                double atMost = near ? random.nextDouble() < 0.5 ? stayed * (1.2 + random.nextDouble()) : Double.POSITIVE_INFINITY : random.nextDouble() < 0.6 ? 120 + random.nextDouble() * 900 : Double.POSITIVE_INFINITY;
                out.add(new Stays.Clock(x, z, atLeast, atMost, false));
            }
        }
        return out;
    }

    @Test
    void theCircleHoldsTheBaseAboutAsOftenAsItShould() {
        Random random = new Random(3);
        int right = 0, all = 0;
        double radius = 0, sure = 0;
        for (int run = 0; run < 400; run++) {
            int bx = random.nextInt(17) - 8, bz = random.nextInt(17) - 8;
            List<Stays.Stay> found = Stays.find(clocks(random, bx, bz, 3600 * (1 + random.nextDouble() * 20), 8, 20, 0.12), 8);
            assertFalse(found.isEmpty());
            Stays.Stay s = found.stream().max(java.util.Comparator.comparingDouble(Stays.Stay::confidence)).orElseThrow();
            all++;
            radius += s.radius();
            sure += s.confidence();
            if (Math.hypot(s.x() - bx * 16 - 8, s.z() - bz * 16 - 8) <= s.radius() + 8) right++;
        }
        System.out.printf("stays: %d of %d inside, radius %.0f blocks, %.0f%% sure%n", right, all, radius / all, sure / all * 100);
        assertTrue(right >= all * 0.75, right + " of " + all);
        assertTrue(radius / all < 60, "the circles are " + radius / all + " blocks wide");
        assertTrue(sure / all > 0.6 && sure / all < 0.96, "claims to be " + sure / all + " sure");
    }

    @Test
    void nobodyStayedWhereNothingGrew() {
        Random random = new Random(4);
        for (int run = 0; run < 50; run++) assertEquals(List.of(), Stays.find(clocks(random, 500, 500, 3600, 8, 20, 0.15), 8));
    }

    @Test
    void twoBasesAreTwoPlaces() {
        Random random = new Random(5);
        List<Stays.Clock> both = new ArrayList<>();
        for (Stays.Clock c : clocks(random, 0, 0, 7200, 6, 16, 0.2)) both.add(c);
        for (Stays.Clock c : clocks(random, 0, 0, 9000, 6, 16, 0.2)) both.add(new Stays.Clock(c.x() + 60, c.z(), c.atLeast(), c.atMost(), false));
        List<Stays.Stay> found = Stays.find(both, 6);
        assertEquals(2, found.stream().filter(s -> s.confidence() > 0.5).count(), found.toString());
    }

    @Test
    void anAreaWhereEverybodyComesSaysLittle() {
        // Everything grew, over far more than one player can keep loaded: a busy place, not somebody's home.
        List<Stays.Clock> busy = new ArrayList<>();
        Random random = new Random(6);
        for (int x = -30; x <= 30; x++) for (int z = -30; z <= 30; z++) if (random.nextInt(6) == 0) busy.add(new Stays.Clock(x, z, 40_000 * random.nextDouble() + 4000, Double.POSITIVE_INFINITY, false));
        for (Stays.Stay s : Stays.find(busy, 6)) assertTrue(s.confidence() < 0.5, s.toString());
    }

    @Test
    void aLonePlantIsNoGoodReason() {
        List<Stays.Stay> one = Stays.find(List.of(new Stays.Clock(3, 4, 5000, 9000, false)), 8);
        assertEquals(1, one.size());
        assertTrue(one.getFirst().confidence() < 0.5 && one.getFirst().radius() > 100, one.toString());
    }

    /** People walk like this, roughly: steady for a while, then off in another direction. */
    @Test
    void theCircleHoldsWhoWalkedAway() {
        Random random = new Random(7);
        for (double pace : new double[] {4.3, 5.6, 7}) {
            for (int seconds : new int[] {5, 20, 60, 180}) {
                int right = 0;
                for (int run = 0; run < 600; run++) {
                    double x = 0, z = 0, heading = 0;
                    for (int t = 0; t < seconds * 4; t++) {
                        // Turns that make a heading worth about half after a quarter of a minute.
                        heading += random.nextGaussian() * Math.sqrt(2 / 20.0 * 0.25);
                        x += Math.cos(heading) * pace * 0.25;
                        z += Math.sin(heading) * pace * 0.25;
                    }
                    Walk w = Walk.after(seconds, pace);
                    if (Math.hypot(x - w.ahead(), z) <= w.radius()) right++;
                }
                assertTrue(right > 600 * 0.7, "after " + seconds + " s at " + pace + ": " + right + " of 600");
                if (seconds > 10) assertTrue(right < 600 * 0.97, "the circle is wider than it needs to be after " + seconds + " s: " + right);
            }
        }
        assertTrue(Walk.after(60, 0).ahead() == 0 && Walk.after(60, 0).radius() < 80, "somebody standing still is still about");
        assertTrue(Walk.after(30, 30).ahead() > 500, "flying goes far");
    }

    @Test
    void findsWhereSomebodyKeepsComingBack() {
        Deque<PlayerRecord.Point> trail = new ArrayDeque<>();
        long time = 0;
        Random random = new Random(8);
        for (int visit = 0; visit < 4; visit++) {
            for (int i = 0; i < 12; i++) trail.add(new PlayerRecord.Point(800 + random.nextGaussian() * 8, 30, -400 + random.nextGaussian() * 8, "minecraft:overworld", time += 9000));
            // Off somewhere else, a different way each time.
            for (int i = 0; i < 10; i++) trail.add(new PlayerRecord.Point(random.nextInt(4000) - 2000, 70, random.nextInt(4000) + 500, "minecraft:overworld", time += 4000));
            time += 40 * 60_000;
        }
        List<Haunts.Haunt> found = Haunts.of(trail);
        assertEquals(1, found.size(), found.toString());
        assertTrue(Math.hypot(found.getFirst().x() - 800, found.getFirst().z() + 400) < 8, found.toString());
        assertEquals(4, found.getFirst().visits());
        assertEquals(List.of(), Haunts.of(new ArrayDeque<>(trail.stream().limit(3).toList())));
    }
}
