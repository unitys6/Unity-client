package unity.gui.clickgui;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import java.util.ArrayList;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import unity.UnityClient;
import unity.gui.Drops;
import unity.core.ClientOptions;
import unity.core.Layout;
import unity.gui.animations.Anim;
import unity.gui.components.Logo;
import unity.gui.components.Ui;
import unity.gui.panels.BuilderPage;
import unity.gui.panels.CategoryPage;
import unity.gui.panels.ConfigsPage;
import unity.gui.panels.HomePage;
import unity.gui.panels.ModuleCards;
import unity.gui.panels.Page;
import unity.gui.panels.PacketsPage;
import unity.gui.panels.PlayersPage;
import unity.gui.panels.ScreenshotsPage;
import unity.gui.panels.SearchPage;
import unity.gui.panels.SettingsPage;
import unity.gui.panels.WaypointsPage;
import unity.gui.panels.WorldPage;
import unity.gui.themes.Theme;
import unity.hud.editor.HudEditorScreen;
import unity.modules.Category;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;

/**
 * Unity's main window, a pane of frosted glass: categories on the left (or along the top), a page in the
 * middle, and a module's settings on the right once one is chosen.
 */
public final class UnityScreen extends Screen {
    private static final float NAV = 142, CORNER = 18, FOOTER = 40, MARGIN = 14;
    private static final Ui UI = new Ui();
    private static final SearchPage SEARCH = new SearchPage();
    private static final List<Page> PAGES = new ArrayList<>();
    /** Not in the list, but there for who asks for it by name. */
    private static final Page PACKETS = new PacketsPage();
    /** Where the list goes on after the categories. */
    private static final int TOOLS;
    private static String search = "";

    static {
        PAGES.add(new HomePage());
        for (Category category : Category.values()) if (!UnityClient.get().modules.in(category).isEmpty()) PAGES.add(new CategoryPage(category));
        TOOLS = PAGES.size();
        PAGES.addAll(List.of(new WorldPage(), new PlayersPage(), new WaypointsPage(), new BuilderPage(), new ConfigsPage(), new ScreenshotsPage(), new SettingsPage()));
    }

    /** 0 closed, 1 open. */
    private float open;
    /** Seconds the logo has been flashing across the window it opens. */
    private float flash;
    /** This frame's measures: the header's height, and whether the categories are along the top. */
    private float header;
    private boolean top;
    private boolean closing;
    private boolean columns;
    private Boolean nextLayout;
    private final Dropdown dropdown = new Dropdown();
    private long last = System.nanoTime();
    private Page page;

    public UnityScreen() {
        super(Component.literal("Unity Client"));
        page = find(UnityClient.get().layout.page);
        page.show(UnityClient.get().layout.page);
        columns = UnityClient.get().modules.get(unity.modules.render.GuiSwitch.class).isEnabled();
        UI.arrive();
        UnityClient.get().sounds.open();
    }

    /** Opens the window, on a page if one is named. Works from anywhere, this window included. */
    public static void open(String id) {
        if (id != null) UnityClient.get().layout.page = id;
        search = "";
        UI.closePopup();
        if (UnityClient.mc().screen instanceof UnityScreen screen && !screen.closing) screen.go(id == null ? screen.page : find(id), id);
        else UnityClient.mc().setScreen(new UnityScreen());
        if (id != null && UnityClient.mc().screen instanceof UnityScreen active) {
            active.dropdown.dismiss();
            active.nextLayout = null;
            active.columns = false;
        }
    }

    public static List<String> pages() {
        return PAGES.stream().flatMap(p -> p.ids.stream()).toList();
    }

    private static Page find(String id) {
        for (Page p : PAGES) if (p.ids.contains(id)) return p;
        if (PACKETS.ids.contains(id)) return PACKETS;
        return PAGES.get(1);
    }

    public static Ui ui() {
        return UI;
    }

    /** Whether the keyboard is busy with a text field or a key prompt. */
    public boolean typing() {
        return UI.typing();
    }

    public Page page() {
        return page;
    }

    private void go(Page to, String id) {
        if (id != null) {
            to.show(id);
            UnityClient.get().layout.page = id;
            UnityClient.get().config.markDirty();
        }
        if (to != page) {
            UI.restart("in/page", 0);
            UI.arrive();
        }
        page = to;
    }

