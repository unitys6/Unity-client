package unity.world.underground;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import unity.players.Source;
import unity.utils.Format;
import unity.world.analysis.Evidence;

/**
 * Weighs what's known about a part of the world. The rules, in order:
 *
 * <ol>
 * <li>A player the server is sending now is a confirmed observation, and nothing else is.
 * <li>A fresh position from your own server's feed counts as live, less so as it ages.
 * <li>Clues are combined as independent hints: 1 - (1 - a)(1 - b)... Repeats of one kind count half as
 *     much each time, events fade with age, and without a sighting the result never exceeds 90%.
 * <li>An earlier sighting is history. How much it says about now halves every ten minutes.
 * <li>Otherwise there's not enough information, which is said together with what's missing.
 * </ol>
 */
public final class Inference {
    static final double LIMIT = 0.9, POSSIBLE = 0.12;
    private static final double SIGHTING_HALF_LIFE = 10 * 60_000.0;

    /** A player's position in the area, from {@link Source}, at {@code time}. */
    public record Seen(String name, Source source, double x, double y, double z, long time) {}

    /** How much of the area can be judged: sections with real blocks out of all, and the ones sent blank or not at all. */
    public record Coverage(int known, int blank, int remembered, int missing, int pending) {
        public int total() {
            return known + blank + remembered + missing + pending;
        }
    }

    private Inference() {}

    public static Verdict judge(long now, List<Seen> players, List<Clue> clues, List<Evidence> terrain, Coverage coverage) {
        List<Verdict.Reason> reasons = new ArrayList<>();
        Seen direct = null, fed = null, past = null;
        double hints = 1;
        for (Seen s : players) {
            switch (s.source) {
                case DIRECT -> {
                    direct = s;
                    reasons.add(new Verdict.Reason(s.name + " is in view", "At " + at(s) + ", sent by the server right now.", 0, 1, Verdict.Level.CONFIRMED.color));
                }
                case DIAGNOSTIC -> {
                    if (fed == null || s.time > fed.time) fed = s;
                    reasons.add(new Verdict.Reason(s.name + " in your server's feed", "At " + at(s) + ", reported by the feed.", s.time, (float) fresh(now, s), Verdict.Level.AUTHORIZED.color));
                }
                case INFERRED -> {
                    double k = 0.5 * Math.pow(0.5, (now - s.time) / 10_000.0);
                    hints *= 1 - k;
                    reasons.add(new Verdict.Reason(s.name + " may have come this way", "An estimate from how they were moving when they left view.", s.time, (float) k, Verdict.Level.POSSIBLE.color));
                }
                case HISTORICAL -> {
                    if (past == null || s.time > past.time) past = s;
                }
            }
        }
        if (past != null) reasons.add(new Verdict.Reason(past.name + " was seen here", "At " + at(past) + ". Not in view any more.", past.time, (float) stillThere(now, past), Verdict.Level.HISTORICAL.color));

        Map<Clue.Kind, List<Clue>> kinds = new EnumMap<>(Clue.Kind.class);
        for (Clue c : clues) kinds.computeIfAbsent(c.kind(), k -> new ArrayList<>()).add(c);
        long newest = 0;
        for (List<Clue> same : kinds.values()) {
            same.sort(Comparator.comparingDouble(c -> -c.strength(now)));
            double share = 1;
            for (int i = 0; i < same.size(); i++) {
                Clue c = same.get(i);
                double k = c.strength(now) * share;
                hints *= 1 - Math.min(0.99, k);
                share /= 2;
                if (c.kind().live && k > 0.05) newest = Math.max(newest, c.time());
                if (i < 3 && k > 0.01) {
                    String more = i == 2 && same.size() > 3 ? " There are " + (same.size() - 3) + " more like it." : "";
                    reasons.add(new Verdict.Reason(c.kind().label + (c.count() > 1 ? ", " + c.count() + " times" : ""), c.detail() + " At " + c.x() + ", " + c.y() + ", " + c.z() + "." + more,
                        c.kind().halfLife == 0 ? 0 : c.time(), (float) k, c.kind().color));
                }
            }
        }
        double share = 1;
        for (Evidence e : terrain.stream().sorted(Comparator.comparingDouble(e -> -e.weight() * e.confidence())).limit(6).toList()) {
            double k = Clue.Kind.TERRAIN.weight * e.weight() * e.confidence() * share;
            share /= 2;
            hints *= 1 - k;
            if (k > 0.01) reasons.add(new Verdict.Reason(e.title(), e.detail() + " It could be from any time.", 0, (float) k, Clue.Kind.TERRAIN.color));
        }
        reasons.sort(Comparator.comparingDouble(r -> -r.strength()));
        double possible = Math.min(LIMIT, 1 - hints);
        remarks(coverage, reasons);

        if (direct != null) return new Verdict(Verdict.Level.CONFIRMED, 1, direct.name + " is here, in your view.", reasons);
        if (fed != null) return new Verdict(Verdict.Level.AUTHORIZED, (float) fresh(now, fed), "Your server's feed puts " + fed.name + " here " + Format.ago(fed.time) + ".", reasons);
        boolean newer = past == null || newest > past.time;
        if (possible >= POSSIBLE && (newer || possible > stillThere(now, past) && possible > 0.3)) {
            String summary = newest > 0 ? "Something happened here " + Format.ago(newest) + " that players cause. Nobody was seen." : "What's here suggests that somebody has been here at some time. Nobody was seen.";
            return new Verdict(Verdict.Level.POSSIBLE, (float) possible, summary, reasons);
        }
        if (past != null) return new Verdict(Verdict.Level.HISTORICAL, (float) stillThere(now, past), past.name + " was here " + Format.ago(past.time) + ". Whether they still are isn't known.", reasons);
        String why = coverage.pending() > 0 ? "This has been received and is still being analysed."
            : coverage.known() == 0 && coverage.remembered() == 0 && coverage.blank() == 0 ? "None of this area has been received, so nothing can be said about it."
            : coverage.known() == 0 ? "No blocks from here can be relied on now: they come from an earlier visit or were left out."
            : coverage.known() < coverage.total() ? "Nothing was found in the part that was received, and the rest can't be judged." : "Everything here was received and nothing points to a player.";
        return new Verdict(Verdict.Level.INSUFFICIENT, 0, why, reasons);
    }

    private static void remarks(Coverage c, List<Verdict.Reason> reasons) {
        int gray = Verdict.Level.INSUFFICIENT.color;
        if (c.missing() > 0) reasons.add(new Verdict.Reason("Not received", sections(c.missing()) + " never sent. Players and blocks there can't be seen.", 0, 0, gray));
        if (c.remembered() > 0) reasons.add(new Verdict.Reason("From memory", sections(c.remembered()) + " not loaded now. What's shown is from the last visit.", 0, 0, gray));
        if (c.blank() > 0) reasons.add(new Verdict.Reason("Sent blank", sections(c.blank()) + " sent without real content, where there has to be ground.", 0, 0, gray));
    }

    private static String sections(int n) {
        return n == 1 ? "1 section was" : n + " sections were";
    }

    private static double fresh(long now, Seen s) {
        return Math.max(0.5, 0.98 - Math.max(0, now - s.time) / 30_000.0 * 0.4);
    }

    private static double stillThere(long now, Seen s) {
        // Out of view is out of view: even a moment later it's little more than even odds.
        return Math.max(0.01, 0.6 * Math.pow(0.5, Math.max(0, now - s.time) / SIGHTING_HALF_LIFE));
    }

    private static String at(Seen s) {
        return Format.coords(s.x, s.y, s.z);
    }
}
