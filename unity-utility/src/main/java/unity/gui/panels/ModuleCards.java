package unity.gui.panels;

import java.util.List;
import unity.UnityClient;
import unity.gui.clickgui.Inspector;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.modules.Module;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;

/** Modules as a grid of glass cards: picture, name, what it does, the way to its settings and its switch. */
public final class ModuleCards {
    private static final float H = 54, GAP = 8, LEAST = 188;
    /** The same for small ones. */
    private static final float SMALL = 29, SMALL_GAP = 5, SMALL_LEAST = 126;
    /** How much of the settings panel is out, and how wide it is once it's all out. */
    private static float panel, panelWidth;

    private ModuleCards() {}

    /** The settings panel takes its room from the cards: they get narrower instead of changing places. */
    public static void beside(float now, float wide) {
        panel = now;
        panelWidth = wide;
    }

    /** Returns the height used. */
    static float draw(Ui ui, List<Module> modules, float x, float y, float w) {
        return draw(ui, modules, x, y, w, 0);
    }

    /** @param before how many cards come before these on the page, for the order they arrive in */
    static float draw(Ui ui, List<Module> modules, float x, float y, float w, int before) {
        boolean small = !UnityClient.get().options.largeCards.get();
        float high = small ? SMALL : H, gap = small ? SMALL_GAP : GAP;
        int columns = Math.max(1, (int) ((w - (panelWidth - panel) + gap) / ((small ? SMALL_LEAST : LEAST) + gap)));
        float each = (w - gap * (columns - 1)) / columns;
        for (int i = 0; i < modules.size(); i++) {
            float cx = x + i % columns * (each + gap), cy = y + i / columns * (high + gap);
            if (!ui.c.visible(cx, cy - 4, each, high + 20)) continue;
            float in = ui.arrival(before + i);
            ui.c.pushAlpha(in);
            if (small) small(ui, modules.get(i), cx, cy + (1 - in) * 16, each);
            else card(ui, modules.get(i), cx, cy + (1 - in) * 16, each);
            ui.c.popAlpha();
        }
        return (float) Math.ceil(modules.size() / (double) columns) * (high + gap);
    }

    /** Small: the picture, the name, a line about it, and the switch. The whole description comes up when the mouse rests on it. */
    private static void small(Ui ui, Module m, float x, float y, float w) {
        Canvas c = ui.c;
        String id = "card/" + m.id;
        boolean over = ui.hover(id, x, y, w, SMALL), chosen = Inspector.selected() == m;
        float on = ui.ease(id + "/on", m.isEnabled() ? 1 : 0, 13), hot = ui.ease(id, over ? 1 : 0, 16), pick = ui.ease(id + "/pick", chosen ? 1 : 0, 18);
        c.gradientV(x, y, w, SMALL, 7, Theme.veil((0.045f + 0.035f * hot) * (1 - on * 0.6f)), Theme.veil((0.02f + 0.025f * hot) * (1 - on * 0.6f)));
        ui.soft(x, y, w, SMALL, 7, on * (0.88f + 0.12f * hot));
        c.strokeV(x, y, w, SMALL, 7, 0.5f, Theme.veil((0.10f + 0.10f * hot) * (1 - on * 0.7f)), Theme.veil((0.055f + 0.09f * hot) * (1 - on * 0.7f)));
        if (pick > 0.02f) c.stroke(x, y, w, SMALL, 7, 1, Theme.fade(Theme.accent2(), 0.9f * pick));

        c.icon(m.icon, x + 14, y + SMALL / 2, 11, Theme.mix(Theme.mix(Theme.text2(), Theme.text(), hot), Theme.accent2(), on));
        boolean toggled = ui.moonSwitch(id + "/switch", m.isEnabled(), x + w - 32, y + SMALL / 2 - 7);
        float left = x + 27, room = w - 27 - 38;
        boolean favourite = UnityClient.get().layout.favourite(m), starred = false, star = favourite || hot > 0.05f;
        String key = m.bind.isSet() ? m.bind.label() : null;
        float kw = key == null ? 0 : c.width(Face.MONO, 5.8f, key) + 6;
        float at = left + ui.labelInto(Face.SEMIBOLD, 8.2f, 6.2f, m.name, left, y + 10, Math.max(36, room - (key == null ? 0 : kw + 4) - (star ? 11 : 0) - (m.fresh ? 9 : 0)), Theme.mix(Theme.text2(), Theme.text(), Math.max(0.75f, on)));
        // What's new has a dot instead of a word.
        if (m.fresh) {
            c.rect(at + 4, y + 8, 4, 4, 2, Theme.accent2());
            at += 8;
        }
        if (key != null) {
            c.rect(at + 4, y + 5.6f, kw, 8.6f, 2.5f, Theme.alpha(Theme.background(), 0x80));
            c.stroke(at + 4, y + 5.6f, kw, 8.6f, 2.5f, 0.5f, Theme.veil(0.12f));
            c.textCentered(Face.MONO, 5.8f, key, at + 4 + kw / 2, y + 10, Theme.text2());
            at += kw + 4;
        }
        if (star) {
            c.pushAlpha(favourite ? 1 : hot);
            // Always in the same place, and never in the middle of the card, where one clicks to open it.
            starred = ui.icon(id + "/star", "star", left + room - 5, y + 10, 6.5f, favourite ? 0xFFF5B83D : Theme.disabled(), 0xFFF5B83D, favourite ? "Remove from favourites" : "Add to favourites");
            c.popAlpha();
        }
        ui.label(Face.REGULAR, 6.3f, ui.labelFit(Face.REGULAR, 6.3f, m.description, room), left, y + 20.5f, Theme.mix(Theme.disabled(), Theme.text2(), 0.55f + 0.45f * Math.max(on, hot)));
        if (over) ui.tooltip(m.description);
        clicks(ui, m, id, x, y, w, SMALL, toggled, starred, chosen);
    }

