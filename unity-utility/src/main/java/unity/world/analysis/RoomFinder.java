package unity.world.analysis;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongFunction;
import java.util.function.Supplier;
import unity.world.mapping.ChunkMap;

/**
 * Puts the {@link Edge}s of many chunks together, and says which of them belong to a room somebody built. A ceiling
 * that meets its wall in one straight line, closed at both ends, isn't nature's from a certain length on. Trial
 * chambers and ancient cities have many, so what lies where one of their pieces fits is theirs.
 *
 * <p>Keeps what it has compared, so there's one for each world.
 */
public final class RoomFinder {
    /** The longest a perfect edge got to in 17,000 chunks of untouched ground is 6. */
    private static final int LONG = 8;
    /** Perfect edges that meet in corners, all of them together. Nature got to 7. */
    private static final int TOGETHER = 12;
    /** An edge with things in its way here and there. Nature got to 12. */
    private static final int ROUGH = 15;
    /** How much of an edge has to be flat above and straight below to be one at all. */
    private static final double FLAT = 0.75;
    /** Edges this long are held against the game's pieces. */
    private static final int COMPARED = 5;
    /** How far a trial chamber or a city may reach from a piece of it. */
    private static final int REACH = 48;
    /** New corners to compare in one go, at some milliseconds each. The rest waits for the next. */
    private static final int LOOKS = 60;
    private static final int MOST_KEPT = 20_000, WIDEST = 48;

    /** A room, as far as its ceiling tells. @param sure whether nature has never made anything like it */
    record Room(int[] box, boolean sure) {
        Dig dig() {
            int w = box[3] - box[0] + 1, d = box[5] - box[2] + 1;
            return new Dig(Dig.Type.BUILT, box, Math.max(w, d), Math.min(w, d), box[4] - box[1] + 1, 0, sure ? 0 : 1, w > d);
        }
    }

    /** @param shapes structures known by a piece of them that lies there @param waiting whether there's more to compare */
    record Found(List<Room> rooms, List<Blueprints.Fit> shapes, boolean waiting) {
        static final Found NOTHING = new Found(List.of(), List.of(), false);
    }

    /** An edge that's all there, and how many of its cells have a flat ceiling and a straight wall. */
    private record Whole(Edge edge, int flat) {
        boolean perfect() {
            return flat == edge.length();
        }
    }

    private record Corner(int x, int y, int z, int sx, int sz) {}

    /** @param around how many chunks around it were known at the time */
    private record Compared(Blueprints.Fit fit, int around) {}

    private final Supplier<Blueprints> source;
    private final Map<Corner, Compared> compared = new HashMap<>();
    private Blueprints blueprints;

    /** @param blueprints asked for once there's something to compare with them */
    public RoomFinder(Supplier<Blueprints> blueprints) {
        source = blueprints;
    }

    synchronized Found find(Collection<ChunkReport> reports, LongFunction<ChunkMap> maps) {
        Ground ground = new Ground(maps);
        List<Whole> edges = whole(reports, ground);
        if (edges.isEmpty()) return Found.NOTHING;
        if (blueprints == null) blueprints = source.get();
        // Without them a trial chamber would look like somebody's.
        if (blueprints.empty()) return Found.NOTHING;
        if (compared.size() > MOST_KEPT) compared.clear();
        List<Blueprints.Fit> shapes = new ArrayList<>();
        List<Whole> open = new ArrayList<>();
        int[] looks = {LOOKS};
        for (Whole w : edges) {
            if (w.edge.length() < COMPARED) continue;
            if (shapes.stream().anyMatch(f -> within(w.edge.box(), f.box(), 0))) continue;
            Blueprints.Fit fit = compare(ground, w.edge, looks);
            if (fit != null) shapes.add(fit);
            else if (looks[0] <= 0) open.add(w);
        }
        List<Room> rooms = new ArrayList<>();
        for (List<Whole> group : groups(edges)) {
            int perfect = 0, longest = 0, rough = 0, n = 0;
            for (Whole w : group) {
                int length = w.edge.length();
                rough = Math.max(rough, length);
                if (!w.perfect()) continue;
                longest = Math.max(longest, length);
                perfect += length;
                n++;
            }
            boolean sure = longest >= LONG || n > 1 && perfect >= TOGETHER;
            if (!sure && rough < ROUGH) continue;
            int[] box = room(group, ground);
            // What hasn't been compared yet, or lies where chunks are missing, may still turn out to be a structure's.
            if (open.stream().anyMatch(w -> within(w.edge.box(), box, REACH)) || !ground.surrounded(box) || shapes.stream().anyMatch(f -> within(box, f.box(), REACH))) continue;
            rooms.add(new Room(box, sure));
        }
        rooms.sort(Comparator.comparingInt((Room r) -> -r.dig().volume()));
        return new Found(rooms, List.copyOf(shapes), !open.isEmpty());
    }

