package unity.utils.text;

import java.util.Arrays;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

/** A line of text as a row of characters that each have their style, so that part of it can be put another way. */
public final class StyledText {
    private int[] chars = new int[32];
    private Style[] styles = new Style[32];
    private int length;

    public static StyledText of(FormattedCharSequence text) {
        StyledText out = new StyledText();
        text.accept((i, style, c) -> {
            out.add(c, style);
            return true;
        });
        return out;
    }

    public static StyledText of(FormattedText text) {
        StyledText out = new StyledText();
        text.visit((style, part) -> {
            part.codePoints().forEach(c -> out.add(c, style));
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }

    private void add(int c, Style style) {
        if (length == chars.length) {
            chars = Arrays.copyOf(chars, length * 2);
            styles = Arrays.copyOf(styles, length * 2);
        }
        chars[length] = c;
        styles[length++] = style;
    }

    public int length() {
        return length;
    }

    public int at(int i) {
        return chars[i];
    }

    /** The style it begins with. */
    public Style first() {
        return length > 0 ? styles[0] : Style.EMPTY;
    }

    public String string() {
        return new String(chars, 0, length);
    }

    /** Puts something else in place of a part. Colours that run through the old text run through the new one. */
    public void replace(int from, int to, String by) {
        int[] now = by.codePoints().toArray();
        int was = to - from, rest = length - to;
        int[] c = new int[from + now.length + rest];
        Style[] s = new Style[c.length];
        System.arraycopy(chars, 0, c, 0, from);
        System.arraycopy(styles, 0, s, 0, from);
        for (int i = 0; i < now.length; i++) {
            c[from + i] = now[i];
            s[from + i] = was > 0 ? styles[from + i * was / now.length] : from > 0 ? styles[from - 1] : length > 0 ? styles[0] : Style.EMPTY;
        }
        System.arraycopy(chars, to, c, from + now.length, rest);
        System.arraycopy(styles, to, s, from + now.length, rest);
        chars = c;
        styles = s;
        length = c.length;
    }

    public FormattedCharSequence sequence() {
        return sink -> {
            for (int i = 0; i < length; i++) if (!sink.accept(i, styles[i], chars[i])) return false;
            return true;
        };
    }

    public Component component() {
        MutableComponent out = Component.empty();
        for (int i = 0; i < length; ) {
            int from = i;
            while (i < length && styles[i].equals(styles[from])) i++;
            out.append(Component.literal(new String(chars, from, i - from)).withStyle(styles[from]));
        }
        return out;
    }
}
