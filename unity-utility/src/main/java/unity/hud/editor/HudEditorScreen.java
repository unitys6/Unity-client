package unity.hud.editor;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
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
import unity.config.ProfileKind;
import unity.core.ConfigManager;
import unity.gui.components.SettingRow;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.hud.HudRenderer;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;

/** Arranges the HUD on top of the running game: drag to move, pull a corner to resize, click for settings. */
public final class HudEditorScreen extends Screen {
    private static final float SNAP = 5, PANEL = 206;
    private static final Ui UI = new Ui();
    private final Screen parent;
    private HudModule selected;
    private boolean list = true;
    /** The left side while the panel would cover what's being edited. */
    private boolean onLeft = true;
    private long last = System.nanoTime();
    private float guideX = Float.NaN, guideY = Float.NaN;
    private float startScale, startSpan;
    /** Whether the pointer is on the chosen element's handle, part of which lies outside it. */
    private boolean handle;

    public HudEditorScreen(Screen parent) {
        super(Component.literal("HUD Editor"));
        this.parent = parent;
    }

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
        if (e.key() == GLFW.GLFW_KEY_ESCAPE) onClose();
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent e) {
        UI.onChar(e.codepoint());
        return true;
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent == null ? null : new unity.gui.clickgui.UnityScreen());
    }

    @Override
    public void removed() {
        UI.close();
        UnityClient.get().config.markDirty();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** The game stays clearly visible: that's what the HUD has to work against. */
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        g.fill(0, 0, width, height, Theme.alpha(Theme.background(), 0x50));
    }

    public static Ui ui() {
        return UI;
    }

    public HudModule selected() {
        return selected;
    }

    @Override
    public void render(GuiGraphics g, int gx, int gy, float delta) {
        if (minecraft.player == null) return;
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - last) / 1e9f);
        last = now;
        var window = minecraft.getWindow();
        float unit = HudRenderer.unit(), sw = window.getWidth() / unit, sh = window.getHeight() / unit;
        Canvas c = Canvas.begin(g, unit);
        float mx = (float) (minecraft.mouseHandler.xpos() * window.getWidth() / Math.max(1, window.getScreenWidth()) / unit);
        float my = (float) (minecraft.mouseHandler.ypos() * window.getHeight() / Math.max(1, window.getScreenHeight()) / unit);
        UI.begin(c, mx, my, dt, sw, sh);
        List<HudModule> elements = UnityClient.get().modules.hud();
        // Middle lines, to aim for.
        c.rect(sw / 2, 0, c.pixel(), sh, 0, Theme.alpha(Theme.text2(), 0x28));
        c.rect(0, sh / 2, sw, c.pixel(), 0, Theme.alpha(Theme.text2(), 0x28));
        for (HudModule m : elements) if (m.isEnabled()) m.render(c, sw, sh, true);
        // The panel is asked first, so an element under it doesn't take its clicks.
        float px = onLeft ? 8 : sw - PANEL - 8, ph = Math.min(sh - 16, 440);
        boolean blocked = UI.over(px, 8, PANEL, ph) || UI.popupOpen();
        guideX = guideY = Float.NaN;
        handle = false;
        HudModule hovered = null;
        if (!blocked) for (HudModule m : elements) if (m.isEnabled() && UI.over(m.x(sw), m.y(sh), m.width(), m.height())) hovered = m;
        for (int i = elements.size() - 1; i >= 0; i--) if (elements.get(i).isEnabled()) element(c, elements.get(i), sw, sh, blocked, hovered);
        if (!Float.isNaN(guideX)) c.rect(guideX - c.pixel(), 0, c.pixel() * 2, sh, 0, Theme.accent());
        if (!Float.isNaN(guideY)) c.rect(0, guideY - c.pixel(), sw, c.pixel() * 2, 0, Theme.accent());
        if (!blocked && !handle && hovered == null && UI.pressedNow(0) && !UI.typing()) selected = null;
        nudge(sw, sh);
        panel(c, px, 8, PANEL, ph);
        UI.end();
        UnityClient.get().notifications.render(c, sw, sh, dt, elements);
        c.flush();
    }

    private void element(Canvas c, HudModule m, float sw, float sh, boolean blocked, HudModule hovered) {
        float x = m.x(sw), y = m.y(sh), w = m.width(), h = m.height();
        String id = "element/" + m.id;
        boolean chosen = m == selected;
        UI.place(id, x, y, w, h);
        // The corner nearest the middle of the screen is the handle, so it's never off the edge.
        float hx = x + w / 2 < sw / 2 ? x + w : x, hy = y + h / 2 < sh / 2 ? y + h : y;
        if (chosen) UI.place(id + "/size", hx - 6, hy - 6, 12, 12);
        if (chosen && !blocked && UI.hover(id + "/size", hx - 6, hy - 6, 12, 12)) {
            UI.cursor(CursorTypes.RESIZE_ALL);
            handle = true;
        }
        boolean mayStart = !blocked && !handle;
        if (chosen && (handle || UI.dragging(id + "/size")) && UI.drag(id + "/size", hx - 6, hy - 6, 12, 12)) {
            float ax = hx == x ? x + w : x, ay = hy == y ? y + h : y;
            float span = (float) Math.hypot(UI.mouseX - ax, UI.mouseY - ay);
            if (UI.pressedNow(0)) {
                startScale = m.scale.f();
                startSpan = Math.max(4, span);
            }
            float was = m.scale.f();
            m.scale.set((double) (startScale * span / startSpan));
            if (m.scale.f() != was) m.moveTo(hx == x ? ax - m.width() : ax, hy == y ? ay - m.height() : ay, sw, sh);
        } else if ((mayStart && hovered == m || UI.dragging(id)) && UI.drag(id, x, y, w, h)) {
            if (UI.pressedNow(0)) {
                select(m, x, sw);
            } else {
                float nx = Math.max(0, Math.min(sw - w, UI.mouseX - UI.grabX())), ny = Math.max(0, Math.min(sh - h, UI.mouseY - UI.grabY()));
                if (!minecraft.hasShiftDown()) {
                    nx = snap(nx, w, sw, m, sw, sh, true);
                    ny = snap(ny, h, sh, m, sw, sh, false);
                }
                if (Math.abs(nx - x) > 0.01f || Math.abs(ny - y) > 0.01f) m.moveTo(nx, ny, sw, sh);
            }
        }
        x = m.x(sw);
        y = m.y(sh);
        w = m.width();
        h = m.height();
        float t = UI.ease(id, chosen ? 1 : hovered == m ? 0.7f : 0.22f, 18);
        c.stroke(x - 1.5f, y - 1.5f, w + 3, h + 3, 8, 0.75f, Theme.fade(chosen ? Theme.accent2() : Theme.text2(), t));
        if (hovered == m && !chosen) UI.cursor(CursorTypes.POINTING_HAND);
        if (chosen) {
            hx = x + w / 2 < sw / 2 ? x + w : x;
            hy = y + h / 2 < sh / 2 ? y + h : y;
            c.circle(hx, hy, 3.5f, Theme.background());
            c.circle(hx, hy, 2.7f, Theme.accent2());
        }
    }

    private void select(HudModule m, float x, float sw) {
        if (selected != m) UI.scrollTo("editor/settings", 0);
        selected = m;
        list = false;
        // Out of the way of what's being edited.
        if (onLeft && x < PANEL + 16 && x + m.width() < sw - PANEL - 16) onLeft = false;
        else if (!onLeft && x + m.width() > sw - PANEL - 16 && x > PANEL + 16) onLeft = true;
    }

    /** Pulls an edge or middle onto the screen's or another element's when it's close, and marks the line. */
    private float snap(float at, float size, float screen, HudModule self, float sw, float sh, boolean across) {
        float best = SNAP, result = at, guide = Float.NaN;
        float[] mine = {0, size / 2, size};
        float[] lines = new float[3 + UnityClient.get().modules.hud().size() * 3];
        int n = 0;
        lines[n++] = 4;
        lines[n++] = screen / 2;
        lines[n++] = screen - 4;
        for (HudModule o : UnityClient.get().modules.hud()) {
            if (o == self || !o.isEnabled()) continue;
            float a = across ? o.x(sw) : o.y(sh), b = across ? o.width() : o.height();
            lines[n++] = a;
            lines[n++] = a + b / 2;
            lines[n++] = a + b;
        }
        for (int i = 0; i < n; i++) {
            for (float offset : mine) {
                float d = Math.abs(at + offset - lines[i]);
                if (d < best) {
                    best = d;
                    result = lines[i] - offset;
                    guide = lines[i];
                }
            }
        }
        if (across) guideX = guide;
        else guideY = guide;
        return result;
    }

    /** Arrow keys move the chosen element a unit at a time. */
    private void nudge(float sw, float sh) {
        if (selected == null || UI.typing()) return;
        float dx = (UI.key(GLFW.GLFW_KEY_RIGHT) ? 1 : 0) - (UI.key(GLFW.GLFW_KEY_LEFT) ? 1 : 0), dy = (UI.key(GLFW.GLFW_KEY_DOWN) ? 1 : 0) - (UI.key(GLFW.GLFW_KEY_UP) ? 1 : 0);
        if (dx != 0 || dy != 0) selected.moveTo(selected.x(sw) + dx, selected.y(sh) + dy, sw, sh);
        if (UI.key(GLFW.GLFW_KEY_DELETE)) {
            selected.toggle();
            selected = null;
        }
    }

    private void panel(Canvas c, float x, float y, float w, float h) {
        c.shadow(x, y + 5, w, h, 13, 20, 0x80000000);
        c.glass(x, y, w, h, 13, Theme.alpha(Theme.mix(Theme.panel(), Theme.raised(), 0.7f), 0xCE), Theme.alpha(Theme.background(), 0xEA));
        c.gradientV(x + 1, y + 1, w - 2, 44, 12, Theme.veil(0.05f), Theme.veil(0));
        c.strokeV(x, y, w, h, 13, 0.6f, Theme.veil(0.22f), Theme.veil(0.07f));
        UI.tile("layout-dashboard", x + 12, y + 9, 22, 1, 0);
        UI.label(Face.SEMIBOLD, 10.5f, "HUD Editor", x + 42, y + 16, Theme.text());
        int on = 0;
        for (HudModule m : UnityClient.get().modules.hud()) if (m.isEnabled()) on++;
        UI.label(Face.REGULAR, 7, on + " on the screen", x + 42, y + 26, Theme.text2());
        if (UI.round("editor/side", onLeft ? "chevron-right" : "chevron-left", x + w - 44, y + 20, 9, false, "Move this panel to the other side")) onLeft = !onLeft;
        if (UI.round("editor/close", "x", x + w - 21, y + 20, 9, false, "Done")) onClose();
        UI.rule(x + 12, y + 40, w - 24);
        profile(c, x + 12, y + 47, w - 24);
        int now = UI.segmented("editor/tab", List.of("Elements", "Settings"), list ? 0 : 1, x + 12, y + 71, w - 24, 18);
        list = now == 0;
        float top = y + 96, room = h - 96 - 8;
        if (list) elements(c, x, top, w, room);
        else settings(c, x, top, w, room);
    }

    private void profile(Canvas c, float x, float y, float w) {
        ConfigManager config = UnityClient.get().config;
        List<String> names = config.profiles().names(ProfileKind.HUD);
        int active = Math.max(0, names.indexOf(config.active(ProfileKind.HUD)));
        UI.select("editor/profile", names, active, x, y, w - 24, 17, i -> {
            String problem = config.use(ProfileKind.HUD, names.get(i));
            if (problem != null) UnityClient.get().notifications.post(unity.core.NotificationManager.Type.ERROR, "That didn't work", problem);
            selected = null;
        });
        if (UI.icon("editor/new", "plus", x + w - 9, y + 8.5f, 10, "New HUD profile from this layout")) UI.prompt("New HUD profile", "", "Name", "Create", name -> config.create(ProfileKind.HUD, name));
    }

    private void elements(Canvas c, float x, float y, float w, float h) {
        List<HudModule> all = UnityClient.get().modules.hud();
        float at = UI.beginScroll("editor/list", x, y, w, h);
        for (int i = 0; i < all.size(); i++) {
            HudModule m = all.get(i);
            float ry = at + i * 22;
            if (!c.visible(x, ry, w, 22)) continue;
            String id = "editor/" + m.id;
            boolean toggled = UI.moonSwitch(id + "/on", m.isEnabled(), x + w - 42, ry + 3.5f);
            boolean clicked = UI.click(id, x + 8, ry, w - 18, 21);
            float hot = UI.ease(id, m == selected ? 1 : UI.hover(id, x + 8, ry, w - 18, 21) ? 0.6f : 0, 18);
            UI.line(x + 8, ry, w - 18, 21, hot, UI.ease(id + "/chosen", m == selected ? 1 : 0, 18));
            c.icon(m.icon, x + 19, ry + 10.5f, 9.5f, m.isEnabled() ? Theme.accent2() : Theme.faint());
            UI.label(Face.SEMIBOLD, 7.8f, UI.labelFit(Face.SEMIBOLD, 7.8f, m.name, w - 78), x + 31, ry + 10.5f, m.isEnabled() ? Theme.text() : Theme.text2());
            // The switch was drawn first so it gets the click; draw it again on top of the highlight.
            if (hot > 0.02f) UI.moonSwitch(id + "/on", m.isEnabled(), x + w - 42, ry + 3.5f);
            if (toggled) m.toggle();
            else if (clicked) {
                if (!m.isEnabled()) m.toggle();
                select(m, m.x(UnityClient.mc().getWindow().getWidth() / HudRenderer.unit()), UnityClient.mc().getWindow().getWidth() / HudRenderer.unit());
            }
        }
        UI.endScroll(x, y, w, h, all.size() * 22);
    }

    private void settings(Canvas c, float x, float y, float w, float h) {
        if (selected == null) {
            c.textCentered(Face.SEMIBOLD, 9, "No element chosen", x + w / 2, y + h / 2 - 8, Theme.text());
            c.textCentered(Face.REGULAR, 8, "Click one on the screen or in the list.", x + w / 2, y + h / 2 + 5, Theme.text2());
            return;
        }
        UI.label(Face.SEMIBOLD, 9.2f, selected.name, x + 12, y + 6, Theme.text());
        float at = UI.beginScroll("editor/settings", x + 8, y + 17, w - 12, h - 42);
        UI.endScroll(x + 8, y + 17, w - 12, h - 42, SettingRow.all(UI, "hud/" + selected.id, selected.settings(), x + 12, at + 2, w - 26) + 4);
        float half = (w - 30) / 2;
        if (UI.button("editor/place", "Reset place", x + 12, y + h - 19, half, 17)) selected.resetPlacement();
        if (UI.button("editor/look", "Reset look", x + 18 + half, y + h - 19, half, 17)) selected.resetSettings();
    }
}
