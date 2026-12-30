package unity.world.analysis;

import java.util.Comparator;
import java.util.List;
import unity.world.analysis.Evidence.Kind;

/**
 * Turns evidence into a score and a named verdict with its reasoning. Separate pieces of evidence
 * combine like independent hints: each closes part of the remaining doubt, so many weak hints add up
 * slowly and never reach certainty.
 */
final class Classifier {
    static final int UNUSUAL = 15, REVIEW = 35, MODIFIED = 55;
    /** Block changes while watching that count as a lot going on. */
    static final int BUSY = 40;

    record Verdict(int score, Classification classification, String explanation) {}

    private Classifier() {}

    static Verdict classify(List<Evidence> evidence, boolean obfuscated, int activity) {
        double doubt = 1, terrain = 0;
        for (Evidence e : evidence) {
            // Odd terrain is worth pointing out, but on its own it isn't a sign of anybody.
            if (e.kind() == Kind.TERRAIN) terrain = Math.max(terrain, e.strength());
            else doubt *= 1 - e.strength();
        }
        int score = (int) Math.round(100 * (1 - doubt));
        int shown = Math.max(score, (int) Math.round(100 * Math.min(0.34, terrain)));
        String because = because(evidence);
        Evidence structure = evidence.stream().filter(e -> e.kind() == Kind.STRUCTURE).findFirst().orElse(null);
        if (activity >= BUSY) {
            return new Verdict(Math.max(shown, 60), Classification.HIGH_ACTIVITY, "The server sent " + activity + " block changes here while you were near. Farms, water and growing plants can do this as well as players." + because);
        }
        if (score >= MODIFIED) {
            if (structure != null) return new Verdict(shown, Classification.NEEDS_REVIEW, "There are strong signs of building or digging, but " + structure.title().toLowerCase(java.util.Locale.ROOT) + " is here too and could account for some of them." + because);
            return new Verdict(shown, Classification.POSSIBLY_MODIFIED, "Several signs point to someone having changed this chunk." + because);
        }
        if (score >= REVIEW) return new Verdict(shown, Classification.NEEDS_REVIEW, "There are signs of changes, but not enough to be sure. Worth a look." + because);
        if (shown >= UNUSUAL) {
            return new Verdict(shown, Classification.UNUSUAL, score >= UNUSUAL ? "Something here stands out, though world generation can do this by itself." + because
                : "The terrain is out of the ordinary, but nothing suggests a player had a hand in it." + because);
        }
        return new Verdict(shown, Classification.NORMAL, obfuscated ? "Nothing stands out. This server hides ores, so underground findings are limited." : structure != null
            ? structure.title() + " explains the built blocks here. Nothing else stands out." : "Looks like untouched world generation.");
    }

    private static String because(List<Evidence> evidence) {
        List<Evidence> top = evidence.stream().filter(e -> e.strength() > 0).sorted(Comparator.comparingDouble(e -> -e.strength())).limit(2).toList();
        StringBuilder out = new StringBuilder();
        for (Evidence e : top) out.append(' ').append(e.detail());
        return out.toString();
    }
}
