package unity.gui.wheel;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.network.chat.Component;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;
import unity.core.Keybind;
import unity.gui.animations.Anim;
import unity.gui.themes.Theme;
import unity.hud.HudRenderer;
import unity.modules.render.Emotes;
import unity.players.moves.Emote;
import unity.players.moves.Figure;
import unity.players.moves.Posture;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;

/** All emotes around you: point at one and let go of the key. In the middle you see yourself doing it. */
public final class EmoteWheel extends Screen {
    private static final float RADIUS = 118, WIDTH = 58, HOLE = 62;
    private static final Emote[] ALL = Emote.values();
    private final Emotes emotes;
    private final long opened = System.nanoTime();
    private final float[] lit = new float[ALL.length];
    private final Posture posture = new Posture();
    private Emote pointed;
    private long since = opened, last = opened;

    public EmoteWheel(Emotes emotes) {
        super(Component.literal("Emotes"));
        this.emotes = emotes;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    public Emote pointed() {
        return pointed;
    }

    /** Where to point for one of them, in the window's own pixels. */
    public float[] place(Emote emote) {
        float unit = HudRenderer.unit(), a = (float) (emote.ordinal() * 2 * Math.PI / ALL.length);
        return new float[] {minecraft.getWindow().getWidth() / 2f + (float) Math.sin(a) * RADIUS * unit, minecraft.getWindow().getHeight() / 2f - (float) Math.cos(a) * RADIUS * unit};
    }

    private void choose() {
        Emote emote = pointed;
        onClose();
        if (emote != null) emotes.play(emote);
        else if (emotes.playing() != null) emotes.stop();
    }

    @Override
    public boolean keyReleased(KeyEvent e) {
        if (e.key() != emotes.key()) return super.keyReleased(e);
        // A short tap leaves it open, for a click.
        if (pointed != null || System.nanoTime() - opened > 350_000_000L) choose();
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (e.key() == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        return e.key() == emotes.key() || super.keyPressed(e);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubled) {
        if (e.button() + Keybind.MOUSE != emotes.key()) choose();
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        if (e.button() + Keybind.MOUSE == emotes.key() && (pointed != null || System.nanoTime() - opened > 350_000_000L)) choose();
        return true;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        g.fill(0, 0, width, height, Theme.alpha(Theme.background(), 0x70));
    }

    @Override
    public void render(GuiGraphics g, int gx, int gy, float delta) {
        if (minecraft.player == null) return;
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - last) / 1e9f), in = Anim.smooth(Math.min(1, (now - opened) / 1.6e8f));
        last = now;
        var window = minecraft.getWindow();
        float unit = HudRenderer.unit(), sw = window.getWidth() / unit, sh = window.getHeight() / unit, cx = sw / 2, cy = sh / 2;
        float mx = (float) (minecraft.mouseHandler.xpos() * window.getWidth() / Math.max(1, window.getScreenWidth()) / unit) - cx;
        float my = (float) (minecraft.mouseHandler.ypos() * window.getHeight() / Math.max(1, window.getScreenHeight()) / unit) - cy;
        Emote was = pointed;
        double away = Math.hypot(mx, my), turn = Math.atan2(mx, -my) / (2 * Math.PI);
        pointed = away < HOLE * 0.55 ? null : ALL[Math.floorMod((int) Math.round(turn * ALL.length), ALL.length)];
        if (pointed != was) since = now;
        Canvas c = Canvas.begin(g, unit);
        c.push(cx, cy, 0.86f + 0.14f * in);
        c.push(-cx, -cy, 1);
        c.pushAlpha(in);
        c.circle(cx, cy, RADIUS + WIDTH / 2 + 4, Theme.alpha(Theme.background(), 0xC8));
        c.ring(cx, cy, RADIUS + WIDTH / 2 + 4, 1, Theme.alpha(Theme.accent(), 0x60));
        for (Emote e : ALL) {
            int i = e.ordinal();
            lit[i] += ((e == pointed ? 1 : 0) - lit[i]) * Math.min(1, dt * 14);
            piece(c, cx, cy, i, lit[i]);
        }
        c.circle(cx, cy, HOLE, Theme.alpha(Theme.background(), 0xE8));
        c.ring(cx, cy, HOLE, 1, Theme.alpha(Theme.accent(), 0x80));
        Emote shown = pointed;
        if (shown == null) {
            c.textCentered(Face.SEMIBOLD, 10, "Emotes", cx, cy - 7, Theme.text());
            c.textCentered(Face.REGULAR, 7, emotes.playing() == null ? "Point at one and let go" : "Let go here to stop", cx, cy + 7, Theme.text2());
        } else {
            c.textCentered(Face.SEMIBOLD, 9.5f, name(shown), cx, cy + HOLE - 14, Theme.text());
        }
        c.popAlpha();
        c.pop();
        c.pop();
        c.flush();
        if (shown != null && in > 0.6f) figure(g, shown, (now - since) / 1e9f, unit, cx, cy);
    }

