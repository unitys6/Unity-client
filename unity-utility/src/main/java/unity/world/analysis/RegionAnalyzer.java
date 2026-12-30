package unity.world.analysis;

import java.util.*;
import java.util.function.LongFunction;
import unity.world.analysis.Evidence.Kind;
import unity.world.mapping.ChunkMap;

/**
 * Looks across chunk borders: terrain anomalies (every located finding, with what runs on into the next
 * chunk joined up, plus areas where many neighbouring chunks look changed), and the {@link Site}s they add up to.
 */
public final class RegionAnalyzer {
    /**
     * One thing out of the ordinary.
     *
     * @param box    world bounds, both ends included
     * @param chunks how many chunks it spans
     * @param time   when the chunk it's in was last looked at, in milliseconds
     */
    public record Finding(Kind kind, String title, String detail, float confidence, int[] box, int chunks, long time) {
        public int centreX() {
            return Math.floorDiv(box[0] + box[3], 2);
        }

        public int centreZ() {
            return Math.floorDiv(box[2] + box[5], 2);
        }

        /** Worth a line in the list, but the ground does this by itself: large caves, cliffs, plains. */
        public boolean natural() {
            return kind == Kind.TERRAIN || kind == Kind.FLATTENED;
        }

        /** What it means, in the same terms as a chunk's verdict. */
        public Classification classification() {
            if (natural()) return Classification.UNUSUAL;
            return confidence < 0.6f ? Classification.NEEDS_REVIEW : Classification.POSSIBLY_MODIFIED;
        }
    }

    /**
     * @param digs    everything dug, joined across chunks
     * @param shapes  structures known by their shape alone, where no blocks are sent
     * @param waiting whether there was more to compare than fits into one go
     */
    public record Result(List<Finding> findings, List<Site> sites, List<Dig> digs, List<Blueprints.Fit> shapes, boolean waiting) {
        public static final Result EMPTY = new Result(List.of(), List.of(), List.of(), List.of(), false);
    }

    private static final int CORRIDOR = 20, BRIDGE = 48;

    private RegionAnalyzer() {}

    /** @param maps the open and flooded cells of a chunk by its key, or null for one that hasn't been seen */
    public static Result analyse(Collection<ChunkReport> reports, LongFunction<ChunkMap> maps) {
        return analyse(reports, maps, null);
    }

