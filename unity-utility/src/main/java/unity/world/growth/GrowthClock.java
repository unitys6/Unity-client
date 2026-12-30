package unity.world.growth;

import java.util.List;
import unity.world.growth.Growth.Mark;

/**
 * Turns the growth in a chunk into time. In every tick the server picks {@code randomTickSpeed} (3) blocks in
 * each section of 4096, so a given plant gets its turn every 68 seconds on average, and grows with a
 * known chance when it does. The stages generation leaves behind are known too, so what's beyond them
 * took time.
 *
 * <p>The answer is a lower bound that holds in at least {@value #SURE} of cases: for every kind and stage
 * it asks how long it must have been for that many plants to have got that far. Anything that disturbs
 * plants (cutting, replanting, running out of room) only makes them look younger, so the bound still holds.
 */
public final class GrowthClock {
    /** Seconds between two turns of the same plant at the normal speed of 3. */
    public static final double TURN = 4096 / 3.0 / 20;
    static final double SURE = 0.99;
    /** A year. Longer than this isn't worth telling apart. */
    private static final double LONGEST = 365 * 86400 / TURN;
    private static final int BEES = 3, ROUND = (400 + 2400) / 20;
    private static final int[] FEW = {1, 2, 3, 5, 8, 12, 15};
    private static final double[] LOG_FACTORIAL = new double[2049];

    static {
        for (int i = 2; i < LOG_FACTORIAL.length; i++) LOG_FACTORIAL[i] = LOG_FACTORIAL[i - 1] + Math.log(i);
    }

    private GrowthClock() {}

    /** Bounds in turns, found by looking at one kind after the other. */
    private static final class Bounds {
        double low, high = Double.POSITIVE_INFINITY;
        int plants;
    }

    /** @param speed the server's random tick speed */
    public static Exposure read(Growth growth, double speed) {
        Bounds b = new Bounds();
        double[] each = new double[Plant.values().length];
        double k = TURN * 3 / Math.max(0.01, speed);
        for (Plant plant : Plant.values()) {
            if (!plant.clock()) continue;
            List<Mark> all = growth.marks().stream().filter(m -> m.plant() == plant && m.stage() >= 0).toList();
            if (all.isEmpty()) continue;
            b.plants += all.size();
            b.low = 0;
            int[] stages = plant == Plant.AMETHYST ? withoutLargest(all) : all.stream().mapToInt(Mark::stage).toArray();
            int[] free = plant == Plant.AMETHYST ? stages : all.stream().filter(Mark::free).mapToInt(Mark::stage).toArray();
            // Below the ages generation uses, somebody planted or cut one, so any of them may have started anywhere.
            boolean handled = plant.vine() && all.stream().anyMatch(m -> m.stage() < plant.first);
            tighten(b, plant, stages, handled, true);
            if (free.length < stages.length) tighten(b, plant, free, handled, true);
            // A stalk's age starts over when it grows a block. Only cane at the height it was generated with can say "not longer than this".
            boolean fresh = plant != Plant.CACTUS && plant != Plant.VINES && !handled && (plant != Plant.CANE || all.stream().allMatch(m -> m.progress() >= 16));
            if (fresh) tighten(b, plant, free, false, false);
            each[plant.ordinal()] = b.low * k;
        }
        each[Plant.HONEY.ordinal()] = honey(growth);
        Plant by = null;
        for (Plant plant : Plant.values()) if (each[plant.ordinal()] > (by == null ? 0 : each[by.ordinal()])) by = plant;
        double low = by == null ? 0 : each[by.ordinal()];
        return new Exposure(low, Math.max(low, b.high * k), b.plants, by, 0, growth.faces(), growth.clusters(), null, null, growth.tended(), each);
    }

    /**
     * Three bees live in a nest, and one brings honey once it has been to a flower for 400 ticks and in the nest for 2400
     * after that. So three levels take one round at least and five take two. They mostly take far longer.
     */
    private static double honey(Growth growth) {
        int most = growth.marks().stream().filter(m -> m.plant() == Plant.HONEY).mapToInt(Mark::stage).max().orElse(0);
        return (most + BEES - 1) / BEES * ROUND;
    }

    /**
     * Generation puts one crystal at most on each budding block, of any size. Leaving out the largest of every
     * block leaves faces that were bare for certain, or fewer crystals than really grew.
     */
    private static int[] withoutLargest(List<Mark> faces) {
        var blocks = new java.util.HashMap<Integer, Integer>();
        for (Mark m : faces) blocks.merge(m.key() >> 3, m.stage(), Math::max);
        java.util.stream.IntStream.Builder out = java.util.stream.IntStream.builder();
        for (Mark m : faces) {
            Integer largest = blocks.get(m.key() >> 3);
            if (largest != null && largest == m.stage()) blocks.remove(m.key() >> 3);
            else out.add(m.stage());
        }
        return out.build().toArray();
    }

