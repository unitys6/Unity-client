package unity.gui.panels;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import unity.UnityClient;
import unity.core.NotificationManager;
import unity.core.Session;
import unity.gui.components.Pictures;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.modules.exploration.BaseBook;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.travel.Travel;
import unity.utils.Format;
import unity.world.bases.Base;

/** The base book: every base with its picture, where it is and what you wrote about it. */
final class BasesTab {
    private static final List<String> SORTS = List.of("Newest", "Nearest", "Name");
    private final Pictures pictures = new Pictures(640);
    private String filter = "";
    private int sort;
    private Base chosen;

    void close() {
        pictures.close();
    }

    private static BaseBook book() {
        return UnityClient.get().modules.get(BaseBook.class);
    }

    /** How far away, or -1 in another dimension. */
    private static double distance(Base b) {
        var me = UnityClient.mc().player;
        return me == null || !b.dimension.equals(UnityClient.get().session.dimension()) ? -1 : Math.hypot(b.x + 0.5 - me.getX(), b.z + 0.5 - me.getZ());
    }

    void draw(Ui ui, float x, float y, float w, float h) {
        BaseBook book = book();
        if (!book.isEnabled() && book.bases().isEmpty()) {
            Page.empty(ui, "The Base Book is off", "It writes down every base the finders turn up.", x, y, w, h - 30);
            if (ui.button("bases/on", "Turn on Base Book", x + w / 2 - 75, y + h / 2 + 26, 150, 19, Theme.accent())) book.toggle();
            return;
        }
        float side = Math.min(262, w * 0.44f), lw = w - side - 10, sx = x + lw + 10;
        filter = ui.textField("bases/filter", filter, "Find a base", x, y, lw * 0.45f, 18, 40, "search");
        sort = ui.segmented("bases/sort", SORTS, sort, x + lw * 0.45f + 8, y, lw * 0.55f - 8, 18);
        if (ui.button("bases/add", "Write down here", sx, y, side, 18, Theme.accent())) {
            Base b = book.add();
            if (b != null) chosen = b;
            else UnityClient.get().notifications.post(NotificationManager.Type.INFO, "Base Book", "There's one written down here already");
        }
        y += 25;
        h -= 25;
        String wanted = filter.strip().toLowerCase(Locale.ROOT);
        List<Base> shown = book.bases().stream().filter(b -> (b.name + " " + b.what + " " + b.note + " " + b.x + " " + b.z + " " + Session.dimensionName(b.dimension)).toLowerCase(Locale.ROOT).contains(wanted)).sorted(switch (sort) {
            case 1 -> Comparator.comparingDouble((Base b) -> distance(b) < 0 ? Double.MAX_VALUE : distance(b));
            case 2 -> Comparator.comparing((Base b) -> b.name, String.CASE_INSENSITIVE_ORDER);
            default -> Comparator.comparingLong((Base b) -> -b.found);
        }).toList();
        if (chosen != null && !book.bases().contains(chosen)) chosen = null;
        if (chosen == null && !shown.isEmpty()) chosen = shown.getFirst();
        if (shown.isEmpty()) {
            Page.empty(ui, book.bases().isEmpty() ? "No bases yet" : "Nothing matches", book.bases().isEmpty() ? "What World Finds, Base Hunter, Auto RTP and Seed Compare find is written down here by itself." : "Try another word.", x, y, lw, h);
        } else {
            float at = ui.beginScroll("bases/list", x, y, lw, h), tall = 48;
            for (int i = 0; i < shown.size(); i++) line(ui, book, shown.get(i), x, at + i * tall, lw - 9, tall - 4);
            ui.endScroll(x, y, lw, h, shown.size() * tall);
        }
        Page.card(ui, sx, y, side, h);
        if (chosen == null) Page.empty(ui, "Choose a base", "See it larger and write something about it.", sx, y, side, h);
        else detail(ui, book, chosen, sx, y, side, h);
    }

