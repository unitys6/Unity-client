package unity.gui.components;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import unity.gui.themes.Theme;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;

/**
 * Charts over time that look and answer the same everywhere: one axis with round numbers, a hairline grid, thin
 * marks, and one crosshair for every chart showing the same stretch of time. Pointing at any of them reads all
 * of its values.
 */
public final class Plot {
    /** @param values one for each stretch of time, oldest first; below 0 where nothing was measured */
    public record Series(String label, int color, float[] values) {}

    /** Writes a value: "1.2k", "35 ms". */
    public interface Words {
        String of(float value);
    }

    /** Something to mark at a time. */
    public record Mark(long time, String icon, int color, String title, String text) {}

    private static final DateTimeFormatter MINUTES = DateTimeFormatter.ofPattern("HH:mm"), SECONDS = DateTimeFormatter.ofPattern("HH:mm:ss"),
        DAYS = DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH), HOURS = DateTimeFormatter.ofPattern("d MMM HH:mm", java.util.Locale.ENGLISH);
    /** Room for the numbers on the left. */
    private static final float AXIS = 27;

    private long from;
    private int bins = 1, seconds = 1;
    private int pointed = -1, next = -1;

    /** Before the charts of a page: the time they show. */
    public void range(long from, int bins, int seconds) {
        this.from = from;
        this.bins = bins;
        this.seconds = seconds;
        pointed = next;
        next = -1;
    }

    /** The stretch under the pointer, or -1. */
    public int pointed() {
        return pointed;
    }

    // ------------------------------------------------------------ numbers

    /** The next round number that divides a range into at most {@code most} steps: 1, 2 or 5 times a power of ten. */
    public static float step(float top, int most) {
        if (!(top > 0)) return 1;
        double rough = top / most, power = Math.pow(10, Math.floor(Math.log10(rough)));
        for (double m : new double[] {1, 2, 5, 10}) if (m * power >= rough * 0.9999) return (float) (m * power);
        return (float) (10 * power);
    }

    /** "850", "1.2k", "3.4M". Small numbers keep a decimal. */
    public static String amount(float v) {
        if (v >= 1_000_000) return trim(v / 1_000_000) + "M";
        if (v >= 1000) return trim(v / 1000) + "k";
        return trim(v);
    }

    private static String trim(float v) {
        return v >= 100 || Math.abs(v - Math.round(v)) < 0.05f ? String.valueOf(Math.round(v)) : unity.utils.Format.number(v, v < 1 ? 2 : 1);
    }

    /** "05:12:30" or "05:12". */
    public static String clock(long time, boolean precise) {
        return (precise ? SECONDS : MINUTES).format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()));
    }

    /** "14 Jan". */
    public static String day(long time) {
        return DAYS.format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()));
    }

    // ------------------------------------------------------------ charts

    /** The frame of a chart with its name, and what the colours mean when there's more than one. */
    private float frame(Ui ui, String title, String note, List<Series> series, float x, float y, float w, float h) {
        Canvas c = ui.c;
        ui.panel(x, y, w, h);
        float used = ui.label(Face.SEMIBOLD, 8, title, x + 10, y + 11, Theme.text()), right = x + w - 10;
        if (series.size() > 1) for (int i = series.size() - 1; i >= 0; i--) {
            Series s = series.get(i);
            right -= c.width(Face.REGULAR, 7.4f, s.label);
            c.textMid(Face.REGULAR, 7.4f, s.label, right, y + 11, Theme.text2());
            right -= 9;
            c.rect(right, y + 8.5f, 5.5f, 5.5f, 1.5f, s.color);
            right -= 9;
        }
        if (note != null) c.textMid(Face.REGULAR, 7.4f, c.fit(Face.REGULAR, 7.4f, note, right - x - used - 20), x + 16 + used, y + 11, Theme.faint());
        return y + 22;
    }

    /** Numbers and hairlines. Returns the highest value the axis goes to. */
    private float axis(Canvas c, float top, Words words, float x, float y, float w, float h) {
        float step = step(Math.max(top, 0.0001f), h > 60 ? 4 : 2), most = (float) Math.ceil(top / step - 0.001) * step;
        if (most <= 0) most = step;
        for (float v = 0; v <= most * 1.001f; v += step) {
            float ly = y + h - h * v / most;
            c.rect(x, ly - c.pixel() / 2, w, c.pixel(), 0, Theme.veil(v == 0 ? 0.20f : 0.07f));
            c.textRight(Face.MONO, 6.6f, words.of(v), x - 4, ly, Theme.text2());
        }
        return most;
    }

    /** Clock times below, at round moments. */
    private void times(Canvas c, float x, float y, float w) {
        long span = (long) bins * seconds;
        int[] steps = {5, 10, 15, 30, 60, 120, 300, 600, 900, 1800, 3600, 7200, 10_800, 21_600, 43_200, 86_400, 172_800, 604_800, 2_592_000, 7_776_000};
        int each = steps[steps.length - 1];
        for (int s : steps) if (span / s <= Math.max(2, w / 62)) {
            each = s;
            break;
        }
        // Round hours and days by the clock on the wall.
        long shift = ZoneId.systemDefault().getRules().getOffset(Instant.ofEpochMilli(from)).getTotalSeconds();
        for (long t = Math.ceilDiv(from / 1000 + shift, each) * (long) each - shift; t <= from / 1000 + span; t += each) {
            float tx = x + (float) (w * (t - from / 1000.0) / span);
            String text = each >= 86_400 ? day(t * 1000) : clock(t * 1000, each < 60);
            float tw = c.width(Face.MONO, 6.6f, text);
            if (tx - tw / 2 < x - 6 || tx + tw / 2 > x + w + 8) continue;
            c.textCentered(Face.MONO, 6.6f, text, tx, y + 6, Theme.text2());
        }
    }

    private int point(Ui ui, String id, float x, float y, float w, float h) {
        ui.place(id, x, y, w, h);
        if (!ui.over(x, y, w, h)) return -1;
        return next = Math.max(0, Math.min(bins - 1, (int) ((ui.mouseX - x) / w * bins)));
    }

    /** Columns, one on top of the other when there's more than one series. */
    public void columns(Ui ui, String id, String title, String note, List<Series> series, Words words, float x, float y, float w, float h) {
        Canvas c = ui.c;
        float top = frame(ui, title, note, series, x, y, w, h), px = x + 8 + AXIS, pw = w - 18 - AXIS, ph = y + h - top - 14, high = 0, each = pw / bins;
        for (int i = 0; i < bins; i++) {
            float sum = 0;
            for (Series s : series) sum += Math.max(0, s.values[i]);
            high = Math.max(high, sum);
        }
        float most = ui.ease(id + "/most", axis(c, high, words, px, top, pw, ph), 14);
        times(c, px, top + ph, pw);
        int over = point(ui, id, px, top - 4, pw, ph + 8);
        if (pointed >= 0 && pointed < bins) c.rect(px + pointed * each, top, each, ph, 1, Theme.veil(0.09f));
        float gap = each > 3 ? 1 : c.pixel(), bw = Math.min(12, each - gap);
        for (int i = 0; i < bins; i++) {
            float at = top + ph, bx = px + i * each + (each - bw) / 2;
            for (int k = 0; k < series.size(); k++) {
                float v = Math.max(0, series.get(k).values[i]), tall = Math.min(ph, ph * v / most);
                if (v <= 0) continue;
                tall = Math.max(tall, c.pixel());
                // A sliver of the background keeps neighbours apart.
                float cut = tall > 2.5f && at < top + ph ? c.pixel() * 2 : 0;
                c.rect(bx, at - tall, bw, tall - cut, tall > 3 ? Math.min(1.5f, bw / 3) : 0, series.get(k).color);
                at -= tall;
            }
        }
        if (over >= 0) read(ui, series, words, over, true);
        if (high <= 0) nothing(c, px, top, pw, ph);
    }

    /** Lines that break off where nothing was measured. */
    public void lines(Ui ui, String id, String title, String note, List<Series> series, Words words, float x, float y, float w, float h) {
        Canvas c = ui.c;
        float top = frame(ui, title, note, series, x, y, w, h), px = x + 8 + AXIS, pw = w - 18 - AXIS, ph = y + h - top - 14, high = 0, each = pw / bins;
        boolean any = false;
        for (Series s : series) for (float v : s.values) {
            high = Math.max(high, v);
            any |= v >= 0;
        }
        float most = ui.ease(id + "/most", axis(c, high, words, px, top, pw, ph), 14);
        times(c, px, top + ph, pw);
        int over = point(ui, id, px, top - 4, pw, ph + 8);
        if (pointed >= 0 && pointed < bins) c.rect(px + (pointed + 0.5f) * each - c.pixel() / 2, top, c.pixel(), ph, 0, Theme.veil(0.4f));
        for (Series s : series) {
            float lx = 0, ly = 0;
            boolean drawing = false;
            for (int i = 0; i < bins; i++) {
                float v = s.values[i];
                if (v < 0) {
                    drawing = false;
                    continue;
                }
                float vx = px + (i + 0.5f) * each, vy = top + ph - Math.min(ph, ph * v / most);
                if (drawing) c.line(lx, ly, vx, vy, 1.1f, s.color);
                // A single measurement between gaps would leave no line at all.
                else if (i == bins - 1 || s.values[i + 1] < 0) c.circle(vx, vy, 1.2f, s.color);
                lx = vx;
                ly = vy;
                drawing = true;
            }
            if (pointed >= 0 && pointed < bins && s.values[pointed] >= 0) {
                float vx = px + (pointed + 0.5f) * each, vy = top + ph - Math.min(ph, ph * s.values[pointed] / most);
                c.circle(vx, vy, 3, Theme.panel());
                c.circle(vx, vy, 2, s.color);
            }
        }
        if (over >= 0) read(ui, series, words, over, false);
        if (!any) nothing(c, px, top, pw, ph);
    }

    private static void nothing(Canvas c, float x, float y, float w, float h) {
        c.textCentered(Face.REGULAR, 7.6f, "Nothing in this time", x + w / 2, y + h / 2, Theme.faint());
    }

    /**
     * One row of squares for each series, darker to lighter. All rows share one scale, by powers, since a server
     * sends hundreds of movements for every chunk.
     */
    public void heat(Ui ui, String id, String title, String note, List<Series> rows, List<String> icons, List<Mark> marks, Words words, float x, float y, float w, float h) {
        Canvas c = ui.c;
        float names = 86, top = frame(ui, title, note, List.of(), x, y, w, h), px = x + 10 + names, pw = w - 20 - names, ph = y + h - top - 14, lane = 12, room = (ph - lane) / rows.size(), each = pw / bins, high = 1;
        for (Series s : rows) for (float v : s.values) high = Math.max(high, v);
        times(c, px, top + ph, pw);
        int over = point(ui, id, px, top + lane, pw, ph - lane);
        for (int r = 0; r < rows.size(); r++) {
            Series s = rows.get(r);
            float ry = top + lane + r * room;
            c.icon(icons.get(r), x + 15, ry + room / 2, 7, s.color);
            c.textMid(Face.REGULAR, 7.4f, s.label, x + 23, ry + room / 2, Theme.text2());
            for (int i = 0; i < bins; i++) {
                float t = strength(s.values[i], high);
                c.rect(px + i * each, ry + 0.5f, each - (each > 3 ? 0.75f : 0), room - 1, 1, t <= 0 ? Theme.veil(0.03f) : Theme.mix(Theme.mix(Theme.panel(), Theme.accent(), 0.28f), Theme.mix(Theme.accent2(), 0xFFFFFFFF, 0.35f), t));
            }
        }
        if (pointed >= 0 && pointed < bins) c.stroke(px + pointed * each - 0.5f, top + lane - 1, each + 0.25f, ph - lane + 2, 1, 0.75f, Theme.veil(0.5f));
        // The key to the shades, by the title.
        float kx = x + w - 10 - c.width(Face.MONO, 6.6f, words.of(high));
        c.textMid(Face.MONO, 6.6f, words.of(high), kx, y + 11, Theme.text2());
        for (int i = 5; i >= 0; i--) c.rect(kx -= 8, y + 8, 7, 6, 1, Theme.mix(Theme.mix(Theme.panel(), Theme.accent(), 0.28f), Theme.mix(Theme.accent2(), 0xFFFFFFFF, 0.35f), i / 5f));
        c.textRight(Face.MONO, 6.6f, "0", kx - 4, y + 11, Theme.text2());
        for (Mark m : marks) {
            float mx = px + pw * (m.time - from) / (bins * seconds * 1000f);
            if (mx < px || mx > px + pw) continue;
            c.icon(m.icon, mx, top + lane / 2 - 1, 7, m.color);
            c.rect(mx - c.pixel() / 2, top + lane - 3, c.pixel(), ph - lane + 3, 0, Theme.fade(m.color, 0.45f));
            if (ui.over(mx - 5, top - 2, 10, lane)) ui.tooltip(clock(m.time, true) + "  " + m.title + (m.text.isEmpty() ? "" : ": " + m.text));
        }
        if (over < 0) return;
        int row = Math.max(0, Math.min(rows.size() - 1, (int) ((ui.mouseY - top - lane) / room)));
        read(ui, List.of(rows.get(row)), words, over, false);
    }

    private static float strength(float v, float high) {
        return v <= 0 ? 0 : Math.max(0.04f, (float) (Math.log1p(v) / Math.log1p(high)));
    }

    /** Every value at one time, in a box by the pointer. */
    private void read(Ui ui, List<Series> series, Words words, int bin, boolean total) {
        long start = from + bin * seconds * 1000L;
        List<String> values = new ArrayList<>(), labels = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        float sum = 0;
        for (Series s : series) {
            float v = s.values[bin];
            sum += Math.max(0, v);
            values.add(v < 0 ? "-" : words.of(v));
            labels.add(s.label);
            colors.add(s.color);
        }
        if (total && series.size() > 1) {
            values.add(words.of(sum));
            labels.add("together");
            colors.add(0);
        }
        String when = seconds >= 86_400 ? day(start) + (seconds > 86_400 ? " to " + day(start + seconds * 1000L - 1) : "") : seconds >= 3600 ? HOURS.format(Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault())) + " to " + clock(start + seconds * 1000L, false)
            : clock(start, true) + (seconds > 1 ? " to " + clock(start + seconds * 1000L, true) : "");
        float mx = ui.mouseX, my = ui.mouseY;
        ui.overlay(() -> {
            Canvas c = ui.c;
            float wide = 0, w = c.width(Face.REGULAR, 7.4f, when), rest = 0;
            for (int i = 0; i < values.size(); i++) {
                wide = Math.max(wide, c.width(Face.SEMIBOLD, 8.2f, values.get(i)));
                rest = Math.max(rest, c.width(Face.REGULAR, 7.6f, labels.get(i)));
            }
            w = Math.max(w, 11 + wide + 6 + rest) + 16;
            float h = 18 + values.size() * 11.5f + 3, x = mx + 12 + w > ui.width() - 4 ? mx - 12 - w : mx + 12, y = Math.max(4, Math.min(ui.height() - h - 4, my - h / 2));
            c.shadow(x, y + 2, w, h, 6, 10, 0x90000000);
            c.rect(x, y, w, h, 6, Theme.mix(Theme.raised(), Theme.background(), 0.35f));
            c.stroke(x, y, w, h, 6, 0.5f, Theme.mix(Theme.border(), Theme.accent(), 0.35f));
            c.textMid(Face.REGULAR, 7.4f, when, x + 8, y + 10, Theme.text2());
            for (int i = 0; i < values.size(); i++) {
                float ry = y + 23 + i * 11.5f;
                if (colors.get(i) != 0) c.rect(x + 8, ry - 1, 7, 2, 1, colors.get(i));
                c.textRight(Face.SEMIBOLD, 8.2f, values.get(i), x + 19 + wide, ry, Theme.text());
                c.textMid(Face.REGULAR, 7.6f, labels.get(i), x + 25 + wide, ry, Theme.text2());
            }
        });
    }

    /** A number that matters, with what it is above it and a remark below. */
    public static void stat(Ui ui, String label, String value, String note, int color, float x, float y, float w, float h) {
        Canvas c = ui.c;
        ui.panel(x, y, w, h);
        ui.labelInto(Face.SEMIBOLD, 7, 5.5f, label, x + 9, y + 10, w - 16, Theme.text2());
        c.textMid(Face.SEMIBOLD, 13, c.fit(Face.SEMIBOLD, 13, value, w - 16), x + 9, y + 24, color);
        if (note != null) c.textMid(Face.REGULAR, 7, c.fit(Face.REGULAR, 7, note, w - 16), x + 9, y + 36.5f, Theme.faint());
    }
}
