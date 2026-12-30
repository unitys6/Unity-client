package unity.gui.components;

import unity.UnityClient;
import unity.gui.themes.Theme;
import unity.modules.world.ChunkSleuth;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.world.WorldIntel;
import unity.world.analysis.ChunkReport;

/** How far the scan of the land around you is, as one line for the top of a page. */
public final class Progress {
    /** Fewer than this are only second looks at chunks that changed. */
    private static final int SCAN = 5;
    private static final float WIDTH = 74;
    private static int most, standing, known;
    private static long counted;

    private Progress() {}

    /** Ends at {@code right}. */
    public static void draw(Ui ui, float right, float cy) {
        draw(ui, right, cy, 1000);
    }

    /** @param room how wide it may get: with little, only the most important of it shows */
    public static void draw(Ui ui, float right, float cy, float room) {
        WorldIntel world = UnityClient.get().world;
        int waiting = world.waiting();
        most = waiting < SCAN ? 0 : Math.max(most, waiting);
        long now = System.currentTimeMillis();
        if (now - counted > 400) {
            counted = now;
            ChunkSleuth sleuth = UnityClient.get().modules.get(ChunkSleuth.class);
            standing = 0;
            known = world.reports().size();
            for (ChunkReport r : world.reports()) if (sleuth.standsOut(r)) standing++;
        }
        float scanning = ui.ease("progress/on", most > 0 ? 1 : 0, 10);
        if (scanning < 0.99f && known > 0) {
            ui.c.pushAlpha(1 - scanning);
            String all = known + (known == 1 ? " chunk" : " chunks"), out = standing == 1 ? "1 stands out" : standing + " stand out";
            float used = ui.labelWidth(Face.REGULAR, 7.6f, all), wide = standing == 0 ? 0 : ui.labelWidth(Face.SEMIBOLD, 7.6f, out);
            boolean both = used + 7 + wide <= room;
            if (both || standing == 0) ui.labelRight(Face.REGULAR, 7.6f, all, right, cy, Theme.text2());
            if (standing > 0) ui.labelRight(Face.SEMIBOLD, 7.6f, out, both ? right - used - 7 : right, cy, Theme.mix(Theme.accent2(), Theme.text(), 0.3f));
            ui.c.popAlpha();
        }
        if (scanning < 0.01f) return;
        float done = ui.ease("progress/done", most == 0 ? 1 : 1 - waiting / (float) most, 6), x = right - WIDTH;
        ui.c.pushAlpha(scanning);
        boolean wide = room > WIDTH + 80;
        if (wide) bar(ui.c, x, cy - 1.5f, WIDTH, 3, done);
        ui.labelRight(Face.SEMIBOLD, 7.6f, "Scanning " + Math.round(done * 100) + "%", wide ? x - 7 : right, cy, Theme.text());
        ui.c.popAlpha();
    }

    /** A filled bar with a light running along it. */
    public static void bar(Canvas c, float x, float y, float w, float h, float done) {
        c.rect(x, y, w, h, h / 2, Theme.veil(0.12f));
        float wide = Math.max(h, w * Math.max(0, Math.min(1, done)));
        c.shadow(x, y, wide, h, h / 2, 6, Theme.fade(Theme.glow(), 0.45f));
        c.gradientH(x, y, wide, h, h / 2, Theme.accent(), Theme.partner());
        float t = System.nanoTime() / 1_000_000 % 1400 / 1400f, at = x + wide * t;
        c.glow(at, y + h / 2, h * 2.6f, Theme.fade(0xFFFFFFFF, 0.6f * (1 - Math.abs(t * 2 - 1))));
    }
}
