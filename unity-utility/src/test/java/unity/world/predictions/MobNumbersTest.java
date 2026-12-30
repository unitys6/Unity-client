package unity.world.predictions;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import unity.world.predictions.MobNumbers.Reach;

/** Against a make-believe server that loads chunks around its players and numbers what's in them, as a real one does. */
class MobNumbersTest {
    private static final int VIEW = 8, SENT = 6;

    /** @param x in chunks, as all of it */
    private static final class Someone {
        double x, z;
        boolean online = true;

        Someone(double x, double z) {
            this.x = x;
            this.z = z;
        }
    }

    private static final class Server {
        final Random random = new Random(7);
        final MobNumbers told = new MobNumbers();
        final Someone me = new Someone(0, 0);
        final List<Someone> others = new ArrayList<>();
        /** What's in a chunk, by number, while it's loaded; and since when nobody has been near. */
        final Map<Long, List<Integer>> loaded = new HashMap<>();
        final Map<Long, Integer> idle = new HashMap<>();
        final Set<Integer> inView = new HashSet<>();
        final double full;
        int next = 5000, second, spawns = 40;

        Server(double full) {
            this.full = full;
        }

        static long key(int x, int z) {
            return (long) x << 32 | z & 0xFFFFFFFFL;
        }

        void run(int seconds, double vx, double vz) {
            for (int i = 0; i < seconds; i++) {
                second++;
                me.x += vx;
                me.z += vz;
                next += random.nextInt(2 * spawns);
                Set<Long> wanted = new HashSet<>();
                List<Someone> all = new ArrayList<>(others);
                all.add(me);
                // One more around than it sends, as Paper does.
                for (Someone s : all) if (s.online) for (int x = -VIEW - 1; x <= VIEW + 1; x++) for (int z = -VIEW - 1; z <= VIEW + 1; z++) wanted.add(key((int) Math.floor(s.x) + x, (int) Math.floor(s.z) + z));
                for (long k : wanted) {
                    idle.remove(k);
                    loaded.computeIfAbsent(k, c -> {
                        List<Integer> in = new ArrayList<>();
                        // The same animals each time, with new numbers.
                        if (new Random(k * 31 + 5).nextDouble() < full) for (int n = 0; n < 3; n++) in.add(next++);
                        return in;
                    });
                }
                loaded.keySet().removeIf(k -> !wanted.contains(k) && idle.merge(k, 1, Integer::sum) > 10);
                int cx = (int) Math.floor(me.x), cz = (int) Math.floor(me.z);
                long now = second * 1000L;
                told.at(cx, cz, VIEW, now);
                Set<Integer> now_ = new HashSet<>();
                // A monster turns up near you now and then.
                if (random.nextInt(4) == 0) told.add(next++, cx + 2, cz - 1, true, false, now);
                for (int x = -SENT; x <= SENT; x++) for (int z = -SENT; z <= SENT; z++) for (int id : loaded.getOrDefault(key(cx + x, cz + z), List.of())) {
                    now_.add(id);
                    if (inView.add(id)) told.add(id, cx + x, cz + z, true, true, now);
                }
                inView.retainAll(now_);
            }
        }

        List<Reach> find() {
            return told.find(List.of(), second * 1000L);
        }

        void join() {
            told.reset(next++, second * 1000L);
        }
    }

    @Test
    void nobodyElseMeansNoSign() {
        for (double speed : new double[] {0.05, 0.3, 1.5}) {
            Server s = new Server(0.4);
            s.join();
            s.run(60, 0, 0);
            s.run(120, speed, 0);
            s.run(60, 0, 0);
            s.run(120, 0, speed);
            // Back where it came from, right away and after a while.
            s.run(120, 0, -speed);
            s.run(120, -speed, 0);
            assertEquals(List.of(), s.told.signs(s.second * 1000L), "at " + speed + " chunks a second");
        }
    }

    @Test
    void whatWaitsAtTheEdgeIsYours() {
        Server s = new Server(1);
        s.join();
        s.run(300, 0, 0);
        for (int i = 0; i < 12; i++) {
            s.run(1, 1, 0);
            s.run(90, 0, 0);
        }
        assertEquals(List.of(), s.told.signs(s.second * 1000L));
    }

    @Test
    void somebodyOutOfSightIsFound() {
        Server s = new Server(0.4);
        s.others.add(new Someone(60, 4));
        s.run(200, 0, 0);
        s.join();
        s.run(40, 0, 0);
        assertEquals(List.of(), s.find(), "nobody is near yet");
        s.run(130, 1, 0);
        List<Reach> found = s.find();
        assertEquals(1, found.size(), "" + found);
        Reach r = found.getFirst();
        assertTrue(r.holds(60, 4), "" + r);
        assertTrue(r.sure() > 0.8 && r.across() <= 6, "" + r);
        assertTrue(Math.abs(r.cx() - 60) <= 3 && Math.abs(r.cz() - 4) <= 4, "" + r);
    }

