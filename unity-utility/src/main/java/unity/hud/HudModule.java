package unity.hud;

import com.google.gson.JsonObject;
import unity.config.JsonStore;
import unity.gui.animations.Anim;
import unity.gui.themes.Theme;
import unity.modules.Module;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;

/**
 * A module that is a movable box on the HUD. Its position is a fraction of the free space (0 = left or
 * top edge, 1 = right or bottom), so it keeps its place at any resolution. Every element shares the same
 * look settings, so they always read as a set.
 */
public abstract class HudModule extends Module {
    /** Kept clear along the edges of the screen. */
    private static final float EDGE = 4;

    public enum Font { SANS, BOLD, MONO }

    public final NumberSetting scale = add(new NumberSetting("Scale", "Size of this element.", 1, 0.5, 3, 0.05, "x"));
    public final ColorSetting accent = add(ColorSetting.accent("Accent", "Highlights and icons.", 0xFF));
    public final ColorSetting textColor = add(new ColorSetting("Text colour", "The main text.", 0xFFF1F5FC));
    public final ModeSetting<Font> font = add(new ModeSetting<>("Font", "Typeface of the values.", Font.BOLD));
    public final NumberSetting opacity = add(new NumberSetting("Opacity", "Of the whole element.", 100, 10, 100, 5, "%"));
    public final BoolSetting background = add(new BoolSetting("Background", "A panel behind the element.", panelAtFirst()));
    public final NumberSetting backgroundOpacity = add(unity.setting.Setting.when(background::get, new NumberSetting("Background opacity", "How solid the panel is.", 88, 5, 100, 1, "%")));
    public final NumberSetting spacing = add(new NumberSetting("Spacing", "Space around and between the contents.", 5, 2, 12, 1, ""));

    private final float defaultX, defaultY;
    private float x, y;
    /** Unscaled size, set by {@link #measure}. */
    protected float width, height;
    private float presence, delta;
    /** 0 while Minecraft's list of players is where this is. */
    private float clear = 1;
    private long drawn;

    protected HudModule(float x, float y) {
        defaultX = this.x = x;
        defaultY = this.y = y;
    }

    /** Whether the panel behind it is there until it's switched off. Asked before the constructor has run. */
    protected boolean panelAtFirst() {
        return true;
    }

    /** Works out {@link #width} and {@link #height} for what {@link #draw} is about to draw. */
    protected abstract void measure(Canvas c, boolean preview);

    /** Draws with the top left at (0, 0). {@code preview}: in the editor, so show an example if there's nothing real. */
    protected abstract void draw(Canvas c, boolean preview);

    /** For lists that get longer and shorter: the top edge stays where it was put. */
    protected boolean growsDown() {
        return false;
    }

    /** Whether there's anything to show at the moment. */
    protected boolean hasContent() {
        return true;
    }

    public final float width() {
        return width * scale.f();
    }

    public final float height() {
        return height * scale.f();
    }

    public final float x(float screenWidth) {
        return EDGE + x * Math.max(0, screenWidth - width() - 2 * EDGE);
    }

    public final float y(float screenHeight) {
        if (growsDown()) return Math.max(EDGE, Math.min(EDGE + y * (screenHeight - 2 * EDGE), screenHeight - height() - EDGE));
        return EDGE + y * Math.max(0, screenHeight - height() - 2 * EDGE);
    }

    public final void moveTo(float px, float py, float screenWidth, float screenHeight) {
        x = clamp((px - EDGE) / Math.max(1, screenWidth - width() - 2 * EDGE));
        y = clamp((py - EDGE) / Math.max(1, screenHeight - (growsDown() ? 0 : height()) - 2 * EDGE));
        unity.UnityClient.get().config.markDirty();
    }

    public final void resetPlacement() {
        x = defaultX;
        y = defaultY;
        scale.reset();
        unity.UnityClient.get().config.markDirty();
    }

    private static float clamp(double v) {
        return Double.isFinite(v) ? (float) Math.max(0, Math.min(1, v)) : 0;
    }

    public final void savePlacement(JsonObject json) {
        json.addProperty("x", x);
        json.addProperty("y", y);
    }

    public final void loadPlacement(JsonObject json) {
        x = clamp(JsonStore.number(json, "x", defaultX));
        y = clamp(JsonStore.number(json, "y", defaultY));
    }

