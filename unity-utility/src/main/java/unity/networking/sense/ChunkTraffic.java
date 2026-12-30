package unity.networking.sense;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import unity.world.analysis.ChunkReport;

/** What each chunk of this dimension has been sent this session. Client thread only. */
public final class ChunkTraffic {
    /** A time a chunk was here: {@code to} is 0 while it still is. */
    public record Span(long from, long to) {}

    /** Who was near enough to have changed a block. */
    public enum Who { YOU, SEEN, NOBODY }

    /** Blocks changing close together in time. Doesn't count what happens by itself. */
    public static final class Burst {
        /** Changes further apart than this belong to different bursts. */
        static final long GAP = 10_000;
        private static final int KINDS = 12;

        public final long from;
        public final Who who;
        /** The player's name, for {@link Who#SEEN}. */
        public final String name;
        public long to;
        public int changes;
        /** The nearest that player came to one of the blocks, in metres. */
        public double distance;
        private final Map<String, Integer> blocks = new LinkedHashMap<>();

        private Burst(long time, Who who, String name) {
            this.who = who;
            this.name = name;
            from = to = time;
            distance = Double.MAX_VALUE;
        }

        /** The blocks it was mostly about: "stone, chest". */
        public String blocks() {
            return blocks.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder())).limit(3).map(e -> e.getKey().substring(e.getKey().indexOf(':') + 1).replace('_', ' ')).collect(Collectors.joining(", "));
        }
    }

    public static final class Entry {
        public final int x, z;
        public final int[] counts = new int[PacketKind.ALL.length];
        /** When it was here, oldest first. */
        public final List<Span> spans = new ArrayList<>();
        /** Oldest first. */
        public final List<Burst> bursts = new ArrayList<>();
        /** Blocks that changed by themselves: plants, water, falling sand. */
        public int natural;
        public long first, last;

        private Entry(int x, int z) {
            this.x = x;
            this.z = z;
        }

        public int count(PacketKind kind) {
            return counts[kind.ordinal()];
        }

        public int count(PacketKind.Group group) {
            int sum = 0;
            for (PacketKind k : PacketKind.ALL) if (k.group == group) sum += count(k);
            return sum;
        }

        public boolean here() {
            return !spans.isEmpty() && spans.getLast().to == 0;
        }
    }

    private static final int CHUNKS = 8000, SPANS = 24, BURSTS = 40;

    private final Map<Long, Entry> entries = new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, Entry> eldest) {
            return size() > CHUNKS;
        }
    };
    private int busiest = 1;

    void count(PacketKind kind, int x, int z, long time) {
        Entry e = entry(x, z);
        if (e.first == 0) e.first = time;
        e.last = Math.max(e.last, time);
        int n = ++e.counts[kind.ordinal()];
        if (kind != PacketKind.CHUNK && kind != PacketKind.UNLOAD && n > busiest) busiest = n;
    }

    /** A block that changed, and not by itself. */
    void changed(int x, int z, long time, String block, Who who, String name, double distance) {
        Entry e = entry(x, z);
        Burst b = null;
        for (int i = e.bursts.size() - 1; i >= 0 && time - e.bursts.get(i).to <= Burst.GAP; i--) {
            Burst at = e.bursts.get(i);
            if (at.who != who || !java.util.Objects.equals(at.name, name)) continue;
            b = at;
            break;
        }
        if (b == null) {
            e.bursts.add(b = new Burst(time, who, name));
            if (e.bursts.size() > BURSTS) e.bursts.removeFirst();
        }
        b.to = time;
        b.changes++;
        b.distance = Math.min(b.distance, distance);
        if (b.blocks.size() < Burst.KINDS || b.blocks.containsKey(block)) b.blocks.merge(block, 1, Integer::sum);
    }

    void natural(int x, int z) {
        entry(x, z).natural++;
    }

    void loaded(int x, int z, long time) {
        Entry e = entry(x, z);
        if (e.here()) return;
        e.spans.add(new Span(time, 0));
        if (e.spans.size() > SPANS) e.spans.removeFirst();
    }

    void unloaded(int x, int z, long time) {
        Entry e = entry(x, z);
        if (e.here()) e.spans.add(new Span(e.spans.removeLast().from, time));
    }

    private Entry entry(int x, int z) {
        return entries.computeIfAbsent(ChunkReport.key(x, z), k -> new Entry(x, z));
    }

    /** Or null when nothing about it came in. */
    public Entry get(int x, int z) {
        return entries.get(ChunkReport.key(x, z));
    }

    /** The most packets of one kind any chunk had, not counting the chunks themselves. */
    public int busiest() {
        return busiest;
    }

    /** Those with the most packets, busiest first. */
    public List<Entry> top(PacketKind.Group group, int most) {
        return entries.values().stream().filter(e -> e.count(group) > 0).sorted(Comparator.comparingInt((Entry e) -> -e.count(group))).limit(most).toList();
    }

    public int size() {
        return entries.size();
    }

    void clear() {
        entries.clear();
        busiest = 1;
    }
}
