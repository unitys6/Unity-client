package unity.world.growth;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import unity.world.growth.Growth.Mark;

/** Grows plants by Minecraft's own rules for a known time, and checks what the clock makes of them. */
public class GrowthClockTest {
    private static int poisson(Random r, double mean) {
        int n = 0;
        while (mean > 0) {
            double step = Math.min(mean, 30), limit = Math.exp(-step), p = r.nextDouble();
            while (p > limit) {
                n++;
                p *= r.nextDouble();
            }
            mean -= step;
        }
        return n;
    }

    /** @param cut share of the plants somebody harvested and replanted along the way */
    public static Growth grow(Random r, Plant plant, int count, double seconds, double cut) {
        double turns = seconds / GrowthClock.TURN;
        List<Mark> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            if (plant == Plant.AMETHYST) {
                int faces = 1 + r.nextInt(3), natural = r.nextFloat() < 0.35 ? 0 : -1;
                for (int f = 0; f < faces; f++) {
                    int stage = Math.min(4, (f == natural ? 1 + r.nextInt(4) : 0) + poisson(r, turns * plant.chance));
                    if (r.nextDouble() < cut) stage = 0;
                    out.add(new Mark(plant, i << 3 | f, stage, stage, true));
                }
                continue;
            }
            double lived = r.nextDouble() < cut ? turns * r.nextDouble() : turns;
            if (plant == Plant.CANE || plant == Plant.CACTUS) {
                int n = poisson(r, lived), tall = 1 + (plant == Plant.CANE ? 1 : r.nextInt(3)), age = 0;
                for (int k = 0; k < n; k++) {
                    if (tall >= 3) {
                        if (plant == Plant.CACTUS && age < 15) age++;
                    } else if (age == 15) {
                        tall++;
                        age = 0;
                    } else age++;
                }
                boolean done = plant == Plant.CANE && tall >= 3;
                out.add(new Mark(plant, i << 3, done ? -1 : age, Math.min(done ? 32 : 47, (tall - 1) * 16 + age), true));
                continue;
            }
            int start = lived < turns && plant.vine() ? r.nextInt(25) : plant.first + r.nextInt(plant.startLast - plant.first + 1), room = plant == Plant.COCOA ? 2 : 1 + r.nextInt(12);
            int grown = Math.min(room, Math.min(plant.last - start, poisson(r, lived * plant.chance)));
            out.add(new Mark(plant, i << 3, start + grown, 5 + grown, plant == Plant.COCOA || grown < room));
        }
        return new Growth(out);
    }

    @Test
    void neverClaimsMoreThanTheTruth() {
        Random r = new Random(7);
        for (Plant plant : Plant.values()) {
            for (double cut : new double[] {0, 0.4}) {
                for (double seconds : new double[] {0, 60, 600, 3240, 14400, 86400}) {
                    int wrong = 0, runs = 300;
                    for (int i = 0; i < runs; i++) {
                        Exposure e = GrowthClock.read(grow(r, plant, 4 + r.nextInt(60), seconds, cut), 3);
                        // A touch over a bound that's meant to be tight isn't a wrong claim.
                        if (e.atLeast() > seconds * 1.02 + 1) wrong++;
                    }
                    assertTrue(wrong <= runs * 0.03, plant + " after " + seconds + " s, " + cut + " cut: " + wrong + " of " + runs + " claims were too high");
                }
            }
        }
    }

    @Test
    void untouchedChunksSayNothing() {
        Random r = new Random(11);
        for (Plant plant : Plant.values()) {
            for (int i = 0; i < 400; i++) {
                Exposure e = GrowthClock.read(grow(r, plant, 1 + r.nextInt(80), 0, 0), 3);
                assertTrue(e.atLeast() < 240, plant + " untouched, but the clock says " + e.atLeast() + " s");
                assertEquals(plant.clock(), e.known(), plant.label);
            }
        }
    }

    @Test
    void saysSomethingUseful() {
        Random r = new Random(3);
        for (Object[] c : new Object[][] {{Plant.AMETHYST, 40, 3240.0, 0.35}, {Plant.AMETHYST, 40, 14400.0, 0.4}, {Plant.KELP, 40, 3240.0, 0.15}, {Plant.CANE, 12, 600.0, 0.3}, {Plant.CACTUS, 12, 600.0, 0.3}, {Plant.WEEPING_VINES, 30, 3240.0, 0.2}, {Plant.COCOA, 40, 3240.0, 0.08}, {Plant.VINES, 60, 14400.0, 0.1}}) {
            double sum = 0, seconds = (double) c[2];
            for (int i = 0; i < 100; i++) sum += GrowthClock.read(grow(r, (Plant) c[0], (int) c[1], seconds, 0), 3).atLeast();
            System.out.println("clock: " + c[0] + " x" + c[1] + " after " + seconds + " s says at least " + Math.round(sum / 100) + " s");
            assertTrue(sum / 100 > seconds * (double) c[3], c[0] + " after " + seconds + " s only says " + sum / 100);
        }
    }

    @Test
    void everyKindHasAClockOfItsOwn() {
        Random r = new Random(31);
        List<Mark> both = new ArrayList<>(grow(r, Plant.KELP, 40, 0, 0).marks());
        both.addAll(grow(r, Plant.AMETHYST, 40, 14400, 0).marks());
        Exposure e = GrowthClock.read(new Growth(both), 3);
        assertEquals(Plant.AMETHYST, e.by());
        assertEquals(e.atLeast(), e.atLeast(List.of(Plant.AMETHYST)));
        assertTrue(e.atLeast(List.of(Plant.KELP)) < 240 && e.atLeast(List.of(Plant.VINES)) == 0, "the kelp says " + e.atLeast(List.of(Plant.KELP)));
        assertEquals(Math.max(0, e.atLeast() - 600), Exposure.less(e.each(), 600)[Plant.AMETHYST.ordinal()]);
    }

    @Test
    void honeyTakesBeesARound() {
        for (int[] c : new int[][] {{1, 140}, {3, 140}, {4, 280}, {5, 280}}) {
            Exposure e = GrowthClock.read(new Growth(List.of(new Mark(Plant.HONEY, 5, c[0], c[0], true))), 3);
            assertEquals(c[1], e.atLeast(), "honey " + c[0]);
            assertEquals(Plant.HONEY, e.by());
        }
    }

    @Test
    void theUpperBoundHolds() {
        Random r = new Random(19);
        for (Plant plant : Plant.values()) {
            for (double seconds : new double[] {0, 60, 600, 3240}) {
                int wrong = 0;
                for (int i = 0; i < 300; i++) if (GrowthClock.read(grow(r, plant, 20, seconds, 0), 3).atMost() < seconds) wrong++;
                assertTrue(wrong <= 12, plant + " after " + seconds + " s: " + wrong + " of 300 said it was less");
            }
        }
    }

    @Test
    void theServersSpeedCounts() {
        Growth g = grow(new Random(5), Plant.CANE, 30, 600, 0);
        assertEquals(GrowthClock.read(g, 3).atLeast() / 10, GrowthClock.read(g, 30).atLeast(), 1);
    }

    @Test
    void betweenTwoVisits() {
        Random r = new Random(23);
        for (double seconds : new double[] {0, 1800, 10800}) {
            int wrong = 0;
            double sum = 0;
            for (int i = 0; i < 200; i++) {
                List<Mark> before = new ArrayList<>(), after = new ArrayList<>();
                for (int k = 0; k < 20; k++) {
                    int age = 20 + r.nextInt(4), grown = Math.min(25 - age, poisson(r, seconds / GrowthClock.TURN * 0.14));
                    before.add(new Mark(Plant.KELP, k, age, 3, true));
                    // Some were cut short in the meantime.
                    after.add(r.nextInt(5) == 0 ? new Mark(Plant.KELP, k, 7, 1, true) : new Mark(Plant.KELP, k, age + grown, 3 + grown, true));
                }
                GrowthClock.Between b = GrowthClock.between(new Growth(before), new Growth(after), 3);
                assertNotNull(b);
                if (b.atLeast() > seconds + 1) wrong++;
                sum += b.atLeast();
            }
            assertTrue(wrong <= 6, wrong + " of 200 claims were too high after " + seconds + " s");
            assertTrue(seconds == 0 ? sum == 0 : sum / 200 > 400, "after " + seconds + " s it says " + sum / 200);
        }
        assertNull(GrowthClock.between(Growth.NONE, Growth.NONE, 3));
    }

    @Test
    void grownGeodes() {
        List<Mark> full = new ArrayList<>(), fresh = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            full.add(new Mark(Plant.AMETHYST, i << 3, 4, 4, true));
            full.add(new Mark(Plant.AMETHYST, i << 3 | 1, 4, 4, true));
            fresh.add(new Mark(Plant.AMETHYST, i << 3, i % 3 == 0 ? 4 : 0, 0, true));
            fresh.add(new Mark(Plant.AMETHYST, i << 3 | 1, 0, 0, true));
        }
        Exposure old = GrowthClock.read(new Growth(full), 3);
        assertTrue(old.grownGeode() && old.atLeast() > 2 * 3600, "a full geode takes hours, not " + old.atLeast());
        assertFalse(GrowthClock.read(new Growth(fresh), 3).grownGeode());
        assertEquals(Plant.AMETHYST, old.by());
    }
}
