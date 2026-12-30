package unity.gui.panels;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import unity.UnityClient;
import unity.gui.components.MapView;
import unity.gui.components.SettingRow;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.modules.world.CaveMapper;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.utils.Format;
import unity.world.WorldIntel;
import unity.world.mapping.ExploredLog;
import unity.world.mapping.MapPainter.Mode;
import unity.world.mapping.MapPainter;
import unity.world.mapping.MapTiles;

/** CaveMapper: the surface, one layer of the caves, the height of the ground, or what changed since last time. */
final class CaveTab {
    private static final List<String> SHOWS = List.of("Surface", "Caves", "Height", "Changes");
    /** Heights the layer's handle can go to. */
    private static final int LOWEST = -64, HIGHEST = 320;
    private static final int DAYS = 14;
    private final WorldPage page;
    private int[] discovered = new int[DAYS];
    private long since;
    private int counted = -1;

    CaveTab(WorldPage page) {
        this.page = page;
    }

    void draw(Ui ui, float x, float y, float w, float h) {
        CaveMapper module = UnityClient.get().modules.get(CaveMapper.class);
        WorldIntel world = UnityClient.get().world;
        float side = 184, mw = w - side - 10, foot = 16;
        Mode mode = module.mode.get();
        int next = ui.segmented("caves/show", SHOWS, mode.ordinal(), x, y, mw, 17);
        if (next != mode.ordinal()) module.mode.set(Mode.values()[next]);
        boolean caves = mode == Mode.CAVES;
        float strip = ui.ease("caves/strip", caves ? 1 : 0, 14) * 26, my = y + 22, mh = h - 22 - foot;
        ExploredLog log = world.explored();
        long now = System.currentTimeMillis();
        MapView.Shade shade = log == null ? null : switch (module.shade.get()) {
            case NONE -> null;
            case SEEN -> (cx, cz, r) -> {
                ExploredLog.Seen s = log.get(cx, cz);
                // From just now to a month ago, by powers.
                return s == null ? 0 : MapView.ramp(Theme.accent2(), 1.01 - Math.log1p(Math.max(0, now - s.last()) / 60_000.0) / Math.log1p(43_200));
            };
            case VISITS -> (cx, cz, r) -> {
                ExploredLog.Seen s = log.get(cx, cz);
                return s == null ? 0 : MapView.ramp(0xFFB49CFF, 0.01 + Math.log(s.visits()) / Math.log(20));
            };
        };
        if (caves) page.map.overlay(SleuthTab::digs);
        if (shade != null) page.map.dim(0.6f);
        int[] hit = page.map.draw(ui, "world/map", x + strip, my, mw - strip, mh, mode, shade, page.chosen, module.grid.get());
        if (hit != null && hit[2] == 0) page.chosen = hit;
        if (hit != null && hit[2] == 1) {
            var m = world.map(hit[0], hit[1]);
            WorldPage.waypoint("Map mark", hit[3], m == null ? 64 : m.top(hit[3] & 15, hit[4] & 15) + 1, hit[4]);
        }
        if (caves) high(ui, module, x + strip, my, mw - strip);
        if (strip > 20) layers(ui, module, x, my, 20, mh);
        legend(ui, module, mode, x, y + h - 6, mw);
        side(ui, module, log, x + mw + 10, y, side, h);
    }

