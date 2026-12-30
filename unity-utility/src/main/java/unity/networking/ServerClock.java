package unity.networking;

import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import unity.UnityClient;
import unity.core.EventManager;
import unity.events.Events;

/** How fast the server is ticking, judged by its own clock, and how long it has been silent. */
public final class ServerClock {
    private final double[] rates = new double[10];
    private volatile long lastPacket;
    private long lastTime = -1, lastClock;
    private int count;

    public void start(EventManager events) {
        events.on(Events.PacketIn.class, e -> {
            lastPacket = e.nanos();
            if (e.packet() instanceof ClientboundSetTimePacket p) time(p.gameTime(), e.nanos());
        });
        events.on(Events.WorldChange.class, e -> reset());
    }

    /** The server sends its clock once a second or so; how far it moved between two says how fast it ticks. */
    private synchronized void time(long clock, long nanos) {
        if (lastTime > 0 && clock > lastClock) rates[count++ % rates.length] = Math.min(20, (clock - lastClock) / ((nanos - lastTime) / 1e9));
        lastTime = nanos;
        lastClock = clock;
    }

    private synchronized void reset() {
        count = 0;
        lastTime = -1;
        lastPacket = 0;
    }

    /** Seconds since anything arrived. */
    public double quiet() {
        return lastPacket == 0 || UnityClient.mc().isPaused() ? 0 : (System.nanoTime() - lastPacket) / 1e9;
    }

    /** Ticks per second, averaged over the last ten readings, or -1 before the first. */
    public synchronized double rate() {
        int n = Math.min(count, rates.length);
        if (n == 0) return -1;
        double sum = 0;
        for (int i = 0; i < n; i++) sum += rates[i];
        return sum / n;
    }

    /** The rate as shown everywhere: "19.8", or "-" before it's known. */
    public String text() {
        double rate = rate();
        return rate < 0 ? "-" : unity.utils.Format.number(rate, 1);
    }

    /** Amber and red for a struggling server, or 0. */
    public int color() {
        double rate = rate();
        return rate < 0 || rate >= 18 ? 0 : rate < 15 ? 0xFFF2555A : 0xFFF5B83D;
    }
}
