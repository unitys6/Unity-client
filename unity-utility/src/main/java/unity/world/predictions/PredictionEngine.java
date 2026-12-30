package unity.world.predictions;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import unity.UnityClient;
import unity.core.EventManager;
import unity.events.Events;
import unity.players.PlayerIntel;
import unity.players.PlayerRecord;
import unity.players.Source;
import unity.players.Walk;
import unity.utils.Format;
import unity.world.WorldIntel;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.RegionAnalyzer;
import unity.world.analysis.Site;
import unity.world.growth.Exposure;
import unity.world.predictions.Prediction.Basis;
import unity.world.predictions.Prediction.Kind;
import unity.world.underground.Clue;
import unity.world.underground.UndergroundIntel;

/**
 * DeepScan's guesses. It only reasons about what the server has sent: players seen earlier, blocks somebody
 * placed or dug, plants that grew while a chunk was kept loaded, and clues from underground. What comes out
 * is never mixed with what was really seen, and guesses about players who left are checked when they come back.
 */
public final class PredictionEngine {
    public interface Tuning {
        boolean wants(Kind kind);

        /** Guesses less sure than this are left out, 0 to 1. */
        double lowest();

        /** The server's simulation distance in chunks, or 0 to go by what it says. */
        int reach();

        /** A new guess about where somebody stays. */
        void found(Prediction prediction);
    }

    /**
     * How a guess about somebody who left your view turned out.
     *
     * @param off     blocks between the guess and where they came back
     * @param seconds how long they were gone
     */
    public record Outcome(long time, String name, double off, double radius, double seconds) {
        public boolean right() {
            return off <= radius;
        }
    }

    /** After this long out of view, nothing can be said from how somebody was moving. */
    private static final long GONE_FOR = 10 * 60_000;
    private static final int OUTCOMES = 60;

    private final AtomicBoolean busy = new AtomicBoolean();
    private final Set<String> told = new HashSet<>();
    private final Map<UUID, Prediction> gone = new HashMap<>();
    private final Deque<Outcome> outcomes = new ArrayDeque<>();
    private PlayerIntel players;
    private WorldIntel world;
    private UndergroundIntel underground;
    private Tuning tuning;
    /** From chunks: worked out on a worker whenever the analysis has something new. */
    private volatile List<Prediction> places = List.of();
    private List<Prediction> often = List.of(), below = List.of(), all = List.of();
    private RegionAnalyzer.Result seen;
    private int clock;

    public void start(EventManager events, PlayerIntel players, WorldIntel world, UndergroundIntel underground) {
        this.players = players;
        this.world = world;
        this.underground = underground;
        events.on(Events.WorldChange.class, e -> {
            places = often = below = all = List.of();
            gone.clear();
            told.clear();
            seen = null;
        });
        events.on(Events.Tick.class, e -> tick());
    }

    public void tuning(Tuning tuning) {
        this.tuning = tuning;
    }

    /** Every guess about the dimension you're in, the surest first. */
    public List<Prediction> all() {
        return all;
    }

    /** How earlier guesses about players who left turned out, latest first. */
    public Collection<Outcome> outcomes() {
        return outcomes;
    }

    private void tick() {
        clock++;
        long now = System.currentTimeMillis();
        String here = UnityClient.get().session.dimension();
        gone(now, here);
        if (clock % 20 == 0) {
            often = tuning.wants(Kind.OFTEN) ? often(here) : List.of();
            below = tuning.wants(Kind.BELOW) ? below(now, here) : List.of();
            RegionAnalyzer.Result region = world.region();
            boolean wanted = tuning.wants(Kind.STAYS) || tuning.wants(Kind.BASE);
            if (!wanted) {
                places = List.of();
                seen = null;
            } else if (region != seen && clock % 60 == 0 && busy.compareAndSet(false, true)) {
                seen = region;
                int said = UnityClient.mc().level.getServerSimulationDistance(), reach = tuning.reach() > 0 ? tuning.reach() : said > 0 ? said : 10;
                List<ChunkReport> reports = List.copyOf(world.reports());
                boolean stays = tuning.wants(Kind.STAYS), bases = tuning.wants(Kind.BASE);
                UnityClient.get().workers.analysis(() -> {
                    try {
                        List<Prediction> found = places(reports, region.sites(), here, reach, stays, bases);
                        UnityClient.mc().execute(() -> {
                            if (seen == region) places = found;
                        });
                    } finally {
                        busy.set(false);
                    }
                });
            }
        }
        List<Prediction> next = new ArrayList<>(places);
        next.addAll(below);
        next.addAll(often);
        if (tuning.wants(Kind.GONE)) next.addAll(gone.values());
        next.removeIf(p -> p.confidence() < tuning.lowest() || !p.dimension().equals(here) || UnityClient.get().notBases.here(p.x(), p.z()));
        next.sort(Comparator.comparingDouble((Prediction p) -> -p.confidence()).thenComparing(Prediction::id));
        all = List.copyOf(next);
        for (Prediction p : all) if (p.kind() == Kind.STAYS && told.add(p.id())) tuning.found(p);
    }

    // ------------------------------------------------------------ players who left