    /** Whether it can still be drawn for the moment it takes to fade out, when there's nothing to show any more. */
    protected boolean fadesOut() {
        return false;
    }

    /** Whether the element draws the glass behind its parts itself. */
    protected boolean ownPanel() {
        return false;
    }

    /** Measures, places and draws the element, easing it in and out. */
    public final void render(Canvas c, float screenWidth, float screenHeight, boolean preview) {
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - drawn) / 1e9f);
        // Out of sight for a while, a menu or being switched off: it comes in again.
        if (now - drawn > 500_000_000L) presence = 0;
        boolean content = preview || hasContent();
        if (!content && (!fadesOut() || presence < 0.02f)) return;
        drawn = now;
        presence = preview ? 1 : Anim.approach(presence, content ? 1 : 0, content ? 13 : 16, dt);
        delta = dt;
        measure(c, preview);
        float grown = scale.f() * (0.94f + 0.06f * presence), px = x(screenWidth), py = y(screenHeight);
        clear = preview ? 1 : Anim.approach(clear, PlayerListArea.covers(px, py, width(), height()) ? 0 : 1, 18, dt);
        if (clear < 0.02f) return;
        c.push(px + (width() - width * grown) / 2, py + (height() - height * grown) / 2, grown);
        c.pushAlpha(opacity.f() / 100 * presence * clear);
        if (background.get() && !ownPanel()) panel(c, 0, 0, width, height);
        draw(c, preview);
        c.popAlpha();
        c.pop();
    }

    /** Whether it's on the screen at this moment. */
    public final boolean showing() {
        return isEnabled() && System.nanoTime() - drawn < 200_000_000L;
    }

    /** Seconds since the last frame, for animations. */
    protected final float dt() {
        return delta;
    }

    /** Dark frosted glass with a hairline of light around it. */
    protected final void panel(Canvas c, float px, float py, float w, float h) {
        panel(c, px, py, w, h, Math.min(7, h / 2));
    }

    protected final void panel(Canvas c, float px, float py, float w, float h, float radius) {
        float solid = backgroundOpacity.f() / 100;
        c.glass(px, py, w, h, radius, Theme.fade(Theme.mix(Theme.background2(), Theme.panel(), 0.8f), 0.97f * solid), Theme.fade(Theme.background(), Math.min(1, solid * 1.03f)));
        c.strokeV(px, py, w, h, radius, 0.5f, Theme.veil(0.17f), Theme.veil(0.07f));
    }

    /** A heading in small spaced capitals over a dividing line, as on the panels with lists. Takes {@link #HEADING}. */
    protected final void heading(Canvas c, String icon, String title, String side) {
        float x = pad() + 1, y = 9;
        c.icon(icon, x + 4, y, 8.5f, accent.argb());
        c.spaced(Face.SEMIBOLD, 7, title.toUpperCase(java.util.Locale.ROOT), x + 13, y, 0.08f, text());
        if (!side.isEmpty()) c.textRight(Face.SEMIBOLD, 7, side, width - pad() - 1, y, label());
        int none = Theme.veil(0), full = Theme.veil(0.16f);
        c.gradientH(pad(), HEADING - 1.5f, (width - pad() * 2) / 2, 0.5f, 0, none, full);
        c.gradientH(width / 2, HEADING - 1.5f, (width - pad() * 2) / 2, 0.5f, 0, full, none);
    }

    protected static final float HEADING = 19;

    protected static float headingWidth(Canvas c, String title, String side) {
        return 14 + c.spacedWidth(Face.SEMIBOLD, 7, title.toUpperCase(java.util.Locale.ROOT), 0.08f) + (side.isEmpty() ? 0 : c.width(Face.SEMIBOLD, 7, side) + 14);
    }

    protected final Face face() {
        return switch (font.get()) {
            case SANS -> Face.REGULAR;
            case BOLD -> Face.SEMIBOLD;
            case MONO -> Face.MONO;
        };
    }

    protected final float pad() {
        return spacing.f();
    }

    protected final int text() {
        return textColor.argb();
    }

    protected final int label() {
        return Theme.mix(textColor.argb(), Theme.text2(), 0.75f);
    }
}