    private static void tighten(Bounds b, Plant plant, int[] stages, boolean handled, boolean lower) {
        int n = stages.length;
        if (n == 0) return;
        int[] thresholds = switch (plant) {
            case AMETHYST -> new int[] {1, 2, 3, 4};
            case KELP -> new int[] {24, 25};
            case CAVE_VINES, WEEPING_VINES, TWISTING_VINES -> new int[] {24, 25};
            case CANE, CACTUS -> FEW;
            case COCOA -> new int[] {1, 2};
            case VINES -> new int[] {9, 12, 16, 24};
            case BAMBOO, BERRIES, DRIPSTONE, HONEY -> new int[0];
        };
        // Many questions are asked, so each has to be answered with more certainty than the whole.
        double doubt = (1 - SURE) / 24;
        for (int stage : thresholds) {
            int reached = 0;
            for (int s : stages) if (s >= stage) reached++;
            if (lower) {
                if (reached == 0 || atLeast(n, reached, chance(plant, stage, handled, b.low)) >= doubt) continue;
                double from = b.low, to = LONGEST;
                if (atLeast(n, reached, chance(plant, stage, handled, to)) < doubt) continue;
                for (int i = 0; i < 44 && to - from > from * 0.002 + 1e-4; i++) {
                    double middle = from < 1 ? (from + to) / (i < 12 ? 16 : 2) : Math.sqrt(from * to);
                    if (middle <= from || middle >= to) middle = (from + to) / 2;
                    if (atLeast(n, reached, chance(plant, stage, handled, middle)) < doubt) from = middle;
                    else to = middle;
                }
                b.low = from;
            } else {
                double at = Math.min(b.high, LONGEST);
                if (atMost(n, reached, chance(plant, stage, handled, at)) >= doubt) continue;
                double from = 0, to = at;
                for (int i = 0; i < 44 && to - from > from * 0.002 + 1e-4; i++) {
                    double middle = from < 1 ? (from + to) / (i < 12 ? 16 : 2) : Math.sqrt(from * to);
                    if (middle <= from || middle >= to) middle = (from + to) / 2;
                    if (atMost(n, reached, chance(plant, stage, handled, middle)) < doubt) to = middle;
                    else from = middle;
                }
                b.high = to;
            }
        }
    }

    /** The chance that one plant has got to a stage (or past it) after some turns. */
    static double chance(Plant plant, int stage, boolean handled, double turns) {
        double mean = turns * plant.chance, sum = 0;
        for (int start = plant.first; start <= plant.startLast; start++) sum += events(stage - start, mean);
        sum /= plant.startLast - plant.first + 1;
        if (!handled) return sum;
        // Planted by hand: any age from 0 to 24.
        double planted = 0;
        for (int start = 0; start < 25; start++) planted += events(stage - start, mean);
        return Math.max(sum, planted / 25);
    }

    /** The chance of at least {@code k} events when {@code mean} are expected. */
    static double events(int k, double mean) {
        if (k <= 0) return 1;
        if (mean <= 0) return 0;
        // Far below the mean the terms vanish; the sum is then as good as 1.
        if (mean > 700) return 1;
        double term = Math.exp(-mean), below = term;
        for (int i = 1; i < k; i++) {
            term *= mean / i;
            below += term;
        }
        // For few expected events the rest is tiny, and subtracting would lose it.
        if (below > 0.999999) {
            double tail = 0;
            term *= mean / k;
            for (int i = k; i < k + 40; i++) {
                tail += term;
                term *= mean / (i + 1);
            }
            return tail;
        }
        return 1 - below;
    }

    /** The chance that at least {@code k} of {@code n} do something each does with chance {@code p}. */
    static double atLeast(int n, int k, double p) {
        return k <= 0 ? 1 : tail(n, k, n, p);
    }

    static double atMost(int n, int k, double p) {
        return k >= n ? 1 : tail(n, 0, k, p);
    }

    private static double tail(int n, int from, int to, double p) {
        if (n >= LOG_FACTORIAL.length) return 1;
        if (p <= 0) return from == 0 ? 1 : 0;
        if (p >= 1) return to == n ? 1 : 0;
        double yes = Math.log(p), no = Math.log1p(-p), sum = 0;
        for (int i = from; i <= to; i++) sum += Math.exp(LOG_FACTORIAL[n] - LOG_FACTORIAL[i] - LOG_FACTORIAL[n - i] + i * yes + (n - i) * no);
        return Math.min(1, sum);
    }

    // ------------------------------------------------------------ between two visits

    /** What two looks at the same chunk say about the time between them. */
    public record Between(double atLeast, int steps) {}

    /** @return null when nothing that could have grown is in both */
    public static Between between(Growth before, Growth now, double speed) {
        var old = new java.util.HashMap<Long, Mark>();
        for (Mark m : before.marks()) old.put((long) m.plant().ordinal() << 32 | m.key(), m);
        double pace = 0;
        int steps = 0;
        for (Mark m : now.marks()) {
            Mark was = old.get((long) m.plant().ordinal() << 32 | m.key());
            if (was == null || was.pace() == 0) continue;
            pace += was.pace();
            // Shorter than before means somebody cut it. That says nothing about time.
            steps += Math.max(0, m.progress() - was.progress());
        }
        if (pace == 0) return null;
        double from = 0, to = LONGEST;
        for (int i = 0; i < 60; i++) {
            double middle = (from + to) / 2;
            if (events(steps, middle * pace) < 1 - SURE) from = middle;
            else to = middle;
        }
        return new Between(from * TURN * 3 / Math.max(0.01, speed), steps);
    }
}