    private static void piece(Canvas c, float cx, float cy, int i, float lit) {
        double step = 2 * Math.PI / ALL.length, a = i * step, half = step / 2 - 0.017;
        float inner = RADIUS - WIDTH / 2 + 3, outer = RADIUS + WIDTH / 2 + 5 * lit;
        int color = Theme.mix(Theme.alpha(Theme.raised(), 0xB0), Theme.alpha(Theme.accent(), 0xE0), lit);
        // The piece of the ring as a fan of narrow quads, smooth at both rims.
        int n = 9;
        float[] xy = new float[(n + 1) * 4];
        for (int k = 0; k <= n; k++) {
            double b = a - half + 2 * half * k / n;
            xy[k * 2] = cx + (float) Math.sin(b) * outer;
            xy[k * 2 + 1] = cy - (float) Math.cos(b) * outer;
            int back = (2 * n + 1 - k) * 2;
            xy[back] = cx + (float) Math.sin(b) * inner;
            xy[back + 1] = cy - (float) Math.cos(b) * inner;
        }
        for (int k = 0; k < n; k++) {
            int p = k * 2, q = (2 * n + 1 - k) * 2;
            c.poly(color, xy[p], xy[p + 1], xy[p + 2], xy[p + 3], xy[q - 2], xy[q - 1], xy[q], xy[q + 1]);
        }
        float x = cx + (float) Math.sin(a) * (RADIUS + 3 * lit), y = cy - (float) Math.cos(a) * (RADIUS + 3 * lit);
        int ink = Theme.mix(Theme.text2(), 0xFFFFFFFF, lit);
        c.icon(ALL[i].icon, x, y - 5, 17 + 2 * lit, ink);
        c.textCentered(Face.SEMIBOLD, 6.6f, name(ALL[i]), x, y + 12, ink);
    }

    private static String name(Emote e) {
        return e.name().charAt(0) + e.name().substring(1).toLowerCase(java.util.Locale.ROOT);
    }

    /** You, doing it. */
    private void figure(GuiGraphics g, Emote emote, float t, float unit, float cx, float cy) {
        var state = minecraft.getEntityRenderDispatcher().extractEntity(minecraft.player, 1);
        if (!(state instanceof AvatarRenderState s)) return;
        s.bodyRot = 180 - 18;
        s.yRot = s.xRot = 0;
        s.walkAnimationSpeed = 0;
        s.isCrouching = false;
        s.nameTag = null;
        s.scoreText = null;
        s.lightCoords = 0xF000F0;
        s.boundingBoxHeight /= s.scale;
        s.scale = 1;
        s.shadowPieces.clear();
        s.outlineColor = 0;
        Figure.show(s, emote.pose(emote.length > 0 ? t % (emote.length + 0.25f) : t, posture));
        // From our units to Minecraft's.
        float k = unit / minecraft.getWindow().getGuiScale();
        int x0 = Math.round((cx - 52) * k), x1 = Math.round((cx + 52) * k), y0 = Math.round((cy - 56) * k), y1 = Math.round((cy + 42) * k);
        g.submitEntityRenderState(s, 36 * k, new Vector3f(0, 1.02f, 0), new Quaternionf().rotateZ((float) Math.PI).rotateX(0.10f), new Quaternionf().rotateX(0.10f), x0, y0, x1, y1);
    }
}
