package unity.world.analysis;

import java.util.*;

/** Gathers suspicious chunks that lie close together into {@link Site}s. */
public final class SiteFinder {
    /** Chunks this far apart still belong together. */
    private static final int REACH = 2;

    private SiteFinder() {}

    /** @param digs what was dug, joined up, by the chunk each piece's middle is in */
    static List<Site> find(Collection<ChunkReport> reports, Map<Long, List<Dig>> digs) {
        Map<Long, ChunkReport> odd = new HashMap<>();
        for (ChunkReport r : reports) {
            boolean modified = r.classification == Classification.POSSIBLY_MODIFIED || r.classification == Classification.NEEDS_REVIEW;
            boolean busy = r.classification == Classification.HIGH_ACTIVITY && r.score > 60;
            if (modified || busy || digs.containsKey(r.key())) odd.put(r.key(), r);
        }
        List<Site> out = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (ChunkReport start : odd.values()) {
            if (!seen.add(start.key())) continue;
            List<ChunkReport> area = new ArrayList<>();
            Deque<ChunkReport> queue = new ArrayDeque<>(List.of(start));
            while (!queue.isEmpty()) {
                ChunkReport r = queue.poll();
                area.add(r);
                for (int dx = -REACH; dx <= REACH; dx++) {
                    for (int dz = -REACH; dz <= REACH; dz++) {
                        ChunkReport n = odd.get(ChunkReport.key(r.x + dx, r.z + dz));
                        if (n != null && seen.add(n.key())) queue.add(n);
                    }
                }
            }
            out.add(site(area, digs));
        }
        out.sort(Comparator.comparingInt((Site s) -> -s.score()).thenComparingInt(s -> -s.chunks()));
        return out;
    }

    private static Site site(List<ChunkReport> area, Map<Long, List<Dig>> digs) {
        List<Dig> dug = new ArrayList<>();
        List<ChunkReport.Spot> spots = new ArrayList<>();
        int[] box = RegionAnalyzer.none();
        double doubt = 1;
        long time = 0;
        int changed = 0, placed = 0, loaded = 0;
        boolean geode = false;
        Evidence filled = null;
        ChunkReport best = area.getFirst();
        for (ChunkReport r : area) {
            RegionAnalyzer.grow(box, new int[] {r.x * 16, r.surface.min(), r.z * 16, r.x * 16 + 15, r.surface.max(), r.z * 16 + 15});
            List<Dig> here = digs.getOrDefault(r.key(), List.of());
            dug.addAll(here);
            for (Dig d : here) RegionAnalyzer.grow(box, d.box());
            spots.addAll(r.spots);
            int score = Math.max(r.score, here.stream().mapToInt(SiteFinder::worth).max().orElse(0));
            // Neighbours of one place aren't independent of each other, so each adds only part of what it says.
            doubt *= r == area.getFirst() ? 1 - score / 100.0 : Math.sqrt(1 - Math.min(99, score) / 100.0);
            time = Math.max(time, r.time);
            if (r.changes != null) changed += r.changes.deep();
            if (r.has(Evidence.Kind.PLACED_BLOCKS) || r.evidence.stream().anyMatch(e -> e.kind() == Evidence.Kind.SEED && e.weight() > 0.3f)) placed++;
            loaded = Math.max(loaded, (int) r.exposure.atLeast());
            geode |= r.exposure.grownGeode();
            for (Evidence e : r.evidence) if (e.kind() == Evidence.Kind.FILLED && (filled == null || e.weight() > filled.weight())) filled = e;
            if (r.score > best.score) best = r;
        }
        dug.sort(Comparator.comparingInt(d -> -d.length() * d.wide() * d.tall()));
        Map<String, Integer> kinds = new TreeMap<>();
        for (ChunkReport.Spot s : spots) kinds.merge(s.block().endsWith("shulker_box") ? "shulker box" : s.block().replace('_', ' '), 1, Integer::sum);
        boolean base = base(kinds.size(), spots.size());
        // Known by its walls alone, where the server sends no blocks.
        Dig hall = dug.stream().filter(d -> d.type() == Dig.Type.HALL || d.type() == Dig.Type.BUILT).max(Comparator.comparingInt(SiteFinder::worth)).orElse(null);
        Site.Kind kind = base || hall != null && hall.closed() ? Site.Kind.BASE : !dug.isEmpty() ? Site.Kind.CAVE : changed >= 20 ? Site.Kind.CHANGED : Site.Kind.AREA;

        List<String> tags = new ArrayList<>();
        // The longest of each shape.
        EnumSet<Dig.Type> named = EnumSet.noneOf(Dig.Type.class);
        for (Dig d : dug) if (named.size() < 3 && named.add(d.type())) tags.add(d.words());
        if (base) tags.addFirst(blocks(kinds));
        else if (!spots.isEmpty()) tags.add(blocks(kinds));
        else if (placed > 0) tags.add("player blocks");
        if (filled != null) tags.add("filled-in hole " + (filled.box()[4] - filled.box()[1] + 1) + " m");
        if (geode) tags.add("grown amethyst");
        if (loaded >= 1200) tags.add("loaded " + unity.world.growth.Exposure.words(loaded) + "+");
        if (changed > 0) tags.add(changed + (changed == 1 ? " change underground" : " changes underground"));

        int[] at = anchor(area, best, dug, spots, base);
        int n = area.size(), score = (int) Math.round(100 * (1 - doubt));
        String title = base ? "Base" : hall != null ? hall.closed() ? "Likely base" : "Possible base" : filled != null && kind == Site.Kind.AREA ? "Filled-in hole" : n > 1 ? (kind == Site.Kind.CAVE ? "Cave area" : kind == Site.Kind.CHANGED ? "Changed area" : "Sus area") : kind == Site.Kind.CAVE ? "Dug cave" : kind == Site.Kind.CHANGED ? "Changed chunk" : "Sus chunk";
        String why = (n == 1 ? "This chunk stands out. " : n + " chunks close together stand out. ") + (hall != null && !base ? RegionAnalyzer.words(hall) : best.explanation);
        return new Site(kind, title, List.copyOf(tags), score, at[0], at[1], at[2], box, n, time, why);
    }

