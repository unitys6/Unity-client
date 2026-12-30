package unity.gui.panels;

import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import unity.UnityClient;
import unity.core.Session;
import unity.gui.components.MapView;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.modules.exploration.DeepScan;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.utils.Format;
import unity.world.mapping.MapPainter;
import unity.world.predictions.Prediction;
import unity.world.predictions.PredictionEngine;

/** DeepScan's Predictions tab: every guess with how sure it is, what it rests on, when, where, and how far off it could be. */
final class PredictionsView {
    private final Set<Prediction.Kind> hidden = EnumSet.noneOf(Prediction.Kind.class);
    private final MapView map = new MapView();
    private String chosen;
    private String looked;

    void draw(Ui ui, DeepScan module, float x, float y, float w, float h) {
        Canvas c = ui.c;
        List<Prediction> all = UnityClient.get().predictions.all(), shown = all.stream().filter(p -> !hidden.contains(p.kind())).toList();
        float cx = x;
        for (Prediction.Kind k : Prediction.Kind.values()) {
            long n = all.stream().filter(p -> p.kind() == k).count();
            cx += ui.chip("guess/" + k, k.label + (n > 0 ? "  " + n : ""), !hidden.contains(k), cx, y, () -> {
                if (!hidden.remove(k)) hidden.add(k);
            }) + 4;
        }
        y += 22;
        h -= 22;
        float side = Math.min(250, w * 0.46f), lw = w - side - 10, foot = 15;
        if (shown.isEmpty()) {
            Page.empty(ui, module.isEnabled() ? "Nothing to go on yet" : "DeepScan is off", module.isEnabled() ? "Predictions come from players who left your view, blocks people place, digging, and plants that grew while somebody kept a chunk loaded." : "Turn it on to work out where players are likely to be.", x, y, lw, h - foot);
        } else {
            float at = ui.beginScroll("guess/list", x, y, lw, h - foot);
            for (int i = 0; i < shown.size(); i++) line(ui, shown.get(i), x, at + i * 41, lw - 9);
            ui.endScroll(x, y, lw, h - foot, shown.size() * 41);
        }
        record(ui, x, y + h - 5, lw);
        Page.card(ui, x + lw + 10, y, side, h);
        Prediction p = shown.stream().filter(q -> q.id().equals(chosen)).findFirst().orElse(shown.isEmpty() ? null : shown.getFirst());
        if (p == null) Page.empty(ui, "No prediction chosen", "A prediction is never a sighting. It says how sure it is, and why.", x + lw + 10, y, side, h);
        else detail(ui, p, x + lw + 10, y, side, h);
    }

    /** How guesses turned out so far: the only fair measure of what they're worth. */
    private static void record(Ui ui, float x, float y, float w) {
        Collection<PredictionEngine.Outcome> outcomes = UnityClient.get().predictions.outcomes();
        long right = outcomes.stream().filter(PredictionEngine.Outcome::right).count();
        String text = outcomes.isEmpty() ? "Checked whenever a player who left comes back into view. None so far." : right + " of " + outcomes.size() + " players who came back were inside the circle.";
        ui.c.textMid(Face.REGULAR, 7.5f, ui.c.fit(Face.REGULAR, 7.5f, text, w), x, y, Theme.text2());
        if (!outcomes.isEmpty() && ui.over(x, y - 6, w, 12)) {
            PredictionEngine.Outcome last = outcomes.iterator().next();
            ui.tooltip("Last: " + last.name() + ", gone for " + Format.duration((long) (last.seconds() * 1000)) + ", came back " + Format.distance(last.off()) + " from the middle of a circle of " + Format.distance(last.radius()));
        }
    }

    private void line(Ui ui, Prediction p, float x, float y, float w) {
        Canvas c = ui.c;
        if (!c.visible(x, y, w, 39)) return;
        String id = "guess/" + p.id();
        if (ui.click(id, x, y, w, 38)) chosen = p.id();
        ui.entry(id, p.id().equals(chosen), x, y, w, 38);
        c.circle(x + 17, y + 19, 10, Theme.fade(p.kind().color, 0.14f));
        c.dashes(x + 17, y + 19, 10, 0.75f, Theme.fade(p.kind().color, 0.8f), (px, py) -> true);
        c.icon(p.kind().icon, x + 17, y + 19, 10, p.kind().color);
        c.textMid(Face.SEMIBOLD, 8.8f, c.fit(Face.SEMIBOLD, 8.8f, p.title(), w - 100), x + 34, y + 10, Theme.text());
        c.textMid(Face.REGULAR, 7.5f, (p.note() == null ? "" : p.note() + ", ") + Format.ago(p.time()), x + 34, y + 20.5f, Theme.text2());
        c.textRight(Face.MONO, 7.5f, Math.round(p.x()) + ", " + Math.round(p.z()) + " \u00b1 " + Format.distance(p.radius()), x + w - 9, y + 20.5f, Theme.text2());
        c.textRight(Face.SEMIBOLD, 8.5f, Math.round(p.confidence() * 100) + "%", x + w - 9, y + 10, Theme.mix(p.kind().color, Theme.text(), 0.25f));
        bar(ui, id + "/bar", (float) p.confidence(), p.kind().color, x + 34, y + 30, w - 43);
    }

