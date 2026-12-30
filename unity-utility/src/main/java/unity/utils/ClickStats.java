package unity.utils;

/** The rhythm of a series of clicks: rate, spread and how evenly spaced they are. Times in nanoseconds. */
public final class ClickStats {
    /** @param consistency 0 for evenly random gaps, 1 for perfectly even ones */
    public record Summary(int clicks, double cps, double meanGap, double deviation, double consistency, double shortest, double longest) {}

    private static final long PAUSE = 1_000_000_000L;
    private final long[] times;
    private int count;

    public ClickStats(int capacity) {
        times = new long[capacity];
    }

    public void click(long nanos) {
        times[count++ % times.length] = nanos;
    }

    public void reset() {
        count = 0;
    }

    /** Clicks in the last second. */
    public int cps(long now) {
        int n = 0;
        for (int i = count - 1; i >= Math.max(0, count - times.length) && now - times[i % times.length] <= 1_000_000_000L; i--) n++;
        return n;
    }

    /** The gap before the {@code back}th most recent click in milliseconds, or -1. */
    public double gap(int back) {
        int i = count - 1 - back;
        if (i < 1 || i <= count - times.length) return -1;
        return (times[i % times.length] - times[(i - 1) % times.length]) / 1e6;
    }

    /** Statistics of everything remembered. Pauses of over a second separate bursts and aren't counted as gaps. */
    public Summary summary() {
        int first = Math.max(0, count - times.length), gaps = 0;
        double sum = 0, shortest = Double.MAX_VALUE, longest = 0;
        for (int i = first + 1; i < count; i++) {
            long gap = times[i % times.length] - times[(i - 1) % times.length];
            if (gap > PAUSE) continue;
            double ms = gap / 1e6;
            gaps++;
            sum += ms;
            shortest = Math.min(shortest, ms);
            longest = Math.max(longest, ms);
        }
        if (gaps == 0) return new Summary(count - first, 0, 0, 0, 0, 0, 0);
        double mean = sum / gaps, square = 0;
        for (int i = first + 1; i < count; i++) {
            long gap = times[i % times.length] - times[(i - 1) % times.length];
            if (gap <= PAUSE) square += Math.pow(gap / 1e6 - mean, 2);
        }
        double deviation = Math.sqrt(square / gaps);
        return new Summary(count - first, mean == 0 ? 0 : 1000 / mean, mean, deviation, mean == 0 ? 0 : Math.max(0, 1 - deviation / mean), shortest, longest);
    }
}
