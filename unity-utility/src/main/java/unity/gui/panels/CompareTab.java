package unity.gui.panels;

import java.util.List;
import unity.UnityClient;
import unity.gui.components.MapView;
import unity.gui.components.Strata;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.utils.Format;
import unity.world.WorldIntel;
import unity.world.analysis.ChunkAnalyzer;
import unity.world.analysis.ChunkComparison;
import unity.world.analysis.ChunkReport;
import unity.world.mapping.MapPainter.Mode;

/** Two chunks side by side, or one chunk now and on your last visit. */
final class CompareTab {
    private static final List<String> WITH = List.of("Another chunk", "Your last visit");
    private final WorldPage page;
    private int with;

    CompareTab(WorldPage page) {
        this.page = page;
    }

    void draw(Ui ui, float x, float y, float w, float h) {
        WorldIntel world = UnityClient.get().world;
        int[] now = page.chunk(), pinned = page.pinned;
        float mw = Math.min(250, w * 0.42f), sx = x + mw + 10, sw = w - mw - 10;
        with = ui.segmented("compare/with", WITH, with, x, y, mw, 17);
        boolean time = with == 1;
        int[] hit = page.map.draw(ui, "world/map", x, y + 22, mw, h - 22 - (time ? 0 : 24), time ? Mode.CHANGES : Mode.SURFACE, time ? null : MapView.SUSPICION, now, true);
        if (hit != null && hit[2] == 0) page.chosen = hit;
        if (!time && ui.button("compare/pin", "Pin chunk " + now[0] + ", " + now[1], x, y + h - 18, mw, 18)) page.pinned = now.clone();
        Page.card(ui, sx, y, sw, h);
        ChunkReport b = world.report(now[0], now[1]);
        if (time) {
            ChunkReport a = world.earlier(now[0], now[1]);
            if (b == null) Page.empty(ui, "Chunk " + now[0] + ", " + now[1], "Not analysed yet.", sx, y, sw, h);
            else if (b.changes == null) Page.empty(ui, "Nothing to compare", "This is your first look at this chunk. What you see now is kept for your next visit.", sx, y, sw, h);
            else if (a == null) Page.empty(ui, "Unchanged", "Exactly as you left it " + Format.ago(b.changes.since()) + ".", sx, y, sw, h);
            else sides(ui, a, b, Format.ago(a.time), "now", b.changes, sx, y, sw, h);
            return;
        }
        ChunkReport a = pinned == null ? null : world.report(pinned[0], pinned[1]);
        if (a == null || b == null || a == b) {
            Page.empty(ui, a == null ? "Pin a chunk" : "Choose a second chunk", a == null ? "Choose a chunk on the map and pin it, then choose another to set beside it." : "Click a chunk on the map to compare it with " + pinned[0] + ", " + pinned[1] + ".", sx, y, sw, h);
            return;
        }
        sides(ui, a, b, a.x + ", " + a.z, b.x + ", " + b.z, null, sx, y, sw, h);
    }

    private static void sides(Ui ui, ChunkReport a, ChunkReport b, String nameA, String nameB, ChunkReport.Changes changes, float x, float y, float w, float h) {
        Canvas c = ui.c;
        ChunkComparison.Side side = ChunkComparison.compare(a, b);
        float left = x + w - 92, right = x + w - 14;
        c.textMid(Face.SEMIBOLD, 10, changes == null ? Math.round(side.similarity() * 100) + "% alike" : Format.count(changes.total()) + (changes.total() == 1 ? " block changed" : " blocks changed"), x + 12, y + 15, Theme.text());
        c.textRight(Face.SEMIBOLD, 8.5f, nameA, left, y + 15, Theme.accent2());
        c.textRight(Face.SEMIBOLD, 8.5f, nameB, right, y + 15, Theme.text());
        ui.rule(x + 12, y + 26, w - 24);
        float at = ui.beginScroll("compare/rows", x, y + 28, w, h - 30), start = at;
        at += 6;
        if (changes != null) {
            float iw = w - 26;
            at += Page.row(ui, "Added", Format.count(changes.placed()), x + 12, at, iw);
            at += Page.row(ui, "Removed", Format.count(changes.removed()), x + 12, at, iw);
            at += Page.row(ui, "Swapped", Format.count(changes.replaced()), x + 12, at, iw);
            if (!changes.mined().isEmpty()) at += Page.row(ui, "Ore that's gone", ChunkAnalyzer.mined(changes.mined()), x + 12, at, iw);
            int[] box = changes.box();
            if (box != null) at += Page.row(ui, "Between", box[0] + ", " + box[1] + ", " + box[2] + "  and  " + box[3] + ", " + box[4] + ", " + box[5], x + 12, at, iw);
            at += 7;
        }
        at += Page.caption(ui, changes == null ? "Made of, by height: " + nameA + " and " + nameB : "Made of, by height: then and now", x + 12, at) + 1;
        at += Strata.draw(ui, x + 12, at, w - 26, a, b) + 8;
        for (ChunkComparison.Row r : side.rows()) {
            // The bar says how much the two differ.
            c.rect(x + 12, at + 12, (w - 24) * (float) Math.min(1, r.difference()), 1.5f, 0.75f, Theme.alpha(Theme.accent(), 0x90));
            c.textMid(Face.REGULAR, 8.5f, r.label(), x + 12, at + 5, Theme.text2());
            c.textRight(Face.MONO, 8.5f, r.left(), left, at + 5, Theme.text());
            c.textRight(Face.MONO, 8.5f, r.right(), right, at + 5, Theme.text());
            at += 19;
        }
        ui.endScroll(x, y + 28, w, h - 30, at - start + 6);
    }
}