    private static void bar(Ui ui, String id, float value, int color, float x, float y, float w) {
        ui.c.rect(x, y, w, 2, 1, Theme.veil(0.08f));
        ui.c.gradientH(x, y, Math.max(2, w * ui.ease(id, value, 9)), 2, 1, Theme.fade(color, 0.45f), color);
    }

    private void detail(Ui ui, Prediction p, float x, float y, float w, float h) {
        Canvas c = ui.c;
        if (!p.id().equals(looked)) {
            looked = p.id();
            map.look(p.x(), p.z());
        }
        float mh = Math.min(120, h * 0.34f);
        map.draw(ui, "guess/map", x + 5, y + 5, w - 10, mh, MapPainter.Mode.SURFACE, null, null, true);
        float top = y + mh + 6, room = h - mh - 6 - 30, ix = x + 12, iw = w - 26, at = ui.beginScroll("guess/detail", x, top, w, room), start = at;
        at += 6;
        c.textMid(Face.SEMIBOLD, 10.5f, c.fit(Face.SEMIBOLD, 10.5f, p.title(), iw), ix, at + 8, Theme.text());
        at += 19;
        c.rect(ix, at, iw, 17, 7, Theme.fade(p.kind().color, 0.14f));
        c.stroke(ix, at, iw, 17, 7, 0.5f, Theme.fade(p.kind().color, 0.4f));
        ui.label(Face.SEMIBOLD, 7.8f, "Prediction, not a sighting", ix + 8, at + 8.5f, Theme.mix(p.kind().color, Theme.text(), 0.35f));
        c.textRight(Face.MONO, 8.5f, Math.round(p.confidence() * 100) + "%", ix + iw - 8, at + 8.5f, Theme.text());
        at += 23;
        at += c.wrapped(Face.REGULAR, 8, p.summary(), ix, at, iw, 10.5f, Theme.text2()) + 5;
        at += Page.caption(ui, "What it rests on", ix, at);
        for (int i = 0; i < p.basis().size(); i++) {
            Prediction.Basis b = p.basis().get(i);
            c.textMid(Face.SEMIBOLD, 8, c.fit(Face.SEMIBOLD, 8, b.source(), iw - 44), ix, at + 5, Theme.text());
            if (b.share() > 0) bar(ui, "guess/basis/" + i, (float) Math.min(1, b.share()), p.kind().color, ix + iw - 38, at + 4, 38);
            at += 11;
            at += c.wrapped(Face.REGULAR, 7.5f, b.detail(), ix, at, iw, 9.5f, Theme.text2()) + 5;
        }
        at += Page.caption(ui, "Where and when", ix, at);
        at += Page.row(ui, "Around", p.heightKnown() ? Format.coords(p.x(), p.y(), p.z()) : Math.round(p.x()) + ", " + Math.round(p.z()), ix, at, iw);
        at += Page.row(ui, "Could be off by", Format.distance(p.radius()), ix, at, iw);
        at += Page.row(ui, "Dimension", Session.dimensionName(p.dimension()), ix, at, iw);
        at += Page.row(ui, "Goes by", Format.ago(p.time()), ix, at, iw);
        at += Page.row(ui, "From you", Format.distance(Math.hypot(p.x() - UnityClient.mc().player.getX(), p.z() - UnityClient.mc().player.getZ())), ix, at, iw);
        ui.endScroll(x, top, w, room, at - start + 6);
        float half = (w - 30) / 2;
        if (ui.button("guess/waypoint", "Waypoint", x + 12, y + h - 24, half, 17)) {
            UnityClient.get().waypoints.add(p.title(), "Predictions", BlockPos.containing(p.x(), p.heightKnown() ? p.y() : 64, p.z()), p.dimension(), p.kind().color);
        }
        if (ui.button("guess/copy", "Copy position", x + 18 + half, y + h - 24, half, 17)) UnityClient.mc().keyboardHandler.setClipboard(Math.round(p.x()) + " " + (p.heightKnown() ? Math.round(p.y()) : "~") + " " + Math.round(p.z()));
    }

    void closed() {
        map.close();
        looked = null;
    }
}