    /** Whether blocks that only players place, and that no structure accounts for, are somebody's base and not just left behind. */
    public static boolean base(int kinds, int blocks) {
        return kinds >= 3 || blocks >= 6 || kinds >= 2 && blocks >= 4;
    }

    /** What something dug is worth on its own. */
    private static int worth(Dig d) {
        return d.type() == Dig.Type.HALL ? 85 : d.type() == Dig.Type.BUILT ? d.closed() ? 75 : 50 : 40;
    }

    private static String blocks(Map<String, Integer> kinds) {
        String most = kinds.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("");
        return kinds.size() == 1 ? (kinds.get(most) > 1 ? kinds.get(most) + "\u00d7 " : "") + most : most + " +" + (kinds.size() - 1);
    }

    private static int[] anchor(List<ChunkReport> area, ChunkReport best, List<Dig> dug, List<ChunkReport.Spot> spots, boolean base) {
        if (base || dug.isEmpty() && !spots.isEmpty()) {
            double x = 0, y = 0, z = 0;
            for (ChunkReport.Spot s : spots) {
                x += s.x();
                y += s.y();
                z += s.z();
            }
            int n = spots.size();
            double mx = x / n, my = y / n, mz = z / n;
            // The block nearest the middle: the middle itself may be solid rock.
            ChunkReport.Spot near = spots.stream().min(Comparator.comparingDouble(s -> Math.abs(s.x() - mx) + Math.abs(s.y() - my) + Math.abs(s.z() - mz))).orElseThrow();
            return new int[] {near.x(), near.y(), near.z()};
        }
        if (!dug.isEmpty()) return middle(dug.getFirst().box());
        for (Evidence e : best.evidence) if (e.box() != null && e.weight() > 0) return middle(e.box());
        return new int[] {best.x * 16 + 8, (int) Math.round(best.surface.mean()) + 1, best.z * 16 + 8};
    }

    private static int[] middle(int[] b) {
        return new int[] {Math.floorDiv(b[0] + b[3], 2), Math.floorDiv(b[1] + b[4], 2), Math.floorDiv(b[2] + b[5], 2)};
    }
}
