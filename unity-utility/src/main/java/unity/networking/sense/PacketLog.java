package unity.networking.sense;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The latest packets. Kept in arrays rather than as objects, as a busy server sends thousands a minute, and
 * without the packets themselves. Written from the network thread and read from the client's, hence the locks.
 */
public final class PacketLog {
    /** Stands for "not known" in every number of an event. */
    public static final int NONE = Integer.MIN_VALUE;

    /**
     * One packet.
     *
     * @param id      counts up by one from packet to packet
     * @param time    when it arrived or was sent, in milliseconds
     * @param type    Minecraft's name for the packet
     * @param what    a block, an entity or the like, or null
     * @param x       its chunk
     * @param size    bytes, before compression
     * @param waited  microseconds between arriving and being dealt with
     * @param handled microseconds the game spent on it
     * @param ping    milliseconds to the server at that time
     * @param trip    milliseconds since the request it answers
     */
    public record Event(long id, long time, PacketKind kind, boolean incoming, String type, String what, int count, int x, int z, int entity, int size, int waited, int handled, int ping, int trip) {
        public boolean located() {
            return x != NONE;
        }
    }

    /** What to look for. Everything set has to fit. */
    public static final class Filter {
        public final EnumSet<PacketKind> kinds = EnumSet.allOf(PacketKind.class);
        public boolean incoming = true, outgoing = true;
        public int x = NONE, z = NONE, entity = NONE;
        /** Only what isn't newer than this, or 0. */
        public long until;
        private String text = "";
        private String[] words = {};
        /** Names compared with the words before, as there are few of them and many packets. */
        private final Map<String, Boolean> seen = new IdentityHashMap<>();

        /**
         * Words, numbers or both: "level chunk", "zombie", "12 -4" for a chunk, "#81" for an entity.
         */
        public void text(String wanted) {
            if (wanted.equals(text)) return;
            text = wanted;
            words = Arrays.stream(wanted.toLowerCase(Locale.ROOT).split("[\\s,]+")).filter(w -> !w.isEmpty()).toArray(String[]::new);
            seen.clear();
        }

        public String text() {
            return text;
        }

        public boolean everything() {
            return kinds.size() == PacketKind.ALL.length && incoming && outgoing && x == NONE && entity == NONE && until == 0 && words.length == 0;
        }

        private boolean fits(PacketLog log, int i) {
            if (!kinds.contains(PacketKind.ALL[log.kind[i]]) || !(log.incoming[i] ? incoming : outgoing) || until != 0 && log.time[i] > until) return false;
            if (x != NONE && (log.x[i] != x || log.z[i] != z) || entity != NONE && log.entity[i] != entity) return false;
            for (int w = 0; w < words.length; w++) {
                String word = words[w];
                Integer number = number(word);
                if (number == null) {
                    if (!named(log.type[i], word) && !named(log.what[i], word)) return false;
                } else if (word.startsWith("#")) {
                    if (log.entity[i] != number) return false;
                } else {
                    // Two numbers in a row are a chunk; one alone is either of its coordinates, or an entity.
                    Integer after = w + 1 < words.length ? number(words[w + 1]) : null;
                    if (after != null) {
                        if (log.x[i] != number || log.z[i] != after) return false;
                        w++;
                    } else if (log.x[i] != number && log.z[i] != number && log.entity[i] != number) return false;
                }
            }
            return true;
        }

        private boolean named(String name, String word) {
            if (name == null) return false;
            if (words.length != 1) return name.contains(word) || name.toLowerCase(Locale.ROOT).replace('_', ' ').contains(word);
            Boolean known = seen.get(name);
            if (known == null) {
                if (seen.size() > 4000) seen.clear();
                seen.put(name, known = name.toLowerCase(Locale.ROOT).contains(word));
            }
            return known;
        }

        private static Integer number(String word) {
            String digits = word.startsWith("#") ? word.substring(1) : word;
            if (digits.isEmpty() || digits.length() > 10 || !digits.matches("-?\\d+")) return null;
            long n = Long.parseLong(digits);
            return n < Integer.MIN_VALUE + 1 || n > Integer.MAX_VALUE ? null : Integer.valueOf((int) n);
        }
    }

    private int capacity;
    private long next, first;
    private long[] time;
    private byte[] kind;
    private boolean[] incoming;
    private String[] type, what;
    private int[] count, x, z, entity, size, waited, handled, ping, trip;

    public PacketLog(int capacity) {
        allocate(capacity);
    }

    private void allocate(int room) {
        capacity = room;
        time = new long[room];
        kind = new byte[room];
        incoming = new boolean[room];
        type = new String[room];
        what = new String[room];
        count = new int[room];
        x = new int[room];
        z = new int[room];
        entity = new int[room];
        size = new int[room];
        waited = new int[room];
        handled = new int[room];
        ping = new int[room];
        trip = new int[room];
    }

