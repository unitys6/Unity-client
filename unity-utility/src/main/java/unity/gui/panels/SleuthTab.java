package unity.gui.panels;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import unity.UnityClient;
import unity.gui.components.MapView;
import unity.gui.components.Strata;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.modules.world.ChunkSleuth;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.utils.Format;
import unity.world.WorldIntel;
import unity.world.analysis.ChunkAnalyzer;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Classification;
import unity.world.analysis.Dig;
import unity.world.analysis.Evidence;
import unity.world.growth.Exposure;
import unity.world.mapping.ExploredLog;
import unity.world.mapping.MapPainter;

/** Sus Chunk: the map coloured by one of several measures, and everything that's known about one chunk. */
final class SleuthTab {
    /** What the map's colours stand for. */
    private enum Heat {
        FOUND("Findings", 0, "", "", ""),
        CHANGED("Activity", 0xFFF5B83D, "1 block", "1000", "Changed since your last visit, or while you watched"),
        LOADED("Kept loaded", 0xFFB49CFF, "5 min", "2 days", "Time others spent near, read off its plants"),
        CAVES("Caves", 0xFF5DE8D4, "0%", "25%", "How much of the ground is hollow");

        final String label, low, high, text;
        final int color;

        Heat(String label, int color, String low, String high, String text) {
            this.label = label;
            this.color = color;
            this.low = low;
            this.high = high;
            this.text = text;
        }

        int shade(ChunkReport r) {
            if (r == null) return 0;
            return switch (this) {
                case FOUND -> MapView.SUSPICION.color(r.x, r.z, r);
                case CHANGED -> {
                    int n = r.activity + (r.changes == null ? 0 : r.changes.total());
                    yield n == 0 ? 0 : MapView.ramp(color, 0.01 + Math.log10(n) / 3);
                }
                case LOADED -> r.exposure.atLeast() < 300 ? 0 : MapView.ramp(color, 0.01 + Math.log(r.exposure.atLeast() / 300) / Math.log(576));
                case CAVES -> MapView.ramp(color, r.caves * 4);
            };
        }
    }

    private static final List<String> HEATS = java.util.Arrays.stream(Heat.values()).map(h -> h.label).toList();
    private final WorldPage page;
    private static final int MOST = 60;
    private Heat heat = Heat.FOUND;
    /** One chunk, or all that stand out. */
    private int view;
    private List<ChunkReport> ranked = List.of();
    private long sorted;

    SleuthTab(WorldPage page) {
        this.page = page;
    }

    void draw(Ui ui, float x, float y, float w, float h) {
        float side = Math.min(236, w * 0.42f), mw = w - side - 10;
        heat = Heat.values()[ui.segmented("sleuth/heat", HEATS, heat.ordinal(), x, y, mw, 17)];
        page.map.overlay((c, place) -> digs(c, place));
        if (heat != Heat.FOUND) page.map.dim(0.6f);
        int[] at = page.chunk(), hit = page.map.draw(ui, "world/map", x, y + 22, mw, h - 22 - 18, MapPainter.Mode.SURFACE, (cx, cz, r) -> heat.shade(r), at, true);
        if (hit != null && hit[2] == 0) page.chosen = hit;
        if (heat == Heat.FOUND) {
            float lx = x;
            for (Classification c : Classification.values()) {
                if (c == Classification.NORMAL) continue;
                ui.c.rect(lx, y + h - 10, 7, 7, 2, c.color);
                lx += 10 + ui.c.textMid(Face.REGULAR, 7.5f, c.label, lx + 10, y + h - 6.5f, Theme.text2()) + 9;
            }
        } else MapView.key(ui, heat.color, heat.low, heat.high, heat.text, x, y + h - 6.5f, mw);
        float sx = x + mw + 10;
        Page.card(ui, sx, y, side, h);
        rank();
        view = ui.segmented("sleuth/view", List.of("Chunk", ranked.isEmpty() ? "Ranking" : "Ranking " + ranked.size()), view, sx + 8, y + 7, side - 16, 17);
        y += 26;
        h -= 26;
        if (view == 1) {
            ranking(ui, sx, y, side, h);
            return;
        }
        ChunkReport r = UnityClient.get().world.report(at[0], at[1]);
        if (r == null) Page.empty(ui, "Chunk " + at[0] + ", " + at[1], "Not analysed yet. Chunks are looked at while they're loaded.", sx, y, side, h);
        else detail(ui, r, sx, y, side, h);
    }