    private void gone(long now, String here) {
        var connection = UnityClient.mc().getConnection();
        for (PlayerRecord r : players.all()) {
            PlayerRecord.Point last = r.last();
            Prediction before = gone.get(r.uuid);
            if (r.direct()) {
                if (before == null) continue;
                gone.remove(r.uuid);
                double seconds = (last.time() - before.time()) / 1000.0;
                if (seconds < 3 || !last.dimension().equals(before.dimension())) continue;
                outcomes.addFirst(new Outcome(now, r.name, Math.hypot(last.x() - before.x(), last.z() - before.z()), before.radius(), seconds));
                if (outcomes.size() > OUTCOMES) outcomes.removeLast();
                continue;
            }
            // Somebody who isn't on the server any more isn't on their way anywhere.
            boolean online = connection != null && connection.getPlayerInfo(r.uuid) != null;
            if (last == null || now - last.time() > GONE_FOR || !online || !last.dimension().equals(here)) {
                gone.remove(r.uuid);
                continue;
            }
            gone.put(r.uuid, left(r, last, now));
        }
    }

    private static Prediction left(PlayerRecord r, PlayerRecord.Point last, long now) {
        double seconds = (now - last.time()) / 1000.0, pace = r.pace();
        Walk walk = r.walk(now);
        double x = last.x() + r.headingX() * walk.ahead(), z = last.z() + r.headingZ() * walk.ahead();
        // The circle holds four out of five by design; the rest covers portals, teleports and deaths.
        double confidence = 0.8 * Math.exp(-seconds / 420);
        String going = pace < 0.5 ? "standing still" : "going " + r.heading() + " at " + Format.number(pace, 1) + " m/s";
        List<Basis> basis = List.of(new Basis("Last seen", "At " + Format.coords(last.x(), last.y(), last.z()) + ", " + going + ".", 0.8),
            new Basis("Still online", "They're in the server's player list.", 0.2));
        return new Prediction(Kind.GONE, "gone/" + r.uuid, r.name, r.name + " left your view", null, "Was " + going + " when last seen. The circle grows the longer nobody sees them.", confidence, basis, last.time(), last.dimension(), x, Double.NaN, z, walk.radius());
    }

    // ------------------------------------------------------------ players who keep coming back

    private List<Prediction> often(String here) {
        List<Prediction> out = new ArrayList<>();
        for (PlayerRecord r : players.all()) {
            for (Haunts.Haunt h : Haunts.of(r.trail())) {
                if (!h.dimension().equals(here)) continue;
                double visits = 1 - Math.pow(0.72, h.visits() - 1), minutes = h.millis() / 60_000.0, stayed = 1 - Math.exp(-minutes / 25);
                List<Basis> basis = List.of(new Basis("Seen here", h.visits() == 1 ? "On one long visit." : "On " + h.visits() + " separate visits.", visits), new Basis("Time spent", "About " + Exposure.words(minutes * 60) + " in your view.", stayed));
                out.add(new Prediction(Kind.OFTEN, "often/" + r.uuid + "/" + ((int) h.x() >> 6) + "/" + ((int) h.z() >> 6), r.name, r.name + " is often here", h.visits() > 1 ? h.visits() + " visits" : null, "You've seen them around this spot again and again. It may be where they live or work.",
                    Math.min(0.9, Prediction.both(visits, stayed) * 0.9), basis, h.last(), h.dimension(), h.x(), h.y(), h.z(), h.radius()));
            }
        }
        return out;
    }

    // ------------------------------------------------------------ somebody below

    private List<Prediction> below(long now, String here) {
        List<Clue> left = new ArrayList<>();
        for (Clue c : underground.clues()) if (c.kind().live && c.dimension().equals(here) && c.strength(now) > 0.12) left.add(c);
        left.sort(Comparator.comparingDouble(c -> -c.strength(now)));
        List<Prediction> out = new ArrayList<>();
        while (!left.isEmpty() && out.size() < 8) {
            Clue first = left.getFirst();
            List<Clue> group = left.stream().filter(c -> Math.abs(c.x() - first.x()) < 40 && Math.abs(c.z() - first.z()) < 40 && Math.abs(c.y() - first.y()) < 40).toList();
            left.removeAll(group);
            double sum = 0, x = 0, y = 0, z = 0, doubt = 1, share = 1;
            long newest = 0;
            List<Basis> basis = new ArrayList<>();
            for (Clue c : group) {
                double s = c.strength(now);
                sum += s;
                x += (c.x() + 0.5) * s;
                y += c.y() * s;
                z += (c.z() + 0.5) * s;
                newest = Math.max(newest, c.time());
                doubt *= 1 - Math.min(0.98, s * share);
                share *= 0.7;
                if (basis.size() < 5) basis.add(new Basis(c.kind().label, c.detail() + " " + Format.ago(c.time()) + ".", s));
            }
            x /= sum;
            y /= sum;
            z /= sum;
            double spread = 0;
            for (Clue c : group) spread = Math.max(spread, Math.hypot(c.x() + 0.5 - x, c.z() + 0.5 - z));
            double radius = Math.min(160, 5 + spread + (now - newest) / 1000.0 * 0.8);
            out.add(new Prediction(Kind.BELOW, "below/" + (first.x() >> 5) + "/" + (first.z() >> 5), null, "Somebody below", basis.getFirst().source().toLowerCase(java.util.Locale.ROOT), "The server let through " + (group.size() == 1 ? "something" : group.size() + " things") + " that players cause underground here. Nobody was seen.",
                Math.min(0.9, 1 - doubt), basis, newest, here, x, y, z, radius));
        }
        return out;
    }

