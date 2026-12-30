package unity.gui.panels;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import unity.UnityClient;
import unity.gui.components.MapView;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.modules.world.OreWatch;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.utils.Format;
import unity.world.analysis.ChunkAnalyzer;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.OreLog;
import unity.world.mapping.MapPainter;

/** OreWatch: how much there is, between which heights, where it's richest, and what went since last time. Never where a single ore is. */
final class OreTab {
    private static final List<String> SCOPES = List.of("This chunk", "Within 4 chunks", "All analysed"), VIEWS = List.of("Heights", "Map", "Over time");
    private final WorldPage page;
    private String ore = "diamond";
    private int scope = 1, view;
    /** The heights counted, both included. The whole world until somebody drags them. */
    private int bottom = Integer.MIN_VALUE, top = Integer.MAX_VALUE;
    private int grabbed;

    OreTab(WorldPage page) {
        this.page = page;
    }

    private List<ChunkReport> scoped() {
        Collection<ChunkReport> all = UnityClient.get().world.reports();
        int[] at = page.chunk();
        int reach = scope == 0 ? 0 : 4;
        return all.stream().filter(r -> scope == 2 || Math.abs(r.x - at[0]) <= reach && Math.abs(r.z - at[1]) <= reach).toList();
    }

    private boolean whole() {
        return bottom == Integer.MIN_VALUE && top == Integer.MAX_VALUE;
    }

    private int in(ChunkReport r, String name) {
        return whole() ? r.ore(name) : r.ore(name, bottom, top);
    }

    private double mean(List<ChunkReport> reports, String name) {
        return reports.stream().mapToInt(r -> in(r, name)).average().orElse(0);
    }

    void draw(Ui ui, float x, float y, float w, float h) {
        Canvas c = ui.c;
        scope = ui.segmented("ores/scope", SCOPES, scope, x, y, 250, 17);
        view = ui.segmented("ores/view", VIEWS, view, x + w - 170, y, 170, 17);
        List<ChunkReport> all = scoped(), open = all.stream().filter(r -> !r.obfuscated).toList();
        y += 25;
        h -= 25;
        if (open.isEmpty()) {
            Page.empty(ui, all.isEmpty() ? "Nothing analysed here yet" : "The server hides its ores", all.isEmpty() ? "Chunks fill in while they're loaded." : "It sends false ores in place of the real ones, so any count would be made up. Nothing is shown for these chunks.", x, y, w, h);
            return;
        }
        List<ChunkReport> known = UnityClient.get().world.reports().stream().filter(r -> !r.obfuscated).toList();
        List<String> present = OreWatch.ORES.stream().filter(o -> open.stream().anyMatch(r -> r.ore(o) > 0)).toList();
        if (present.isEmpty()) {
            Page.empty(ui, "No ore in these chunks", "Some places really have none.", x, y, w, h);
            return;
        }
        if (!present.contains(ore)) ore = present.getFirst();
        float list = Math.min(262, w * 0.44f);
        list(ui, open, known, present, all.size() - open.size(), x, y, list, h);
        float rx = x + list + 10, rw = w - list - 10;
        switch (view) {
            case 0 -> heights(ui, open, rx, y, rw, h);
            case 1 -> map(ui, known, rx, y, rw, h);
            default -> time(ui, rx, y, rw, h);
        }
    }