    /** The chunks that stand out, highest score first and then the nearest. Twice a second is plenty. */
    private void rank() {
        long now = System.currentTimeMillis();
        if (now - sorted < 500) return;
        sorted = now;
        ChunkSleuth module = UnityClient.get().modules.get(ChunkSleuth.class);
        var me = UnityClient.mc().player.position();
        ranked = UnityClient.get().world.reports().stream().filter(module::standsOut)
            .sorted(Comparator.comparingInt((ChunkReport r) -> -module.score(r)).thenComparingDouble(r -> away(r, me.x, me.z))).limit(MOST).toList();
    }

    private static double away(ChunkReport r, double x, double z) {
        return Math.hypot(r.x * 16 + 8 - x, r.z * 16 + 8 - z);
    }

    private void ranking(Ui ui, float x, float y, float w, float h) {
        if (ranked.isEmpty()) {
            boolean busy = UnityClient.get().world.waiting() > 4;
            Page.empty(ui, busy ? "Still looking" : "Nothing stands out", busy ? "Chunks turn up here as soon as one scores high enough." : "No chunk here has any of the signs Sus Chunk looks for. Its settings say which.", x, y, w, h);
            return;
        }
        Canvas c = ui.c;
        ChunkSleuth module = UnityClient.get().modules.get(ChunkSleuth.class);
        var me = UnityClient.mc().player.position();
        float each = 33, at = ui.beginScroll("sleuth/ranking", x, y, w, h - 6);
        for (int i = 0; i < ranked.size(); i++) {
            ChunkReport r = ranked.get(i);
            float ry = at + 2 + i * each, rx = x + 8, rw = w - 20;
            if (!c.visible(rx, ry, rw, each)) continue;
            String id = "sleuth/rank/" + i;
            var red = module.mark(r);
            int worth = module.score(r);
            if (ui.click(id, rx, ry, rw, each - 3)) page.open(r.x, r.z);
            ui.entry(id, page.chosen != null && page.chosen[0] == r.x && page.chosen[1] == r.z, rx, ry, rw, each - 3);
            c.textCentered(Face.MONO, 8, String.valueOf(i + 1), rx + 12, ry + 15, Theme.text2());
            float score = c.width(Face.SEMIBOLD, 10, String.valueOf(worth)), room = rw - 44 - score;
            c.textMid(Face.SEMIBOLD, 8.4f, c.fit(Face.SEMIBOLD, 8.4f, red != null ? red.words() : r.evidence.isEmpty() ? r.classification.label : r.evidence.getFirst().title(), room), rx + 24, ry + 9, Theme.text());
            c.textMid(Face.REGULAR, 7.3f, c.fit(Face.REGULAR, 7.3f, Format.distance(away(r, me.x, me.z)) + "  \u00b7  " + (r.x * 16 + 8) + ", " + (r.z * 16 + 8), room), rx + 24, ry + 18.5f, Theme.text2());
            c.textRight(Face.SEMIBOLD, 10, String.valueOf(worth), rx + rw - 9, ry + 13, Theme.mix(r.classification.color, Theme.text(), 0.3f));
            float bw = rw - 33;
            c.rect(rx + 24, ry + 25, bw, 1.6f, 0.8f, Theme.veil(0.08f));
            c.gradientH(rx + 24, ry + 25, bw * ui.ease(id + "/bar", worth / 100f, 9), 1.6f, 0.8f, Theme.fade(r.classification.color, 0.5f), r.classification.color);
        }
        ui.endScroll(x, y, w, h - 6, ranked.size() * each + 6);
    }

    /** Back to one chunk, for whoever opens it from somewhere else. */
    void single() {
        view = 0;
    }

    /** Tunnels, shafts and rooms from above, once a block is large enough to see them. */
    static void digs(Canvas c, MapView.Place place) {
        if (place.zoom() < 0.7) return;
        for (Dig d : UnityClient.get().world.region().digs()) {
            int[] b = d.box();
            float px = place.x(b[0]), py = place.y(b[2]), pw = Math.max(1.5f, place.size(b[3] - b[0] + 1)), ph = Math.max(1.5f, place.size(b[5] - b[2] + 1));
            if (!c.visible(px, py, pw, ph)) continue;
            c.rect(px - 0.75f, py - 0.75f, pw + 1.5f, ph + 1.5f, 0.75f, 0xB0080B12);
            c.rect(px, py, pw, ph, 0.5f, 0xFFFF9A3D);
        }
    }

