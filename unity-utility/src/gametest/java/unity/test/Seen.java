package unity.test;

import java.util.Locale;

/** Every letter that's put on the screen, in the order it's drawn, while a test listens. */
public final class Seen {
    private static StringBuilder text;

    private Seen() {}

    public static void line() {
        if (text != null) text.append('\n');
    }

    public static void letter(int c) {
        if (text != null) text.appendCodePoint(c);
    }

    /** What's drawn in the next few frames. */
    static String in(Driver d, int ticks) {
        d.tell(() -> text = new StringBuilder());
        d.game.waitTicks(ticks);
        return d.ask(() -> {
            String out = text.toString();
            text = null;
            return out;
        });
    }

    static boolean has(String drawn, String what) {
        return drawn.toLowerCase(Locale.ROOT).contains(what.toLowerCase(Locale.ROOT));
    }
}
