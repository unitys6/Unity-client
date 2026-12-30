package unity.gui.panels;

import java.util.List;
import unity.UnityClient;
import unity.core.ClientManager;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.rendering.fonts.Face;

/** One entry of the main window's navigation. A page with tabs answers to several ids. */
public abstract class Page {
    public final String label, icon;
    public final List<String> ids;

    protected Page(String label, String icon, String... ids) {
        this.label = label;
        this.icon = icon;
        this.ids = List.of(ids);
    }

    /** Told which of its ids it was opened by. */
    public void show(String id) {}

    public abstract void draw(Ui ui, float x, float y, float w, float h);

    /** Whether the module settings panel belongs beside this page. */
    public boolean modules() {
        return false;
    }

    /** The window closed: let go of textures and the like. */
    public void closed() {}

    protected static ClientManager client() {
        return UnityClient.get();
    }

    /** The line under the page's name in the window's header. */
    public String about() {
        return "";
    }

    public String title() {
        return label;
    }

    /** A small caption over a group. */
    protected static float caption(Ui ui, String text, float x, float y) {
        ui.label(Face.SEMIBOLD, 8, text, x, y + 5, Theme.text2());
        return 16;
    }

    protected static void card(Ui ui, float x, float y, float w, float h) {
        ui.panel(x, y, w, h);
    }

    /** What to say when there's nothing to show, in the middle of a box. */
    protected static void empty(Ui ui, String title, String text, float x, float y, float w, float h) {
        float cx = x + w / 2, cy = y + h / 2 - 12;
        ui.c.moon(cx, cy - 10, 9, 0.05f, Theme.disabled());
        ui.labelCentered(Face.SEMIBOLD, 9.5f, title, cx, cy + 10, Theme.text());
        List<String> lines = ui.c.wrap(Face.REGULAR, 8, text, Math.min(260, w - 24));
        for (int i = 0; i < lines.size(); i++) ui.c.textCentered(Face.REGULAR, 8, lines.get(i), cx, cy + 23 + i * 10.5f, Theme.text2());
    }

    /** Label on the left, value on the right. */
    protected static float row(Ui ui, String label, String value, float x, float y, float w, int color) {
        float room = w - ui.label(Face.REGULAR, 7.8f, label, x, y + 6, Theme.text2()) - 8;
        ui.c.textRight(Face.MONO, 8, ui.c.fit(Face.MONO, 8, value, room), x + w, y + 6, color);
        return 12.5f;
    }

    protected static float row(Ui ui, String label, String value, float x, float y, float w) {
        return row(ui, label, value, x, y, w, Theme.text());
    }
}