    private static void clicks(Ui ui, Module m, String id, float x, float y, float w, float h, boolean toggled, boolean starred, boolean chosen) {
        if (toggled) m.toggle();
        else if (starred) UnityClient.get().layout.toggleFavourite(m);
        else if (ui.click(id, x, y, w, h)) Inspector.select(chosen ? null : m);
        else if (ui.click(id + "/right", x, y, w, h, 1)) m.toggle();
    }

    private static void card(Ui ui, Module m, float x, float y, float w) {
        Canvas c = ui.c;
        String id = "card/" + m.id;
        boolean over = ui.hover(id, x, y, w, H), chosen = Inspector.selected() == m;
        float on = ui.ease(id + "/on", m.isEnabled() ? 1 : 0, 13), hot = ui.ease(id, over ? 1 : 0, 16), pick = ui.ease(id + "/pick", chosen ? 1 : 0, 18);
        if (hot > 0.02f) c.shadow(x, y + 3, w, H, 10, 10, Theme.fade(0x70000000, hot));
        y -= hot;
        c.gradientV(x, y, w, H, 9, Theme.veil((0.045f + 0.035f * hot) * (1 - on * 0.6f)), Theme.veil((0.02f + 0.025f * hot) * (1 - on * 0.6f)));
        ui.soft(x, y, w, H, 9, on * (0.88f + 0.12f * hot));
        c.strokeV(x, y, w, H, 9, 0.5f, Theme.veil((0.10f + 0.10f * hot) * (1 - on * 0.7f)), Theme.veil((0.055f + 0.09f * hot) * (1 - on * 0.7f)));
        if (pick > 0.02f) c.stroke(x, y, w, H, 9, 1, Theme.fade(Theme.accent2(), 0.9f * pick));

        ui.tile(m.icon, x + 10, y + 12, 30, on, hot);
        boolean toggled = ui.moonSwitch(id + "/switch", m.isEnabled(), x + w - 38, y + H / 2 - 7);
        c.icon("chevron-right", x + w - 49, y + H / 2, 8, Theme.mix(Theme.mix(Theme.disabled(), Theme.text2(), on * 0.6f), Theme.text(), Math.max(hot, pick) * 0.8f));

        float left = x + 49, room = w - 49 - 57;
        boolean favourite = UnityClient.get().layout.favourite(m), starred = false;
        String key = m.bind.isSet() ? m.bind.label() : null;
        float kw = key == null ? 0 : c.width(Face.MONO, 6.4f, key) + 7;
        float at = left + ui.labelInto(Face.SEMIBOLD, 9.3f, 7.4f, m.name, left, y + 15.5f, Math.max(40, room + 6 - (key == null ? 0 : kw + 6) - (favourite ? 14 : 0) - (m.fresh ? 24 : 0)), Theme.mix(Theme.mix(Theme.text2(), Theme.text(), 0.72f), Theme.text(), Math.max(on, hot)));
        if (m.fresh) {
            c.rect(at + 5, y + 11, 19, 9, 4.5f, Theme.alpha(Theme.accent2(), 0x26));
            c.stroke(at + 5, y + 11, 19, 9, 4.5f, 0.5f, Theme.alpha(Theme.accent2(), 0x80));
            c.textCentered(Face.SEMIBOLD, 5.4f, "NEW", at + 14.5f, y + 15.6f, Theme.accent2());
            at += 24;
        }
        if (key != null) {
            c.rect(at + 5, y + 10.8f, kw, 9.5f, 3, Theme.alpha(Theme.background(), 0x80));
            c.stroke(at + 5, y + 10.8f, kw, 9.5f, 3, 0.5f, Theme.veil(0.12f));
            c.textCentered(Face.MONO, 6.4f, key, at + 5 + kw / 2, y + 15.6f, Theme.text2());
            at += kw + 5;
        }
        if (favourite || hot > 0.05f) {
            c.pushAlpha(favourite ? 1 : hot);
            starred = ui.icon(id + "/star", "star", at + 9, y + 15.5f, 7.5f, favourite ? 0xFFF5B83D : Theme.disabled(), 0xFFF5B83D, favourite ? "Remove from favourites" : "Add to favourites");
            c.popAlpha();
        }
        List<String> lines = ui.labelWrap(Face.REGULAR, 7.2f, m.description, room);
        int ink = Theme.mix(Theme.text2(), Theme.text(), 0.16f * on);
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            String line = i == 1 && lines.size() > 2 ? ui.labelFit(Face.REGULAR, 7.2f, lines.get(1) + " " + lines.get(2), room) : lines.get(i);
            ui.label(Face.REGULAR, 7.2f, line, left, y + 29 + i * 9, ink);
        }
        if (lines.size() > 2 && over) ui.tooltip(m.description);

        clicks(ui, m, id, x, y, w, H, toggled, starred, chosen);
    }
}
