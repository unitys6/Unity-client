package unity.gui.panels;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import unity.UnityClient;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.modules.world.ChestMemory;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.utils.Format;
import unity.world.storage.Stash;
import unity.world.storage.Stash.Held;

/** Every chest you've opened and what was in it, to look things up in. */
final class ChestsTab {
    private static final float CELL = 19;
    private List<Stash> shown = List.of();
    private final Map<Stash, Integer> counts = new HashMap<>();
    private String shownFor = "";
    private Stash chosen;
    private int clock;

    private static ChestMemory memory() {
        return UnityClient.get().modules.get(ChestMemory.class);
    }

    private static double distance(Stash s) {
        var me = UnityClient.mc().player;
        return me == null || s.ender() ? -1 : Math.sqrt(me.distanceToSqr(s.x() + 0.5, s.y() + 0.5, s.z() + 0.5));
    }

    private void gather(ChestMemory memory, String wanted) {
        String key = memory.version() + "|" + wanted;
        if (key.equals(shownFor) && ++clock % 120 != 0) return;
        shownFor = key;
        counts.clear();
        List<Stash> out = new ArrayList<>();
        for (Stash s : memory.stashes()) {
            int n = wanted.length() < 2 ? 0 : s.count(wanted);
            if (wanted.length() >= 2 && n == 0) continue;
            counts.put(s, n);
            out.add(s);
        }
        out.sort(Comparator.comparingDouble(ChestsTab::distance));
        shown = out;
    }

    void draw(Ui ui, float x, float y, float w, float h) {
        ChestMemory memory = memory();
        if (!memory.isEnabled()) {
            Page.empty(ui, "Chest Memory is off", "It remembers what's in the chests you open.", x, y, w, h - 30);
            if (ui.button("chests/on", "Turn on Chest Memory", x + w / 2 - 80, y + h / 2 + 26, 160, 19, Theme.accent())) memory.toggle();
            return;
        }
        Canvas c = ui.c;
        float side = 9 * CELL + 24, lw = w - side - 10, sx = x + lw + 10;
        String typed = ui.textField("chests/find", memory.search().get(), "Look for an item, an enchantment, a potion", x, y, lw, 18, memory.search().maxLength, "search");
        if (!typed.equals(memory.search().get())) {
            memory.search().set(typed);
            UnityClient.get().config.markDirty();
        }
        String wanted = typed.strip().toLowerCase(Locale.ROOT);
        gather(memory, wanted);
        int all = counts.values().stream().mapToInt(n -> n).sum();
        String sum = memory.stashes().isEmpty() ? "" : wanted.length() < 2 ? shown.size() + (shown.size() == 1 ? " chest" : " chests") + " remembered here" : shown.isEmpty() ? "None in any chest you've opened" : Format.count(all) + " in " + shown.size() + (shown.size() == 1 ? " chest" : " chests");
        c.textMid(Face.SEMIBOLD, 8.6f, sum, sx + 2, y + 9, wanted.length() < 2 ? Theme.text2() : Theme.accent2());
        y += 25;
        h -= 25;
        if (chosen != null && !shown.contains(chosen)) chosen = null;
        if (chosen == null && !shown.isEmpty()) chosen = shown.getFirst();
        if (shown.isEmpty()) {
            Page.empty(ui, memory.stashes().isEmpty() ? "No chests yet" : "Nothing matches", memory.stashes().isEmpty() ? "Open a chest and close it again: from then on it's listed here with everything in it." : "Only what was in there when you last closed it counts.", x, y, lw, h);
        } else {
            float at = ui.beginScroll("chests/list", x, y, lw, h), tall = 34;
            for (int i = 0; i < shown.size(); i++) line(ui, memory, shown.get(i), wanted, x, at + i * tall, lw - 9, tall - 4);
            ui.endScroll(x, y, lw, h, shown.size() * tall);
        }
        Page.card(ui, sx, y, side, h);
        if (chosen == null) Page.empty(ui, "Choose a chest", "See what was in it.", sx, y, side, h);
        else detail(ui, memory, chosen, wanted, sx, y, side, h);
    }