    private void list(Ui ui, List<ChunkReport> open, List<ChunkReport> known, List<String> present, int hidden, float x, float y, float w, float h) {
        Canvas c = ui.c;
        Page.card(ui, x, y, w, h);
        float at = ui.beginScroll("ores/list", x, y + 1, w, h - 2), start = at, a = x + w - 98, b = x + w - 54, d = x + w - 13;
        boolean compare = scope != 2 && known.size() > open.size();
        at += 8;
        c.textMid(Face.REGULAR, 7.5f, whole() ? "All heights" : "Y " + bottom + " to " + top, x + 12, at + 6, whole() ? Theme.faint() : Theme.accent2());
        c.textRight(Face.REGULAR, 7.5f, "Total", a, at + 6, Theme.faint());
        c.textRight(Face.REGULAR, 7.5f, "A chunk", b, at + 6, Theme.faint());
        c.textRight(Face.REGULAR, 7.5f, "In sight", d, at + 6, Theme.faint());
        if (ui.over(d - 34, at, 36, 12)) ui.tooltip("Share that shows in the wall of a cave or tunnel, over all heights");
        if (ui.over(b - 32, at, 34, 12)) ui.tooltip(compare ? "Average a chunk. The arrow says how that compares with every chunk analysed" : "Average a chunk");
        at += 14;
        for (String o : present) {
            int total = open.stream().mapToInt(r -> in(r, o)).sum(), all = open.stream().mapToInt(r -> r.ore(o)).sum(), showing = open.stream().mapToInt(r -> r.showing.getOrDefault(o, 0)).sum();
            if (ui.click("ores/" + o, x + 5, at, w - 12, 18)) ore = o;
            float hot = ui.ease("ores/" + o, o.equals(ore) ? 1 : ui.hover("ores/" + o, x + 5, at, w - 12, 18) ? 0.5f : 0, 18);
            c.rect(x + 5, at, w - 12, 18, 6, Theme.veil(0.10f * hot));
            c.rect(x + 12, at + 5.5f, 7, 7, 2, OreWatch.color(o));
            c.textMid(Face.REGULAR, 8.5f, c.fit(Face.REGULAR, 8.5f, OreWatch.label(o), w - 170), x + 25, at + 9, Theme.text());
            c.textRight(Face.MONO, 8.2f, Format.count(total), a, at + 9, Theme.text());
            double mean = total / (double) open.size(), usual = compare ? mean(known, o) : 0;
            c.textRight(Face.MONO, 8.2f, Format.number(mean, 1), b, at + 9, Theme.text2());
            // Worth pointing out from a quarter more or less.
            if (compare && usual > 0 && Math.abs(mean / usual - 1) >= 0.25) {
                boolean more = mean > usual;
                float px = b - 30, py = at + 9;
                int color = more ? 0xFF45B6FF : Theme.faint();
                if (more) c.poly(color, px, py + 2, px + 2.5f, py - 2.5f, px + 5, py + 2);
                else c.poly(color, px, py - 2, px + 5, py - 2, px + 2.5f, py + 2.5f);
                if (ui.over(px - 3, at, 40, 18)) ui.tooltip(Format.number(mean / usual, 1) + " times the average of all " + known.size() + " chunks, " + Format.number(usual, 1));
            }
            c.textRight(Face.MONO, 8.2f, all == 0 ? "-" : Math.round(100.0 * showing / all) + "%", d, at + 9, Theme.text2());
            at += 19;
        }
        at += 9;
        double caves = open.stream().mapToDouble(r -> r.caves).average().orElse(0), usual = known.stream().mapToDouble(r -> r.caves).average().orElse(0);
        at += Page.row(ui, "Chunks counted", open.size() + (hidden > 0 ? ", " + hidden + " with hidden ores" : ""), x + 12, at, w - 26);
        at += Page.row(ui, "Open underground", Format.number(caves * 100, 1) + "%" + (compare ? "  (all " + Format.number(usual * 100, 1) + "%)" : ""), x + 12, at, w - 26);
        at += Page.row(ui, "Rock that can hold ore", Format.count(Math.round(open.stream().mapToInt(r -> r.host).average().orElse(1))) + " a chunk", x + 12, at, w - 26);
        ui.endScroll(x, y + 1, w, h - 2, at - start + 8);
    }

    // ------------------------------------------------------------ by height

