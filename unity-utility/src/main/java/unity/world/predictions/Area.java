package unity.world.predictions;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Three by three chunks somebody is most likely in, worked out from what was noticed there. Nobody was seen: it says
 * where to look and how sure that is.
 *
 * @param cx   the chunk in the middle
 * @param sure 0 to 1
 * @param because what it rests on, the strongest first
 */
public record Area(int cx, int cz, double sure, List<Hint> because) {
    /**
     * One thing that tells of a player nearby.
     *
     * @param strength how much it says by itself, 0 to 1
     * @param who      the player's name, or null when nobody knows
     */
    public record Hint(double x, double y, double z, double strength, String what, String who) {
        int cx() {
            return (int) Math.floor(x / 16);
        }

        int cz() {
            return (int) Math.floor(z / 16);
        }
    }

    /** Things of the same kind add less and less: ten broken blocks are one player digging. */
    private static final double SHARE = 0.7, SUREST = 0.95;

    /** The best squares, the surest first. No hint counts for two of them. */
    public static List<Area> find(List<Hint> hints, double least, int most) {
        List<Hint> left = new ArrayList<>(hints);
        left.sort(Comparator.comparingDouble(h -> -h.strength));
        List<Area> out = new ArrayList<>();
        while (!left.isEmpty() && out.size() < most) {
            Area best = null;
            double bestOff = 0;
            for (Hint h : left) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                int cx = h.cx() + dx, cz = h.cz() + dz;
                if (best != null && best.cx == cx && best.cz == cz) continue;
                Area a = at(cx, cz, left);
                double off = off(a);
                // Where several hold the same, the one with everything nearest to its middle.
                if (best == null || a.sure > best.sure + 1e-9 || a.sure > best.sure - 1e-9 && off < bestOff) {
                    best = a;
                    bestOff = off;
                }
            }
            if (best.sure < least) break;
            out.add(best);
            left.removeAll(best.because);
        }
        return out;
    }

    private static Area at(int cx, int cz, List<Hint> sorted) {
        double doubt = 1, share = 1;
        List<Hint> in = new ArrayList<>();
        for (Hint h : sorted) {
            if (Math.abs(h.cx() - cx) > 1 || Math.abs(h.cz() - cz) > 1) continue;
            in.add(h);
            doubt *= 1 - Math.min(0.98, h.strength * share);
            share *= SHARE;
        }
        return new Area(cx, cz, Math.min(SUREST, 1 - doubt), List.copyOf(in));
    }

    /** How far its hints lie from its middle, weighed by what they say. */
    private static double off(Area a) {
        double sum = 0, off = 0;
        for (Hint h : a.because) {
            sum += h.strength;
            off += h.strength * Math.hypot(h.x - a.middleX(), h.z - a.middleZ());
        }
        return sum == 0 ? 0 : off / sum;
    }

    public int middleX() {
        return cx * 16 + 8;
    }

    public int middleZ() {
        return cz * 16 + 8;
    }

    public boolean holds(double x, double z) {
        return Math.abs(Math.floor(x / 16) - cx) <= 1 && Math.abs(Math.floor(z / 16) - cz) <= 1;
    }

    /** Whether two of them are about the same place. */
    public boolean near(Area o) {
        return Math.abs(o.cx - cx) <= 3 && Math.abs(o.cz - cz) <= 3;
    }

    /** The height things were noticed at. */
    public int y() {
        double sum = 0, y = 0;
        for (Hint h : because) {
            sum += h.strength;
            y += h.strength * h.y;
        }
        return (int) Math.round(y / sum);
    }

    /** Whose area it is, or null when nobody knows. */
    public String who() {
        return because.stream().map(Hint::who).filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    /** "block being mined, sound". */
    public String words() {
        return String.join(", ", because.stream().map(Hint::what).distinct().limit(3).toList()).toLowerCase(java.util.Locale.ROOT);
    }
}