    /** Says so when the layer is all sky, as an empty map looks broken. */
    private static void high(Ui ui, CaveMapper module, float x, float y, float w) {
        var mc = UnityClient.mc();
        boolean sky = module.floor() > mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, mc.player.getBlockX(), mc.player.getBlockZ());
        float t = ui.ease("caves/high", sky ? 1 : 0, 10);
        if (t < 0.02f) return;
        Canvas c = ui.c;
        String text = "This layer is above the ground. Drag the strip on the left down to see caves";
        float tw = Math.min(w - 60, c.width(Face.REGULAR, 7.8f, text) + 16), at = x + (w - tw) / 2;
        c.pushAlpha(t);
        c.rect(at, y + 8, tw, 17, 8.5f, Theme.alpha(Theme.panel(), 0xE0));
        c.stroke(at, y + 8, tw, 17, 8.5f, 0.6f, Theme.fade(Theme.accent2(), 0.5f));
        c.textCentered(Face.REGULAR, 7.8f, c.fit(Face.REGULAR, 7.8f, text, tw - 14), at + tw / 2, y + 16.5f, Theme.text());
        c.popAlpha();
    }

    /** The world's height as a strip, with the layer that's shown to drag up and down it. */
    private static void layers(Ui ui, CaveMapper module, float x, float y, float w, float h) {
        Canvas c = ui.c;
        ui.well(x, y, w, h);
        float per = h / (HIGHEST - LOWEST);
        int floor = module.floor(), depth = module.depth.i(), me = UnityClient.mc().player.getBlockY();
        for (int at = LOWEST + 32; at < HIGHEST; at += 32) {
            float ly = y + h - (at - LOWEST) * per;
            c.rect(x + 2, ly, 3, c.pixel(), 0, Theme.veil(0.25f));
            if (at % 64 == 0) c.textCentered(Face.MONO, 5.8f, String.valueOf(at), x + w / 2 + 1, ly, Theme.faint());
        }
        if (ui.drag("caves/layer", x, y, w, h)) {
            module.follow.set(false);
            module.layer.set((double) (Math.round((LOWEST + (y + h - ui.mouseY) / per - depth / 2f) / 4) * 4));
            floor = module.floor();
        }
        float wheel = ui.wheel(x, y, w, h);
        if (wheel != 0) {
            module.follow.set(false);
            module.layer.set((double) (floor + (wheel > 0 ? 4 : -4)));
            floor = module.floor();
        }
        float top = y + h - (floor + depth - LOWEST) * per, tall = Math.max(6, depth * per);
        boolean hot = ui.over(x, y, w, h);
        c.rect(x + 1.5f, top, w - 3, tall, 3, Theme.alpha(Theme.accent(), hot ? 0x90 : 0x66));
        c.stroke(x + 1.5f, top, w - 3, tall, 3, 0.75f, Theme.accent2());
        float my = y + h - (me - LOWEST) * per;
        c.poly(Theme.text(), x + w + 3.5f, my - 2.5f, x + w, my, x + w + 3.5f, my + 2.5f);
        if (hot && !ui.dragging("caves/layer")) ui.tooltip("Shows Y " + floor + " to " + (floor + depth - 1) + ". Drag or scroll to change it");
    }

    private static void legend(Ui ui, CaveMapper module, Mode mode, float x, float cy, float w) {
        Canvas c = ui.c;
        if (module.shade.get() != CaveMapper.Shade.NONE) {
            boolean seen = module.shade.get() == CaveMapper.Shade.SEEN;
            MapView.key(ui, seen ? Theme.accent2() : 0xFFB49CFF, seen ? "a month ago" : "once", seen ? "now" : "20 times", seen ? "When you last had it loaded" : "How often you've been near", x, cy, w);
            return;
        }
        switch (mode) {
            case HEIGHT -> {
                float at = x + c.textMid(Face.MONO, 7.2f, "Y " + MapPainter.LOW, x, cy, Theme.text2()) + 5;
                for (int i = 0; i < 24; i++) c.rect(at + i * 4, cy - 3, 4.2f, 6, 0, MapPainter.ramp(MapPainter.LOW + (MapPainter.HIGH - MapPainter.LOW) * i / 23));
                at += 101;
                at += c.textMid(Face.MONO, 7.2f, String.valueOf(MapPainter.HIGH), at, cy, Theme.text2()) + 12;
                c.textMid(Face.REGULAR, 7.5f, "A line every 16 blocks", at, cy, Theme.faint());
            }
            case CHANGES -> {
                float at = key(c, MapPainter.DUG, "Dug out", x, cy);
                at = key(c, MapPainter.FILLED, "Filled in", at, cy);
                at = key(c, MapPainter.BOTH, "Both", at, cy);
                c.textMid(Face.REGULAR, 7.5f, c.fit(Face.REGULAR, 7.5f, "Since your last visit. The darkest chunks had nothing to compare", x + w - at), at, cy, Theme.faint());
            }
            case CAVES -> {
                float at = x + c.textMid(Face.REGULAR, 7.5f, "deep", x, cy, Theme.text2()) + 5;
                for (int i = 0; i < 6; i++) c.rect(at + i * 9, cy - 3, 8, 6, 1, Theme.mix(MapTiles.deep(), MapTiles.shallow(), i / 5f));
                at += 58;
                at += c.textMid(Face.REGULAR, 7.5f, "shallow floor", at, cy, Theme.text2()) + 12;
                at = key(c, MapPainter.WATER, "Water", at, cy);
                at = key(c, 0xFFFF9A3D, "Dug", at, cy);
                if (module.lights() == null) return;
                at = key(c, MapPainter.LIT, "Somebody's light", at, cy);
                at = key(c, MapPainter.GLOW, "Nature's light", at, cy);
                key(c, 0xFF4A4030, "Not sent, dark", at, cy);
            }
            default -> c.textMid(Face.REGULAR, 7.5f, "Dimmed chunks are remembered from earlier visits. Right-click the map for a waypoint", x, cy, Theme.faint());
        }
    }

    private static float key(Canvas c, int color, String text, float x, float cy) {
        c.rect(x, cy - 3.5f, 7, 7, 2, color);
        return x + 10 + c.textMid(Face.REGULAR, 7.5f, text, x + 10, cy, Theme.text2()) + 9;
    }

    private void side(Ui ui, CaveMapper module, ExploredLog log, float x, float y, float w, float h) {
        Canvas c = ui.c;
        Page.card(ui, x, y, w, h);
        float at = ui.beginScroll("world/caves", x, y + 1, w, h - 2), start = at, ix = x + 12, iw = w - 26;
        at += 9;
        if (module.mode.get() == Mode.CAVES) {
            ui.label(Face.SEMIBOLD, 8.5f, "Layer", ix, at + 8, Theme.text());
            c.textRight(Face.MONO, 9, module.floor() + " to " + (module.floor() + module.depth.i() - 1), ix + iw, at + 8, Theme.accent2());
            at += 20;
        }
        at += SettingRow.all(ui, "caves", module.settings().subList(1, module.settings().size() - 1), ix, at, iw) + 4;
        if (log != null) {
            count(log);
            ui.rule(ix, at, iw);
            at += 8;
            at += Page.caption(ui, "Explored", ix, at);
            at += Page.row(ui, "Chunks seen", Format.count(log.size()), ix, at, iw);
            at += Page.row(ui, "Area", Format.number(log.size() * 256 / 1e6, 2) + " km\u00b2", ix, at, iw);
            if (since > 0) at += Page.row(ui, "Since", LocalDate.ofInstant(java.time.Instant.ofEpochMilli(since), ZoneId.systemDefault()).toString(), ix, at, iw);
            at += 6;
            at += chart(ui, ix, at, iw);
        }
        ui.endScroll(x, y + 1, w, h - 2, at - start + 8);
    }

    private static long midnight() {
        return LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private void count(ExploredLog log) {
        if (counted == log.version()) return;
        counted = log.version();
        since = log.since();
        long end = midnight();
        discovered = log.discovered(end - DAYS * 86_400_000L, end, DAYS);
    }

    /** New chunks on each of the last two weeks' days. */
    private float chart(Ui ui, float x, float y, float w) {
        Canvas c = ui.c;
        float each = w / DAYS, tall = 34;
        int most = 1;
        for (int n : discovered) most = Math.max(most, n);
        c.textMid(Face.REGULAR, 7.4f, "New chunks a day", x, y + 5, Theme.text2());
        c.textRight(Face.MONO, 7, Format.count(most), x + w, y + 5, Theme.faint());
        float base = y + 14 + tall;
        c.rect(x, base, w, c.pixel(), 0, Theme.veil(0.2f));
        for (int i = 0; i < DAYS; i++) {
            float ph = discovered[i] == 0 ? 0 : Math.max(1.5f, tall * discovered[i] / most);
            if (ph > 0) c.rect(x + i * each + 1, base - ph, each - 2, ph, 1.5f, i == DAYS - 1 ? Theme.accent2() : Theme.accent());
            if (ui.over(x + i * each, y + 12, each, tall + 4)) ui.tooltip(Format.count(discovered[i]) + (discovered[i] == 1 ? " new chunk on " : " new chunks on ") + LocalDate.now().minusDays(DAYS - 1 - i));
        }
        c.textMid(Face.REGULAR, 6.8f, "two weeks ago", x, base + 7, Theme.faint());
        c.textRight(Face.REGULAR, 6.8f, "today", x + w, base + 7, Theme.faint());
        return 14 + tall + 14;
    }
}
