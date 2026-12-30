package unity.gui.clickgui;

import java.util.List;
import unity.UnityClient;
import unity.core.Keybind;
import unity.gui.components.SettingRow;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.modules.Module;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;

/** The panel on the right: everything about the chosen module. It's away while none is chosen. */
public final class Inspector {
    private static Module selected;
    /** What's still shown while the panel slides away. */
    private static Module shown;

    private Inspector() {}

    public static Module selected() {
        return selected;
    }

    /** @param module null puts the panel away */
    public static void select(Module module) {
        if (module == selected) return;
        selected = module;
        if (module == null) return;
        shown = module;
        UnityScreen.ui().restart("in/inspector", 0);
        UnityScreen.ui().scrollTo("inspector", 0);
    }

    static void draw(Ui ui, float x, float y, float w, float h) {
        Canvas c = ui.c;
        Module m = shown;
        if (m == null) return;
        float in = ui.ease("in/inspector", 1, 14);
        c.pushAlpha(in);
        x += (1 - in) * 10 + 13;
        w -= 26;
        float on = ui.ease("inspect/on", m.isEnabled() ? 1 : 0, 13);
        ui.tile(m.icon, x, y + 10, 26, on, 0);
        ui.labelInto(Face.SEMIBOLD, 9.6f, 7.6f, m.name, x + 34, y + 18, w - 34 - 50, Theme.text());
        ui.label(Face.SEMIBOLD, 7, m.category.label, x + 34, y + 29, Theme.mix(Theme.text2(), Theme.accent2(), on));
        if (ui.moonSwitch("inspect/switch", m.isEnabled(), x + w - 43, y + 16)) m.toggle();
        if (ui.icon("inspect/close", "x", x + w - 5, y + 23, 8, "Close")) select(null);
        float top = 44 + c.wrapped(Face.REGULAR, 7.8f, m.description, x, y + 44, w, 10.2f, Theme.text2()) + 7;

        // Keybind
        ui.rule(x, y + top, w);
        top += 8;
        boolean waiting = ui.capturing("bind");
        ui.label(Face.SEMIBOLD, 8.2f, "Keybind", x, y + top + 8, Theme.text());
        if (ui.button("inspect/bind", waiting ? "Press a key" : m.bind.isSet() ? m.bind.label() : "None", x + w - 80, y + top, 80, 16, waiting ? Theme.accent() : 0)) {
            ui.capture("bind", key -> {
                m.bind.key = key;
                UnityClient.get().config.markDirty();
            });
        }
        if (waiting && ui.over(x + w - 80, y + top, 80, 16)) ui.tooltip("Escape or Backspace clears it");
        top += 21;
        if (m.bind.key != Keybind.NONE) {
            int mode = ui.segmented("inspect/hold", List.of("Toggle", "While held"), m.bind.hold ? 1 : 0, x, y + top, w, 17);
            if (mode == 1 != m.bind.hold) {
                m.bind.hold = mode == 1;
                UnityClient.get().config.markDirty();
            }
            top += 22;
            Module clash = UnityClient.get().keybinds.clash(m);
            if (clash != null) {
                c.textMid(Face.REGULAR, 7.5f, c.fit(Face.REGULAR, 7.5f, clash.name + " uses this key too", w), x, y + top + 4, 0xFFF5B83D);
                top += 12;
            }
        }
        ui.rule(x, y + top + 2, w);
        top += 11;

        float room = h - top - 31;
        if (m.settings().isEmpty()) {
            c.textMid(Face.REGULAR, 8, "Nothing to set up.", x, y + top + 6, Theme.text2());
        } else {
            float at = ui.beginScroll("inspector", x - 4, y + top, w + 16, room);
            float used = SettingRow.all(ui, "set/" + m.id, m.settings(), x, at + 2, w - 1);
            ui.endScroll(x - 4, y + top, w + 16, room, used + 6);
        }
        float by = y + h - 26, half = (w - 6) / 2;
        boolean favourite = UnityClient.get().layout.favourite(m);
        if (ui.button("inspect/star", favourite ? "Unfavourite" : "Favourite", x, by, half, 18)) UnityClient.get().layout.toggleFavourite(m);
        if (ui.button("inspect/reset", "Reset", x + half + 6, by, half, 18)) ui.confirm("Reset " + m.name + "?", "Every setting goes back to its default. The keybind stays.", "Reset", false, m::resetSettings);
        c.popAlpha();
    }
}
