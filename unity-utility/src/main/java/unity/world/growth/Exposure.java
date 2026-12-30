package unity.world.growth;

import java.util.Collection;

/**
 * How long a chunk has been kept loaded, going by what grew in it. A chunk only grows while a player (or
 * something else that keeps chunks loaded) is within the server's simulation distance, so this is time
 * somebody spent nearby, added up over the chunk's whole life. It doesn't say who, or when.
 *
 * @param atLeast  seconds it was loaded for, at the very least; 0 when nothing grew
 * @param atMost   seconds it was loaded for at most, or infinity when that can't be told
 * @param plants   how many plants and crystal faces this rests on
 * @param by       the kind that says the most, or null
 * @param own      seconds of it that may be yours, from earlier visits; already taken off {@code atLeast}. -1 when you were here before and it isn't known for how long
 * @param faces    open sides of budding amethyst, and how many of them carry a full cluster
 * @param geode    the middle of the geode as {x, y, z}, or null
 * @param since    what grew since your last visit, or null on a first visit
 * @param tended   plants somebody has planted or cut
 * @param each     the same as {@code atLeast} for every {@link Plant} on its own, or null when nothing grew
 */
public record Exposure(double atLeast, double atMost, int plants, Plant by, double own, int faces, int clusters, int[] geode, Since since, Growth.Tended tended, double[] each) {
    /**
     * @param time    when you were last here, in milliseconds
     * @param atLeast seconds it was loaded for while you were away, at the very least
     * @param steps   how many stages everything grew by altogether
     */
    public record Since(long time, double atLeast, int steps) {}

    public static final Exposure UNKNOWN = new Exposure(0, Double.POSITIVE_INFINITY, 0, null, 0, 0, 0, null, null, Growth.Tended.NONE, null);

    /** Seconds it was loaded for at the very least, going by some kinds of plants only. */
    public double atLeast(Collection<Plant> kinds) {
        double most = 0;
        if (each != null) for (Plant p : kinds) most = Math.max(most, each[p.ordinal()]);
        return most;
    }

    /** The kind out of these that says the most, or null when none says anything. */
    public Plant by(Collection<Plant> kinds) {
        Plant best = null;
        if (each != null) for (Plant p : kinds) if (each[p.ordinal()] > 0 && (best == null || each[p.ordinal()] > each[best.ordinal()])) best = p;
        return best;
    }

    /** With some seconds taken off everything: the time you spent here yourself. */
    public static double[] less(double[] each, double own) {
        if (each == null) return null;
        double[] out = each.clone();
        for (int i = 0; i < out.length; i++) out[i] = Math.max(0, out[i] - own);
        return out;
    }

    /** "54 min", "3 h 20 min", "12 days". */
    public static String words(double seconds) {
        long minutes = Math.round(seconds / 60);
        if (minutes < 1) return "under a minute";
        if (minutes < 120) return minutes + " min";
        if (minutes < 60 * 48) return minutes / 60 + " h" + (minutes % 60 >= 5 && minutes < 600 ? " " + minutes % 60 / 5 * 5 + " min" : "");
        return minutes / 1440 + " days";
    }

    /** Whether this can tell anything at all. */
    public boolean known() {
        return plants > 0;
    }

    /** A geode that's had hours to grow: untouched ones have a full crystal on a tenth of their sides at most. */
    public boolean grownGeode() {
        return faces >= 6 && clusters >= faces * 0.6;
    }
}
