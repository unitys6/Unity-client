package unity.networking;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

/**
 * Counts and times packets. Fed from the network thread and read from the client thread, so every method
 * is synchronized; each does very little. Only looks at packets, never changes them.
 */
public final class PacketStats {
    /** A moment's totals and the spacing of movement packets, in milliseconds. */
    public record Summary(int in, int out, int movement, double meanGap, double jitter, double worstGap, int bursts) {}

    private static final int WINDOW = 256;
    private final Map<String, Integer> inTypes = new HashMap<>(), outTypes = new HashMap<>();
    private final double[] gaps = new double[WINDOW];
    private int in, out, movement, bursts;
    private long lastMove;

    public synchronized void received(Packet<?> packet) {
        in++;
        inTypes.merge(packet.type().id().getPath(), 1, Integer::sum);
    }

    public synchronized void sent(Packet<?> packet, long nanos) {
        out++;
        outTypes.merge(packet.type().id().getPath(), 1, Integer::sum);
        if (!(packet instanceof ServerboundMovePlayerPacket)) return;
        if (lastMove != 0) {
            double gap = (nanos - lastMove) / 1e6;
            gaps[movement++ % WINDOW] = gap;
            // Two movement packets in one tick; normal clients send at most one, but for teleport replies.
            if (gap < 5) bursts++;
        }
        lastMove = nanos;
    }

    public synchronized Summary summary() {
        int n = Math.min(movement, WINDOW);
        double sum = 0, worst = 0, square = 0;
        for (int i = 0; i < n; i++) {
            sum += gaps[i];
            worst = Math.max(worst, gaps[i]);
        }
        double mean = n == 0 ? 0 : sum / n;
        for (int i = 0; i < n; i++) square += (gaps[i] - mean) * (gaps[i] - mean);
        return new Summary(in, out, movement, mean, n == 0 ? 0 : Math.sqrt(square / n), worst, bursts);
    }

    /** The commonest packet types, most first. */
    public synchronized java.util.List<Map.Entry<String, Integer>> top(boolean incoming, int count) {
        return (incoming ? inTypes : outTypes).entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(count).map(e -> Map.entry(e.getKey(), e.getValue())).toList();
    }

    public synchronized void reset() {
        inTypes.clear();
        outTypes.clear();
        in = out = movement = bursts = 0;
        lastMove = 0;
    }
}
