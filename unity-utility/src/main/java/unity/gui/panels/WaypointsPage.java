package unity.gui.panels;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import unity.UnityClient;
import unity.core.NotificationManager;
import unity.core.Session;
import unity.gui.components.ColorPicker;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.utils.Format;
import unity.world.waypoints.Portals;
import unity.world.waypoints.Waypoint;
import unity.world.waypoints.WaypointManager;

/** The waypoint manager, with the portal calculator beside it. */
public final class WaypointsPage extends Page {
    private static final List<String> SORTS = List.of("Nearest", "Newest", "Name");
    private String filter = "";
    private String category = "All";
    private int sort;
    private Waypoint chosen;
    /** Coordinates being typed; applied when they make sense. */
    private String[] fields = {"", "", ""};
    private String px = "0", pz = "0";
    private boolean fromNether;

    public WaypointsPage() {
        super("Waypoints", "map-pin", "waypoints");
    }

    @Override
    public String about() {
        return client().waypoints.all().size() + " saved  ·  " + client().session.label();
    }

    private void choose(Waypoint w) {
        chosen = w;
        fields = new String[] {String.valueOf(w.x), String.valueOf(w.y), String.valueOf(w.z)};
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        WaypointManager waypoints = client().waypoints;
        float side = Math.min(236, w * 0.42f), lw = w - side - 10, sx = x + lw + 10;
        if (ui.button("wp/add", "New here", sx, y, side - 50, 20, Theme.accent()) && UnityClient.mc().player != null) {
            choose(waypoints.add("Waypoint", category.equals("All") ? "General" : category, UnityClient.mc().player.blockPosition(), client().session.dimension(), Waypoint.COLORS[waypoints.all().size() % Waypoint.COLORS.length]));
            ui.focus("wp/name", chosen.name);
        }
        if (ui.icon("wp/export", "copy", x + w - 11, y + 10, 10, "Copy all waypoints, to share or back up")) {
            UnityClient.mc().keyboardHandler.setClipboard(waypoints.exportText());
            client().notifications.post(NotificationManager.Type.SUCCESS, "Waypoints copied", "Paste them anywhere, or use import on another computer");
        }
        if (ui.icon("wp/import", "download", x + w - 32, y + 10, 10, "Add waypoints from the clipboard")) {
            int added = waypoints.importText(UnityClient.mc().keyboardHandler.getClipboard());
            client().notifications.post(added < 0 ? NotificationManager.Type.ERROR : NotificationManager.Type.SUCCESS, added < 0 ? "Nothing to import" : "Waypoints imported",
                added < 0 ? "The clipboard doesn't hold a Unity waypoint export" : added == 0 ? "You had all of them already" : added + " added");
        }
        List<String> categories = new ArrayList<>(List.of("All"));
        categories.addAll(waypoints.categories());
        if (!categories.contains(category)) category = "All";
        filter = ui.textField("wp/filter", filter, "Find a waypoint", x, y, lw * 0.36f, 20, 30, "search");
        ui.select("wp/category", categories, categories.indexOf(category), x + lw * 0.36f + 6, y, lw * 0.26f, 20, i -> category = categories.get(i));
        sort = ui.segmented("wp/sort", SORTS, sort, x + lw * 0.62f + 12, y, lw * 0.38f - 12, 20);
        String wanted = filter.strip().toLowerCase(Locale.ROOT);
        List<Waypoint> shown = waypoints.all().stream().filter(p -> (category.equals("All") || p.category.equals(category)) && p.name.toLowerCase(Locale.ROOT).contains(wanted)).sorted(switch (sort) {
            case 1 -> Comparator.comparingLong((Waypoint p) -> -p.created);
            case 2 -> Comparator.comparing((Waypoint p) -> p.name, String.CASE_INSENSITIVE_ORDER);
            default -> Comparator.comparingDouble((Waypoint p) -> WaypointManager.distance(p) < 0 ? Double.MAX_VALUE : WaypointManager.distance(p));
        }).toList();
        float ly = y + 27, lh = h - 27;
        if (shown.isEmpty()) {
            empty(ui, waypoints.all().isEmpty() ? "No waypoints yet" : "Nothing matches", waypoints.all().isEmpty() ? "New here saves the spot you're standing on." : "Try another word or category.", x, ly, lw, lh);
        } else {
            float at = ui.beginScroll("wp/list", x, ly, lw, lh);
            for (int i = 0; i < shown.size(); i++) line(ui, shown.get(i), x, at + i * 27, lw - 9);
            ui.endScroll(x, ly, lw, lh, shown.size() * 27);
        }
        float portal = 92, tall = lh - portal - 8;
        card(ui, sx, ly, side, tall);
        if (chosen != null && !waypoints.all().contains(chosen)) chosen = null;
        if (chosen == null) empty(ui, "Choose a waypoint", "Rename it, move it or change its colour.", sx, ly, side, tall);
        else detail(ui, chosen, sx, ly, side, tall);
        portal(ui, sx, y + h - portal, side, portal);
    }