    private void line(Ui ui, BaseBook book, Base b, float x, float y, float w, float h) {
        Canvas c = ui.c;
        if (!c.visible(x, y, w, h)) return;
        String id = "bases/" + b.id;
        if (ui.click(id, x, y, w, h)) {
            chosen = b;
            ui.unfocus();
        }
        ui.entry(id, b == chosen, x, y, w, h);
        float pw = (h - 8) * 16 / 9;
        pictures.fill(ui, book.file(b), x + 4, y + 4, pw, h - 8);
        float tx = x + pw + 12, room = w - pw - 18;
        double far = distance(b);
        String where = far < 0 ? Session.dimensionName(b.dimension) : Format.distance(far);
        c.textMid(Face.SEMIBOLD, 9, c.fit(Face.SEMIBOLD, 9, b.name, room - c.width(Face.MONO, 7.5f, where) - 8), tx, y + 10, Theme.text());
        c.textRight(Face.MONO, 7.5f, where, x + w - 8, y + 10, Theme.text2());
        c.textMid(Face.REGULAR, 7.5f, c.fit(Face.REGULAR, 7.5f, b.note.isEmpty() ? b.what : b.note, room), tx, y + 22, b.note.isEmpty() ? Theme.text2() : Theme.accent2());
        c.textMid(Face.MONO, 7.2f, b.x + ", " + b.y + ", " + b.z, tx, y + 34, Theme.text2());
        c.textRight(Face.REGULAR, 7.2f, Format.ago(b.found), x + w - 8, y + 34, Theme.text2());
        if (b.visited > 0) c.icon("check", x + 10, y + 10, 7, Theme.accent2());
    }

    private void detail(Ui ui, BaseBook book, Base b, float x, float y, float w, float h) {
        Canvas c = ui.c;
        float ix = x + 12, iw = w - 26, at = ui.beginScroll("bases/detail", x, y + 1, w, h - 52), start = at;
        at += 11;
        float ph = Math.min(iw * 9 / 16, h * 0.42f);
        pictures.fill(ui, book.file(b), ix, at, iw, ph);
        c.stroke(ix, at, iw, ph, 4, 0.6f, Theme.veil(0.14f));
        at += ph + 8;
        String name = ui.textField("bases/name" + b.id, b.name, "Name", ix, at, iw, 18, 40, null);
        if (!name.equals(b.name)) {
            b.name = name;
            book.changed();
        }
        at += 24;
        String note = ui.textField("bases/note" + b.id, b.note, "Notes", ix, at, iw, 18, 300, "pencil");
        if (!note.equals(b.note)) {
            b.note = note;
            book.changed();
        }
        at += 23;
        // Longer ones in full.
        if (c.width(Face.REGULAR, 8.5f, b.note) > iw - 34) at += c.wrapped(Face.REGULAR, 8, b.note, ix + 2, at, iw - 4, 10.5f, Theme.text2()) + 4;
        at += c.wrapped(Face.REGULAR, 8, b.what, ix + 2, at + 1, iw - 4, 10.5f, Theme.text()) + 6;
        at += Page.row(ui, "Coordinates", b.x + ", " + b.y + ", " + b.z, ix, at, iw);
        double far = distance(b);
        at += Page.row(ui, "Dimension", Session.dimensionName(b.dimension), ix, at, iw);
        if (far >= 0) at += Page.row(ui, "From you", Format.distance(far), ix, at, iw);
        at += Page.row(ui, "Found", Format.ago(b.found), ix, at, iw);
        at += Page.row(ui, "You were there", b.visited == 0 ? "Not yet" : Format.ago(b.visited), ix, at, iw);
        ui.endScroll(x, y + 1, w, h - 52, at - start + 6);
        float third = (w - 36) / 3, by = y + h - 46;
        if (ui.button("bases/go", "Go there", x + 12, by, third, 17) && far >= 0) {
            UnityClient.mc().setScreen(null);
            if (!Travel.get().go(book, new BlockPos(b.x, b.y, b.z), 12, Travel.Way.AUTO)) UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "Can't go there", Travel.get().reason());
        }
        if (ui.button("bases/copy", "Copy", x + 18 + third, by, third, 17)) {
            UnityClient.mc().keyboardHandler.setClipboard(b.x + " " + b.y + " " + b.z);
            UnityClient.get().notifications.post(NotificationManager.Type.SUCCESS, "Coordinates copied", b.name);
        }
        if (ui.button("bases/waypoint", "Waypoint", x + 24 + third * 2, by, third, 17)) UnityClient.get().waypoints.add(b.name, "Bases", new BlockPos(b.x, b.y, b.z), b.dimension, 0xFFFFB454);
        by += 22;
        if (ui.button("bases/shot", "New picture", x + 12, by, third * 2 + 6, 17) && far >= 0) {
            UnityClient.mc().setScreen(null);
            book.picture(b);
            UnityClient.get().notifications.post(NotificationManager.Type.SUCCESS, "New picture", b.name);
        }
        if (ui.button("bases/delete", "Delete", x + 24 + third * 2, by, third, 17)) ui.confirm("Delete " + b.name + "?", "Its picture and notes go too, and it isn't written down again by itself.", "Delete", true, () -> book.remove(b));
    }
}
