package unity.world.sound;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;

/**
 * Puts sounds together: the same one at the same place is counted, one that comes at even intervals is a machine, and
 * steps or broken blocks that follow each other are somebody on their way. Knows nothing about Minecraft.
 */
public final class SoundTrace {
    /** Who made it. SOMEBODY: a player must have, and none is in view beside it. */
    public enum By { SOMEBODY, PLAYER, MOB, YOU, NOBODY }

    /**
     * @param name  what happened, in words
     * @param who   the player or mob, or null
     * @param far   only the direction is real: the server sends these to everybody, from as far as they can hear
     */
    public record Heard(long time, String id, SoundKind kind, String name, By by, String who, double x, double y, double z, boolean far) {}

    private static final int MOST = 400, MOST_WAYS = 40, POINTS = 96, REMEMBERED = 10;
    /** How near two of a kind are one place, and how far apart one step or block can be from the next. */
    private static final double SAME = 1.6, STRIDE = 4.5, REACH = 5;
    private static final long STEP_GAP = 2500, DIG_GAP = 12_000;

    /** One kind of sound at one place. */
    public static final class Place {
        public final long first;
        public Heard last;
        public int count;
        private final Deque<Long> times = new ArrayDeque<>();
        private final double x, y, z;
        /** Whether it wasn't always at the very same spot. */
        private boolean moved;

        private Place(Heard h) {
            first = h.time;
            x = h.x;
            y = h.y;
            z = h.z;
            add(h);
        }

        private void add(Heard h) {
            moved |= square(h.x - x) + square(h.y - y) + square(h.z - z) > 0.7 * 0.7;
            last = h;
            count++;
            times.add(h.time);
            if (times.size() > REMEMBERED) times.remove();
        }

        /** Milliseconds from one time to the next if they're as even as clockwork, otherwise 0. */
        public long every() {
            if (moved || times.size() < 6) return 0;
            List<Long> gaps = new ArrayList<>();
            Long before = null;
            for (long t : times) {
                if (before != null) gaps.add(t - before);
                before = t;
            }
            List<Long> sorted = gaps.stream().sorted().toList();
            long middle = sorted.get(sorted.size() / 2), slack = Math.max(120, middle / 12);
            return middle >= 300 && gaps.stream().allMatch(g -> Math.abs(g - middle) <= slack) ? middle : 0;
        }

        /**
         * A machine, however it sounds: a door on a clock isn't somebody walking through it. Whoever walks or digs does
         * that evenly too, so their sounds never count.
         */
        public boolean machine() {
            return (last.kind == SoundKind.MACHINE || last.kind == SoundKind.USE || last.kind == SoundKind.WORLD) && every() > 0;
        }
    }

    public record Point(long time, double x, double y, double z) {}

    /** Steps, or broken blocks, that follow each other. */
    public static final class Way {
        public final boolean digging;
        public By by;
        public String who;
        public final List<Point> points = new ArrayList<>();

        private Way(boolean digging) {
            this.digging = digging;
        }

        public Point end() {
            return points.getLast();
        }

        /** In which of the eight directions it went over the last blocks, such as "north-west", or null if it goes nowhere. */
        public String heading() {
            Point end = end(), from = points.getFirst();
            for (Point p : points) if (Math.hypot(p.x - end.x, p.z - end.z) <= 14) {
                from = p;
                break;
            }
            double dx = end.x - from.x, dz = end.z - from.z;
            if (points.size() < 4 || Math.hypot(dx, dz) < 3) return points.size() >= 4 && Math.abs(end.y - from.y) >= 4 ? end.y < from.y ? "down" : "up" : null;
            return List.of("south", "south-west", "west", "north-west", "north", "north-east", "east", "south-east").get(Math.floorMod(Math.round(Math.toDegrees(Math.atan2(-dx, dz)) / 45), 8));
        }

        /** What they're doing, in words. */
        public String title() {
            String heading = heading();
            return (who == null ? "Somebody" : who) + (digging ? " digging" : " walking") + (heading == null ? "" : " " + heading);
        }
    }

    private final List<Place> places = new ArrayList<>();
    private final List<Way> ways = new ArrayList<>();
    /** The newest last. */
    private final Deque<Place> recent = new ArrayDeque<>();

    public void add(Heard h) {
        boolean step = h.kind == SoundKind.PLAYER && h.id.endsWith(".step"), dig = h.kind == SoundKind.BUILD && h.id.endsWith(".break");
        if (!h.far && (step || dig) && h.by != By.MOB) follow(h, dig);
        Place place = null;
        // Steps are one entry for everything one of them walks: where, the way says.
        for (Place p : places) if (p.last.name.equals(h.name) && p.last.by == h.by && java.util.Objects.equals(p.last.who, h.who) && near(p.last, h, step ? STRIDE : SAME)) place = p;
        if (place == null) {
            place = new Place(h);
            places.add(place);
            if (places.size() > MOST) recent.remove(places.removeFirst());
        } else place.add(h);
        recent.remove(place);
        recent.add(place);
    }

    private void follow(Heard h, boolean dig) {
        Way way = null;
        double best = dig ? REACH : STRIDE;
        for (Way w : ways) {
            double away = Math.sqrt(square(w.end().x - h.x) + square(w.end().y - h.y) + square(w.end().z - h.z));
            if (w.digging != dig || !java.util.Objects.equals(w.who, h.who) || h.time - w.end().time > (dig ? DIG_GAP : STEP_GAP) || away > best) continue;
            best = away;
            way = w;
        }
        if (way == null) {
            way = new Way(dig);
            ways.add(way);
            if (ways.size() > MOST_WAYS) ways.removeFirst();
        }
        way.by = h.by;
        way.who = h.who;
        way.points.add(new Point(h.time, h.x, h.y, h.z));
        if (way.points.size() > POINTS) way.points.removeFirst();
    }

    private static boolean near(Heard a, Heard b, double reach) {
        return square(a.x - b.x) + square(a.y - b.y) + square(a.z - b.z) <= reach * reach;
    }

    private static double square(double v) {
        return v * v;
    }

    /** Drops what was heard longer ago than this. */
    public void forget(long before) {
        for (Iterator<Place> it = places.iterator(); it.hasNext(); ) {
            Place p = it.next();
            if (p.last.time >= before) continue;
            it.remove();
            recent.remove(p);
        }
        for (Way w : ways) w.points.removeIf(p -> p.time < before);
        ways.removeIf(w -> w.points.isEmpty());
    }

    public List<Place> places() {
        return places;
    }

    public List<Way> ways() {
        return ways;
    }

    /** The latest first. */
    public List<Place> recent(int most) {
        List<Place> out = new ArrayList<>();
        for (Iterator<Place> it = recent.descendingIterator(); it.hasNext() && out.size() < most; ) out.add(it.next());
        return out;
    }

    public void clear() {
        places.clear();
        ways.clear();
        recent.clear();
    }
}