    @Test
    void flyingPastTwiceNarrowsItDown() {
        Server s = new Server(0.4);
        s.others.add(new Someone(60, 6));
        s.run(200, 0, 0);
        s.join();
        s.run(40, 0, 0);
        s.run(100, 1, 0);
        int once = s.find().getFirst().across();
        s.run(30, 0, 0.9);
        s.run(100, -1, 0);
        Reach r = s.find().getFirst();
        assertTrue(r.across() <= once && r.across() <= 5 && r.holds(60, 6), once + " at first, then " + r);
    }

    @Test
    void whoLeftLongAgoIsGone() {
        Server s = new Server(0.6);
        Someone o = new Someone(60, 0);
        s.others.add(o);
        s.run(200, 0, 0);
        o.online = false;
        s.join();
        s.run(40, 0, 0);
        s.run(130, 1, 0);
        assertEquals(List.of(), s.find());
    }

    @Test
    void knowsRightAfterJoiningToo() {
        Server s = new Server(0.6);
        s.others.add(new Someone(5, 0));
        s.run(300, 0, 0);
        s.me.online = true;
        // Its own chunks were loaded all along here, so it joins somewhere else.
        s.me.x = 11;
        s.loaded.clear();
        Server fresh = new Server(0.6);
        fresh.others.add(new Someone(5, 0));
        fresh.me.online = false;
        fresh.me.x = 11;
        fresh.run(300, 0, 0);
        fresh.me.online = true;
        fresh.told.reset(-1, 0);
        fresh.inView.clear();
        fresh.join();
        fresh.run(60, 0, 0);
        assertFalse(fresh.find().isEmpty());
        assertTrue(fresh.find().getFirst().holds(5, 0), "" + fresh.find());
    }

    @Test
    void playersInSightExplainTheirOwn() {
        Server s = new Server(0.4);
        s.others.add(new Someone(60, 4));
        s.run(200, 0, 0);
        s.join();
        s.run(40, 0, 0);
        s.run(130, 1, 0);
        assertEquals(List.of(), s.told.find(List.of(new int[] {60, 4}), s.second * 1000L));
    }

    @Test
    void madeUpNumbersAreLeftOut() {
        Server s = new Server(0.4);
        s.join();
        s.run(60, 0, 0);
        // A figure above a shop, with a number some plugin thought of.
        s.told.add(1_900_000_000, 1, 1, false, true, s.second * 1000L);
        s.run(200, 1, 0);
        assertEquals(List.of(), s.told.signs(s.second * 1000L));
    }

    /** From a real server: the last one known is from a while before a teleport, and somebody sat eight chunks further. */
    @Test
    void newOnesOnTheWayAreEnough() {
        MobNumbers told = new MobNumbers();
        told.at(0, 0, 6, 0);
        told.number(180, 1000);
        told.number(318, 30_000);
        told.at(530, 501, 6, 39_000);
        told.add(551, 529, 501, true, false, 45_000);
        told.add(568, 529, 501, true, true, 46_000);
        for (int x = 529; x >= 511; x--) {
            told.at(x, 501, 6, 46_000 + (530 - x) * 800);
            if (x == 524) told.add(608, 521, 499, true, true, 51_000);
        }
        told.add(643, 509, 500, true, true, 61_300);
        told.add(652, 513, 506, true, true, 61_400);
        assertEquals(List.of(), told.signs(61_500));
        told.add(321, 507, 499, true, true, 61_600);
        told.add(322, 507, 499, true, true, 61_600);
        assertEquals(2, told.signs(61_700).size());
        Reach r = told.find(List.of(), 61_700).getFirst();
        assertTrue(r.holds(500, 500), "" + r);
    }

    /** After standing around the newest one known is old, and what's between it and your coming can't be told. */
    @Test
    void anOldCountSaysNothingOfTheTimeSince() {
        MobNumbers told = new MobNumbers();
        told.at(0, 0, 8, 0);
        told.number(1000, 1000);
        told.number(2000, 101_000);
        told.at(500, 500, 8, 161_000);
        told.add(2400, 502, 500, true, true, 162_000);
        told.add(2650, 497, 500, true, true, 162_000);
        assertEquals(List.of(), told.signs(162_000), "from before or from after, who knows");
        told.add(1500, 503, 503, true, true, 162_500);
        Reach r = told.find(List.of(), 163_000).getFirst();
        assertEquals(0, r.against(), "" + r);
    }
}
