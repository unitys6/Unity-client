package unity.gui.panels;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import unity.UnityClient;
import unity.core.Session;
import unity.gui.components.Plot;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.utils.Format;
import unity.world.WorldIntel;
import unity.world.WorldIntel.HistoryEntry;

/** Everything that stood out, on every visit: searchable by what it was and by coordinates, with when it was found. */
final class HistoryTab {
    private static final List<String> KINDS = List.of("All", "Unusual", "Modified", "Active", "Review");
    private static final int BINS = 48;
    private final WorldPage page;
    private final Plot plot = new Plot();
    private final float[] times = new float[BINS];
    private String filter = "";
    private int kind;
    private List<HistoryEntry> shown = List.of();
    private String shownFor = "";
    private long from;
    private int seconds = 1;
    /** Only what was found in this stretch of the chart, or -1. */
    private int bin = -1;

    HistoryTab(WorldPage page) {
        this.page = page;
    }

    void search(String text) {
        filter = text;
        kind = 0;
        bin = -1;
    }

    private void gather() {
        WorldIntel world = UnityClient.get().world;
        String key = world.historyVersion() + "|" + filter + "|" + kind + "|" + bin;
        if (key.equals(shownFor)) return;
        shownFor = key;
        String wanted = filter.strip().toLowerCase(Locale.ROOT);
        List<HistoryEntry> found = new ArrayList<>();
        for (HistoryEntry e : world.history()) {
            if (kind != 0 && e.classification().ordinal() != kind) continue;
            String text = (" " + e.x() + ", " + e.z() + " | " + e.x() * 16 + ", " + e.z() * 16 + " | " + e.headline() + " " + e.classification().label + " " + Session.dimensionName(e.dimension())).toLowerCase(Locale.ROOT);
            // Coordinates have to match from their start: "2, 4" isn't "12, 4".
            boolean number = !wanted.isEmpty() && (Character.isDigit(wanted.charAt(0)) || wanted.charAt(0) == '-');
            if (text.contains(number ? " " + wanted : wanted)) found.add(e);
        }
        long now = System.currentTimeMillis(), first = found.isEmpty() ? now : found.getFirst().time();
        // The shortest round stretch that fits everything since the first.
        int[] steps = {15, 60, 300, 900, 3600, 10_800, 21_600, 86_400, 604_800, 2_592_000};
        if (bin < 0) {
            seconds = steps[steps.length - 1];
            for (int s : steps) if ((now - first) / 1000 < (long) s * (BINS - 1)) {
                seconds = s;
                break;
            }
            from = now - now % (seconds * 1000L) - (BINS - 1L) * seconds * 1000L;
            java.util.Arrays.fill(times, 0);
            for (HistoryEntry e : found) {
                int i = (int) ((e.time() - from) / (seconds * 1000L));
                if (i >= 0 && i < BINS) times[i]++;
            }
        } else {
            long a = from + bin * seconds * 1000L, b = a + seconds * 1000L;
            found.removeIf(e -> e.time() < a || e.time() >= b);
        }
        shown = found.reversed();
    }

    void draw(Ui ui, float x, float y, float w, float h) {
        Canvas c = ui.c;
        WorldIntel world = UnityClient.get().world;
        float fw = Math.min(220, w * 0.38f);
        String typed = ui.textField("history/filter", filter, "Search findings or coordinates", x, y, fw, 18, 40, "search");
        int chosen = ui.segmented("history/kind", KINDS, kind, x + fw + 10, y, 250, 18);
        if (!typed.equals(filter) || chosen != kind) bin = -1;
        filter = typed;
        kind = chosen;
        if (ui.icon("history/clear", "trash-2", x + w - 10, y + 9, 10, "Delete the history")) {
            ui.confirm("Delete the history?", "Every recorded result for this world goes. Remembered chunks stay.", "Delete", true, world::clearHistory);
        }
        y += 26;
        h -= 26;
        gather();
        if (shown.isEmpty() && bin < 0) {
            Page.empty(ui, world.history().isEmpty() ? "No history yet" : "Nothing matches", "Chunks that stand out are recorded here as they're analysed.", x, y, w, h);
            return;
        }
        float chart = 84;
        plot.range(from, BINS, seconds);
        plot.columns(ui, "history/when", "When it was found", bin < 0 ? shown.size() + (shown.size() == 1 ? " result" : " results") : "Only the chosen time, " + shown.size() + ". Click it again for everything",
            List.of(new Plot.Series("found", Theme.accent(), times)), Plot::amount, x, y, w, chart);
        if (ui.click("history/chart", x + 30, y + 18, w - 40, chart - 20) && plot.pointed() >= 0) bin = plot.pointed() == bin || times[plot.pointed()] == 0 ? -1 : plot.pointed();
        y += chart + 8;
        h -= chart + 8;
        float at = ui.beginScroll("history/list", x, y, w, h);
        for (int i = 0; i < shown.size(); i++) {
            float ry = at + i * 24;
            if (!c.visible(x, ry, w, 24)) continue;
            HistoryEntry e = shown.get(i);
            String id = "history/" + i;
            boolean here = e.dimension().equals(UnityClient.get().session.dimension());
            if (ui.click(id, x, ry, w - 9, 22) && here) page.open(e.x(), e.z());
            ui.entry(id, false, x, ry, w - 9, 22);
            c.rect(x + 8, ry + 7.5f, 7, 7, 2, e.classification().color);
            if (ui.over(x + 4, ry + 3, 15, 15)) ui.tooltip(e.classification().label);
            c.textMid(Face.MONO, 8.5f, String.valueOf(e.score()), x + 22, ry + 11, Theme.text());
            c.textMid(Face.REGULAR, 8.5f, c.fit(Face.REGULAR, 8.5f, e.headline(), w - 270), x + 44, ry + 11, Theme.text());
            c.textRight(Face.MONO, 7.5f, "chunk " + e.x() + ", " + e.z() + (here ? "" : ", " + Session.dimensionName(e.dimension())), x + w - 88, ry + 11, Theme.text2());
            c.textRight(Face.REGULAR, 7.5f, Format.ago(e.time()), x + w - 18, ry + 11, Theme.text2());
        }
        ui.endScroll(x, y, w, h, shown.size() * 24);
    }
}