    private void detail(Ui ui, ChunkReport r, float x, float y, float w, float h) {
        Canvas c = ui.c;
        float at = ui.beginScroll("world/detail", x, y + 1, w, h - 30), start = at, ix = x + 12, iw = w - 26;
        c.textMid(Face.SEMIBOLD, 10.5f, "Chunk " + r.x + ", " + r.z, ix, at + 15, Theme.text());
        if (page.chosen != null && ui.icon("detail/me", "navigation", ix + iw - 6, at + 15, 9, "Follow the chunk you're in")) page.chosen = null;
        if (ui.icon("detail/history", "history", ix + iw - 22, at + 15, 9, "Its history")) page.search(r.x + ", " + r.z);
        c.textMid(Face.MONO, 7.2f, "x " + r.x * 16 + " to " + (r.x * 16 + 15) + "   z " + r.z * 16 + " to " + (r.z * 16 + 15), ix, at + 27, Theme.text2());
        at += 37;
        c.rect(ix, at, iw, 24, 8, Theme.alpha(r.classification.color, 0x26));
        c.stroke(ix, at, iw, 24, 8, 0.5f, Theme.alpha(r.classification.color, 0x66));
        ui.label(Face.SEMIBOLD, 8.8f, r.classification.label, ix + 8, at + 12, Theme.mix(r.classification.color, Theme.text(), 0.35f));
        c.textRight(Face.MONO, 11, String.valueOf(r.score), ix + iw - 8, at + 12, Theme.text());
        at += 30;
        at += c.wrapped(Face.REGULAR, 8, r.explanation, ix, at, iw, 10.5f, Theme.text2()) + 8;
        at += found(ui, r, ix, at, iw);
        at += shapes(ui, r, ix, at, iw);
        at += Page.caption(ui, "What it's made of, by height", ix, at) + 1;
        at += Strata.draw(ui, ix, at, iw, r) + 7;
        at += terrain(ui, r, ix, at, iw);
        at += visits(ui, r, ix, at, iw);
        at += common(ui, r, ix, at, iw);
        ui.endScroll(x, y + 1, w, h - 30, at - start + 8);
        int[] pinned = page.pinned;
        boolean same = pinned != null && pinned[0] == r.x && pinned[1] == r.z;
        float half = (w - 30) / 2;
        if (ui.button("detail/pin", same ? "Pinned" : "Pin to compare", x + 12, y + h - 24, half, 17)) page.pinned = same ? null : new int[] {r.x, r.z};
        if (ui.button("detail/wp", "Waypoint", x + 18 + half, y + h - 24, half, 17)) WorldPage.waypoint("Chunk " + r.x + ", " + r.z, r.x * 16 + 8, (int) r.surface.mean(), r.z * 16 + 8);
    }

    private static float found(Ui ui, ChunkReport r, float x, float y, float w) {
        if (r.evidence.isEmpty()) return 0;
        Canvas c = ui.c;
        float at = y + Page.caption(ui, "What was found", x, y);
        for (Evidence e : r.evidence) {
            c.circle(x + 2.5f, at + 6, 2, e.weight() > 0 ? r.classification.color : Theme.disabled());
            c.textMid(Face.SEMIBOLD, 8, c.fit(Face.SEMIBOLD, 8, e.title(), w - 40), x + 9, at + 6, Theme.text());
            c.textRight(Face.MONO, 7.5f, Math.round(e.confidence() * 100) + "%", x + w, at + 6, Theme.text2());
            at += 12;
            at += c.wrapped(Face.REGULAR, 7.5f, e.detail(), x + 9, at, w - 9, 9.5f, Theme.text2()) + 5;
        }
        return at + 4 - y;
    }

    /** Every shape somebody dug here and every block only players place, each with its place. */
    private static float shapes(Ui ui, ChunkReport r, float x, float y, float w) {
        float at = y;
        if (!r.digs.isEmpty()) {
            at += Page.caption(ui, r.digs.size() == 1 ? "Dug here" : "Dug here, " + r.digs.size() + " shapes", x, at);
            for (int i = 0; i < Math.min(8, r.digs.size()); i++) {
                Dig d = r.digs.get(i);
                int[] b = d.box();
                at += place(ui, "detail/dig/" + i, Ui.cased(d.words()), 0xFFFF9A3D, Math.floorDiv(b[0] + b[3], 2), b[1], Math.floorDiv(b[2] + b[5], 2), x, at, w);
            }
            at += 6;
        }
        if (!r.spots.isEmpty()) {
            at += Page.caption(ui, "Placed by hand", x, at);
            for (int i = 0; i < Math.min(8, r.spots.size()); i++) {
                ChunkReport.Spot s = r.spots.get(i);
                at += place(ui, "detail/spot/" + i, Format.block(s.block()), ChunkReport.Part.BUILT.color, s.x(), s.y(), s.z(), x, at, w);
            }
            if (r.spots.size() > 8) at += Page.row(ui, "and more", String.valueOf(r.spots.size() - 8), x, at, w, Theme.text2());
            at += 6;
        }
        return at - y;
    }

