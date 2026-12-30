package unity.gui.menu;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import unity.UnityClient;
import unity.modules.render.MainMenu;
import unity.modules.utility.NameHider;
import unity.hud.HudRenderer;
import unity.gui.themes.Theme;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.rendering.pictures.OwnPictures;

/** What's behind Minecraft's menus while no world is open. */
public final class MenuScene {
    /** @param picture the name of a file to show instead of the sky, or null */
    public record Options(String picture, float stars, float speed, boolean moon, boolean shooting, boolean hills, boolean character) {}

    private static final NightSky SKY = new NightSky();
    private static final Figure FIGURE = new Figure();
    private static long last;

    private MenuScene() {}

    /** @return whether it was drawn, or Minecraft should draw its own */
    public static boolean draw(GuiGraphics g, Screen screen) {
        if (!UnityClient.ready()) return false;
        MainMenu module = UnityClient.get().modules.get(MainMenu.class);
        if (!module.isEnabled()) return false;
        Options o = module.scene();
        Minecraft mc = UnityClient.mc();
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - last) / 1e9f), unit = HudRenderer.unit(), w = mc.getWindow().getWidth() / unit, h = mc.getWindow().getHeight() / unit;
        last = now;
        int mx = (int) mc.mouseHandler.getScaledXPos(mc.getWindow()), my = (int) mc.mouseHandler.getScaledYPos(mc.getWindow());
        Canvas c = Canvas.begin(g, unit);
        OwnPictures picture = o.picture() == null ? null : OwnPictures.get(o.picture(), Math.max(mc.getWindow().getWidth(), mc.getWindow().getHeight()));
        boolean own = picture != null && picture.ready();
        if (own) {
            // As large as it has to be to fill the window, with what's too much cut off on both sides.
            int pw = picture.width(), ph = picture.height();
            float k = Math.max(w / pw, h / ph);
            int uw = Math.min(pw, Math.round(w / k)), vh = Math.min(ph, Math.round(h / k));
            c.image(picture.texture(o.speed()), 0, 0, w, h, (pw - uw) / 2f, (ph - vh) / 2f, uw, vh, pw, ph, -1);
        } else SKY.draw(c, w, h, dt, lean(mx, screen.width), lean(my, screen.height), new NightSky.Look(o.stars(), o.speed(), o.moon(), o.shooting(), o.hills()));
        c.flush();
        if (o.character() && screen instanceof TitleScreen) character(g, screen, unit, mx, my, dt, own);
        return true;
    }

    private static float lean(float at, float size) {
        return Math.clamp(at / Math.max(1, size) * 2 - 1, -1, 1);
    }

    private static void character(GuiGraphics g, Screen screen, float unit, int mx, int my, float dt, boolean own) {
        // To the right of the buttons, which are 248 wide with the small ones beside them.
        int from = screen.width / 2 + 130, room = screen.width - 6 - from;
        if (room < 46) return;
        int high = Math.min((int) (screen.height * 0.56f), room * 2), wide = Math.min(room, (int) (high * 0.95f)), bottom = (int) (screen.height * 0.93f) - 14;
        int left = from + (room - wide) / 2, middle = left + wide / 2;
        double k = UnityClient.mc().getWindow().getGuiScale() / (double) unit;
        Canvas c = Canvas.begin(g, unit);
        float cx = (float) (middle * k), cy = (float) ((bottom - high * 0.043) * k), r = (float) (high * 0.36 * k);
        if (own) c.glow(cx, cy, r * 1.2f, Theme.fade(Theme.background(), 0.75f));
        else SKY.mound(c, cx, cy, r * 1.7f, UnityClient.mc().getWindow().getWidth() / unit, UnityClient.mc().getWindow().getHeight() / unit);
        c.textCentered(Face.SEMIBOLD, 8.5f, NameHider.shown(UnityClient.mc().getUser().getName()), cx, cy + 12, Theme.text());
        c.flush();
        FIGURE.draw(g, left, bottom - high, left + wide, bottom, mx, my, dt);
    }
}
