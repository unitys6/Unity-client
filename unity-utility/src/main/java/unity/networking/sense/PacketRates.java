package unity.networking.sense;

import java.util.Arrays;

/** What went through each second of the last hour. Written from the network thread too, hence the locks. */
public final class PacketRates {
    public static final int SECONDS = 3600;

    /** Something counted or measured every second. */
    public enum Measure {
        RECEIVED, SENT, BYTES_IN, BYTES_OUT,
        /** Microseconds the game spent on packets, and the most on a single one. */
        HANDLED, WORST,
        /** Milliseconds: the ping the server says, and answers to the player's own requests. */
        PING, TRIP;

        /** Whether there's nothing to add up, but something that is the case. */
        boolean level() {
            return this == PING || this == TRIP || this == WORST;
        }
    }

    private final int[][] kinds = new int[PacketKind.ALL.length][SECONDS], measures = new int[Measure.values().length][SECONDS];
    /** The second being filled, counted from 1970, or 0 before the first. */
    private long now;

    /** Moves on to a second, leaving those in between empty. */
    private int at(long millis) {
        long second = millis / 1000;
        if (now == 0 || second - now >= SECONDS) {
            for (int[] row : kinds) Arrays.fill(row, 0);
            for (Measure m : Measure.values()) Arrays.fill(measures[m.ordinal()], m == Measure.PING || m == Measure.TRIP ? -1 : 0);
            now = second;
        }
        while (now < second) {
            int i = (int) (++now % SECONDS);
            for (int[] row : kinds) row[i] = 0;
            for (Measure m : Measure.values()) measures[m.ordinal()][i] = m == Measure.PING || m == Measure.TRIP ? -1 : 0;
        }
        // The clock can be set back a little; that goes to the second being filled.
        return (int) (Math.max(second, now) % SECONDS);
    }

    synchronized void received(long millis, PacketKind kind, int bytes) {
        int i = at(millis);
        kinds[kind.ordinal()][i]++;
        measures[Measure.RECEIVED.ordinal()][i]++;
        measures[Measure.BYTES_IN.ordinal()][i] += Math.max(0, bytes);
    }

    synchronized void sent(long millis) {
        measures[Measure.SENT.ordinal()][at(millis)]++;
    }

    synchronized void sentBytes(long millis, int bytes) {
        measures[Measure.BYTES_OUT.ordinal()][at(millis)] += bytes;
    }

    synchronized void handled(long millis, int micros) {
        int i = at(millis);
        measures[Measure.HANDLED.ordinal()][i] += micros;
        measures[Measure.WORST.ordinal()][i] = Math.max(measures[Measure.WORST.ordinal()][i], micros);
    }

    synchronized void ping(long millis, int milliseconds) {
        measures[Measure.PING.ordinal()][at(millis)] = milliseconds;
    }

    synchronized void trip(long millis, int milliseconds) {
        int i = at(millis), before = measures[Measure.TRIP.ordinal()][i];
        measures[Measure.TRIP.ordinal()][i] = before < 0 ? milliseconds : Math.min(before, milliseconds);
    }

    /**
     * One value for each of so many stretches of so many seconds. The last one is still being filled and goes by
     * the whole seconds it has so far. Counts are per second, levels the highest of the stretch, -1 where nothing
     * was measured.
     */
    public synchronized float[] of(Measure m, long millis, int bins, int seconds) {
        return row(measures[m.ordinal()], millis, bins, seconds, m.level());
    }

    public synchronized float[] of(PacketKind kind, long millis, int bins, int seconds) {
        return row(kinds[kind.ordinal()], millis, bins, seconds, false);
    }

    public synchronized float[] of(PacketKind.Group group, long millis, int bins, int seconds) {
        float[] sum = new float[bins];
        for (PacketKind k : PacketKind.ALL) {
            if (k.group != group) continue;
            float[] add = row(kinds[k.ordinal()], millis, bins, seconds, false);
            for (int i = 0; i < bins; i++) sum[i] += add[i];
        }
        return sum;
    }

    private float[] row(int[] from, long millis, int bins, int seconds, boolean level) {
        float[] out = new float[bins];
        at(millis);
        long last = last(millis, seconds), done = millis / 1000 - 1;
        for (int b = 0; b < bins; b++) {
            long start = last - (long) (bins - 1 - b) * seconds;
            double sum = 0, top = -1;
            for (int s = 0; s < seconds; s++) {
                long second = start + s;
                if (second <= now - SECONDS || second > done) continue;
                int v = from[(int) (second % SECONDS)];
                sum += v;
                top = Math.max(top, v);
            }
            out[b] = (float) (level ? top : sum / Math.max(1, Math.min(seconds, done - start + 1)));
        }
        return out;
    }

    /** The first second of the last stretch. Stretches start at round times, so bars keep their contents. */
    public static long last(long millis, int seconds) {
        return Math.floorDiv(millis / 1000 - 1, seconds) * (long) seconds;
    }

    public synchronized void clear() {
        now = 0;
    }
}
