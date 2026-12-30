package unity.utils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import unity.UnityClient;
import unity.modules.world.ChunkSleuth;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Evidence;
import unity.world.growth.Exposure;
import unity.world.underground.Clue;
import unity.world.underground.UndergroundAnalyzer;
import unity.world.underground.UndergroundReport;

/**
 * Judges whether the chunks around a place hold something somebody left, for the modules that search by themselves:
 * blocks the server listed without sending them, and signs of players. What a structure accounts for never counts, nor
 * do blocks that change, as servers that hide the ground change it by themselves.
 */
public final class Finds {
    /** Hidden blocks this near to each other are one place. */
    private static final int TOGETHER = 32, NEIGHBOURS = 3, LOADED = 20 * 60, STANDS_OUT = 35;

    /** @param hidden whether the server listed it without sending the blocks. Containers packed together may have been sent. */
    public record Hit(int x, int y, int z, String what, boolean hidden) {}

    /** One hidden block, or a group of containers that counts by itself. */
    private record Piece(int x, int y, int z, String type, boolean group) {}

    private Finds() {}

    /** What stands out the most in the chunks up to {@code reach} away, hidden blocks first, or null. */
    public static Hit best(int cx, int cz, int reach, int belowY) {
        return best(cx, cz, reach, belowY, e -> false);
    }

    /** @param yours what doesn't count, because it's your own doing */
    public static Hit best(int cx, int cz, int reach, int belowY, Predicate<Evidence> yours) {
        Hit hidden = hidden(cx, cz, reach, belowY, 1, false);
        return hidden != null ? hidden : players(cx, cz, reach, yours);
    }

    /**
     * The place with the most hidden blocks, or null when none has {@code least} of them. Containers packed side by side
     * always count.
     *
     * @param natural also those a structure accounts for
     */
    public static Hit hidden(int cx, int cz, int reach, int belowY, int least, boolean natural) {
        List<Piece> all = pieces(cx, cz, reach, belowY, natural), best = List.of();
        for (Piece h : all) {
            List<Piece> near = all.stream().filter(o -> Math.abs(o.x - h.x) <= TOGETHER && Math.abs(o.z - h.z) <= TOGETHER).toList();
            if ((near.size() >= least || near.stream().anyMatch(Piece::group)) && near.size() > best.size()) best = near;
        }
        if (best.isEmpty()) return null;
        Map<String, Integer> kinds = new TreeMap<>();
        for (Piece h : best) if (!h.group) kinds.merge(h.type, 1, Integer::sum);
        String what = kinds.isEmpty() ? best.stream().map(Piece::type).distinct().collect(Collectors.joining(", ")) : words(kinds);
        // One of them, and the nearest to the middle: the middle itself may be rock.
        double x = best.stream().mapToInt(Piece::x).average().orElse(0), y = best.stream().mapToInt(Piece::y).average().orElse(0), z = best.stream().mapToInt(Piece::z).average().orElse(0);
        Piece at = best.stream().min(Comparator.comparingDouble(h -> Math.abs(h.x - x) + Math.abs(h.y - y) + Math.abs(h.z - z))).orElseThrow();
        return new Hit(at.x, at.y, at.z, what, !kinds.isEmpty());
    }

    private static List<Piece> pieces(int cx, int cz, int reach, int belowY, boolean natural) {
        List<Piece> out = new ArrayList<>();
        for (int x = cx - reach; x <= cx + reach; x++) {
            for (int z = cz - reach; z <= cz + reach; z++) {
                if (UnityClient.get().notBases.here(x << 4, z << 4)) continue;
                UndergroundReport under = UnityClient.get().underground.report(x, z);
                if (under != null) for (Clue c : under.clues()) {
                    if (c.kind() != Clue.Kind.HIDDEN || c.y() >= belowY || !natural && c.confidence() <= UndergroundAnalyzer.NATURAL) continue;
                    if (!natural && !surrounded(x, z)) break;
                    out.add(new Piece(c.x(), c.y(), c.z(), c.detail().replaceFirst("^The server listed an? ", "").replaceFirst(" here,.*", ""), false));
                }
                ChunkReport report = UnityClient.get().world.report(x, z);
                if (report != null) for (Evidence e : report.evidence) {
                    if (e.box() != null && e.box()[1] < belowY && e.title().contains("side by side")) out.add(new Piece(e.box()[0], e.box()[1], e.box()[2], e.title(), true));
                }
            }
        }
        return out;
    }

