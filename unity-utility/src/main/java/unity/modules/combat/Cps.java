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

@ModuleInfo(id = "cps", name = "CPS", category = Category.COMBAT, icon = "mouse-pointer-click", description = "Clicks in the last second, left and right.")
public final class Cps extends TextHud {
    private final ClickStats left = new ClickStats(64), right = new ClickStats(64);

    public Cps() {
        super(0.2716f, 0.0389f);
        on(Events.Click.class, e -> {
            if (e.button() == 0) left.click(e.nanos());
            if (e.button() == 1) right.click(e.nanos());
        });
    }

    @Override
    protected void rows(List<Row> out, boolean preview) {
        long now = System.nanoTime();
        out.add(new Row("CPS", left.cps(now) + " | " + right.cps(now)));
    }
}