    private Blueprints.Fit compare(Ground ground, Edge e, int[] looks) {
        for (int end = -1; end <= 1; end += 2) {
            int at = end < 0 ? e.from() : e.to();
            Corner c = e.alongX() ? new Corner(at, e.y(), e.plane(), end, e.side()) : new Corner(e.plane(), e.y(), at, e.side(), end);
            int around = ground.around(c.x, c.z);
            Compared known = compared.get(c);
            if (known == null || known.around != around && known.fit == null) {
                if (looks[0]-- <= 0) return null;
                known = new Compared(blueprints.fit(ground, c.x, c.y, c.z, c.sx, c.sz), around);
                compared.put(c, known);
            }
            if (known.fit != null) return known.fit;
        }
        return null;
    }

    /** Every edge that's closed at both ends, put together over the borders of chunks. */
    private static List<Whole> whole(Collection<ChunkReport> reports, Ground ground) {
        Map<Edge, Edge> starts = new HashMap<>();
        List<Edge> all = new ArrayList<>();
        for (ChunkReport r : reports) for (Edge e : r.edges) {
            all.add(e);
            if ((e.from() & 15) == 0) starts.put(start(e, e.from()), e);
        }
        List<Whole> out = new ArrayList<>();
        for (Edge e : all) {
            // Where it goes on from the chunk before, it's found from there.
            if ((e.from() & 15) == 0 && !ground.solid(e, e.from() - 1, 0, 0)) continue;
            int to = e.to();
            for (Edge next; (to & 15) == 15 && (next = starts.get(start(e, to + 1))) != null; ) to = next.to();
            Edge joined = new Edge(e.alongX(), e.side(), e.y(), e.plane(), e.from(), to);
            if (joined.length() < EdgeFinder.SHORT) continue;
            int flat = ground.flat(joined);
            if (flat >= joined.length() * FLAT) out.add(new Whole(joined, flat));
        }
        out.sort(Comparator.comparingInt((Whole w) -> -w.edge.length()));
        return out;
    }

    private static Edge start(Edge e, int at) {
        return new Edge(e.alongX(), e.side(), e.y(), e.plane(), at, at);
    }

    /** Edges that meet in corners, and those that stand alone. */
    private static List<List<Whole>> groups(List<Whole> edges) {
        // By their ends: a corner is one cell, and both edges end in it.
        Map<List<Integer>, List<Integer>> ends = new HashMap<>();
        int[] group = new int[edges.size()];
        for (int i = 0; i < group.length; i++) {
            group[i] = i;
            Edge e = edges.get(i).edge;
            for (int at : new int[] {e.from(), e.to()}) ends.computeIfAbsent(e.alongX() ? List.of(at, e.y(), e.plane()) : List.of(e.plane(), e.y(), at), k -> new ArrayList<>()).add(i);
        }
        for (List<Integer> same : ends.values()) for (int i : same) {
            int a = root(group, same.getFirst()), b = root(group, i);
            if (edges.get(i).edge.alongX() != edges.get(same.getFirst()).edge.alongX()) group[b] = a;
        }
        Map<Integer, List<Whole>> out = new HashMap<>();
        for (int i = 0; i < group.length; i++) out.computeIfAbsent(root(group, i), k -> new ArrayList<>()).add(edges.get(i));
        return new ArrayList<>(out.values());
    }

