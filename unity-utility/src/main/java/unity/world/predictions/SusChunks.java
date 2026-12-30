package unity.world.predictions;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Evidence;
import unity.world.analysis.Evidence.Kind;
import unity.world.growth.Exposure;
import unity.world.growth.Plant;

/**
 * Picks the chunks that are worth a look, by the few things that say something about bases even where a server hides
 * the ground: blocks it lists all the same, plants that only grow while somebody stays near, and deepslate that somebody
 * placed on its side. Pure maths, no Minecraft.
 *
 * <p>Everything within the server's simulation distance of a player grows, which is hundreds of chunks around a base.
 * Where enough of them are known, only the few in the middle are picked: that's where somebody must have been.
 */
public final class SusChunks {
    /**
     * What counts.
     *
     * @param plants  the kinds whose growth counts
     * @param blocks  blocks only players place, sent or just listed
     * @param turned  deepslate on its side
     * @param foreign rock that never forms where it lies
     * @param dug     tunnels, stairs, shafts, rooms and filled-in holes well under the ground, the sure ones only
     * @param rest    everything else the analysis found: small or uncertain digs, changes and so on
     * @param seconds how long a chunk must have been kept loaded
     * @param score   what the evidence has to add up to, 0 to 100
     * @param adapt   whether to ask for more time where a good part of the land would be picked
     * @param middle  whether to leave out what somebody in one place explains, but for the middle of it
     * @param reach   the server's simulation distance, in chunks
     */
    public record Want(Set<Plant> plants, boolean blocks, boolean turned, boolean foreign, boolean dug, boolean rest, double seconds, int score, boolean adapt, boolean middle, int reach) {}

    public enum Why {
        /** Blocks that only players place. */
        BLOCKS,
        /** Other traces somebody left. */
        TRACES,
        /** It grew for long. */
        GROWN,
        /** Somebody must have stayed about here for the chunks around to have grown. */
        MIDDLE
    }

    /**
     * @param sure    0 to 100
     * @param words   the main reason, short
     * @param seconds how long it was kept loaded, or 0
     */
    public record Mark(ChunkReport report, Why why, int sure, String words, double seconds) {}

    /** Structures are known by the chunks around them, so nothing underground is anybody's until this many are there. */
    private static final int AROUND = 3;
    /** How far under the lowest ground something has to be to say more than on it, where people drop things in passing. */
    private static final int DEEP = 8;
    /** A place that isn't known better than this, in blocks, isn't worth showing in place of what grew. */
    private static final double VAGUE = 60;
    private static final double SURE = 0.5;
    /** How much something dug has to say by itself. */
    private static final double SURELY = 0.45;
    /** Land with fewer chunks to compare says nothing about what's usual here. */
    private static final int COMPARED = 80;

    private SusChunks() {}

    public static List<Mark> pick(Collection<ChunkReport> reports, Want want) {
        Map<Long, ChunkReport> known = new HashMap<>();
        for (ChunkReport r : reports) known.put(r.key(), r);
        Map<Long, Mark> out = new HashMap<>();
        if (!want.plants.isEmpty()) grown(known, want, out);
        // What somebody left there says more than how long they stayed.
        for (ChunkReport r : known.values()) {
            Mark m = traces(r, known, want);
            if (m != null) out.put(r.key(), m);
        }
        return out.values().stream().sorted(Comparator.comparingInt((Mark m) -> -m.sure).thenComparingLong(m -> m.report.key())).toList();
    }

    // ------------------------------------------------------------ what somebody left

    private static Mark traces(ChunkReport r, Map<Long, ChunkReport> known, Want want) {
        double doubt = 1, most = 0;
        Evidence best = null;
        for (Evidence e : r.evidence) {
            double strength = e.weight() * e.confidence();
            if (strength <= 0 || !counts(e, want) && !(want.dug && dug(e, r))) continue;
            doubt *= 1 - strength;
            if (strength > most) {
                most = strength;
                best = e;
            }
        }
        int sure = (int) Math.round(100 * (1 - doubt));
        boolean built = want.blocks && r.has(Kind.PLACED_BLOCKS);
        // One of these can be left behind by anybody on the surface. Down there it's part of something.
        long deep = !want.blocks ? 0 : r.spots.stream().filter(s -> s.y() < r.surface.min() - DEEP).count();
        if (deep > 0 && surrounded(r, known)) {
            sure = Math.max(sure, (int) Math.min(90, 45 + deep * 8));
            built = true;
        }
        if (sure < want.score) return null;
        if (built && !r.spots.isEmpty()) return new Mark(r, Why.BLOCKS, sure, words(r), r.exposure.atLeast(want.plants));
        return best == null ? null : new Mark(r, built ? Why.BLOCKS : Why.TRACES, sure, best.title(), r.exposure.atLeast(want.plants));
    }