    private void line(Ui ui, Waypoint w, float x, float y, float width) {
        Canvas c = ui.c;
        if (!c.visible(x, y, width, 25)) return;
        String id = "wp/" + w.id;
        ui.entry(id, w == chosen, x, y, width, 25);
        c.pushAlpha(w.visible ? 1 : 0.5f);
        c.poly(w.color, x + 12, y + 8, x + 16.5f, y + 12.5f, x + 12, y + 17, x + 7.5f, y + 12.5f);
        c.textMid(Face.SEMIBOLD, 9, c.fit(Face.SEMIBOLD, 9, w.name, width - 120), x + 24, y + 8.5f, Theme.text());
        c.textMid(Face.REGULAR, 7.5f, w.x + ", " + w.y + ", " + w.z + "   " + w.category, x + 24, y + 18, Theme.text2());
        double far = WaypointManager.distance(w);
        c.textRight(Face.MONO, 8, far < 0 ? Session.dimensionName(w.dimension) : Format.distance(far), x + width - 26, y + 12.5f, Theme.text());
        c.popAlpha();
        if (ui.icon(id + "/eye", w.visible ? "eye" : "eye-off", x + width - 13, y + 12.5f, 9, w.visible ? "Hide" : "Show")) {
            w.visible = !w.visible;
            client().waypoints.changed();
        } else if (ui.click(id, x, y, width, 25)) {
            choose(w);
        }
    }

    private void detail(Ui ui, Waypoint w, float x, float y, float width, float h) {
        Canvas c = ui.c;
        float ix = x + 12, iw = width - 26, at = ui.beginScroll("wp/detail", x, y + 1, width, h - 30), start = at;
        at += 10;
        String name = ui.textField("wp/name", w.name, "Name", ix, at, iw - 32, 18, 36, null);
        if (!name.equals(w.name)) {
            w.name = name;
            client().waypoints.changed();
        }
        ColorPicker.swatch(ui, "wp/color", w.color, ix + iw - 26, at + 1.5f, argb -> {
            w.color = argb | 0xFF000000;
            client().waypoints.changed();
        });
        at += 26;
        float third = (iw - 12) / 3;
        for (int i = 0; i < 3; i++) {
            float fx = ix + i * (third + 6);
            c.textMid(Face.REGULAR, 7.5f, List.of("X", "Y", "Z").get(i), fx, at + 4, Theme.text2());
            fields[i] = ui.textField("wp/axis" + i, fields[i], "0", fx, at + 10, third, 17, 9, null);
        }
        Integer nx = number(fields[0]), ny = number(fields[1]), nz = number(fields[2]);
        if (nx != null && ny != null && nz != null && (nx != w.x || ny != w.y || nz != w.z)) {
            w.x = nx;
            w.y = ny;
            w.z = nz;
            client().waypoints.changed();
        }
        at += 34;
        ui.label(Face.REGULAR, 7.5f, "Category", ix, at + 4, Theme.text2());
        String group = ui.textField("wp/group", w.category, "General", ix, at + 10, iw, 17, 20, "tag");
        if (!group.equals(w.category)) {
            w.category = group;
            client().waypoints.changed();
        }
        at += 34;
        at += row(ui, "Dimension", Session.dimensionName(w.dimension), ix, at, iw);
        double far = WaypointManager.distance(w);
        at += row(ui, "From you", far < 0 ? "Other dimension" : Format.distance(far), ix, at, iw);
        String other = w.dimension.equals(Portals.NETHER) ? Portals.OVERWORLD : Portals.NETHER;
        if (Portals.linked(w.dimension, other)) at += row(ui, other.equals("minecraft:the_nether") ? "In the Nether" : "In the Overworld", Portals.convert(w.x, w.dimension, other) + ", " + Portals.convert(w.z, w.dimension, other), ix, at, iw);
        ui.endScroll(x, y + 1, width, h - 30, at - start + 6);
        float half = (width - 30) / 2;
        if (ui.button("wp/here", "Move here", x + 12, y + h - 24, half, 17) && UnityClient.mc().player != null) {
            BlockPos me = UnityClient.mc().player.blockPosition();
            w.x = me.getX();
            w.y = me.getY();
            w.z = me.getZ();
            w.dimension = client().session.dimension();
            choose(w);
            client().waypoints.changed();
        }
        if (ui.button("wp/delete", "Delete", x + 18 + half, y + h - 24, half, 17)) ui.confirm("Delete " + w.name + "?", "It can't be brought back.", "Delete", true, () -> client().waypoints.remove(w));
    }

    private static Integer number(String text) {
        try {
            int v = Integer.parseInt(text.strip());
            return Math.abs(v) <= 30_000_000 ? v : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void portal(Ui ui, float x, float y, float w, float h) {
        Canvas c = ui.c;
        card(ui, x, y, w, h);
        ui.label(Face.SEMIBOLD, 8.6f, "Portal calculator", x + 12, y + 13, Theme.text());
        if (ui.icon("portal/me", "navigation", x + w - 16, y + 13, 9, "Use where you are") && UnityClient.mc().player != null) {
            px = String.valueOf(UnityClient.mc().player.getBlockX());
            pz = String.valueOf(UnityClient.mc().player.getBlockZ());
            fromNether = client().session.dimension().equals(Portals.NETHER);
        }
        fromNether = ui.segmented("portal/from", List.of("To the Nether", "To the Overworld"), fromNether ? 1 : 0, x + 12, y + 24, w - 24, 16) == 1;
        float half = (w - 30) / 2;
        px = ui.textField("portal/x", px, "X", x + 12, y + 46, half, 17, 9, null);
        pz = ui.textField("portal/z", pz, "Z", x + 18 + half, y + 46, half, 17, 9, null);
        Integer nx = number(px), nz = number(pz);
        String result = nx == null || nz == null ? "Type two whole numbers" : (fromNether ? Portals.toOverworld(nx) : Portals.toNether(nx)) + ", " + (fromNether ? Portals.toOverworld(nz) : Portals.toNether(nz));
        ui.label(Face.REGULAR, 8, "Build at", x + 12, y + 77, Theme.text2());
        c.textRight(nx == null || nz == null ? Face.REGULAR : Face.MONO, nx == null || nz == null ? 8 : 10, result, x + w - 13, y + 77, nx == null || nz == null ? Theme.text2() : Theme.accent2());
    }
}