    // ------------------------------------------------------------ input

    @Override
    public void onFilesDrop(List<Path> files) {
        Drops.take(files);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubled) {
        UI.onPress(e, doubled);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        UI.onRelease(e);
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double sideways, double amount) {
        UI.onScroll(amount);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (UI.onKey(e)) return true;
        if (e.key() == GLFW.GLFW_KEY_ESCAPE) {
            if (columns && dropdown.dismiss()) return true;
            if (!search.isEmpty()) search = "";
            else onClose();
        }
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent e) {
        // Typing anywhere starts a search.
        if (!UI.typing() && !UI.popupOpen() && Character.isLetterOrDigit(e.codepoint())) UI.focus("search", search);
        UI.onChar(e.codepoint());
        return true;
    }

    @Override
    public void onClose() {
        if (closing) return;
        closing = true;
        UI.closePopup();
        UnityClient.get().sounds.close();
    }

    @Override
    public void removed() {
        dropdown.dismiss();
        UI.close();
        PAGES.forEach(Page::closed);
        PACKETS.closed();
        UnityClient.get().config.markDirty();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------ drawing

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        float a = Anim.smooth(open);
        g.fillGradient(0, 0, width, height, Theme.alpha(Theme.background(), (int) (0x48 * a)), Theme.alpha(Theme.background(), (int) (0x88 * a)));
    }

    /** Physical pixels per unit: two at 1080p, and always enough for the smallest window to fit. */
    private static float unit(Window window) {
        float w = window.getWidth(), h = window.getHeight();
        float wanted = Math.max(0.8f, Math.min(w / 960, h / 540)) * UnityClient.get().options.uiScale.f();
        return Math.min(wanted, Math.min(w / (Layout.MIN_WIDTH + 12), h / (Layout.MIN_HEIGHT + 12)));
    }