    /** @param rooms looks for small rooms where only shapes are sent, or null for nobody to */
    public static Result analyse(Collection<ChunkReport> reports, LongFunction<ChunkMap> maps, RoomFinder rooms) {
        List<Finding> out = new ArrayList<>();
        Map<Long, ChunkReport> flagged = new HashMap<>(), byKey = new HashMap<>();
        for (ChunkReport r : reports) {
            byKey.put(r.key(), r);
            if (r.classification == Classification.POSSIBLY_MODIFIED || r.classification == Classification.HIGH_ACTIVITY || r.changes != null && r.changes.deep() >= 20) flagged.put(r.key(), r);
            for (Evidence e : r.evidence) {
                boolean dug = e.kind() == Kind.TUNNEL || e.kind() == Kind.STAIRS || e.kind() == Kind.SHAFT || e.kind() == Kind.ROOM;
                if (e.weight() <= 0 || dug || e.kind() == Kind.ACTIVITY || e.kind() == Kind.PLACED_BLOCKS) continue;
                int[] box = e.box() != null ? e.box() : new int[] {r.x * 16, r.surface.min(), r.z * 16, r.x * 16 + 15, r.surface.max(), r.z * 16 + 15};
                out.add(new Finding(e.kind(), e.title(), e.detail(), e.confidence(), box, 1, r.time));
            }
        }
        List<DigJoiner.Joined> joined = DigJoiner.join(reports, maps);
        Map<Long, List<Dig>> where = new HashMap<>();
        List<Dig> mine = new ArrayList<>();
        for (DigJoiner.Joined j : joined) {
            Dig d = j.dig();
            long key = ChunkReport.key(Math.floorDiv(d.box()[0] + d.box()[3], 2) >> 4, Math.floorDiv(d.box()[2] + d.box()[5], 2) >> 4);
            ChunkReport r = byKey.get(key);
            if (r == null || explained(d, r)) continue;
            mine.add(d);
            out.add(dug(j, r));
            where.computeIfAbsent(key, k -> new ArrayList<>()).add(d);
        }
        for (HallFinder.Hall hall : HallFinder.built(reports, maps)) {
            Dig d = hall.dig();
            int[] b = d.box();
            // Its middle may not have been looked at yet, or never come: then the chunk of a wall will do.
            ChunkReport r = byKey.get(ChunkReport.key(Math.floorDiv(b[0] + b[3], 2) >> 4, Math.floorDiv(b[2] + b[5], 2) >> 4));
            if (r == null) r = reports.stream().filter(c -> !c.walls.isEmpty() && c.x >= b[0] >> 4 && c.x <= b[3] >> 4 && c.z >= b[2] >> 4 && c.z <= b[5] >> 4).findFirst().orElse(null);
            if (r == null) continue;
            mine.add(d);
            out.add(new Finding(Kind.ROOM, "Large hall", words(d), 0.9f, b, (b[3] >> 4) - (b[0] >> 4) + 1, r.time));
            where.computeIfAbsent(r.key(), k -> new ArrayList<>()).add(d);
        }
        RoomFinder.Found found = rooms == null ? RoomFinder.Found.NOTHING : rooms.find(reports, maps);
        for (RoomFinder.Room room : found.rooms()) {
            Dig d = room.dig();
            int[] b = d.box();
            // A hall has edges like that as well.
            if (mine.stream().anyMatch(o -> o.type() == Dig.Type.HALL && HallFinder.near(o.box(), b))) continue;
            ChunkReport r = byKey.get(ChunkReport.key(Math.floorDiv(b[0] + b[3], 2) >> 4, Math.floorDiv(b[2] + b[5], 2) >> 4));
            if (r == null) continue;
            mine.add(d);
            out.add(new Finding(Kind.ROOM, "Small room", words(d), room.sure() ? 0.8f : 0.55f, b, (b[3] >> 4) - (b[0] >> 4) + 1, r.time));
            where.computeIfAbsent(r.key(), k -> new ArrayList<>()).add(d);
        }
        areas(flagged, out);
        out.sort(Comparator.comparingDouble((Finding f) -> -f.confidence() * (1 + Math.log(f.chunks()))));
        return new Result(List.copyOf(out), SiteFinder.find(reports, where), List.copyOf(mine), found.shapes(), found.waiting());
    }

    /** Whether a structure accounts for something dug. What's longer than any corridor of one is somebody's all the same. */
    private static boolean explained(Dig d, ChunkReport r) {
        return r.halls() && d.length() < (r.structures.contains(Structures.FORTRESS) ? BRIDGE : CORRIDOR) || d.type() == Dig.Type.ROOM && r.structures.contains(Structures.DUNGEON);
    }

    /** What a hall or a small room is known by. */
    static String words(Dig d) {
        int[] b = d.box();
        if (d.type() == Dig.Type.BUILT) return "A flat ceiling meets straight walls here, above a space of " + (b[3] - b[0] + 1) + " x " + (b[4] - b[1] + 1) + " x " + (b[5] - b[2] + 1) + ". "
            + (d.closed() ? "Caves have none, and no trial chamber or ancient city fits, so somebody built this." : "That's rare in a cave, but not proof.") + " The server doesn't send what's in it.";
        return "Large flat walls stand around a space of " + (b[3] - b[0] + 1) + " x " + (b[4] - b[1] + 1) + " x " + (b[5] - b[2] + 1) + ". Caves bend, so somebody built this. The server doesn't send what's in it.";
    }

