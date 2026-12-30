package unity.gui.clickgui;

import java.util.EnumSet;
import java.util.Locale;
import unity.UnityClient;
import unity.gui.components.Ui;
import unity.modules.Category;
import unity.modules.Module;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;

/** Dense category lists with a floating copy of Unity's usual settings inspector. */
final class Dropdown {
    private static final float ROW = 10, HEAD = 14;
    private static final int TEXT = 0xFFF6F2FC, MUTED = 0xFFC3BCCD;
    private final EnumSet<Category> folded = EnumSet.noneOf(Category.class);
    private Module previous;
    private boolean editing;
    private float left, top;
    private String lastQuery = "";

    boolean dismiss() {
        if (!editing) return false;
        editing = false;
        Inspector.select(previous);
        return true;
    }

    String draw(Ui ui, float width, float height, String query) {
        var client = UnityClient.get();
        Canvas c = ui.c;
        int count = 0;
        for (Category group : Category.values()) if (!client.modules.in(group).isEmpty()) count++;
        float step = Math.min(82, (width - 8) / (count + 1)), w = step - 4;
        float x = 5, y = 22;
        float sx = x + count * step;
        float mx = ui.mouseX, my = ui.mouseY;
        // Block clicks and wheel events behind the floating editor.
        boolean blocked = editing;
        if (blocked) ui.mouseX = -1000;
        panel(c, sx, y - 2, w, 14);
        query = ui.textField("search", query, "Search...", sx, y - 2, w, 14, 40, "search");
        String needle = query.strip().toLowerCase(Locale.ROOT);
        for (Category group : Category.values()) {
            var modules = client.modules.in(group);
            if (modules.isEmpty()) continue;
            int matches = 0, enabled = 0;
            for (Module m : modules) {
                if (matches(m, needle)) matches++;
                if (m.isEnabled()) enabled++;
            }
            String id = "column/" + group.name();
            if (!lastQuery.equals(needle)) ui.scrollTo(id, 0);
            if (ui.click(id, x, y, w, HEAD)) {
                if (!folded.remove(group)) folded.add(group);
                client.sounds.page();
            }
            float h = folded.contains(group) && needle.isEmpty() ? 0 : Math.min(height - y - HEAD - 9, matches * ROW);
            panel(c, x, y, w, HEAD + h + 2);
            c.icon(group.icon, x + 7, y + 7, 6.5f, MUTED);
            c.textMid(Face.SEMIBOLD, 7.2f, c.fit(Face.SEMIBOLD, 7.2f, group.label, w - 34), x + 12, y + 7, TEXT);
            c.textRight(Face.REGULAR, 5.8f, enabled + "/" + modules.size(), x + w - 5, y + 7, MUTED);
            if (h > 0) {
                c.rect(x + 4, y + HEAD - 1, w - 8, 0.45f, 0, 0x45FFFFFF);
                float at = ui.beginScroll(id, x, y + HEAD, w, h);
                for (Module m : modules) {
                    if (!matches(m, needle)) continue;
                    if (at + ROW > y + HEAD && at < y + HEAD + h) row(ui, m, x, at, w);
                    at += ROW;
                }
                ui.endScroll(x, y + HEAD, w, h, matches * ROW);
            }
            x += step;
        }
        lastQuery = needle;
        ui.mouseX = mx;
        ui.mouseY = my;
        if (editing) {
            float tall = Math.min(330, height - 12);
            left = Math.clamp(left, 5, width - 225);
            top = Math.clamp(top, 5, height - tall - 5);
            if (blocked && !ui.popupOpen() && (ui.pressedNow(0) || ui.pressedNow(1)) && !ui.over(left, top, 220, tall)) {
                dismiss();
            } else {
                c.shadow(left, top, 220, tall, 8, 14, 0x99000000);
                panel(c, left, top, 220, tall);
                Inspector.draw(ui, left, top, 220, tall);
                if (Inspector.selected() == null) dismiss();
            }
        }
        return query;
    }

    private void row(Ui ui, Module m, float x, float y, float w) {
        var c = ui.c;
        String key = "quick/" + m.id;
        boolean hot = ui.hover(key, x + 1, y, w - 5, ROW);
        if (ui.click(key, x + 1, y, w - 5, ROW)) m.toggle();
        if (ui.click(key + "/edit", x + 1, y, w - 5, ROW, 1)) {
            previous = Inspector.selected();
            Inspector.select(m);
            editing = true;
            left = x + w + 3;
            top = y;
            ui.unfocus();
            UnityClient.get().sounds.page();
        }
        if (hot) c.rect(x + 2, y, w - 5, ROW, 2, 0x23FFFFFF);
        float room = w - 10;
        if (m.bind.isSet()) {
            String bind = c.fit(Face.REGULAR, 5.6f, m.bind.label(), w * 0.36f);
            c.textRight(Face.REGULAR, 5.6f, bind, x + w - 5, y + 5, 0xFFAAA1B4);
            room -= c.width(Face.REGULAR, 5.6f, bind) + 3;
        }
        Face face = m.isEnabled() ? Face.SEMIBOLD : Face.REGULAR;
        c.textMid(face, 6.8f, c.fit(face, 6.8f, m.name, room), x + 5, y + 5, hot || m.isEnabled() ? TEXT : MUTED);
    }

    private static void panel(Canvas c, float x, float y, float w, float h) {
        c.rect(x, y, w, h, 5, 0xDF0B0814);
        c.stroke(x, y, w, h, 5, 0.7f, 0x46686380);
    }

    private static boolean matches(Module m, String needle) {
        return needle.isEmpty() || m.name.toLowerCase(Locale.ROOT).contains(needle);
    }
}
