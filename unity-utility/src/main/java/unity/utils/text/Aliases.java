package unity.utils.text;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.util.FormattedCharSequence;

/** Names and what's shown in their place. Whole words only, whatever their case. */
public final class Aliases {
    private final int[][] names;
    private final String[] shown;
    /** The first letters of all names, for passing over most text quickly. */
    private final boolean[] first = new boolean[128];

    public Aliases(Map<String, String> by) {
        // The longest first, for names that contain another.
        List<Map.Entry<String, String>> all = new ArrayList<>(by.entrySet());
        all.removeIf(e -> e.getKey().isBlank() || e.getKey().equalsIgnoreCase(e.getValue()));
        all.sort(java.util.Comparator.comparingInt(e -> -e.getKey().length()));
        names = new int[all.size()][];
        shown = new String[all.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = Letters.plain(all.get(i).getKey()).codePoints().toArray();
            shown[i] = all.get(i).getValue();
            if (names[i][0] < 128) first[names[i][0]] = true;
        }
    }

    public boolean isEmpty() {
        return names.length == 0;
    }

    private interface Row {
        int at(int i);
    }

    /** Which name stands at a place, or -1. */
    private int find(Row text, int i, int length) {
        int c = Letters.plain(text.at(i));
        if (c < 128 && !first[c]) return -1;
        // Codes such as the section sign with a letter aren't part of the word that follows.
        if (i > 0 && Letters.name(text.at(i - 1)) && Letters.name(text.at(i)) && !(i > 1 && text.at(i - 2) == '§')) return -1;
        next:
        for (int n = 0; n < names.length; n++) {
            int[] name = names[n];
            if (i + name.length > length || name[0] != c) continue;
            for (int k = 1; k < name.length; k++) if (Letters.plain(text.at(i + k)) != name[k]) continue next;
            if (i + name.length < length && Letters.name(text.at(i + name.length)) && Letters.name(text.at(i + name.length - 1))) continue;
            return n;
        }
        return -1;
    }

    /** The same text if none of the names is in it. */
    public String in(String text) {
        StringBuilder out = null;
        int done = 0;
        for (int i = 0; i < text.length(); i++) {
            int n = find(text::charAt, i, text.length());
            if (n < 0) continue;
            if (out == null) out = new StringBuilder();
            out.append(text, done, i).append(shown[n]);
            // Names of players are plain letters, where a character is a character.
            i += names[n].length - 1;
            done = i + 1;
        }
        return out == null ? text : out.append(text, done, text.length()).toString();
    }

    public FormattedCharSequence in(FormattedCharSequence text) {
        StyledText row = StyledText.of(text);
        boolean any = false;
        for (int i = 0; i < row.length(); i++) {
            int n = find(row::at, i, row.length());
            if (n < 0) continue;
            row.replace(i, i + names[n].length, shown[n]);
            i += shown[n].codePointCount(0, shown[n].length()) - 1;
            any = true;
        }
        return any ? row.sequence() : text;
    }
}