    /** Changes how many events are kept. The newest stay. */
    public synchronized void resize(int room) {
        if (room == capacity) return;
        PacketLog old = new PacketLog(1);
        old.take(this);
        allocate(room);
        first = Math.max(old.first, old.next - room);
        for (long id = first; id < next; id++) {
            int from = (int) (id % old.capacity), to = (int) (id % room);
            time[to] = old.time[from];
            kind[to] = old.kind[from];
            incoming[to] = old.incoming[from];
            type[to] = old.type[from];
            what[to] = old.what[from];
            count[to] = old.count[from];
            x[to] = old.x[from];
            z[to] = old.z[from];
            entity[to] = old.entity[from];
            size[to] = old.size[from];
            waited[to] = old.waited[from];
            handled[to] = old.handled[from];
            ping[to] = old.ping[from];
            trip[to] = old.trip[from];
        }
    }

    private void take(PacketLog o) {
        capacity = o.capacity;
        next = o.next;
        first = o.first;
        time = o.time;
        kind = o.kind;
        incoming = o.incoming;
        type = o.type;
        what = o.what;
        count = o.count;
        x = o.x;
        z = o.z;
        entity = o.entity;
        size = o.size;
        waited = o.waited;
        handled = o.handled;
        ping = o.ping;
        trip = o.trip;
    }

    synchronized long add(long now, boolean in, String name, PacketReading r, int bytes, int milliseconds) {
        long id = next++;
        if (next - first > capacity) first = next - capacity;
        int i = (int) (id % capacity);
        time[i] = now;
        kind[i] = (byte) r.kind.ordinal();
        incoming[i] = in;
        type[i] = name;
        what[i] = r.what;
        count[i] = r.count;
        x[i] = r.x;
        z[i] = r.z;
        entity[i] = r.entity;
        size[i] = bytes;
        waited[i] = handled[i] = NONE;
        ping[i] = milliseconds;
        trip[i] = r.trip < 0 ? NONE : r.trip;
        return id;
    }

    private int slot(long id) {
        return id < first || id >= next ? -1 : (int) (id % capacity);
    }

    synchronized void handled(long id, int wait, int took) {
        int i = slot(id);
        if (i < 0) return;
        waited[i] = wait;
        handled[i] = took;
    }

    synchronized void sized(long id, int bytes) {
        int i = slot(id);
        if (i >= 0) size[i] = bytes;
    }

    synchronized void answered(long id, int milliseconds) {
        int i = slot(id);
        if (i >= 0) trip[i] = milliseconds;
    }

    /** Adds what's only known in the world: where an entity is and what it's called. */
    synchronized void placed(long id, int cx, int cz, String name) {
        int i = slot(id);
        if (i < 0) return;
        if (x[i] == NONE) {
            x[i] = cx;
            z[i] = cz;
        }
        if (what[i] == null) what[i] = name;
    }

    public synchronized Event get(long id) {
        int i = slot(id);
        return i < 0 ? null : new Event(id, time[i], PacketKind.ALL[kind[i]], incoming[i], type[i], what[i], count[i], x[i], z[i], entity[i], size[i], waited[i], handled[i], ping[i], trip[i]);
    }

    /** The oldest event still here. */
    public synchronized long first() {
        return first;
    }

    /** One past the newest event. */
    public synchronized long end() {
        return next;
    }

    /** When the oldest event still here happened, or 0. */
    public synchronized long since() {
        return first == next ? 0 : time[(int) (first % capacity)];
    }

    public synchronized void clear() {
        first = next;
        Arrays.fill(type, null);
        Arrays.fill(what, null);
    }

    /** The newest events that fit, latest first, at most so many. */
    public synchronized long[] find(Filter filter, int most) {
        long[] out = new long[(int) Math.min(most, next - first)];
        int n = 0;
        for (long id = next - 1; id >= first && n < out.length; id--) if (filter.fits(this, (int) (id % capacity))) out[n++] = id;
        return n == out.length ? out : Arrays.copyOf(out, n);
    }

    /** How many events that fit fall into each of {@code bins} equal stretches between two times. */
    public synchronized int[] spread(Filter filter, long from, long to, int bins) {
        int[] out = new int[bins];
        double per = bins / (double) Math.max(1, to - from);
        for (long id = first; id < next; id++) {
            int i = (int) (id % capacity);
            if (time[i] < from || time[i] > to || !filter.fits(this, i)) continue;
            out[Math.min(bins - 1, (int) ((time[i] - from) * per))]++;
        }
        return out;
    }

    /** Hands every event since a time that has a chunk to someone, oldest first. */
    public synchronized void since(long from, Visitor visitor) {
        for (long id = first; id < next; id++) {
            int i = (int) (id % capacity);
            if (time[i] >= from) visitor.see(PacketKind.ALL[kind[i]], incoming[i], type[i], time[i], x[i], z[i], entity[i], Math.max(0, size[i]));
        }
    }

    public interface Visitor {
        void see(PacketKind kind, boolean incoming, String type, long time, int x, int z, int entity, int size);
    }
}
