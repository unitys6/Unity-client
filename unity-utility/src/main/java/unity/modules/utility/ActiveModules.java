package unity.modules.utility;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import unity.gui.animations.Anim;
import unity.modules.Module;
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

@ModuleInfo(id = "active-modules", name = "Active Modules", category = Category.UTILITY, icon = "list", description = "A list of what's switched on.")
public final class ActiveModules extends HudModule {
    public enum Order { LENGTH, NAME, CATEGORY }

    public enum Style { PILLS, PANEL }

    private final ModeSetting<Style> style = add(new ModeSetting<>("Style", "A pill for each line, or one panel around them all.", Style.PILLS));
    private final ModeSetting<Order> order = add(new ModeSetting<>("Order", "How the list is sorted.", Order.LENGTH));
    private final BoolSetting right = add(new BoolSetting("Align right", "For the right side of the screen.", true));
    private final BoolSetting hud = add(new BoolSetting("Include HUD elements", "You can already see those.", false));
    private final Map<Module, Float> shown = new HashMap<>();
    private final List<Module> list = new ArrayList<>();
    private final Map<Module, Float> samples = new HashMap<>();

    public ActiveModules() {
        super(1, 0.5752f);
    }

    private String label(Module m) {
        return m.status() == null ? m.name : m.name + "  " + m.status();
    }

    @Override
    protected boolean growsDown() {
        return true;
    }

    @Override
    protected boolean ownPanel() {
        return style.get() == Style.PILLS;
    }

    /** A line's height once it's in. */
    private float line() {
        return style.get() == Style.PILLS ? 13.2f : 7 + pad();
    }

    /** How far a line has faded in. */
    private float presence(Module m) {
        return shown.getOrDefault(m, samples.getOrDefault(m, 0f));
    }

    @Override
    protected boolean hasContent() {
        for (Module m : UnityClient.get().modules.all()) if (m.isEnabled() && m != this && (hud.get() || !(m instanceof HudModule))) return true;
        return !shown.isEmpty();
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        list.clear();
        width = 40;
        for (Module m : UnityClient.get().modules.all()) {
            boolean on = m.isEnabled() && m != this && (hud.get() || !(m instanceof HudModule));
            float t = Anim.approach(shown.getOrDefault(m, 0f), on ? 1 : 0, 12, dt());
            if (t < 0.01f && !on) {
                shown.remove(m);
                continue;
            }
            shown.put(m, t);
            list.add(m);
            width = Math.max(width, c.width(face(), 8.5f, label(m)) + pad() * 2 + 4);
        }
        if (preview && list.isEmpty()) {
            // Something to place and style while nothing is on.
            for (String id : new String[] {"waypoint-rendering", "sprint", "esp"}) {
                Module m = UnityClient.get().modules.byId(id);
                samples.put(m, 1f);
                list.add(m);
                width = Math.max(width, c.width(face(), 8.5f, m.name) + pad() * 2 + 4);
            }
        }
        list.sort(switch (order.get()) {
            case LENGTH -> Comparator.comparingDouble((Module m) -> -c.width(face(), 8.5f, label(m)));
            case NAME -> Comparator.comparing((Module m) -> m.name);
            case CATEGORY -> Comparator.comparing((Module m) -> m.category).thenComparing(m -> m.name);
        });
        height = style.get() == Style.PILLS ? 0 : pad() * 2 - 2;
        for (Module m : list) height += line() * presence(m);
        height = Math.max(12, height);
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        boolean pills = style.get() == Style.PILLS;
        float y = pills ? 0 : pad() - 1;
        for (Module m : list) {
            float t = presence(m), line = line() * t, mid = y + line / 2;
            c.pushAlpha(t);
            float w = c.width(face(), 8.5f, label(m)), slide = (1 - t) * (right.get() ? 14 : -14), x = (right.get() ? width - pad() - 4 - w : pad() + 4) + slide;
            if (pills && background.get()) panel(c, x - pad() - 1, y + 0.6f, w + pad() * 2 + 4, Math.max(2, line - 1.2f), 3.5f);
            c.textMid(face(), 8.5f, m.name, x, mid, text());
            if (m.status() != null) c.textMid(face(), 8.5f, m.status(), x + c.width(face(), 8.5f, m.name + "  "), mid, label());
            float bar = right.get() ? width - 2.5f + slide : 1 + slide;
            c.glow(bar + 0.75f, mid, 6 * t, Theme.fade(accent.argb(), 0.4f));
            c.rect(bar, y + 3, 1.5f, Math.max(0, line - 6), 0.75f, accent.argb());
            c.popAlpha();
            y += line;
        }
    }
}
