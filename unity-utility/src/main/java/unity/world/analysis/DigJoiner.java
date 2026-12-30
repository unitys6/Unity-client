package unity.world.analysis;

import java.util.*;
import java.util.function.LongFunction;
import unity.world.mapping.ChunkMap;

/** Puts together what {@link DigFinder} saw a chunk at a time: tunnels that run on into the next chunk, or along its edge. */
final class DigJoiner {
    /** A dig as it's put together, with how many chunks it runs through. */
    record Joined(Dig dig, int chunks) {}

    /** What a level tunnel or a staircase has in common with its own continuation. */
    private record Line(boolean alongX, int rise, int across, int height, int wide, int tall) {}

    /** Blocks between two pieces that still count as one tunnel: a doorway or a cave it crosses. */
    private static final int GAP = 3;

    private DigJoiner() {}

    /** @param maps the open and flooded cells of a chunk, or null when it hasn't been seen */
    static List<Joined> join(Collection<ChunkReport> reports, LongFunction<ChunkMap> maps) {
        List<Joined> out = new ArrayList<>();
        List<Dig> level = new ArrayList<>(), open = new ArrayList<>();
        Map<Line, List<Dig>> lines = new HashMap<>();
        for (ChunkReport r : reports) {
            for (Dig d : r.digs) {
                if (d.flat()) (d.closed() ? level : open).add(d);
                else if (d.type() == Dig.Type.STAIRS) lines.computeIfAbsent(line(d), k -> new ArrayList<>()).add(d);
                else out.add(new Joined(d, 1));
            }
        }
        settle(open, level, maps);
        for (Dig d : level) lines.computeIfAbsent(line(d), k -> new ArrayList<>()).add(d);
        for (List<Dig> same : lines.values()) chain(same, out);
        return out;
    }

    private static Line line(Dig d) {
        int[] b = d.box();
        int from = d.alongX() ? b[0] : b[2], across = d.alongX() ? b[2] : b[0];
        // All treads of one staircase share this number.
        int height = d.type() == Dig.Type.STAIRS ? (d.rise() > 0 ? b[1] : b[4] - 1) - d.rise() * from : b[1];
        return new Line(d.alongX(), d.rise(), across, height, d.wide(), d.tall());
    }

    /** Tunnels along a chunk's edge: the other wall, or the other half, is in the next chunk. */
    private static void settle(List<Dig> open, List<Dig> level, LongFunction<ChunkMap> maps) {
        Map<String, Dig> halves = new HashMap<>();
        for (Dig d : open) if (d.open() < 0) halves.put(key(d, d.alongX() ? d.box()[2] : d.box()[0]), d);
        for (Dig d : open) {
            int[] b = d.box();
            int across = d.alongX() ? (d.open() < 0 ? b[2] - 1 : b[5] + 1) : d.open() < 0 ? b[0] - 1 : b[3] + 1;
            if (walled(d, across, maps)) {
                level.add(d);
                continue;
            }
            if (d.open() < 0) continue;
            Dig other = halves.get(key(d, across));
            if (other == null || other.wide() + d.wide() > 6) continue;
            int[] o = other.box(), both = b.clone();
            int from = d.alongX() ? Math.max(b[0], o[0]) : Math.max(b[2], o[2]), to = d.alongX() ? Math.min(b[3], o[3]) : Math.min(b[5], o[5]);
            if (to - from < DigFinder.TUNNEL - 1) continue;
            if (d.alongX()) both[5] = o[5];
            else both[3] = o[3];
            both[d.alongX() ? 0 : 2] = from;
            both[d.alongX() ? 3 : 5] = to;
            int wide = d.wide() + other.wide();
            level.add(new Dig(wide >= 3 && d.tall() >= 3 ? Dig.Type.DRILLED : Dig.Type.TUNNEL, both, to - from + 1, wide, d.tall(), 0, 0, d.alongX()));
        }
    }

    private static String key(Dig d, int across) {
        int run = d.alongX() ? d.box()[0] : d.box()[2];
        return d.alongX() + "/" + across + "/" + d.box()[1] + "/" + d.tall() + "/" + (run >> 4);
    }

    private static boolean walled(Dig d, int across, LongFunction<ChunkMap> maps) {
        int[] b = d.box();
        ChunkMap map = maps.apply(d.alongX() ? ChunkReport.key(b[0] >> 4, across >> 4) : ChunkReport.key(across >> 4, b[2] >> 4));
        if (map == null) return false;
        int solid = 0, all = 0, from = d.alongX() ? b[0] : b[2], to = d.alongX() ? b[3] : b[5];
        for (int a = from; a <= to; a++) {
            for (int y = b[1]; y <= b[4]; y++) {
                int x = (d.alongX() ? a : across) & 15, z = (d.alongX() ? across : a) & 15, h = y - map.minY;
                if (h < 0 || h >= map.height) continue;
                all++;
                if (!map.open(x, h, z) && !map.fluid(x, h, z)) solid++;
            }
        }
        return all > 0 && solid >= all * 0.9;
    }

    /** Pieces on one line, put end to end. */
    private static void chain(List<Dig> pieces, List<Joined> out) {
        pieces.sort(Comparator.comparingInt(DigJoiner::from));
        Dig dig = null;
        int chunks = 0;
        for (Dig next : pieces) {
            if (dig != null && from(next) <= to(dig) + 1 + (dig.flat() ? GAP : 0)) {
                int[] box = dig.box().clone();
                RegionAnalyzer.grow(box, next.box());
                int length = (dig.alongX() ? box[3] - box[0] : box[5] - box[2]) + 1;
                dig = new Dig(dig.type(), box, length, dig.wide(), dig.tall(), dig.rise(), 0, dig.alongX());
                chunks++;
                continue;
            }
            if (dig != null) out.add(new Joined(dig, chunks));
            dig = next.closed() ? next : new Dig(next.type(), next.box(), next.length(), next.wide(), next.tall(), next.rise(), 0, next.alongX());
            chunks = 1;
        }
        if (dig != null) out.add(new Joined(dig, chunks));
    }

    private static int from(Dig d) {
        return d.alongX() ? d.box()[0] : d.box()[2];
    }

    private static int to(Dig d) {
        return d.alongX() ? d.box()[3] : d.box()[5];
    }
}
