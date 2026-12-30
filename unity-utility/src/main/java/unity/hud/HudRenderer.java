package unity.hud;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import unity.UnityClient;
import unity.core.ClientManager;
import unity.events.Events;
import unity.gui.clickgui.UnityScreen;
import unity.gui.themes.Theme;
import unity.hud.editor.HudEditorScreen;
import unity.rendering.Canvas;
import unity.rendering.WorldLabels;

/** Draws everything Unity puts over the game, once a frame. */
public final class HudRenderer {
    private static final WorldLabels LABELS = new WorldLabels();
    private static long lastFrame;
    private static float dt;
    private static DeltaTracker delta;
    private static boolean playing, under, over;

    private HudRenderer() {}

    /** Physical pixels per HUD unit: two on a 1080p screen, whatever Minecraft's GUI scale. */
    public static float unit() {
        Window window = UnityClient.mc().getWindow();
        float fit = Math.min(window.getWidth() / 960f, window.getHeight() / 540f);
        return Math.max(1, fit) * UnityClient.get().options.hudScale.f();
    }

    /**
     * At the start of a frame. The HUD isn't one of Fabric's HUD layers: other mods may replace, cancel or draw over
     * those, or over Minecraft's whole HUD. {@link #layer} is called by the game's renderer instead.
     *
     * @param world false while the game draws a frame without the world, such as on the title screen
     */
    public static void frame(DeltaTracker tracker, boolean world) {
        long now = System.nanoTime();
        dt = Math.min(0.1f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        Theme.update(dt);
        delta = tracker;
        playing = world;
        under = over = false;
    }

    /**
     * Draws the HUD's part of a layer: what's in the world goes under an open window, the rest over everything.
     *
     * @param last false right after Minecraft's own HUD, true once everything else has been drawn, whoever by
     */
    public static void layer(GuiGraphics g, boolean last) {
        Minecraft mc = UnityClient.mc();
        if (!playing || delta == null || (last ? over : under) || mc.player == null || mc.level == null || last && mc.getOverlay() != null) return;
        // Unity's own windows cover the HUD; names in the world stay behind any window.
        boolean own = mc.screen instanceof HudEditorScreen || mc.screen instanceof UnityScreen, open = mc.screen != null;
        // When another mod kept Minecraft's HUD from being drawn, there was no first layer: then this is the only one.
        boolean only = last && !under, onTop = !open || !own && UnityClient.get().options.hudOnTop.get();
        boolean names = only || last == !open, elements = only || last == onTop, notes = last && !own;
        if (last) over = true;
        else under = true;
        if (mc.screen instanceof UnityScreen && unity.modules.render.FocusView.current().quietMenu()) return;
        if (!names && !elements && !notes) return;
        // A layer of its own, above whatever is there by now.
        if (last) g.nextStratum();
        ClientManager client = UnityClient.get();
        float unit = unit(), width = mc.getWindow().getWidth() / unit, height = mc.getWindow().getHeight() / unit;
        Canvas c = Canvas.begin(g, unit);
        if (names && !mc.options.hideGui) {
            LABELS.begin(c);
            client.events.post(new Events.HudRender(c, width, height, delta, LABELS));
            LABELS.draw(width, height, dt);
        }
        if (elements && !mc.options.hideGui) {
            // The editor draws the elements itself, with handles. F3's screen needs the room; single debug lines that
            // are always on, which other mods add too, don't.
            if (!(mc.screen instanceof HudEditorScreen) && !mc.debugEntries.isOverlayVisible()) {
                for (HudModule module : client.modules.hud()) {
                    if (!module.isEnabled()) continue;
                    try {
                        module.render(c, width, height, false);
                    } catch (RuntimeException error) {
                        module.fail(error);
                    }
                }
            }
        }
        // Unity's own screens draw them on top of themselves.
        if (notes) client.notifications.render(c, width, height, dt, mc.options.hideGui ? java.util.List.of() : client.modules.hud());
        c.flush();
    }
}
