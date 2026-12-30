package unity.utils.text;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Finds "Money: $1.2M" and the like in a line, however it's written, and puts another value there. */
public final class Stats {
    /** @param labels what the line may call it, in plain small letters */
    public record Stat(List<String> labels, String value) {}

    private Stats() {}

    /** Lines of the player's own, as in "Shards=250, Team=Midnight". */
    public static List<Stat> parse(String text) {
        List<Stat> out = new ArrayList<>();
        for (String part : text.split(",")) {
            int eq = part.indexOf('=');
            if (eq > 0 && !part.substring(0, eq).isBlank()) out.add(new Stat(List.of(Letters.plain(part.substring(0, eq).strip())), part.substring(eq + 1).strip()));
        }
        return out;
    }

    /**
     * Changes the line if one of the stats is in it.
     *
     * @return the stat whose label is there without a value, which some servers put in a column of its own, or null
     */
    public static Stat apply(StyledText line, List<Stat> stats) {
        int n = line.length();
        for (Stat stat : stats) for (String label : stat.labels) {
            int at = find(line, label);
            if (at < 0) continue;
            int from = at + label.codePointCount(0, label.length()), to = n;
            // Past the colon, arrows and spaces in between.
            while (from < to && !value(line.at(from))) from++;
            while (to > from && blank(line.at(to - 1))) to--;
            if (from < to) {
                line.replace(from, to, stat.value);
                return null;
            }
            // The other way round: "12 kills".
            int end = at;
            while (end > 0 && !value(line.at(end - 1))) end--;
            int start = end;
            while (start > 0 && value(line.at(start - 1)) && !blank(line.at(start - 1))) start--;
            if (start < end && number(line, start, end)) {
                line.replace(start, end, stat.value);
                return null;
            }
            return stat;
        }
        return null;
    }

    /** Puts words in place of others, wherever they stand. Says whether there were any. */
    public static boolean swap(StyledText line, List<Stat> words) {
        boolean any = false;
        for (Stat w : words) for (String was : w.labels) {
            int at = find(line, was);
            if (at < 0) continue;
            line.replace(at, at + was.codePointCount(0, was.length()), w.value);
            any = true;
        }
        return any;
    }

    /** Dots in place of what stands behind a colon. */
    public static void cover(StyledText line) {
        int from = 0, to = line.length();
        while (from < to && line.at(from) != ':' && line.at(from) != '»') from++;
        while (from < to && !value(line.at(from))) from++;
        while (to > from && blank(line.at(to - 1))) to--;
        if (from < to) line.replace(from, to, "•••");
    }

    private static int find(StyledText line, String label) {
        int[] l = label.codePoints().toArray();
        next:
        for (int i = 0; i + l.length <= line.length(); i++) {
            for (int k = 0; k < l.length; k++) if (Letters.plain(line.at(i + k)) != l[k]) continue next;
            // Whole words: "Killstreak" isn't "Kills".
            if (i > 0 && letter(line.at(i - 1)) || i + l.length < line.length() && letter(line.at(i + l.length))) continue;
            return i;
        }
        return -1;
    }

    private static boolean letter(int c) {
        int p = Letters.plain(c);
        return p >= 'a' && p <= 'z';
    }

    private static boolean blank(int c) {
        return Character.isWhitespace(c) || c == 0xA0;
    }

    /** Whether a value can begin with it: letters, digits, money and signs. */
    private static boolean value(int c) {
        return Character.isLetterOrDigit(c) || letter(c) || c == '$' || c == '€' || c == '£' || c == '-' || c == '#' || c == '[' || c == '.' || c == ',' || c == '%';
    }

    private static boolean number(StyledText line, int from, int to) {
        for (int i = from; i < to; i++) if (Character.isDigit(line.at(i))) return true;
        return false;
    }
}