    private void line(Ui ui, ChestMemory memory, Stash s, String wanted, float x, float y, float w, float h) {
        Canvas c = ui.c;
        if (!c.visible(x, y, w, h)) return;
        String id = "chest/" + s.x() + "/" + s.y() + "/" + s.z() + s.kind();
        if (ui.click(id, x, y, w, h)) chosen = s;
        ui.entry(id, s == chosen, x, y, w, h);
        double far = distance(s);
        int n = counts.getOrDefault(s, 0);
        c.textMid(Face.SEMIBOLD, 8.6f, c.fit(Face.SEMIBOLD, 8.6f, ChestMemory.title(s), 120), x + 9, y + 10, Theme.text());
        c.textMid(Face.MONO, 7.2f, s.ender() ? "The same everywhere" : s.x() + ", " + s.y() + ", " + s.z(), x + 9, y + 21, Theme.text2());
        c.textRight(Face.MONO, 7.5f, far < 0 ? "" : Format.distance(far), x + w - 9, y + 10, Theme.text2());
        c.textRight(n > 0 ? Face.SEMIBOLD : Face.REGULAR, 7.4f, n > 0 ? "\u00d7 " + Format.count(n) : s.items().isEmpty() ? "empty" : Format.ago(s.time()), x + w - 9, y + 21, n > 0 ? Theme.accent2() : Theme.text2());
        // What's in it, the wanted first, as far as there's room.
        float ix = x + 134, room = x + w - 62;
        List<String> seen = new ArrayList<>();
        for (int pass = wanted.length() < 2 ? 1 : 0; pass < 2; pass++) for (Held i : s.items()) {
            if (ix + 15 > room) return;
            if (pass == 0 && new Stash("", "", 0, 0, 0, 0, 0, 1, 0, List.of(i)).count(wanted) == 0 || seen.contains(i.id())) continue;
            seen.add(i.id());
            c.item(memory.stack(i), ix, y + h / 2 - 7, 14, false);
            ix += 16;
        }
    }

    private void detail(Ui ui, ChestMemory memory, Stash s, String wanted, float x, float y, float w, float h) {
        Canvas c = ui.c;
        ui.label(Face.SEMIBOLD, 9.4f, c.fit(Face.SEMIBOLD, 9.4f, ChestMemory.title(s), w - 26), x + 13, y + 14, Theme.text());
        c.textMid(Face.REGULAR, 7.6f, "Closed " + Format.ago(s.time()), x + 13, y + 26, Theme.text2());
        float gx = x + 12, gy = y + 36;
        int columns = s.size() == 5 ? 5 : s.size() == 9 ? 3 : 9, rows = (s.size() + columns - 1) / columns;
        Held over = null;
        for (int i = 0; i < s.size(); i++) c.rect(gx + i % columns * CELL, gy + i / columns * CELL, CELL - 1.5f, CELL - 1.5f, 3, Theme.veil(0.05f));
        for (Held i : s.items()) {
            float ix = gx + i.slot() % columns * CELL, iy = gy + i.slot() / columns * CELL;
            if (wanted.length() >= 2 && new Stash("", "", 0, 0, 0, 0, 0, 1, 0, List.of(i)).count(wanted) > 0) c.rect(ix, iy, CELL - 1.5f, CELL - 1.5f, 3, Theme.fade(Theme.accent(), 0.45f));
            if (ui.over(ix, iy, CELL - 1.5f, CELL - 1.5f)) over = i;
        }
        memory.grid(c, s.items(), columns, gx, gy, CELL);
        float at = gy + rows * CELL + 8;
        if (over != null) at += box(ui, memory, over, x + 13, at, w - 26);
        else if (!s.ender()) {
            at += Page.row(ui, "Coordinates", s.x() + ", " + s.y() + ", " + s.z(), x + 13, at, w - 26);
            Page.row(ui, "From you", Format.distance(distance(s)), x + 13, at, w - 26);
        }
        float half = (w - 30) / 2, by = y + h - 24;
        if (!s.ender() && ui.button("chests/waypoint", "Waypoint", x + 12, by, half, 17)) WorldPage.waypoint(ChestMemory.title(s), s.x(), s.y(), s.z());
        if (ui.button("chests/forget", "Forget it", x + 18 + half, by, half, 17)) memory.forget(s);
    }

    /** The item under the mouse: its name, and what's inside when it's a box. */
    private float box(Ui ui, ChestMemory memory, Held i, float x, float y, float w) {
        Canvas c = ui.c;
        c.textMid(Face.SEMIBOLD, 8.4f, c.fit(Face.SEMIBOLD, 8.4f, (i.count() > 1 ? i.count() + " " : "") + i.name(), w), x, y + 5, Theme.text());
        if (i.inside().isEmpty()) return 12;
        float cell = w / 9;
        memory.grid(c, i.inside(), 9, x, y + 13, cell);
        return 16 + 3 * cell;
    }
}
