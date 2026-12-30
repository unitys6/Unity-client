package unity.utils;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class Format {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH);

    private Format() {}

    /** "just now", "5 min ago", "3 h ago", then the date. */
    public static String ago(long time) {
        long s = (System.currentTimeMillis() - time) / 1000;
        if (time <= 0) return "never";
        if (s < 10) return "just now";
        if (s < 60) return s + " s ago";
        if (s < 3600) return s / 60 + " min ago";
        if (s < 86400) return s / 3600 + " h ago";
        return CLOCK.format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()));
    }

    /** "850 m", "12.4 km". */
    public static String distance(double blocks) {
        if (blocks < 0) return "other dimension";
        return blocks < 1000 ? Math.round(blocks) + " m" : String.format(Locale.ROOT, "%.1f km", blocks / 1000);
    }

    public static String coords(double x, double y, double z) {
        return (int) Math.floor(x) + ", " + (int) Math.floor(y) + ", " + (int) Math.floor(z);
    }

    public static String number(double value, int digits) {
        return String.format(Locale.ROOT, "%." + digits + "f", value);
    }

    public static String count(long n) {
        return n < 10_000 ? String.valueOf(n) : n < 1_000_000 ? String.format(Locale.ROOT, "%.1fk", n / 1e3) : String.format(Locale.ROOT, "%.1fM", n / 1e6);
    }

    /** "3 min 20 s" for a length of time in milliseconds. */
    public static String duration(long millis) {
        long s = millis / 1000;
        return s < 60 ? s + " s" : s < 3600 ? s / 60 + " min " + s % 60 + " s" : s / 3600 + " h " + s % 3600 / 60 + " min";
    }

    /** "oak planks" for {@code oak_planks}, capitalised. */
    public static String block(String id) {
        String text = id.substring(id.indexOf(':') + 1).replace('_', ' ');
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
