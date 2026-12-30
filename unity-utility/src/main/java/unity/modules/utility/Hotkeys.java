package unity.modules.utility;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import unity.UnityClient;
import unity.gui.animations.Anim;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.setting.BoolSetting;

@ModuleInfo(id = "hotkeys", name = "Hotkeys", category = Category.UTILITY, icon = "key-round", description = "Your modules' keys, lit while the module is on.")
public final class Hotkeys extends HudModule {
    private static final float ROW = 13, GAP = 1.5f, SIZE = 7.8f;

    private record Line(Module module, String name, String key) {}

    private final BoolSetting title = add(new BoolSetting("Title", "A pill with the name on top.", true));
    private final BoolSetting on = add(new BoolSetting("Only what's on", "Leaves out modules that are off.", false));
    private final List<Line> lines = new ArrayList<>();
    private final Map<Module, Float> lit = new WeakHashMap<>();

    public Hotkeys() {
        super(0, 0.508f);
    }

    @Override
    protected boolean growsDown() {
        return true;
    }

    @Override
    protected boolean ownPanel() {
        return true;
    }

    private boolean listed(Module m) {
        return m.bind.isSet() && (m.isEnabled() || !on.get());
    }

    @Override
    protected boolean hasContent() {
        for (Module m : UnityClient.get().modules.all()) if (listed(m)) return true;
        return false;
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        lines.clear();
        for (Module m : UnityClient.get().modules.all()) if (listed(m)) lines.add(new Line(m, m.name, m.bind.label().toUpperCase(Locale.ROOT)));
        if (preview && lines.isEmpty()) {
            for (String[] example : new String[][] {{"esp", "G"}, {"fullbright", "B"}, {"sprint", "V"}}) {
                Module m = UnityClient.get().modules.byId(example[0]);
                lines.add(new Line(m, m.name, example[1]));
            }
        }
        width = title.get() ? 30 + c.spacedWidth(Face.SEMIBOLD, 7, "HOTKEYS", 0.08f) : 0;
        for (Line l : lines) width = Math.max(width, room(c, l));
        height = (title.get() ? 17 : 0) + lines.size() * (ROW + GAP) - GAP;
    }

    private float room(Canvas c, Line l) {
        return pad() * 2 + c.width(Face.SEMIBOLD, SIZE, l.name) + 9 + c.width(Face.SEMIBOLD, SIZE - 0.8f, l.key);
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        float y = 0;
        if (title.get()) {
            float w = pad() * 2 + 13 + c.spacedWidth(Face.SEMIBOLD, 7, "HOTKEYS", 0.08f);
            if (background.get()) panel(c, 0, 0, w, 15);
            c.icon("keyboard", pad() + 4.5f, 7.5f, 9, accent.argb());
            c.spaced(Face.SEMIBOLD, 7, "HOTKEYS", pad() + 13, 7.5f, 0.08f, text());
            y = 17;
        }
        for (Line l : lines) {
            float t = Anim.approach(lit.getOrDefault(l.module, 0f), l.module.isEnabled() ? 1 : 0, 12, dt());
            lit.put(l.module, t);
            float w = room(c, l), split = pad() + c.width(Face.SEMIBOLD, SIZE, l.name) + 4.5f;
            c.pushAlpha(0.62f + 0.38f * t);
            if (background.get()) panel(c, 0, y, w, ROW);
            if (t > 0.02f) c.rect(0, y + 3, 1.6f, ROW - 6, 0.8f, Theme.fade(accent.argb(), t));
            c.textMid(Face.SEMIBOLD, SIZE, l.name, pad(), y + ROW / 2, Theme.mix(label(), text(), t));
            c.rect(split, y + 3.5f, 0.6f, ROW - 7, 0, Theme.veil(0.2f));
            c.textMid(Face.SEMIBOLD, SIZE - 0.8f, l.key, split + 4.5f, y + ROW / 2, Theme.mix(label(), accent.argb(), t));
            c.popAlpha();
            y += ROW + GAP;
        }
    }
}