    /** Ore by height as horizontal bars, drawn the way the ground lies: high at the top. The handles choose what's counted. */
    private void heights(Ui ui, List<ChunkReport> reports, float x, float y, float w, float h) {
        Canvas c = ui.c;
        Page.card(ui, x, y, w, h);
        int minY = reports.getFirst().minY, bins = reports.getFirst().height / ChunkReport.BIN;
        long[] sum = new long[bins];
        for (ChunkReport r : reports) {
            int[] heights = r.ores.get(ore);
            if (heights != null) for (int i = 0; i < Math.min(bins, heights.length); i++) sum[i] += heights[i];
        }
        int lo = 0, hi = bins - 1;
        while (lo < hi && sum[lo] == 0) lo++;
        while (hi > lo && sum[hi] == 0) hi--;
        // A little context either side.
        lo = Math.max(0, lo - 1);
        hi = Math.min(bins - 1, hi + 1);
        long most = 1, total = 0;
        int best = lo;
        for (int i = lo; i <= hi; i++) {
            total += sum[i];
            if (sum[i] > most) {
                most = sum[i];
                best = i;
            }
        }
        int color = OreWatch.color(ore), from = minY + lo * ChunkReport.BIN, to = minY + hi * ChunkReport.BIN + ChunkReport.BIN - 1;
        c.textMid(Face.SEMIBOLD, 10, OreWatch.label(ore) + " by height", x + 12, y + 14, Theme.text());
        long chosen = reports.stream().mapToInt(r -> in(r, ore)).sum();
        c.textMid(Face.REGULAR, 8, whole() ? "Most between " + (minY + best * ChunkReport.BIN) + " and " + (minY + best * ChunkReport.BIN + ChunkReport.BIN - 1) + ", " + Math.round(100.0 * sum[best] / Math.max(1, total)) + "% of it"
            : Format.count(chosen) + " between " + bottom + " and " + top + ", " + Math.round(100.0 * chosen / Math.max(1, total)) + "% of it", x + 12, y + 27, Theme.text2());
        if (!whole() && ui.button("ores/whole", "All heights", x + w - 76, y + 9, 64, 15)) {
            bottom = Integer.MIN_VALUE;
            top = Integer.MAX_VALUE;
        }
        float head = y + 40, room = h - 40 - 12, each = Math.min(16, room / (hi - lo + 1)), axis = x + 40, bw = w - 40 - 48;
        int me = UnityClient.mc().player.getBlockY();
        for (int i = hi; i >= lo; i--) {
            float ry = head + (hi - i) * each, grown = ui.ease("chart/" + i, sum[i] / (float) most, 14);
            int f = minY + i * ChunkReport.BIN, t = f + ChunkReport.BIN - 1;
            boolean in = whole() || f >= bottom && t <= top;
            if (each >= 9 || (hi - i) % 2 == 0) c.textRight(Face.MONO, 7, String.valueOf(f), axis - 6, ry + each / 2, in ? Theme.text2() : Theme.disabled());
            c.rect(axis, ry + 0.75f, bw, each - 1.5f, 1.5f, Theme.veil(0.035f));
            if (grown > 0.002f) c.rect(axis, ry + 0.75f, Math.max(1.5f, bw * grown), each - 1.5f, 1.5f, Theme.fade(color, in ? i == best ? 1 : 0.7f : 0.22f));
            if (sum[i] > 0 && each >= 8) c.textMid(Face.MONO, 7, Format.count(sum[i]), axis + bw + 5, ry + each / 2, in ? Theme.text2() : Theme.disabled());
            if (me >= f && me <= t) c.poly(Theme.text(), axis - 4, ry + each / 2 - 2.5f, axis - 0.5f, ry + each / 2, axis - 4, ry + each / 2 + 2.5f);
            if (!ui.dragging("ores/range") && ui.over(axis, ry, bw, each)) ui.tooltip(sum[i] + " between " + f + " and " + t + (me >= f && me <= t ? ". You're at this height" : "") + ". Drag to count only some heights");
        }
        range(ui, axis, head, bw, each, from, to);
    }

    /** Dragging over the bars chooses heights; dragging an edge of what's chosen moves that edge. */
    private void range(Ui ui, float x, float y, float w, float each, int from, int to) {
        Canvas c = ui.c;
        int bins = (to - from + 1) / ChunkReport.BIN;
        float h = bins * each;
        int pointed = to + 1 - ChunkReport.BIN - Math.max(0, Math.min(bins - 1, (int) ((ui.mouseY - y) / each))) * ChunkReport.BIN;
        if (!whole()) {
            float a = y + (to - Math.min(top, to)) / (float) ChunkReport.BIN * each, b = y + (to + 1 - Math.max(bottom, from)) / (float) ChunkReport.BIN * each;
            c.stroke(x - 1, a, w + 2, b - a, 2, 1, Theme.alpha(Theme.accent2(), 0xC0));
            for (float edge : new float[] {a, b}) c.rect(x + w / 2 - 8, edge - 1.5f, 16, 3, 1.5f, Theme.accent2());
        }
        boolean was = ui.dragging("ores/range");
        if (!ui.drag("ores/range", x, y, w, h)) return;
        if (!was) {
            // Near an edge the other one stays put; anywhere else both start here.
            boolean nearTop = !whole() && Math.abs(pointed - (top - ChunkReport.BIN + 1)) <= ChunkReport.BIN / 2, nearBottom = !whole() && Math.abs(pointed - bottom) <= ChunkReport.BIN / 2;
            grabbed = nearTop ? bottom : nearBottom ? top - ChunkReport.BIN + 1 : pointed;
        }
        bottom = Math.min(grabbed, pointed);
        top = Math.max(grabbed, pointed) + ChunkReport.BIN - 1;
        if (bottom <= from && top >= to) {
            bottom = Integer.MIN_VALUE;
            top = Integer.MAX_VALUE;
        }
    }

    // ------------------------------------------------------------ on the map

