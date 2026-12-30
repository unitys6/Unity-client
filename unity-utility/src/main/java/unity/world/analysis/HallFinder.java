package unity.world.analysis;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongFunction;
import unity.world.mapping.ChunkMap;

/**
 * Puts the {@link Wall}s of many chunks together, and says where they stand around something built. One flat wall can
 * be nature's. Two that face each other over their whole length, or meet in a corner, and are large, aren't.
 */
final class HallFinder {
    /** Blocks between two pieces of one wall: whatever stands against it there, or a doorway. */
    private static final int GAP = 6;
    /** How far apart two facing walls may be, and how far from meeting two at a corner. */
    private static final int ACROSS = 100, CORNER = 2, BESIDE = 4;

    /**
     * What all the walls of a hall come to at least, and one wall alone. Nature got to 330 blocks with two sides in
     * 17,000 chunks, trial chambers and ancient cities included.
     */
    private static final int LEAST = 400, LEAST_OPPOSITE = 500, LEAST_WALL = 60;

    /** Walls that belong together. @param area of all of them @param sides how many of the four sides have one */
    record Hall(int[] box, int area, int sides, int longest) {
        boolean built() {
            return area >= (sides > 2 ? LEAST : LEAST_OPPOSITE);
        }

        Dig dig() {
            int w = box[3] - box[0] + 1, d = box[5] - box[2] + 1;
            return new Dig(Dig.Type.HALL, box, Math.max(w, d), Math.min(w, d), box[4] - box[1] + 1, 0, 0, w > d);
        }
    }

    /** One wall, put together from the pieces in each chunk. */
    private static final class Run {
        final boolean alongX;
        final int side, plane;
        int from, to, low, high, area, group = -1;

        Run(Wall w) {
            alongX = w.alongX();
            side = w.side();
            plane = w.plane();
            from = w.from();
            to = w.to();
            low = w.low();
            high = w.high();
            area = w.area();
        }

        boolean takes(Run o) {
            return o.from <= to + 1 + GAP && o.to >= from - 1 - GAP && Math.min(high, o.high) - Math.max(low, o.low) + 1 >= WallFinder.SIDE;
        }

        void add(Run o) {
            from = Math.min(from, o.from);
            to = Math.max(to, o.to);
            low = Math.min(low, o.low);
            high = Math.max(high, o.high);
            area += o.area;
        }

        int wide() {
            return to - from + 1;
        }
    }

    private HallFinder() {}

    /** What somebody built, largest first. Rows of chests are walls as well, so what's found within one hall is part of it. */
    static List<Hall> built(Collection<ChunkReport> reports, LongFunction<ChunkMap> maps) {
        List<Hall> out = new ArrayList<>();
        for (Hall h : find(reports, maps)) {
            if (!h.built()) continue;
            for (int i = 0; i < out.size(); i++) {
                Hall o = out.get(i);
                if (!near(h.box, o.box)) continue;
                out.remove(i);
                int[] box = h.box.clone();
                RegionAnalyzer.grow(box, o.box);
                h = new Hall(box, h.area + o.area, Math.max(h.sides, o.sides), Math.max(h.longest, o.longest));
                // It's larger now, and may reach another.
                i = -1;
            }
            out.add(h);
        }
        out.sort(Comparator.comparingInt((Hall h) -> -h.area()));
        return out;
    }

    static boolean near(int[] a, int[] b) {
        for (int i = 0; i < 3; i++) if (a[i] > b[i + 3] + BESIDE || b[i] > a[i + 3] + BESIDE) return false;
        return true;
    }