    private static Finding dug(DigJoiner.Joined j, ChunkReport r) {
        Dig d = j.dig();
        int[] b = d.box();
        Kind kind = switch (d.type()) {
            case TUNNEL, DRILLED -> Kind.TUNNEL;
            case STAIRS -> Kind.STAIRS;
            case SHAFT -> Kind.SHAFT;
            case ROOM, HALL, BUILT -> Kind.ROOM;
        };
        // How sure the chunk's own look was, which knows about structures nearby.
        float sure = 0;
        for (Evidence e : r.evidence) if (e.kind() == kind) sure = Math.max(sure, e.confidence());
        float own = Math.min(0.95f, 0.5f + (d.length() - DigFinder.TUNNEL) * 0.04f + (d.type() == Dig.Type.DRILLED ? 0.15f : 0));
        sure = Math.min(0.98f, (sure > 0 ? sure : own) + (j.chunks() - 1) * 0.1f);
        String size = d.wide() == 1 && d.tall() == 2 ? "" : ", " + d.wide() + " wide and " + d.tall() + " high";
        String title = d.flat() && j.chunks() > 1 ? (d.type() == Dig.Type.DRILLED ? "Drilled tunnel" : "Tunnel") + " across " + j.chunks() + " chunks" : switch (d.type()) {
            case TUNNEL -> "Straight tunnel";
            case DRILLED -> "Drilled tunnel";
            case STAIRS -> "Dug staircase";
            case SHAFT -> "Vertical shaft";
            case ROOM -> "Square-cut room";
            case HALL -> "Large hall";
            case BUILT -> "Small room";
        };
        String detail = switch (d.type()) {
            case TUNNEL, DRILLED -> "A straight, level passage at least " + d.length() + " blocks long" + size + ", at Y " + b[1] + ".";
            case STAIRS -> "Steps in a dead straight line, " + d.length() + " blocks from Y " + b[4] + " down to " + b[1] + ".";
            case SHAFT -> "A hole " + d.wide() + " by " + d.tall() + " blocks wide, straight down for " + d.length() + " blocks from Y " + b[4] + ".";
            case ROOM -> "An underground space of " + (b[3] - b[0] + 1) + " x " + (b[4] - b[1] + 1) + " x " + (b[5] - b[2] + 1) + " with flat walls, floor and ceiling.";
            case HALL, BUILT -> words(d);
        };
        return new Finding(kind, title, detail, sure, b, j.chunks(), r.time);
    }

    /** Areas where three or more chunks side by side look changed. */
    private static void areas(Map<Long, ChunkReport> flagged, List<Finding> out) {
        Set<Long> seen = new HashSet<>();
        for (ChunkReport start : flagged.values()) {
            if (!seen.add(start.key())) continue;
            List<ChunkReport> area = new ArrayList<>();
            Deque<ChunkReport> queue = new ArrayDeque<>(List.of(start));
            while (!queue.isEmpty()) {
                ChunkReport r = queue.poll();
                area.add(r);
                for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    ChunkReport n = flagged.get(ChunkReport.key(r.x + d[0], r.z + d[1]));
                    if (n != null && seen.add(n.key())) queue.add(n);
                }
            }
            if (area.size() < 3) continue;
            int[] box = none();
            double score = 0;
            long time = 0;
            for (ChunkReport r : area) {
                grow(box, new int[] {r.x * 16, r.surface.min(), r.z * 16, r.x * 16 + 15, r.surface.max(), r.z * 16 + 15});
                score += r.score;
                time = Math.max(time, r.time);
            }
            out.add(new Finding(Kind.REGION, "Modified area of " + area.size() + " chunks", area.size() + " chunks side by side each show signs of change, averaging " + Math.round(score / area.size()) + " out of 100.",
                (float) Math.min(0.97, score / area.size() / 100 + area.size() * 0.02), box, area.size(), time));
        }
    }

    /** A box around nothing yet, for {@link #grow}. */
    static int[] none() {
        return new int[] {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
    }

    static void grow(int[] box, int[] by) {
        for (int k = 0; k < 3; k++) {
            box[k] = Math.min(box[k], by[k]);
            box[k + 3] = Math.max(box[k + 3], by[k + 3]);
        }
    }
}
