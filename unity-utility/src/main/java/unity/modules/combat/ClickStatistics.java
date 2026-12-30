package unity.modules.combat;

import java.util.List;
import unity.UnityClient;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.hud.TextHud;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.setting.*;
import unity.utils.*;

@ModuleInfo(id = "click-statistics", name = "Click Statistics", category = Category.COMBAT, icon = "chart-spline", description = "The rhythm of your left clicks: rate, spread and how even they are.")
public final class ClickStatistics extends HudModule {
    private final ClickStats stats = new ClickStats(200);

    public ClickStatistics() {
        super(0.1794f, 0.364f);
        add(new ActionSetting("Session", "Starts counting afresh.", "Reset", stats::reset));
        on(Events.Click.class, e -> {
            if (e.button() == 0) stats.click(e.nanos());
        });
    }

    public ClickStats stats() {
        return stats;
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        width = 128 + pad() * 2;
        height = 66 + pad() * 2;
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        ClickStats.Summary s = stats.summary();
        float x = pad(), y = pad(), third = 128 / 3f;
        figure(c, x, y, "Average", Format.number(s.cps(), 1) + "/s");
        figure(c, x + third, y, "Spread", Math.round(s.deviation()) + " ms");
        figure(c, x + third * 2, y, "Evenness", Math.round(s.consistency() * 100) + "%");
        // One bar per gap, newest on the right; the line is the average.
        float base = y + 56, tall = 28, max = (float) Math.max(200, s.longest());
        for (int i = 0; i < 32; i++) {
            double gap = stats.gap(i);
            if (gap < 0) break;
            float h = (float) Math.max(1, Math.min(1, gap / max) * tall);
            c.rect(x + 128 - (i + 1) * 4, base - h, 3, h, 1, Theme.fade(gap > 1000 ? Theme.disabled() : accent.argb(), 1 - i / 48f));
        }
        c.rect(x, base + 0.5f, 128, 0.5f, 0, Theme.border());
        if (s.meanGap() > 0) c.rect(x, base - (float) (s.meanGap() / max) * tall, 128, 0.5f, 0, Theme.alpha(text(), 0x90));
        c.textMid(Face.REGULAR, 7, s.clicks() + " clicks", x, y + 63, label());
        if (s.meanGap() > 0) c.textRight(Face.REGULAR, 7, Math.round(s.shortest()) + " to " + Math.round(s.longest()) + " ms", x + 128, y + 63, label());
    }

    private void figure(Canvas c, float x, float y, String name, String value) {
        c.textMid(Face.REGULAR, 7, name, x, y + 4, label());
        c.textMid(face(), 9.5f, value, x, y + 15, text());
    }
}