    /** A structure is known by the chunks around it, so at the edge of what was sent nobody can tell yet whose something is. */
    private static boolean surrounded(int cx, int cz) {
        for (int x = cx - NEIGHBOURS; x <= cx + NEIGHBOURS; x++) for (int z = cz - NEIGHBOURS; z <= cz + NEIGHBOURS; z++) if (UnityClient.get().world.report(x, z) == null) return false;
        return true;
    }

    /** The chunk that says the most about players, or null when none does. */
    public static Hit players(int cx, int cz, int reach) {
        return players(cx, cz, reach, e -> false);
    }

    private static Hit players(int cx, int cz, int reach, Predicate<Evidence> yours) {
        ChunkReport best = null;
        for (int x = cx - reach; x <= cx + reach; x++) {
            for (int z = cz - reach; z <= cz + reach; z++) {
                ChunkReport r = UnityClient.get().world.report(x, z);
                if (r == null || r.spots.isEmpty() && !changed(r, yours) && r.exposure.atLeast() < LOADED || !surrounded(x, z)) continue;
                if (best == null || r.spots.size() > best.spots.size() || r.spots.size() == best.spots.size() && r.score > best.score) best = r;
            }
        }
        if (best == null) return null;
        int[] at = {best.x * 16 + 8, (int) Math.round(best.surface.mean()) + 1, best.z * 16 + 8};
        String what;
        Evidence first = best.evidence.stream().filter(e -> counts(e) && !yours.test(e) && e.weight() > 0).max(Comparator.comparingDouble(e -> e.weight() * e.confidence())).orElse(null);
        if (!best.spots.isEmpty()) {
            ChunkReport.Spot s = best.spots.getFirst();
            at = new int[] {s.x(), s.y(), s.z()};
            Map<String, Integer> kinds = new TreeMap<>();
            for (ChunkReport.Spot o : best.spots) kinds.merge(o.block().replace('_', ' '), 1, Integer::sum);
            what = "blocks players place: " + words(kinds);
        } else if (changed(best, yours) && first != null) {
            what = first.title().toLowerCase(Locale.ROOT);
            if (first.box() != null) at = new int[] {first.box()[0], first.box()[1], first.box()[2]};
        } else what = "kept loaded for " + Exposure.words(best.exposure.atLeast()) + " or more";
        return new Hit(at[0], at[1], at[2], what, false);
    }

    /** Whether a chunk stands out without what the server changed in it. */
    private static boolean changed(ChunkReport r, Predicate<Evidence> yours) {
        double doubt = 1;
        for (Evidence e : r.evidence) if (counts(e) && !yours.test(e)) doubt *= 1 - e.weight() * e.confidence();
        return 100 * (1 - doubt) >= STANDS_OUT && UnityClient.get().modules.get(ChunkSleuth.class).scores(r);
    }

    private static boolean counts(Evidence e) {
        return e.kind() != Evidence.Kind.ACTIVITY && e.kind() != Evidence.Kind.HISTORY && e.kind() != Evidence.Kind.TERRAIN;
    }

    private static String words(Map<String, Integer> kinds) {
        String most = kinds.entrySet().stream().sorted(Comparator.comparingInt(k -> -k.getValue())).limit(4).map(k -> k.getValue() + " " + k.getKey()).collect(Collectors.joining(", "));
        return most + (kinds.size() > 4 ? " and " + (kinds.size() - 4) + " more kinds" : "");
    }
}
