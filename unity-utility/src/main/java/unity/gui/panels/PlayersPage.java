package unity.gui.panels;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import unity.UnityClient;
import unity.core.Session;
import unity.gui.components.ColorPicker;
import unity.gui.components.Progress;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.modules.exploration.DeepScan;
import unity.players.PlayerRecord;
import unity.players.Source;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.utils.Format;

/** DeepScan's record of players. */
public final class PlayersPage extends Page {
    private static final List<String> SORTS = List.of("Latest", "Nearest", "Name");
    private String filter = "";
    private int sort, only, tab;
    private final PredictionsView predictions = new PredictionsView();
    private final UndergroundView underground = new UndergroundView();
    private PlayerRecord chosen;

    public PlayersPage() {
        super("DeepScan", "users", "players", "predictions", "underground");
    }

    @Override
    public void show(String id) {
        tab = Math.max(0, ids.indexOf(id));
    }

    @Override
    public void closed() {
        predictions.closed();
        underground.closed();
    }

    @Override
    public String about() {
        return switch (tab) {
            case 1 -> "Where players are likely to be, how sure that is, and why";
            case 2 -> "What the server sent from below ground, and what it hints at";
            default -> "Players the server has shown you, and where you last saw them";
        };
    }

    private static double distance(PlayerRecord r) {
        PlayerRecord.Point p = r.position(client().players.source(r), System.currentTimeMillis());
        var me = UnityClient.mc().player;
        return p == null || me == null || !p.dimension().equals(client().session.dimension()) ? Double.MAX_VALUE : Math.hypot(p.x() - me.getX(), p.z() - me.getZ());
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        Canvas c = ui.c;
        DeepScan module = client().modules.get(DeepScan.class);
        float used = ui.labelWidth(Face.SEMIBOLD, 7.8f, "Watching");
        ui.label(Face.SEMIBOLD, 7.8f, "Watching", x + w - 34 - used, y + 10, Theme.text2());
        if (ui.moonSwitch("deepscan/on", module.isEnabled(), x + w - 27, y + 3)) module.toggle();
        int hints = client().underground.clues().size();
        int[] counts = {some(client().players.all().size()), some(client().predictions.all().size()), some(hints)};
        int next = ui.pills("deepscan/tabs", List.of("Players", "Predictions", "Underground"), counts, tab, x, y, w - used - 190);
        if (module.isEnabled()) Progress.draw(ui, x + w - 48 - used, y + 10);
        if (next != tab) {
            tab = next;
            client().layout.page = ids.get(tab);
        }
        y += 28;
        h -= 28;
        if (tab == 1) {
            predictions.draw(ui, module, x, y, w, h);
            return;
        }
        if (tab == 2) {
            underground.draw(ui, module, x, y, w, h);
            return;
        }
        float side = Math.min(240, w * 0.42f), lw = w - side - 10;
        filter = ui.textField("players/filter", filter, "Find a player", x, y, lw * 0.36f, 18, 20, "search");
        sort = ui.segmented("players/sort", SORTS, sort, x + lw * 0.36f + 6, y, lw * 0.4f, 18);
        ui.chip("players/friends", "Friends", only == 1, x + lw * 0.76f + 14, y + 1.5f, () -> only = 1 - only);
        String wanted = filter.strip().toLowerCase(Locale.ROOT);
        List<PlayerRecord> shown = client().players.all().stream().filter(r -> r.name.toLowerCase(Locale.ROOT).contains(wanted) && (only == 0 || r.friend)).sorted(switch (sort) {
            case 1 -> Comparator.comparingDouble(PlayersPage::distance);
            case 2 -> Comparator.comparing((PlayerRecord r) -> r.name, String.CASE_INSENSITIVE_ORDER);
            default -> Comparator.comparingLong((PlayerRecord r) -> r.direct() ? Long.MIN_VALUE : r.last() == null ? 0 : -r.last().time());
        }).toList();
        float ly = y + 25, lh = h - 25 - 14;
        if (shown.isEmpty()) {
            boolean none = client().players.all().isEmpty();
            var connection = UnityClient.mc().getConnection();
            int online = connection == null ? 0 : connection.getOnlinePlayers().size() - 1;
            String text = !none ? "No player here has that in their name." : !module.isEnabled() ? "DeepScan is off, so nobody is being noticed."
                : online > 0 ? (online == 1 ? "One other player is" : online + " other players are") + " online, but none has come near you. The server only shows you players within its own range; they're listed here as soon as it does." : "Nobody else is online.";
            empty(ui, none ? module.isEnabled() ? "Nobody in view yet" : "Not watching" : "Nobody matches", text, x, ly, lw, lh - 30);
            if (none && !module.isEnabled() && ui.button("players/on", "Turn DeepScan on", x + lw / 2 - 60, ly + lh / 2 + 24, 120, 19, Theme.accent())) module.toggle();
        } else {
            float at = ui.beginScroll("players/list", x, ly, lw, lh);
            for (int i = 0; i < shown.size(); i++) line(ui, shown.get(i), x, at + i * 27, lw - 9);
            ui.endScroll(x, ly, lw, lh, shown.size() * 27);
        }
        // What the colours mean, always in sight.
        float lx = x;
        for (Source s : Source.values()) {
            c.circle(lx + 3, y + h - 5, 2.5f, s.color);
            float tw = c.textMid(Face.REGULAR, 7.5f, s.label, lx + 9, y + h - 5, Theme.text2());
            if (ui.over(lx, y + h - 11, tw + 10, 12)) ui.tooltip(s.meaning);
            lx += tw + 20;
        }
        String problem = client().players.feedProblem();
        if (problem != null) c.textMid(Face.REGULAR, 7.5f, c.fit(Face.REGULAR, 7.5f, problem, x + lw - lx), lx, y + h - 5, 0xFFF5B83D);
        card(ui, x + lw + 10, y, side, h);
        if (chosen == null || !client().players.all().contains(chosen)) {
            chosen = null;
            empty(ui, "Choose a player", "Notes, colours, alerts and where they've been.", x + lw + 10, y, side, h);
        } else {
            detail(ui, chosen, x + lw + 10, y, side, h);
        }
    }