    /** Every group of walls, largest first, whether or not it's enough to go by. */
    static List<Hall> find(Collection<ChunkReport> reports, LongFunction<ChunkMap> maps) {
        Map<String, List<Run>> planes = new HashMap<>();
        for (ChunkReport r : reports) for (Wall w : r.walls) if (w.known() || walled(w, maps)) join(planes.computeIfAbsent(w.alongX() + "/" + w.side() + "/" + w.plane(), k -> new ArrayList<>()), new Run(w));
        List<Run> all = new ArrayList<>();
        for (List<Run> same : planes.values()) for (Run w : same) if (w.area >= LEAST_WALL) all.add(w);
        // Large ones are rare, so holding each against each is cheap.
        int groups = 0;
        for (int i = 0; i < all.size(); i++) {
            for (int j = i + 1; j < all.size(); j++) {
                Run a = all.get(i), b = all.get(j);
                if (!(a.alongX == b.alongX ? facing(a, b) : corner(a.alongX ? a : b, a.alongX ? b : a))) continue;
                if (a.group < 0) a.group = groups++;
                int old = b.group, now = a.group;
                if (old < 0) b.group = now;
                else if (old != now) for (Run w : all) if (w.group == old) w.group = now;
            }
        }
        Map<Integer, List<Run>> together = new HashMap<>();
        for (Run w : all) if (w.group >= 0) together.computeIfAbsent(w.group, k -> new ArrayList<>()).add(w);
        List<Hall> out = new ArrayList<>();
        for (List<Run> walls : together.values()) {
            int[] box = RegionAnalyzer.none();
            int area = 0, sides = 0, longest = 0;
            for (Run w : walls) {
                RegionAnalyzer.grow(box, w.alongX ? new int[] {w.from, w.low, w.plane, w.to, w.high, w.plane} : new int[] {w.plane, w.low, w.from, w.plane, w.high, w.to});
                area += w.area;
                sides |= 1 << (w.alongX ? 0 : 2) + (w.side > 0 ? 1 : 0);
                longest = Math.max(longest, w.wide());
            }
            out.add(new Hall(box, area, Integer.bitCount(sides), longest));
        }
        out.sort(Comparator.comparingInt((Hall h) -> -h.area()));
        return out;
    }

    /** Adds a piece to the wall it's part of. It may be what two walls were missing to be one. */
    private static void join(List<Run> same, Run piece) {
        for (int i = 0; i < same.size(); i++) {
            Run w = same.get(i);
            if (!w.takes(piece)) continue;
            same.remove(i);
            piece.add(w);
            i = -1;
        }
        same.add(piece);
    }

    private static boolean level(Run a, Run b) {
        return Math.min(a.high, b.high) - Math.max(a.low, b.low) + 1 >= WallFinder.SIDE;
    }

    /** Whether two walls stand opposite each other, with their open sides together. */
    private static boolean facing(Run a, Run b) {
        if (a.side == b.side || !level(a, b)) return false;
        Run low = a.side < 0 ? a : b, high = low == a ? b : a;
        int apart = high.plane - low.plane + 1, shared = Math.min(a.to, b.to) - Math.max(a.from, b.from) + 1;
        return apart >= 3 && apart <= ACROSS && shared >= Math.max(a.wide(), b.wide()) * 0.6;
    }

    /** Whether a wall along x and one along z meet, each closing the other's end. */
    private static boolean corner(Run x, Run z) {
        return level(x, z) && Math.abs((z.side > 0 ? x.to : x.from) - z.plane) <= CORNER && Math.abs((x.side > 0 ? z.to : z.from) - x.plane) <= CORNER;
    }

    /** Whether there's rock in the next chunk, all along the edge of this one. */
    private static boolean walled(Wall w, LongFunction<ChunkMap> maps) {
        int beyond = w.plane() + w.side(), solid = 0;
        ChunkMap map = maps.apply(w.alongX() ? ChunkReport.key(w.from() >> 4, beyond >> 4) : ChunkReport.key(beyond >> 4, w.from() >> 4));
        if (map == null) return false;
        for (int a = w.from(); a <= w.to(); a++) for (int y = w.low(); y <= w.high(); y++) {
            int x = (w.alongX() ? a : beyond) & 15, z = (w.alongX() ? beyond : a) & 15, h = y - map.minY;
            if (h >= 0 && h < map.height && !map.open(x, h, z) && !map.fluid(x, h, z)) solid++;
        }
        return solid >= w.area() * 0.95;
    }
}