    // ------------------------------------------------------------ from chunks, on a worker

    static List<Prediction> places(List<ChunkReport> reports, List<Site> sites, String here, int reach, boolean wantStays, boolean wantBases) {
        List<Prediction> stays = new ArrayList<>(), out = new ArrayList<>();
        List<Stays.Clock> clocks = new ArrayList<>();
        Map<Long, ChunkReport> known = new HashMap<>();
        for (ChunkReport r : reports) {
            if (!r.exposure.known()) continue;
            clocks.add(new Stays.Clock(r.x, r.z, r.exposure.atLeast(), r.exposure.atMost(), r.exposure.own() < 0));
            known.put(r.key(), r);
        }
        for (Stays.Stay s : Stays.find(clocks, reach)) stays.add(stay(s, known, here, reach));
        if (wantBases) {
            for (Site s : sites) {
                if (s.kind() != Site.Kind.BASE) continue;
                double confidence = s.score() / 100.0 * 0.95;
                List<Basis> basis = new ArrayList<>();
                for (String tag : s.tags()) basis.add(new Basis("Sus Chunk", Character.toUpperCase(tag.charAt(0)) + tag.substring(1) + ".", confidence / Math.max(1, s.tags().size())));
                String summary = "Blocks that people only put where they live or store things.";
                // Somebody staying right where such blocks are: each makes the other more likely.
                Prediction match = stays.stream().filter(p -> Math.hypot(p.x() - s.x(), p.z() - s.z()) < p.radius() + 48).findFirst().orElse(null);
                if (match != null) {
                    confidence = Prediction.both(confidence, match.confidence() * 0.8);
                    basis.addAll(match.basis());
                    summary += " " + match.summary();
                    stays.remove(match);
                }
                out.add(new Prediction(Kind.BASE, "base/" + s.id(), null, "Likely base", s.tags().isEmpty() ? null : s.tags().getFirst(), summary, Math.min(0.97, confidence), List.copyOf(basis), s.time(), here, s.x() + 0.5, s.y(), s.z() + 0.5, 6 + 8 * Math.sqrt(s.chunks())));
            }
        }
        if (wantStays) out.addAll(stays);
        return out;
    }

    private static Prediction stay(Stays.Stay s, Map<Long, ChunkReport> known, String here, int reach) {
        int cx = (int) Math.floor(s.x() / 16), cz = (int) Math.floor(s.z() / 16);
        long time = 0;
        int plants = 0;
        double since = 0;
        Map<String, Integer> kinds = new HashMap<>();
        for (ChunkReport r : known.values()) {
            if (Math.abs(r.x - cx) > reach || Math.abs(r.z - cz) > reach || r.exposure.atLeast() < 60) continue;
            time = Math.max(time, r.time);
            plants += r.exposure.plants();
            kinds.merge(r.exposure.by().label, r.exposure.plants(), Integer::sum);
            if (r.exposure.since() != null) since = Math.max(since, r.exposure.since().atLeast());
        }
        String by = kinds.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("plants"), length = Exposure.words(s.seconds());
        List<Basis> basis = new ArrayList<>();
        basis.add(new Basis("Growth", plants + " plants and crystals in " + s.chunks() + (s.chunks() == 1 ? " chunk" : " chunks") + ", most of all " + by + ".", s.confidence()));
        basis.add(new Basis("Simulation distance", "Everything within " + reach + " chunks of a player grows, so they were in reach of all of them.", s.confidence() / 2));
        if (s.against() > 0) basis.add(new Basis("Against it", s.against() + (s.against() == 1 ? " chunk" : " chunks") + " in reach hardly grew.", 0));
        if (since >= 300) basis.add(new Basis("Since your last visit", "At least " + Exposure.words(since) + " of it was while you were away.", 0.5));
        if (s.own()) basis.add(new Basis("Your own time", "You've been here before, so some of it may be yours.", 0));
        return new Prediction(Kind.STAYS, "stays/" + (cx >> 2) + "/" + (cz >> 2), null, "Somebody stayed here", "at least " + length, "Chunks around here were kept loaded for at least " + length + ".", s.confidence(), List.copyOf(basis), time, here, s.x(), Double.NaN, s.z(), s.radius());
    }

    /** The player a guess is about, if they're known. */
    public PlayerRecord about(Prediction p) {
        return p.subject() == null ? null : players.find(p.subject());
    }

    /** Whether the player behind a guess is already marked as inferred, right after leaving. */
    public boolean marked(Prediction p) {
        PlayerRecord r = p.kind() == Kind.GONE ? about(p) : null;
        return r != null && players.source(r) != Source.HISTORICAL;
    }
}