    /** Zeros aren't worth showing. */
    private static int some(int n) {
        return n == 0 ? -1 : n;
    }

    private void line(Ui ui, PlayerRecord r, float x, float y, float w) {
        Canvas c = ui.c;
        if (!c.visible(x, y, w, 25)) return;
        String id = "player/" + r.uuid;
        if (ui.click(id, x, y, w, 25)) chosen = r;
        Source source = client().players.source(r);
        PlayerRecord.Point p = r.position(source, System.currentTimeMillis());
        ui.entry(id, r == chosen, x, y, w, 25);
        if (source == Source.DIRECT) c.glow(x + 12, y + 12.5f, 9, Theme.alpha(source.color, 0x60));
        c.circle(x + 12, y + 12.5f, 3, source.color);
        float nw = c.textMid(Face.SEMIBOLD, 9, r.name, x + 22, y + 8.5f, r.color != 0 ? r.color : Theme.text());
        if (r.friend) c.icon("heart", x + 22 + nw + 8, y + 8.5f, 7, 0xFF5DE8D4);
        String when = source == Source.DIRECT ? "In view" : p == null ? "Noted" : source.label + ", " + Format.ago(p.time());
        c.textMid(Face.REGULAR, 7.5f, when + (r.note.isEmpty() ? "" : "   " + c.fit(Face.REGULAR, 7.5f, r.note, w - 150)), x + 22, y + 18, Theme.text2());
        c.textRight(Face.MONO, 8, DeepScan.where(p), x + w - 9, y + 12.5f, Theme.text());
    }