    private void map(Ui ui, List<ChunkReport> known, float x, float y, float w, float h) {
        int most = Math.max(1, known.stream().mapToInt(r -> in(r, ore)).max().orElse(1)), color = OreWatch.color(ore);
        page.map.dim(0.6f);
        int[] hit = page.map.draw(ui, "world/map", x, y, w, h - 16, MapPainter.Mode.SURFACE, (cx, cz, r) -> r == null || r.obfuscated ? 0 : MapView.ramp(color, in(r, ore) / (double) most), page.chunk(), true);
        if (hit != null && hit[2] == 0) page.chosen = hit;
        MapView.key(ui, color, "few", most + " a chunk", OreWatch.label(ore) + (whole() ? ", all heights" : ", Y " + bottom + " to " + top), x, y + h - 6, w);
    }

    // ------------------------------------------------------------ over time

    private record Gone(ChunkReport r, int blocks) {}

    private void time(Ui ui, float x, float y, float w, float h) {
        Canvas c = ui.c;
        float chart = 118;
        Page.card(ui, x, y, w, chart);
        ui.label(Face.SEMIBOLD, 8, OreWatch.label(ore) + " a chunk, by day", x + 12, y + 12, Theme.text());
        c.textRight(Face.REGULAR, 7.5f, "At all heights", x + w - 12, y + 12, Theme.faint());
        OreLog log = UnityClient.get().world.oreLog();
        List<OreLog.Day> days = log == null ? List.of() : log.days();
        if (days.size() > 14) days = days.subList(days.size() - 14, days.size());
        double high = 0.001;
        for (OreLog.Day d : days) high = Math.max(high, d.perChunk(ore));
        float bx = x + 14, bw = (w - 28) / 14, base = y + chart - 17, tall = chart - 44;
        c.rect(bx, base, w - 28, c.pixel(), 0, Theme.veil(0.2f));
        for (int i = 0; i < days.size(); i++) {
            OreLog.Day d = days.get(i);
            float px = bx + i * bw, ph = Math.max(1, (float) (tall * d.perChunk(ore) / high));
            c.rect(px + 2, base - ph, bw - 4, ph, 2, OreWatch.color(ore));
            c.textCentered(Face.MONO, 6.8f, Format.number(d.perChunk(ore), 1), px + bw / 2, base - ph - 6, Theme.text2());
            LocalDate date = LocalDate.ofEpochDay(d.day());
            c.textCentered(Face.REGULAR, 6.6f, date.getDayOfMonth() + "." + date.getMonthValue() + ".", px + bw / 2, base + 8, Theme.text2());
            if (ui.over(px, y + 20, bw, chart - 22)) ui.tooltip(d.ores().getOrDefault(ore, 0) + " in " + d.chunks() + (d.chunks() == 1 ? " chunk" : " chunks") + " on " + date);
        }
        if (days.size() < 2) c.textCentered(Face.REGULAR, 7.6f, days.isEmpty() ? "Fills in as chunks are analysed" : "Every day you play adds one", x + w / 2 + (days.isEmpty() ? 0 : bw), base - tall / 2, Theme.faint());

        float ly = y + chart + 8, lh = h - chart - 8;
        Page.card(ui, x, ly, w, lh);
        List<Gone> gone = new ArrayList<>();
        for (ChunkReport r : UnityClient.get().world.reports()) {
            if (r.changes == null || r.obfuscated) continue;
            int n = r.changes.mined().values().stream().mapToInt(Integer::intValue).sum();
            if (n > 0) gone.add(new Gone(r, n));
        }
        gone.sort(java.util.Comparator.comparingInt(g -> -g.blocks));
        ui.label(Face.SEMIBOLD, 8, "Mined since your last visit", x + 12, ly + 12, Theme.text());
        if (gone.isEmpty()) {
            Page.empty(ui, "Nothing's gone", "Chunks you come back to are compared with how you left them.", x, ly + 6, w, lh);
            return;
        }
        float at = ui.beginScroll("ores/gone", x, ly + 21, w, lh - 23);
        for (int i = 0; i < gone.size(); i++) {
            ChunkReport r = gone.get(i).r;
            float ry = at + i * 19;
            if (!c.visible(x, ry, w, 19)) continue;
            String id = "ores/gone/" + i;
            if (ui.click(id, x + 6, ry, w - 16, 18)) page.open(r.x, r.z);
            ui.entry(id, false, x + 6, ry, w - 16, 18);
            Map<String, Integer> mined = r.changes.mined();
            String where = "chunk " + r.x + ", " + r.z;
            float tw = c.width(Face.MONO, 7.5f, where);
            c.textMid(Face.REGULAR, 8, c.fit(Face.REGULAR, 8, ChunkAnalyzer.mined(mined), w - tw - 40), x + 13, ry + 9, Theme.text());
            c.textMid(Face.MONO, 7.5f, where, x + w - 18 - tw, ry + 9, Theme.text2());
        }
        ui.endScroll(x, ly + 21, w, lh - 23, gone.size() * 19 + 4);
    }
}