    private static float place(Ui ui, String id, String what, int color, int px, int py, int pz, float x, float y, float w) {
        Canvas c = ui.c;
        c.rect(x, y + 3.5f, 5, 5, 1.5f, color);
        String where = px + ", " + py + ", " + pz;
        float tw = c.width(Face.MONO, 7.5f, where);
        c.textMid(Face.REGULAR, 7.8f, c.fit(Face.REGULAR, 7.8f, what, w - tw - 28), x + 9, y + 6, Theme.text());
        c.textMid(Face.MONO, 7.5f, where, x + w - 12 - tw, y + 6, Theme.text2());
        if (ui.icon(id, "map-pin", x + w - 4, y + 6, 7.5f, "Save a waypoint")) WorldPage.waypoint(what, px, py, pz);
        return 12.5f;
    }

    private static float terrain(Ui ui, ChunkReport r, float x, float y, float w) {
        float at = y + Page.caption(ui, "Terrain", x, y);
        at += Page.row(ui, "Ground height", r.surface.min() + " to " + r.surface.max() + ", mean " + Format.number(r.surface.mean(), 1), x, at, w);
        at += Page.row(ui, "Roughness", Format.number(r.surface.roughness(), 2), x, at, w);
        at += Page.row(ui, "Open underground", Format.number(r.caves * 100, 1) + "%", x, at, w);
        at += Page.row(ui, "Ore blocks", r.obfuscated ? "hidden by the server" : String.valueOf(r.oreTotal()), x, at, w);
        return at + 6 - y;
    }

    /** Yours and other people's time here. */
    private static float visits(Ui ui, ChunkReport r, float x, float y, float w) {
        WorldIntel world = UnityClient.get().world;
        ExploredLog.Seen seen = world.explored() == null ? null : world.explored().get(r.x, r.z);
        Exposure e = r.exposure;
        float at = y + Page.caption(ui, "Over time", x, y);
        if (seen != null) {
            at += Page.row(ui, "First seen", Format.ago(seen.first()), x, at, w);
            at += Page.row(ui, "Your visits", String.valueOf(seen.visits()), x, at, w);
        }
        at += Page.row(ui, "Kept loaded by others", e.known() ? e.atLeast() < 60 ? "no sign of it" : "at least " + Exposure.words(e.atLeast()) : "no plants to tell by", x, at, w);
        at += Page.row(ui, "Changes seen live", String.valueOf(r.activity), x, at, w);
        at += Page.row(ui, "Since your last visit", r.changes == null ? "nothing to compare" : r.changes.total() == 0 ? "unchanged" : "+" + r.changes.placed() + "  -" + r.changes.removed() + "  ~" + r.changes.replaced(), x, at, w);
        if (r.changes != null && !r.changes.mined().isEmpty()) at += Page.row(ui, "Ore that's gone", ChunkAnalyzer.mined(r.changes.mined()), x, at, w);
        at += Page.row(ui, "Looked at", Format.ago(r.time), x, at, w);
        return at + 6 - y;
    }

    private static float common(Ui ui, ChunkReport r, float x, float y, float w) {
        Canvas c = ui.c;
        float at = y + Page.caption(ui, "Most common blocks", x, y);
        List<Map.Entry<String, Integer>> top = r.blocks.entrySet().stream().filter(e -> !e.getKey().endsWith("air")).sorted(Comparator.comparingInt(e -> -e.getValue())).limit(8).toList();
        int most = top.isEmpty() ? 1 : top.getFirst().getValue();
        for (Map.Entry<String, Integer> e : top) {
            c.textMid(Face.REGULAR, 7.5f, c.fit(Face.REGULAR, 7.5f, Format.block(e.getKey()), w * 0.46f), x, at + 5, Theme.text2());
            float bw = w * 0.54f - 40;
            c.rect(x + w * 0.46f + 6, at + 3.5f, Math.max(2, bw * e.getValue() / most), 3, 1.5f, Theme.accent());
            c.textRight(Face.MONO, 7.5f, Format.count(e.getValue()), x + w, at + 5, Theme.text());
            at += 11.5f;
        }
        return at - y;
    }
}
