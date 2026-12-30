package unity.players;

import java.util.ArrayDeque;
import java.util.Deque;
import unity.world.sound.SoundKind;
import unity.world.sound.SoundTrace.By;
import unity.world.sound.SoundTrace.Heard;

/** A short local history. Repeats of one sound can never corroborate themselves. */
public final class ActivityWindow {
    private final Deque<Heard> recent = new ArrayDeque<>();

    public boolean matches(Heard h) {
        if (h.by() != By.SOMEBODY || h.far() || !Double.isFinite(h.x() + h.y() + h.z())) return false;
        boolean step = step(h);
        if (!step && h.kind() != SoundKind.USE && h.kind() != SoundKind.BUILD) return false;
        while (!recent.isEmpty() && h.time() - recent.getFirst().time() > 5000) recent.removeFirst();
        boolean match = false;
        for (Heard old : recent) {
            if (step(old) == step || h.time() - old.time() < 250) continue;
            double x = old.x() - h.x(), y = old.y() - h.y(), z = old.z() - h.z();
            if (x*x + y*y + z*z <= 36) {
                match = true;
                break;
            }
        }
        if (recent.size() >= 64) recent.removeFirst();
        recent.addLast(h);
        return match;
    }

    private static boolean step(Heard h) {
        return h.kind() == SoundKind.PLAYER && h.id().endsWith(".step");
    }

    public void clear() {
        recent.clear();
    }
}