    private void detail(Ui ui, PlayerRecord r, float x, float y, float w, float h) {
        Canvas c = ui.c;
        long now = System.currentTimeMillis();
        Source source = client().players.source(r);
        PlayerRecord.Point p = r.position(source, now);
        float ix = x + 12, iw = w - 26, at = ui.beginScroll("player/detail", x, y + 1, w, h - 30), start = at;
        c.textMid(Face.SEMIBOLD, 11, r.name, ix, at + 15, Theme.text());
        ColorPicker.swatch(ui, "player/color", r.color != 0 ? r.color : Theme.text(), ix + iw - 26, at + 8, argb -> {
            r.color = argb | 0xFF000000;
            client().players.changed();
        });
        at += 28;
        c.rect(ix, at, iw, 17, 7, Theme.alpha(source.color, 0x24));
        c.stroke(ix, at, iw, 17, 7, 0.5f, Theme.alpha(source.color, 0x60));
        ui.label(Face.SEMIBOLD, 8, source.label, ix + 8, at + 8.5f, Theme.mix(source.color, Theme.text(), 0.3f));
        at += 21;
        at += c.wrapped(Face.REGULAR, 7.5f, source.meaning + (source == Source.INFERRED || source == Source.LOCATED ? ". Could be off by " + Math.round(r.uncertainty(now)) + " m" : "") + ".", ix, at, iw, 9.5f, Theme.text2()) + 6;
        if (p != null) {
            at += row(ui, "Position", Format.coords(p.x(), p.y(), p.z()), ix, at, iw);
            at += row(ui, "Dimension", Session.dimensionName(p.dimension()), ix, at, iw);
            at += row(ui, "From you", DeepScan.where(p), ix, at, iw);
        }
        at += row(ui, "Seen", r.sightings == 1 ? "once" : r.sightings + " times", ix, at, iw);
        at += row(ui, "First seen", Format.ago(r.firstSeen), ix, at, iw);
        at += row(ui, "Watched for", Format.duration(r.observed), ix, at, iw);
        if (r.direct()) {
            if (r.health >= 0) at += row(ui, "Health", String.valueOf(Math.round(r.health)), ix, at, iw);
            at += row(ui, "Whereabouts", r.underground ? "Underground" : "In the open", ix, at, iw);
        }
        at += 7;
        ui.label(Face.SEMIBOLD, 8.2f, "Friend", ix, at + 7, Theme.text());
        if (ui.moonSwitch("player/friend", r.friend, ix + iw - 27, at)) {
            r.friend = !r.friend;
            client().players.changed();
        }
        at += 20;
        ui.label(Face.SEMIBOLD, 8.2f, "Alert when seen", ix, at + 7, Theme.text());
        if (ui.moonSwitch("player/alert", r.alert, ix + iw - 27, at)) {
            r.alert = !r.alert;
            client().players.changed();
        }
        at += 22;
        String note = ui.textField("player/note", r.note, "Add a note", ix, at, iw, 18, 120, "file-text");
        if (!note.equals(r.note)) {
            r.note = note;
            client().players.changed();
        }
        at += 26;
        List<PlayerRecord.Point> trail = r.trail().stream().filter(q -> q.dimension().equals(p == null ? "" : p.dimension())).toList();
        if (trail.size() > 1) {
            at += caption(ui, "Path in " + Session.dimensionName(p.dimension()), ix, at);
            path(ui, trail, r.color != 0 ? r.color : source.color, ix, at, iw, 96);
            at += 102;
        }
        ui.endScroll(x, y + 1, w, h - 30, at - start + 6);
        float half = (w - 30) / 2;
        if (ui.button("player/waypoint", "Waypoint", x + 12, y + h - 24, half, 17) && p != null) {
            client().waypoints.add(r.name, "Players", net.minecraft.core.BlockPos.containing(p.x(), p.y(), p.z()), p.dimension(), r.color != 0 ? r.color : source.color);
        }
        if (ui.button("player/forget", "Forget", x + 18 + half, y + h - 24, half, 17)) ui.confirm("Forget " + r.name + "?", "Their history, note and colour are deleted.", "Forget", true, () -> {
            client().players.forget(r);
            chosen = null;
        });
    }

    private static void path(Ui ui, List<PlayerRecord.Point> trail, int color, float x, float y, float w, float h) {
        Canvas c = ui.c;
        ui.well(x, y, w, h);
        double x0 = trail.stream().mapToDouble(PlayerRecord.Point::x).min().orElse(0), x1 = trail.stream().mapToDouble(PlayerRecord.Point::x).max().orElse(1);
        double z0 = trail.stream().mapToDouble(PlayerRecord.Point::z).min().orElse(0), z1 = trail.stream().mapToDouble(PlayerRecord.Point::z).max().orElse(1);
        double k = Math.min((w - 20) / Math.max(8, x1 - x0), (h - 20) / Math.max(8, z1 - z0));
        float ox = (float) (x + w / 2 - (x0 + x1) / 2 * k), oy = (float) (y + h / 2 - (z0 + z1) / 2 * k);
        for (int i = 1; i < trail.size(); i++) {
            PlayerRecord.Point a = trail.get(i - 1), b = trail.get(i);
            // Out of view for a while in between: not known, so drawn faint.
            boolean sure = b.time() - a.time() < 20_000 && Math.hypot(b.x() - a.x(), b.z() - a.z()) < 64;
            c.line((float) (ox + a.x() * k), (float) (oy + a.z() * k), (float) (ox + b.x() * k), (float) (oy + b.z() * k), 1.25f, Theme.fade(color, sure ? 0.35f + 0.65f * i / trail.size() : 0.12f));
        }
        PlayerRecord.Point end = trail.getLast();
        c.circle((float) (ox + end.x() * k), (float) (oy + end.z() * k), 2.5f, color);
        c.textMid(Face.REGULAR, 7, Math.round(Math.max(x1 - x0, z1 - z0)) + " m across, north up", x + 6, y + h - 7, Theme.faint());
    }
}
