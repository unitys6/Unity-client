package unity.modules.world;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import unity.world.underground.Clue;

/** Match two different nearby events in withheld ground. Never turns activity into a base or a player. */
final class HiddenActivity {
    record Match(Clue latest, Clue earlier) {}

    // Cracks and a break can be one action. Opening something and its sound can be one action too.
    private static int family(Clue.Kind kind) {
        return switch (kind) {
            case BREAKING, BROKEN -> 1;
            case USED, SOUND -> 2;
            default -> 0;
        };
    }

    static Match find(List<Clue> clues, String dimension, long now, double x, double z, double range, Predicate<Clue> masked) {
        var recent = new ArrayList<Clue>();
        for (Clue c : clues) {
            if (!dimension.equals(c.dimension()) || c.time() > now || now - c.time() > 30_000
                || family(c.kind()) == 0 || c.confidence() < 0.8f) continue;
            double dx = c.x() - x, dz = c.z() - z;
            if (dx*dx + dz*dz > range*range || !masked.test(c)) continue;
            recent.add(c);
        }
        recent.sort(java.util.Comparator.comparingLong(Clue::time).reversed());
        int limit = Math.min(recent.size(), 64);
        for (int i = 0; i < limit; i++) {
            Clue a = recent.get(i);
            for (int j = i + 1; j < limit; j++) {
                Clue b = recent.get(j);
                long gap = a.time() - b.time();
                if (gap > 12_000) break;
                if (gap < 500 || family(a.kind()) == family(b.kind())) continue;
                double dx = a.x() - b.x(), dy = a.y() - b.y(), dz = a.z() - b.z();
                if (dx*dx + dy*dy + dz*dz <= 64) return new Match(a,b);
            }
        }
        return null;
    }
}
