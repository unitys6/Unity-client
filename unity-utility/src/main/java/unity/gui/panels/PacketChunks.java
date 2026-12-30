package unity.gui.panels;

import java.util.List;
import unity.UnityClient;
import unity.gui.components.MapView;
import unity.gui.components.Plot;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.networking.sense.ChunkTraffic;
import unity.networking.sense.Correlation;
import unity.networking.sense.PacketKind;
import unity.networking.sense.PacketKind.Group;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.utils.Format;
import unity.world.mapping.MapPainter;

/** PacketSense's third tab: which chunks are talked about, and for each what was sent next to what's only worked out. */
final class PacketChunks {
    private static final List<String> SHADES = List.of("Terrain updates", "Entities", "Changes by nobody");
    private final PacketsPage page;
    private final MapView map = new MapView();
    private int shade;
    private int[] chosen;
    private Correlation known;
    private long knownAt;

    PacketChunks(PacketsPage page) {
        this.page = page;
    }

    void look(int x, int z) {
        chosen = new int[] {x, z};
        map.look(x * 16 + 8, z * 16 + 8);
    }

    void closed() {
        map.close();
    }

    void draw(Ui ui, float x, float y, float w, float h) {
        var mc = UnityClient.mc();
        if (mc.player == null) {
            Page.empty(ui, "No world to look at", "Join a world first.", x, y, w, h);
            return;
        }
        ChunkTraffic traffic = UnityClient.get().packets.traffic;
        float side = Math.min(250, w * 0.42f), mw = w - side - 10;
        shade = ui.segmented("traffic/shade", SHADES, shade, x, y, mw, 17);
        int[] at = chosen != null ? chosen : new int[] {mc.player.chunkPosition().x, mc.player.chunkPosition().z};
        double high = Math.log1p(traffic.busiest());
        int[] hit = map.draw(ui, "traffic/map", x, y + 22, mw, h - 22 - 16, MapPainter.Mode.SURFACE, (cx, cz, report) -> color(traffic.get(cx, cz), high), at, true);
        if (hit != null && hit[2] == 0) chosen = hit;
        legend(ui, x, y + h - 6, mw);
        long now = System.currentTimeMillis();
        if (known == null || known.x() != at[0] || known.z() != at[1] || now - knownAt > 500) {
            known = Correlation.of(at[0], at[1]);
            knownAt = now;
        }
        Page.card(ui, x + mw + 10, y, side, h);
        detail(ui, known, x + mw + 10, y, side, h);
    }

    private int main() {
        return shade == 1 ? Group.ENTITIES.color : shade == 2 ? 0xFFF5B83D : Group.TERRAIN.color;
    }

    /** Darker to lighter with the amount, by powers. */
    private int color(ChunkTraffic.Entry e, double high) {
        if (e == null) return 0;
        long n = switch (shade) {
            case 0 -> e.count(PacketKind.BLOCK) + e.count(PacketKind.SECTION);
            case 1 -> e.count(Group.ENTITIES);
            default -> e.bursts.stream().filter(b -> b.who == ChunkTraffic.Who.NOBODY).mapToInt(b -> b.changes).sum();
        };
        return n == 0 ? 0 : MapView.ramp(main(), Math.log1p(n) / Math.max(1, high));
    }

    private void legend(Ui ui, float x, float y, float w) {
        String text = switch (shade) {
            case 0 -> "Block and light updates this session";
            case 1 -> "Entity packets this session";
            default -> "Blocks changed with nobody in view near them";
        };
        MapView.key(ui, main(), "few", "many", text, x, y, w);
    }

    private void detail(Ui ui, Correlation k, float x, float y, float w, float h) {
        Canvas c = ui.c;
        float ix = x + 12, iw = w - 26, at = ui.beginScroll("traffic/detail", x, y + 1, w, h - 30), start = at;
        c.textMid(Face.SEMIBOLD, 10.5f, "Chunk " + k.x() + ", " + k.z(), ix, at + 15, Theme.text());
        if (chosen != null && ui.icon("traffic/me", "navigation", ix + iw - 6, at + 15, 9, "Follow the chunk you're in")) {
            chosen = null;
            map.follow();
        }
        at += 27;
        at += history(ui, k.traffic(), ix, at, iw);
        at += section(ui, "What the server sent", "Seen for certain", k.sent(), ix, at, iw);
        if (!k.feed().isEmpty()) at += section(ui, "Your own server's reports", "From the feed set in DeepScan", k.feed(), ix, at, iw);
        at += section(ui, "What it may mean", "Worked out, never seen", k.guessed(), ix, at, iw);
        ui.endScroll(x, y + 1, w, h - 30, at - start + 4);
        if (ui.button("traffic/packets", "Packets of this chunk", x + 12, y + h - 24, w - 24, 17)) page.packets(k.x(), k.z());
    }