    private static int root(int[] group, int i) {
        while (group[i] != i) i = group[i] = group[group[i]];
        return i;
    }

    /** The space below a ceiling, from what its edges show: across to the other wall, and down to the floor. */
    private static int[] room(List<Whole> group, Ground ground) {
        int[] box = RegionAnalyzer.none();
        for (Whole w : group) {
            Edge e = w.edge;
            RegionAnalyzer.grow(box, e.box());
            int across = 0;
            for (int at = e.from(); at <= e.to(); at++) {
                int n = 0;
                while (n < WIDEST && ground.open(e, at, -n - 1, 0) && ground.solid(e, at, -n - 1, 1)) n++;
                across = Math.max(across, n);
                int down = 0;
                while (down < WIDEST && ground.open(e, at, 0, -down - 1)) down++;
                box[1] = Math.min(box[1], e.y() - down);
            }
            int far = e.plane() - e.side() * across;
            RegionAnalyzer.grow(box, e.alongX() ? new int[] {e.from(), e.y(), far, e.to(), e.y(), far} : new int[] {far, e.y(), e.from(), far, e.y(), e.to()});
        }
        return box;
    }

    private static boolean within(int[] a, int[] b, int reach) {
        return a[0] <= b[3] + reach && a[3] >= b[0] - reach && a[1] <= b[4] + reach && a[4] >= b[1] - reach && a[2] <= b[5] + reach && a[5] >= b[2] - reach;
    }

    /** What was sent of the ground. */
    private static final class Ground implements Blueprints.World {
        private final LongFunction<ChunkMap> maps;
        private long last = Long.MIN_VALUE;
        private ChunkMap map;

        Ground(LongFunction<ChunkMap> maps) {
            this.maps = maps;
        }

        @Override
        public int at(int x, int y, int z) {
            long key = ChunkReport.key(x >> 4, z >> 4);
            if (key != last) {
                last = key;
                map = maps.apply(key);
            }
            if (map == null || y < map.minY || y >= map.minY + map.height) return 3;
            return map.open(x & 15, y - map.minY, z & 15) ? 1 : 0;
        }

        /** A cell beside an edge: how far along, how far towards its wall, how far up. */
        private int at(Edge e, int along, int out, int up) {
            int across = e.plane() + e.side() * out;
            return e.alongX() ? at(along, e.y() + up, across) : at(across, e.y() + up, along);
        }

        boolean open(Edge e, int along, int out, int up) {
            return at(e, along, out, up) == 1;
        }

        boolean solid(Edge e, int along, int out, int up) {
            return at(e, along, out, up) == 0;
        }

        /** How many cells of an edge have ceiling two deep and wall two high, or 0 when it isn't one after all. */
        int flat(Edge e) {
            for (int end : new int[] {e.from() - 1, e.to() + 1}) if (!solid(e, end, 0, 0) || !solid(e, end, -1, 0)) return 0;
            int n = 0;
            for (int at = e.from(); at <= e.to(); at++) {
                if (!open(e, at, 0, 0) || !solid(e, at, 0, 1) || !solid(e, at, 1, 0)) return 0;
                if (open(e, at, 0, -1) && solid(e, at, 1, -1) && open(e, at, -1, 0) && solid(e, at, -1, 1)) n++;
            }
            return n;
        }

        /** How many of the chunks around a place are known. */
        int around(int x, int z) {
            int n = 0;
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) if (maps.apply(ChunkReport.key((x >> 4) + dx, (z >> 4) + dz)) != null) n++;
            return n;
        }

        /** Whether every chunk of a box and beside it is known. */
        boolean surrounded(int[] box) {
            for (int x = (box[0] >> 4) - 1; x <= (box[3] >> 4) + 1; x++) for (int z = (box[2] >> 4) - 1; z <= (box[5] >> 4) + 1; z++) if (maps.apply(ChunkReport.key(x, z)) == null) return false;
            return true;
        }
    }
}