    @Override
    public void render(GuiGraphics g, int gx, int gy, float delta) {
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - last) / 1e9f);
        last = now;
        Window window = minecraft.getWindow();
        float unit = unit(window), sw = window.getWidth() / unit, sh = window.getHeight() / unit;
        ClientOptions options = UnityClient.get().options;
        double speed = options.animations.get();
        boolean instant = speed >= options.animations.max;
        open = instant ? closing ? 0 : 1 : Math.max(0, Math.min(1, open + (closing ? -dt / 0.13f : dt / 0.2f) * (float) speed));
        flash = instant ? 1 : flash + dt * (float) speed;
        if (closing && open <= 0) {
            minecraft.setScreen(null);
            return;
        }
        Canvas c = Canvas.begin(g, unit);
        float mx = (float) (minecraft.mouseHandler.xpos() * window.getWidth() / Math.max(1, window.getScreenWidth()) / unit);
        float my = (float) (minecraft.mouseHandler.ypos() * window.getHeight() / Math.max(1, window.getScreenHeight()) / unit);
        if (nextLayout != null) {
            dropdown.dismiss();
            UI.closePopup();
            UI.unfocus();
            search = "";
            columns = nextLayout;
            nextLayout = null;
        }
        UI.begin(c, mx, my, dt, sw, sh);
        Layout layout = UnityClient.get().layout;
        layout.navigation(options.navigation.get());
        top = options.navigation.get() == ClientOptions.Navigation.TOP;
        float w = Math.min(layout.width, sw - 12), h = Math.min(layout.height, sh - 12);
        float x = Math.max(6, Math.min(sw - w - 6, layout.centreX * sw - w / 2)), y = Math.max(6, Math.min(sh - h - 6, layout.centreY * sh - h / 2));
        header = Math.max(48, Math.min(62, h * 0.135f));
        float t = Anim.smooth(open), size = 0.955f + 0.045f * t, cx = x + w / 2, cy = y + h / 2;
        c.pushAlpha(t);
        c.push(cx - cx * size, cy - cy * size + (1 - t) * 8, size);
        if (columns) {
            if (UI.shortcut(GLFW.GLFW_KEY_F)) UI.focus("search", search);
            search = dropdown.draw(UI, sw, sh, search);
        } else {
            window(c, x, y, w, h);
            move(layout, x, y, w, h, sw, sh);
        }
        UI.end();
        c.pop();
        c.popAlpha();
        if (!columns && !closing && flash < 0.42f) {
            // The mark sweeps over the window as it opens, and is gone before anything needs reading.
            c.pushAlpha(Anim.smooth(flash / 0.09f) * (1 - Anim.smooth((flash - 0.13f) / 0.27f)));
            Logo.draw(c, cx, cy, 1.9f + flash * 2.6f);
            c.popAlpha();
        }
        UnityClient.get().notifications.render(c, sw, sh, dt, List.of());
        c.flush();
    }

    /** Finish handling the click in its original layout before switching. */
    public void layoutChanged(boolean compact) {
        nextLayout = compact;
    }

    private static boolean searching() {
        return !search.isBlank();
    }

    private Page shown() {
        return searching() ? SEARCH : page;
    }

    private void window(Canvas c, float x, float y, float w, float h) {
        c.shadow(x, y + 10, w, h, CORNER, 34, 0xA8000000);
        // Lighter where the moon would be, nearly black at the foot; the world shows through all of it.
        c.glass(x, y, w, h, CORNER, Theme.alpha(Theme.mix(Theme.panel(), Theme.raised(), 0.7f), 0xCE), Theme.alpha(Theme.background(), 0xEA));
        c.gradientV(x, y, w, Math.min(h, 150), CORNER, Theme.veil(0.085f), Theme.veil(0));
        UI.clip(x + 1, y + 1, w - 2, h - 2);
        c.glow(top ? x + 56 : x + NAV / 2, y + 20, 170, Theme.alpha(Theme.glow(), 0x1E));
        UI.unclip();
        c.strokeV(x, y, w, h, CORNER, 0.75f, Theme.veil(0.26f), Theme.veil(0.09f));

        SEARCH.query(UI, search);
        header(c, x, y, w);
        Page shown = shown();
        Layout layout = UnityClient.get().layout;
        float left = x, under = y + header, room = h - header;
        if (top) {
            chips(x + MARGIN + 2, under + 9, w - 2 * MARGIN - 4);
            under += 34;
            room -= 34 + FOOTER;
            footer(c, x, y + h - FOOTER, w);
        } else {
            sidebar(c, x, under, room);
            left += NAV;
        }
        float right = UI.ease("inspector/open", shown.modules() && Inspector.selected() != null ? 1 : 0, 15) * layout.inspector, pw = x + w - left - right;
        // Pages keep clear of the window's round corners and edge.
        float in = UI.ease("in/page", 1, 13), pad = MARGIN - 4;
        UI.clip(left + 1, under + 1, pw - 2, room - (top ? 1 : 3));
        c.pushAlpha(in);
        ModuleCards.beside(right, layout.inspector);
        shown.draw(UI, left + MARGIN + (top ? 2 : 0), under + pad - (top ? 5 : 0), pw - 2 * MARGIN - (top ? 4 : 0) + 5, room - pad - (top ? 0 : MARGIN));
        c.popAlpha();
        UI.unclip();
        if (right > 1) {
            float ix = x + w - right, ih = y + h - (top ? FOOTER : 0) - under;
            UI.ruleDown(ix, under - (top ? 26 : 0), ih + (top ? 26 : 0));
            UI.clip(ix, under + 1 - (top ? 30 : 0), right - 1, ih + (top ? 30 : 0) - 2);
            Inspector.draw(UI, ix, under, layout.inspector, ih);
            UI.unclip();
        }
    }

    private void header(Canvas c, float x, float y, float w) {
        float cy = y + header / 2, fit = Math.min(1, header / 58);
        Logo.draw(c, x + (top ? 56 : NAV / 2), cy + 1, fit);
        float left = x + (top ? 108 : NAV + MARGIN), round = Math.min(26, header - 20), right = x + w - MARGIN - 2;
        if (UI.round("close", "x", right - round / 2, cy, round / 2, false, "Close")) onClose();
        float sw = Math.max(110, Math.min(176, (w - (left - x)) * 0.36f)), sx = right - round - 9 - sw;
        search = UI.textField("search", search, Ui.cased("Search"), sx, cy - round / 2, sw, round, 40, "search");
        if (!search.isEmpty() && UI.icon("search/clear", "x", sx + sw - 13, cy, 7, "Clear")) {
            search = "";
            UI.unfocus();
        }
        if (UI.shortcut(GLFW.GLFW_KEY_F)) UI.focus("search", search);
        Page shown = shown();
        float in = UI.ease("in/page", 1, 13), room = sx - left - 12;
        c.pushAlpha(in);
        c.push((1 - in) * -6, 0, 1);
        UI.label(Face.SEMIBOLD, 14.5f * fit, UI.labelFit(Face.SEMIBOLD, 14.5f * fit, shown.title(), room), left, cy - 6.5f * fit, Theme.text());
        String about = shown.about(), fits = UI.labelFit(Face.SEMIBOLD, 7.4f, about, room);
        UI.label(Face.SEMIBOLD, 7.4f, fits, left, cy + 9 * fit, Theme.text2());
        if (fits.endsWith("…") && UI.over(left, cy + 3, room, 13)) UI.tooltip(about);
        c.pop();
        c.popAlpha();
        UI.rule(x + MARGIN, y + header, w - 2 * MARGIN);
    }

    /** Goes to a page picked from the navigation. */
    private void pick(Page p) {
        if (page != p) UnityClient.get().sounds.page();
        search = "";
        UI.unfocus();
        // A page with tabs reopens on the tab it was left at.
        go(p, p.ids.size() == 1 || !p.ids.contains(UnityClient.get().layout.page) ? p.ids.getFirst() : UnityClient.get().layout.page);
    }

    private static int on(Page p) {
        return p instanceof CategoryPage category ? (int) UnityClient.get().modules.in(category.category).stream().filter(m -> m.isEnabled()).count() : -1;
    }

    private void sidebar(Canvas c, float x, float y, float h) {
        UI.ruleDown(x + NAV, y, h);
        // Tighter rows in a short window, so the whole list always fits.
        int rows = PAGES.size();
        float row = Math.min(23, (h - 56) / rows), at = y + 8, target = at, start = at;
        for (Page p : PAGES.subList(0, PAGES.size() - 1)) {
            if (p == PAGES.get(TOOLS)) at += 8;
            if (p == page) target = at;
            at += row;
        }
        boolean dim = searching() || page == PAGES.getLast();
        float mark = UI.ease("nav/mark", target - start, 20) + start, lit = UI.ease("nav/lit", dim ? 0 : 1, 16), r = Math.min(9, (row - 2) / 2);
        if (lit > 0.02f) {
            c.shadow(x + 10, mark, NAV - 20, row - 2, r, 7, Theme.fade(Theme.glow(), 0.22f * lit));
            UI.soft(x + 10, mark, NAV - 20, row - 2, r, lit);
        }
        at = start;
        for (Page p : PAGES.subList(0, PAGES.size() - 1)) {
            if (p == PAGES.get(TOOLS)) {
                UI.rule(x + 14, at + 2.5f, NAV - 28);
                at += 8;
            }
            if (entry(c, "nav/" + p.label, p.label, p.icon, on(p), x, at, row, p == page && !dim)) pick(p);
            at += row;
        }
        if (entry(c, "nav/hud", "HUD Editor", "layout-dashboard", -1, x, at, row, false)) minecraft.setScreen(new HudEditorScreen(this));
        float foot = y + h - 38;
        UI.rule(x + 14, foot - 1, NAV - 28);
        settings(x + 12, foot + 5, NAV - 24, 23);
    }

    private boolean entry(Canvas c, String id, String label, String icon, int count, float x, float y, float row, boolean chosen) {
        boolean clicked = UI.click(id, x + 10, y, NAV - 20, row - 2);
        float hot = UI.ease(id, chosen ? 1 : UI.hover(id, x + 10, y, NAV - 20, row - 2) ? 0.7f : 0, 18), mid = y + row / 2 - 1;
        int color = Theme.mix(Theme.text2(), Theme.text(), hot);
        c.icon(icon, x + 23, mid, 10, chosen ? Theme.mix(Theme.accent2(), 0xFFFFFFFF, 0.35f) : color);
        UI.label(Face.SEMIBOLD, 7.9f, label, x + 35 + hot * 1.5f, mid, color);
        if (count > 0) c.textRight(Face.SEMIBOLD, 7.4f, String.valueOf(count), x + NAV - 19, mid, Theme.mix(Theme.accent2(), Theme.text(), chosen ? 0.6f : 0));
        return clicked;
    }

    /** The way to Unity's own settings, at the foot of the window. */
    private void settings(float x, float y, float w, float h) {
        Page p = PAGES.getLast();
        if (UI.pill("nav/" + p.label, p.icon, p.label, page == p && !searching(), x, y, w, h)) pick(p);
    }

    /** The categories along the top. */
    private void chips(float x, float y, float w) {
        List<String> labels = new ArrayList<>();
        int[] counts = new int[9];
        for (int i = 0; i < 9; i++) {
            Page p = PAGES.get(i);
            labels.add(i == 0 ? "All" : p.label);
            counts[i] = i == 0 ? (int) UnityClient.get().modules.all().stream().filter(m -> m.isEnabled()).count() : on(p) == 0 ? -1 : on(p);
        }
        int now = searching() ? -1 : PAGES.indexOf(page), chosen = UI.pills("nav/chip", labels, counts, now, x, y, w);
        if (chosen != now) pick(PAGES.get(chosen));
    }

    /** Below the page when the categories are along the top: settings, the pages that aren't modules, the version. */
    private void footer(Canvas c, float x, float y, float w) {
        UI.rule(x + MARGIN, y, w - 2 * MARGIN);
        float cy = y + FOOTER / 2 - 1, at = x + MARGIN + 2;
        settings(at, cy - 12, 104, 24);
        at += 104 + 20;
        for (Page p : PAGES.subList(TOOLS, PAGES.size() - 1)) {
            if (UI.round("nav/" + p.label, p.icon, at, cy, 12, page == p && !searching(), p.label)) pick(p);
            at += 29;
        }
        if (UI.round("nav/hud", "layout-dashboard", at, cy, 12, false, "HUD Editor")) minecraft.setScreen(new HudEditorScreen(this));
        UI.labelRight(Face.SEMIBOLD, 7.4f, "Unity Client  ·  " + UnityClient.version(), x + w - 26, cy, Theme.faint());
    }

    /** Dragging and resizing. After everything else, so controls near the edges come first. */
    private void move(Layout layout, float x, float y, float w, float h, float sw, float sh) {
        Canvas c = UI.c;
        boolean corner = UI.hover("window/size", x + w - 15, y + h - 15, 15, 15);
        float hot = UI.ease("window/size", corner || UI.dragging("window/size") ? 1 : 0, 18);
        // Follows the round corner.
        c.arc(x + w - CORNER, y + h - CORNER, CORNER - 3, 1.1f, 0.29f, 0.17f, Theme.mix(Theme.veil(0.16f), Theme.accent2(), hot));
        if (corner) UI.cursor(CursorTypes.RESIZE_ALL);
        if (UI.drag("window/size", x + w - 15, y + h - 15, 15, 15)) {
            // The top left corner stays where it is.
            float nw = Math.max(Layout.MIN_WIDTH, Math.min(sw - x - 6, UI.mouseX + 15 - UI.grabX() - x)), nh = Math.max(Layout.MIN_HEIGHT, Math.min(sh - y - 6, UI.mouseY + 15 - UI.grabY() - y));
            layout.width = nw;
            layout.height = nh;
            layout.centreX = (x + nw / 2) / sw;
            layout.centreY = (y + nh / 2) / sh;
        }
        float edge = x + w - layout.inspector;
        if (shown().modules() && Inspector.selected() != null) {
            if (UI.hover("window/inspector", edge - 3, y + header, 6, h - header)) UI.cursor(CursorTypes.RESIZE_EW);
            if (UI.drag("window/inspector", edge - 3, y + header, 6, h - header)) {
                layout.inspector = Math.max(180, Math.min(Math.min(360, w - (top ? 0 : NAV) - 210), x + w - UI.mouseX));
                c.rect(edge - 0.5f, y + header + 8, 1.5f, h - header - 16, 0.75f, Theme.accent());
            }
        }
        if (UI.drag("window/move", x, y, w, header)) {
            layout.centreX = clamp((UI.mouseX - UI.grabX() + w / 2) / sw);
            layout.centreY = clamp((UI.mouseY - UI.grabY() + h / 2) / sh);
            if (UI.doubled() && UI.pressedNow(0)) layout.resetWindow();
        }
    }

    private static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }
}