    private static boolean counts(Evidence e, Want want) {
        return switch (e.kind()) {
            case PLACED_BLOCKS -> want.blocks;
            case TURNED -> want.turned;
            case FOREIGN -> want.foreign;
            // Bamboo and bushes that somebody cut or planted.
            case TENDED -> want.plants.contains(Plant.BAMBOO);
            // Land does that by itself, and what grew is looked at below.
            case TERRAIN, FLATTENED, GROWTH -> false;
            default -> want.rest;
        };
    }

    /**
     * Something people dig that's far enough down and clear enough to be no cave, whatever else is switched off. Not where a
     * structure stands: half hidden by the server, its walls and halls look the same. A narrow drop alone is often a cave's.
     */
    private static boolean dug(Evidence e, ChunkReport r) {
        if (!r.structures.isEmpty() || !r.signs.isEmpty() || !r.around.isEmpty()) return false;
        return switch (e.kind()) {
            case TUNNEL, STAIRS, ROOM, FILLED -> e.box() != null && e.box()[1] < r.surface.min() - DEEP && e.weight() * e.confidence() >= SURELY;
            default -> false;
        };
    }

    private static boolean surrounded(ChunkReport r, Map<Long, ChunkReport> known) {
        for (int x = r.x - AROUND; x <= r.x + AROUND; x++) for (int z = r.z - AROUND; z <= r.z + AROUND; z++) if (!known.containsKey(ChunkReport.key(x, z))) return false;
        return true;
    }

    /** "4 chest, 2 hopper", most first. */
    private static String words(ChunkReport r) {
        Map<String, Integer> kinds = new java.util.TreeMap<>();
        for (ChunkReport.Spot s : r.spots) kinds.merge(s.block().endsWith("shulker_box") ? "shulker box" : s.block().replace('_', ' '), 1, Integer::sum);
        return String.join(", ", kinds.entrySet().stream().sorted(Comparator.comparingInt(e -> -e.getValue())).limit(3).map(e -> e.getValue() + " " + e.getKey()).toList());
    }

    // ------------------------------------------------------------ what grew

    private static void grown(Map<Long, ChunkReport> known, Want want, Map<Long, Mark> out) {
        List<Stays.Clock> clocks = new ArrayList<>();
        List<Mark> loose = new ArrayList<>();
        for (ChunkReport r : known.values()) {
            double t = r.exposure.atLeast(want.plants);
            if (r.exposure.known()) clocks.add(new Stays.Clock(r.x, r.z, t, Math.max(t, r.exposure.atMost()), r.exposure.own() < 0));
            // A full nest says less than any plant would, however long it took: that it's full at all is what counts.
            Plant by = r.exposure.by(want.plants);
            if (by == Plant.HONEY && t >= 200) loose.add(new Mark(r, Why.GROWN, 40, "Full bee nest", t));
            else if (r.exposure.grownGeode() && r.exposure.own() == 0 && want.plants.contains(Plant.AMETHYST)) loose.add(new Mark(r, Why.GROWN, Math.max(50, sure(t, want.seconds)), "Full-grown amethyst", t));
            else if (t >= want.seconds) loose.add(new Mark(r, Why.GROWN, sure(t, want.seconds), "Kept loaded " + Exposure.words(t) + "+, by its " + by.label, t));
        }
        if (want.middle) {
            for (Stays.Stay s : Stays.find(clocks, want.reach)) {
                if (s.confidence() < SURE || s.radius() > VAGUE || s.seconds() < want.seconds) continue;
                double cx = s.x() / 16, cz = s.z() / 16;
                loose.removeIf(m -> Math.abs(m.report.x + 0.5 - cx) <= want.reach + 1 && Math.abs(m.report.z + 0.5 - cz) <= want.reach + 1);
                int part = (int) Math.ceil(s.radius() / 16);
                for (int x = (int) Math.floor(cx) - part; x <= cx + part; x++) {
                    for (int z = (int) Math.floor(cz) - part; z <= cz + part; z++) {
                        ChunkReport r = known.get(ChunkReport.key(x, z));
                        if (r == null || Math.hypot(x + 0.5 - cx, z + 0.5 - cz) * 16 > s.radius()) continue;
                        out.merge(r.key(), new Mark(r, Why.MIDDLE, (int) Math.round(100 * s.confidence()), "Somebody stayed here " + Exposure.words(s.seconds()) + "+", s.seconds()), (a, b) -> a.sure >= b.sure ? a : b);
                    }
                }
            }
        }
        // Where most of the land was loaded for that long, it's only the longest that says something.
        int most = clocks.size() / 4;
        if (want.adapt && clocks.size() >= COMPARED && loose.size() > most) {
            loose.sort(Comparator.comparingDouble(m -> -m.seconds));
            double least = loose.get(most).seconds;
            loose.removeIf(m -> m.seconds <= least);
        }
        for (Mark m : loose) out.putIfAbsent(m.report.key(), m);
    }

    private static int sure(double seconds, double least) {
        return (int) Math.max(35, Math.min(90, 40 + 12 * Math.log(seconds / Math.max(60, least)) / Math.log(2)));
    }
}
