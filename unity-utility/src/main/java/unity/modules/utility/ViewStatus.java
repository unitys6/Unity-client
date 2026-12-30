package unity.modules.utility;

import java.util.List;
import unity.UnityClient;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.rendering.Canvas;
import unity.rendering.camera.View;
import unity.rendering.fonts.Face;

@ModuleInfo(id = "view-status", name = "View Status", category = Category.UTILITY, icon = "badge-info", description = "A small pill that says when the camera isn't where you are, and how fast, far or close it is.", since = "1.2", enabled = true)
public final class ViewStatus extends HudModule {
    private static final float SIZE = 7.5f, TRACK = 0.16f, ROW = 16, GAP = 3;
    /** How long the pill is lit after the wheel changed something. */
    private static final long LIT = 900;
    private static final List<View.Status> EXAMPLE = List.of(new View.Status("video", "Freecam speed", "2.0x", 0.65f, 0));
    /** Kept while the pill fades out. */
    private List<View.Status> shown = EXAMPLE;

    public ViewStatus() {
        super(0.5f, 0.735f);
    }

    @Override
    protected boolean ownPanel() {
        return true;
    }

    @Override
    protected boolean fadesOut() {
        return true;
    }

    @Override
    protected boolean hasContent() {
        return !statuses().isEmpty();
    }

    @Override
    protected boolean growsDown() {
        return false;
    }

    private static List<View.Status> statuses() {
        return UnityClient.get().camera.statuses();
    }

    private float width(Canvas c, View.Status s) {
        return pad() * 2 + 11 + c.spacedWidth(Face.SEMIBOLD, SIZE, s.name().toUpperCase(java.util.Locale.ROOT), TRACK) + 6 + c.width(face(), SIZE, s.value());
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        List<View.Status> now = statuses();
        if (!now.isEmpty()) shown = now;
        else if (preview) shown = EXAMPLE;
        width = 0;
        for (View.Status s : shown) width = Math.max(width, width(c, s));
        height = shown.size() * (ROW + GAP) - GAP;
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        float y = 0;
        long now = System.currentTimeMillis();
        for (View.Status s : shown) {
            float w = width(c, s), x = (width - w) / 2, mid = y + ROW / 2 - 1;
            if (background.get()) panel(c, x, y, w, ROW, ROW / 2);
            float dot = x + pad() + 3.5f;
            c.glow(dot, mid, 7, Theme.fade(accent.argb(), 0.35f + 0.2f * (float) Math.sin(now / 420.0)));
            c.circle(dot, mid, 1.9f, accent.argb());
            float at = dot + 7.5f;
            c.spaced(Face.SEMIBOLD, SIZE, s.name().toUpperCase(java.util.Locale.ROOT), at, mid, TRACK, text());
            c.textRight(face(), SIZE, s.value(), x + w - pad(), mid, label());
            // The slider along its bottom: where the value is between slowest and fastest.
            float lit = Math.max(0, 1 - Math.max(0, now - s.changed() - LIT) / 400f), lx = x + ROW / 2, lw = w - ROW, ly = y + ROW - 2.2f, to = Math.max(1, lw * s.level());
            c.rect(lx, ly, lw, 1, 0.5f, Theme.veil(0.18f));
            c.rect(lx, ly, to, 1, 0.5f, Theme.fade(accent.argb(), 0.75f + 0.25f * lit));
            if (lit > 0) c.glow(lx + to, ly + 0.5f, 6, Theme.fade(accent.argb(), 0.6f * lit));
            c.circle(lx + to, ly + 0.5f, 1.3f + 0.5f * lit, Theme.mix(accent.argb(), 0xFFFFFFFF, 0.6f));
            y += ROW + GAP;
        }
    }
}