    private static float section(Ui ui, String title, String what, List<Correlation.Line> lines, float x, float y, float w) {
        Canvas c = ui.c;
        float at = y, used = ui.label(Face.SEMIBOLD, 8, title, x, at + 5, Theme.text());
        c.textMid(Face.REGULAR, 7.2f, c.fit(Face.REGULAR, 7.2f, what, w - used - 8), x + used + 7, at + 5, Theme.faint());
        at += 13;
        if (lines.isEmpty()) {
            c.textMid(Face.REGULAR, 7.8f, "Nothing", x, at + 5, Theme.text2());
            at += 13;
        }
        for (Correlation.Line line : lines) {
            float top = at;
            c.icon(line.icon(), x + 4.5f, at + 6, 8.5f, line.color());
            String when = line.time() == 0 ? "" : Format.ago(line.time());
            float tw = c.width(Face.REGULAR, 7, when);
            c.textMid(Face.SEMIBOLD, 7.9f, c.fit(Face.SEMIBOLD, 7.9f, line.title(), w - 14 - tw - 5), x + 14, at + 6, Theme.text());
            c.textRight(Face.REGULAR, 7, when, x + w, at + 6, Theme.text2());
            at += 12;
            if (!line.detail().isEmpty()) at += c.wrapped(Face.REGULAR, 7.4f, line.detail(), x + 14, at, w - 14, 9.4f, Theme.text2());
            at += 5;
            if (at - top < 12) at = top + 12;
        }
        return at + 5 - y;
    }

    /** When the chunk was here and when its blocks changed, on one line of time from its first packet until now. */
    private static float history(Ui ui, ChunkTraffic.Entry e, float x, float y, float w) {
        if (e == null || e.first == 0 && e.spans.isEmpty()) return 0;
        Canvas c = ui.c;
        long now = System.currentTimeMillis(), from = e.spans.isEmpty() ? e.first : e.first == 0 ? e.spans.getFirst().from() : Math.min(e.first, e.spans.getFirst().from()), span = Math.max(10_000, now - from);
        float at = y + Page.caption(ui, "This session", x, y);
        c.rect(x, at, w, 7, 2, Theme.veil(0.05f));
        for (ChunkTraffic.Span s : e.spans) {
            float a = x + w * (s.from() - from) / span, b = x + w * ((s.to() == 0 ? now : s.to()) - from) / span;
            c.rect(a, at, Math.max(1, b - a), 7, 2, Theme.fade(Group.TERRAIN.color, 0.55f));
            if (ui.over(a - 1, at - 1, Math.max(3, b - a + 2), 9)) ui.tooltip("Here from " + Plot.clock(s.from(), true) + (s.to() == 0 ? " until now" : " to " + Plot.clock(s.to(), true)));
        }
        at += 9;
        c.rect(x, at, w, 7, 2, Theme.veil(0.05f));
        for (ChunkTraffic.Burst b : e.bursts) {
            float a = x + w * (b.from - from) / span, z = x + w * (b.to - from) / span;
            c.rect(a, at, Math.max(1.5f, z - a), 7, 1, b.who == ChunkTraffic.Who.NOBODY ? 0xFFF5B83D : Theme.text2());
            if (ui.over(a - 2, at - 1, Math.max(4, z - a + 4), 9)) ui.tooltip(b.changes + (b.changes == 1 ? " block" : " blocks") + " changed at " + Plot.clock(b.from, true) + ": " + b.blocks());
        }
        at += 12;
        c.textMid(Face.MONO, 6.6f, Plot.clock(from, true), x, at, Theme.text2());
        c.textRight(Face.MONO, 6.6f, "now", x + w, at, Theme.text2());
        float mid = x + w / 2;
        c.rect(mid - 46, at - 2, 5, 4, 1, Theme.fade(Group.TERRAIN.color, 0.55f));
        c.textMid(Face.REGULAR, 7, "loaded", mid - 38, at, Theme.text2());
        c.rect(mid + 2, at - 2, 5, 4, 1, 0xFFF5B83D);
        c.textMid(Face.REGULAR, 7, "blocks changed", mid + 10, at, Theme.text2());
        return at + 13 - y;
    }
}
