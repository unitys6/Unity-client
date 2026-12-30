package unity.gui.components;

import com.mojang.blaze3d.platform.cursor.CursorType;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import org.lwjgl.glfw.GLFW;
import unity.UnityClient;
import unity.gui.animations.Anim;
import unity.gui.themes.Theme;
import unity.modules.utility.NameHider;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;

/**
 * Unity's widgets. They're drawn and answered in the same call, every frame ("immediate mode"): a page
 * is plain code that says what's there now, and there's no second copy of the state to keep in step.
 * What has to last between frames (animations, scroll positions, the text being edited) lives here
 * under each widget's id, which must be unique on screen.
 *
 * <p>Input arrives between frames through the {@code on...} methods and is used up by the next frame.
 */
public final class Ui {
    /** A box floating over everything else; a click outside closes it. */
    public interface Popup {
        void draw(Ui ui, float x, float y, float w, float h);
    }

    private record Floating(String id, float x, float y, float w, float h, Popup popup, boolean dim) {}

    private record Button(int button, boolean down, boolean twice) {}

    private static final class Scroll {
        float at, target, content;
    }

    /** The text field being typed in. */
    private static final class Edit {
        String id, text;
        int caret, anchor;
        long moved;
        float shift;
    }

    public Canvas c;
    public float mouseX, mouseY, dt;
    /** Seconds of dt at the player's animation speed; huge when animations are off. */
    private float step;
    private float screenW, screenH;

    private final Deque<Button> clicks = new ArrayDeque<>();
    private final List<KeyEvent> keys = new ArrayList<>(), nextKeys = new ArrayList<>();
    private final StringBuilder typed = new StringBuilder();
    private String typedNow = "";
    private float wheel, wheelNow;
    private int pressed = -1, released = -1;
    private boolean twice, wheelUsed;
    private String active;
    private int activeButton;
    private float grabX, grabY;

    private final Map<String, float[]> anims = new HashMap<>();
    private final Map<String, Scroll> scrolls = new HashMap<>();
    private final Deque<float[]> clips = new ArrayDeque<>();
    private final Deque<String> scrolling = new ArrayDeque<>();
    private Edit edit;
    private boolean editSeen;
    private Floating floating;
    /** Opened this very frame, so the click that opened it can't close it. */
    private boolean fresh;
    private boolean inPopup;
    private String capture;
    private IntConsumer captured;
    private String tip, lastTip;
    private Runnable above;
    private float tipX, tipY, tipFor;
    private CursorType cursor;

    /** Where each widget was last drawn, in physical pixels: {x, y, width, height}. Null unless a test asks for it. */
    public Map<String, float[]> placed;

    // ------------------------------------------------------------ input

    public void onPress(MouseButtonEvent e, boolean doubled) {
        clicks.add(new Button(e.button(), true, doubled));
    }

    public void onRelease(MouseButtonEvent e) {
        clicks.add(new Button(e.button(), false, false));
    }

    public void onScroll(double amount) {
        wheel += (float) amount;
    }

    /** Returns whether the interface wants the key for itself. */
    public boolean onKey(KeyEvent e) {
        if (capture != null) {
            boolean clear = e.key() == GLFW.GLFW_KEY_ESCAPE || e.key() == GLFW.GLFW_KEY_BACKSPACE || e.key() == GLFW.GLFW_KEY_DELETE;
            finishCapture(clear ? unity.core.Keybind.NONE : e.key());
            return true;
        }
        if (e.key() == GLFW.GLFW_KEY_ESCAPE) {
            if (edit != null) {
                edit = null;
                return true;
            }
            if (floating != null) {
                floating = null;
                return true;
            }
            return false;
        }
        nextKeys.add(e);
        return edit != null;
    }

    public void onChar(int codepoint) {
        typed.appendCodePoint(codepoint);
    }

    /** Whether a text field or a key prompt is taking the keyboard. */
    public boolean typing() {
        return edit != null || capture != null;
    }

    // ------------------------------------------------------------ frame

    public void begin(Canvas canvas, float mx, float my, float seconds, float width, float height) {
        c = canvas;
        mouseX = mx;
        mouseY = my;
        dt = seconds;
        screenW = width;
        screenH = height;
        double speed = UnityClient.get().options.animations.get();
        step = speed >= UnityClient.get().options.animations.max ? 1000 : (float) (seconds * speed);
        arrived += step;
        pressed = released = -1;
        twice = false;
        // One press and one release at most, so quick clicks in a slow frame aren't lost.
        while (!clicks.isEmpty()) {
            Button b = clicks.peek();
            if (b.down ? pressed >= 0 || released >= 0 : released >= 0) break;
            clicks.poll();
            if (b.down) {
                pressed = b.button;
                twice = b.twice;
            } else {
                released = b.button;
            }
        }
        if (capture != null && pressed >= 0) {
            // Side buttons can be bound; the main ones cancel.
            if (pressed > 2) finishCapture(unity.core.Keybind.MOUSE + pressed);
            else capture = null;
            pressed = -1;
        }
        wheelNow = wheel;
        wheel = 0;
        wheelUsed = false;
        keys.clear();
        keys.addAll(nextKeys);
        nextKeys.clear();
        typedNow = typed.toString();
        typed.setLength(0);
        editSeen = false;
        tip = null;
        above = null;
        cursor = null;
        inPopup = false;
        // A press anywhere takes the keyboard away from a text field; the field takes it back if it was on it.
        if (pressed >= 0 && edit != null) edit.id = "\0" + edit.id;
    }

    public void end() {
        if (floating != null) {
            Floating f = floating;
            inPopup = true;
            boolean outside = !fresh && pressed >= 0 && !(mouseX >= f.x && mouseX < f.x + f.w && mouseY >= f.y && mouseY < f.y + f.h);
            float t = ease("popup/" + f.id, 1, 22);
            if (f.dim) c.rect(0, 0, screenW, screenH, 0, Theme.fade(0xA0000000, t));
            c.pushAlpha(t);
            float y = f.y + (1 - t) * 4;
            c.shadow(f.x, y + 6, f.w, f.h, 10, 18, 0xC0000000);
            c.gradientV(f.x, y, f.w, f.h, 10, Theme.raised(), Theme.panel());
            c.strokeV(f.x, y, f.w, f.h, 10, 0.75f, Theme.mix(Theme.raised(), Theme.text2(), 0.5f), Theme.border());
            f.popup.draw(this, f.x, y, f.w, f.h);
            c.popAlpha();
            if (outside && floating == f) closePopup();
        }
        fresh = false;
        if (edit != null && !editSeen) edit = null;
        if (released >= 0 && released == activeButton) active = null;
        if (above != null) above.run();
        tooltip();
        if (cursor != null) c.graphics().requestCursor(cursor);
    }

    private void tooltip() {
        if (tip == null || !tip.equals(lastTip)) tipFor = 0;
        lastTip = tip;
        if (tip == null || active != null) return;
        tipFor += dt;
        if (tipFor < 0.4f) return;
        float a = Anim.smooth(Math.min(1, (tipFor - 0.4f) / 0.12f)), max = 190;
        List<String> lines = c.wrap(Face.REGULAR, 8, tip, max);
        float w = 0;
        for (String line : lines) w = Math.max(w, c.width(Face.REGULAR, 8, line));
        w += 14;
        float h = lines.size() * 10.5f + 9, x = Math.max(4, Math.min(tipX + 8, screenW - w - 4)), y = tipY + 14 + h > screenH - 4 ? tipY - h - 6 : tipY + 14;
        c.pushAlpha(a);
        c.shadow(x, y + 2, w, h, 6, 10, 0x90000000);
        c.rect(x, y, w, h, 6, Theme.mix(Theme.raised(), Theme.background(), 0.35f));
        c.stroke(x, y, w, h, 6, 0.5f, Theme.mix(Theme.border(), Theme.accent(), 0.35f));
        for (int i = 0; i < lines.size(); i++) c.textMid(Face.REGULAR, 8, lines.get(i), x + 7, y + 9.5f + i * 10.5f, Theme.text());
        c.popAlpha();
    }

    // ------------------------------------------------------------ basics

    /** An animated value heading for a target. */
    public float ease(String id, float target, float speed) {
        float[] v = anims.get(id);
        if (v == null) anims.put(id, v = new float[] {id.startsWith("popup/") || id.startsWith("in/") ? 0 : target});
        return v[0] = Anim.approach(v[0], target, speed, step);
    }

    /** Starts an animation again from a value. */
    public void restart(String id, float from) {
        anims.put(id, new float[] {from});
    }

    /** Notes where something is, for tests. */
    public void place(String id, float x, float y, float w, float h) {
        if (placed != null && c.visible(x, y, w, h)) placed.put(id, new float[] {x * c.scale(), y * c.scale(), w * c.scale(), h * c.scale()});
    }

    public boolean over(float x, float y, float w, float h) {
        if (inPopup == (floating == null) || mouseX < x || mouseY < y || mouseX >= x + w || mouseY >= y + h) return false;
        float[] clip = clips.peek();
        return clip == null || mouseX >= clip[0] && mouseY >= clip[1] && mouseX < clip[2] && mouseY < clip[3];
    }

    /** Over a box with nothing else being dragged. */
    public boolean hover(String id, float x, float y, float w, float h) {
        return (active == null || active.equals(id)) && over(x, y, w, h);
    }

    /** A left click: pressed and let go on the same box. */
    public boolean click(String id, float x, float y, float w, float h) {
        return click(id, x, y, w, h, 0);
    }

    public boolean click(String id, float x, float y, float w, float h, int button) {
        place(id, x, y, w, h);
        boolean over = hover(id, x, y, w, h);
        if (over && button == 0) cursor = CursorTypes.POINTING_HAND;
        if (over && pressed == button && active == null) {
            active = id;
            activeButton = button;
        }
        return over && released == button && id.equals(active) && activeButton == button;
    }

    /** Whether the box was pressed and the button is still held, wherever the mouse has gone since. */
    public boolean drag(String id, float x, float y, float w, float h) {
        return drag(id, x, y, w, h, 0);
    }

    public boolean drag(String id, float x, float y, float w, float h, int button) {
        place(id, x, y, w, h);
        if (over(x, y, w, h) && pressed == button && active == null) {
            active = id;
            activeButton = button;
            grabX = mouseX - x;
            grabY = mouseY - y;
        }
        return id.equals(active) && activeButton == button;
    }

    public boolean dragging(String id) {
        return id.equals(active);
    }

    /** Where in the box the current drag took hold. */
    public float grabX() {
        return grabX;
    }

    public float grabY() {
        return grabY;
    }

    public boolean doubled() {
        return twice;
    }

    public boolean pressedNow(int button) {
        return pressed == button;
    }

    public void cursor(CursorType type) {
        cursor = type;
    }

    public void tooltip(String text) {
        tip = text;
        tipX = mouseX;
        tipY = mouseY;
    }

    /** Draws something over everything else this frame, such as the values a chart is pointed at. */
    public void overlay(Runnable draw) {
        above = draw;
    }

    public float width() {
        return screenW;
    }

    public float height() {
        return screenH;
    }

    public void clip(float x, float y, float w, float h) {
        c.clip(x, y, w, h);
        float[] p = clips.peek();
        clips.push(p == null ? new float[] {x, y, x + w, y + h} : new float[] {Math.max(p[0], x), Math.max(p[1], y), Math.min(p[2], x + w), Math.min(p[3], y + h)});
    }

    public void unclip() {
        clips.pop();
        c.unclip();
    }

    /** The mouse wheel over a box, used up by whoever asks first. */
    public float wheel(float x, float y, float w, float h) {
        if (wheelUsed || wheelNow == 0 || !over(x, y, w, h)) return 0;
        wheelUsed = true;
        return wheelNow;
    }

    public boolean key(int key) {
        for (KeyEvent e : keys) if (e.key() == key) return true;
        return false;
    }

    public boolean shortcut(int key) {
        for (KeyEvent e : keys) if (e.key() == key && e.hasControlDownWithQuirk()) return true;
        return false;
    }

    // ------------------------------------------------------------ scrolling

    /** Starts a scrolling area; draw its contents from the returned y, then call {@link #endScroll}. */
    public float beginScroll(String id, float x, float y, float w, float h) {
        Scroll s = scrolls.computeIfAbsent(id, k -> new Scroll());
        scrolling.push(id);
        float limit = Math.max(0, s.content - h);
        s.target = Math.max(0, Math.min(limit, s.target));
        s.at = Anim.approach(s.at, s.target, 30, step);
        float px = c.pixel();
        clip(x, y, w, h);
        return y - Math.round(s.at / px) * px;
    }

    public void endScroll(float x, float y, float w, float h, float contentHeight) {
        unclip();
        String id = scrolling.pop();
        Scroll s = scrolls.get(id);
        s.content = contentHeight;
        float limit = contentHeight - h;
        if (limit <= 0.5f) return;
        // After the contents, so an inner scroll area gets the wheel first.
        s.target -= wheel(x, y, w, h) * 46;
        float size = Math.max(18, h * h / contentHeight), room = h - size - 4, bar = y + 2 + room * Math.max(0, Math.min(1, s.at / limit)), bx = x + w - 5;
        String grip = id + "/bar";
        if (drag(grip, bx - 2, bar, 7, size)) {
            s.target = s.at = Math.max(0, Math.min(limit, (mouseY - grabY - y - 2) / room * limit));
        }
        float hot = ease(grip, over(x, y, w, h) || grip.equals(active) ? 1 : 0, 10);
        c.rect(bx + 0.5f, bar, 2.5f, size, 1.25f, Theme.fade(Theme.mix(Theme.text2(), Theme.accent2(), grip.equals(active) ? 1 : 0), 0.25f + 0.45f * hot));
        s.target = Math.max(0, Math.min(limit, s.target));
    }

    public void scrollTo(String id, float at) {
        Scroll s = scrolls.computeIfAbsent(id, k -> new Scroll());
        s.target = s.at = at;
    }

    // ------------------------------------------------------------ popups

    /** Opens a popup by a point, moved as needed to fit on screen. */
    public void popup(String id, float x, float y, float w, float h, Popup popup) {
        anims.remove("popup/" + id);
        fresh = true;
        floating = new Floating(id, Math.max(4, Math.min(x, screenW - w - 4)), Math.max(4, Math.min(y, screenH - h - 4)), w, h, popup, false);
    }

    /** A question in the middle of the screen. */
    public void confirm(String title, String text, String button, boolean danger, Runnable then) {
        float w = 230;
        List<String> lines = c.wrap(Face.REGULAR, 8.5f, text, w - 28);
        float h = 66 + lines.size() * 11.5f;
        anims.remove("popup/confirm");
        fresh = true;
        floating = new Floating("confirm", (screenW - w) / 2, (screenH - h) / 2, w, h, (ui, x, y, pw, ph) -> {
            c.textMid(Face.SEMIBOLD, 10, title, x + 14, y + 17, Theme.text());
            for (int i = 0; i < lines.size(); i++) c.textMid(Face.REGULAR, 8.5f, lines.get(i), x + 14, y + 33 + i * 11.5f, Theme.text2());
            float by = y + ph - 28;
            if (button("confirm/no", "Cancel", x + pw - 14 - 74 - 80, by, 74, 18)) closePopup();
            if (button("confirm/yes", button, x + pw - 14 - 74, by, 74, 18, danger ? 0xFFF2555A : Theme.accent()) || key(GLFW.GLFW_KEY_ENTER)) {
                closePopup();
                then.run();
            }
        }, true);
    }

    /** Asks for a line of text. {@code problem} says what's wrong with an answer, or returns null. */
    public void prompt(String title, String start, String placeholder, String button, java.util.function.Function<String, String> submit) {
        float w = 230, h = 92;
        String[] state = {start, null};
        anims.remove("popup/prompt");
        fresh = true;
        floating = new Floating("prompt", (screenW - w) / 2, (screenH - h) / 2, w, h, (ui, x, y, pw, ph) -> {
            c.textMid(Face.SEMIBOLD, 10, title, x + 14, y + 17, Theme.text());
            state[0] = textField("prompt/field", state[0], placeholder, x + 14, y + 29, pw - 28, 18, 60, null);
            if (state[1] != null) c.textMid(Face.REGULAR, 7.5f, c.fit(Face.REGULAR, 7.5f, state[1], pw - 28), x + 14, y + 54, 0xFFF2555A);
            float by = y + ph - 26;
            if (button("prompt/no", "Cancel", x + pw - 14 - 74 - 80, by, 74, 18)) closePopup();
            if (button("prompt/yes", button, x + pw - 14 - 74, by, 74, 18, Theme.accent()) || key(GLFW.GLFW_KEY_ENTER)) {
                state[1] = submit.apply(state[0].strip());
                if (state[1] == null) closePopup();
            }
        }, true);
        focus("prompt/field", start);
    }

    public void closePopup() {
        floating = null;
    }

    public boolean popupOpen() {
        return floating != null;
    }

    public boolean popupOpen(String id) {
        return floating != null && floating.id.equals(id);
    }

    // ------------------------------------------------------------ lettering

    /** Space between the letters of labels in capitals, in ems. */
    private static final float AIR = 0.045f;

    private static boolean capitals() {
        return UnityClient.get().options.capitals.get();
    }

    /** How a name or label is written: in capitals, or as it is if the person prefers that. */
    public static String cased(String text) {
        return capitals() ? text.toUpperCase(java.util.Locale.ROOT) : text;
    }

    private static float air() {
        return capitals() ? AIR : 0;
    }

    /** Capitals fill more of the line than small letters, so they're set a little smaller. */
    private static float sized(float size) {
        return capitals() ? size * 0.92f : size;
    }

    /** A label in the window's lettering, centred on {@code cy}. Returns its width. */
    public float label(Face face, float size, String text, float x, float cy, int color) {
        return c.spaced(face, sized(size), cased(text), x, cy, air(), color);
    }

    public float labelWidth(Face face, float size, String text) {
        return c.spacedWidth(face, sized(size), cased(text), air());
    }

    public void labelCentered(Face face, float size, String text, float cx, float cy, int color) {
        label(face, size, text, cx - labelWidth(face, size, text) / 2, cy, color);
    }

    public void labelRight(Face face, float size, String text, float right, float cy, int color) {
        label(face, size, text, right - labelWidth(face, size, text), cy, color);
    }

    public String labelFit(Face face, float size, String text, float max) {
        return c.fit(face, sized(size), cased(text), max, air());
    }

    public List<String> labelWrap(Face face, float size, String text, float width) {
        return c.wrap(face, sized(size), cased(text), width, air());
    }

    // ------------------------------------------------------------ buttons

    /** What everything that's pressed or typed in sits on: a faint veil with a hairline around it. */
    private void control(float x, float y, float w, float h, float hot) {
        float r = h / 2;
        c.rect(x, y, w, h, r, Theme.veil(0.055f + 0.045f * hot));
        c.stroke(x, y, w, h, r, 0.5f, Theme.veil(0.11f + 0.15f * hot));
    }

    /** What's chosen or switched on: lit glass in the accent, brighter along the edge. */
    public void lit(float x, float y, float w, float h, float radius, float t) {
        if (t <= 0.01f) return;
        c.gradientV(x, y, w, h, radius, Theme.fade(Theme.mix(Theme.raised(), Theme.accent(), 0.58f), 0.92f * t), Theme.fade(Theme.mix(Theme.raised(), Theme.accent(), 0.36f), 0.92f * t));
        c.strokeV(x, y, w, h, radius, 0.75f, Theme.fade(Theme.mix(Theme.accent2(), 0xFFFFFFFF, 0.25f), 0.85f * t), Theme.fade(Theme.accent2(), 0.55f * t));
    }

    /** A panel for a group of things, raised a little from the window's glass. */
    public void panel(float x, float y, float w, float h) {
        c.gradientV(x, y, w, h, 8, Theme.veil(0.055f), Theme.veil(0.025f));
        c.strokeV(x, y, w, h, 8, 0.5f, Theme.veil(0.15f), Theme.veil(0.07f));
    }

    /** A dark well in the glass, for maps and plots. */
    public void well(float x, float y, float w, float h) {
        c.rect(x, y, w, h, 8, Theme.alpha(Theme.background(), 0xC0));
        c.stroke(x, y, w, h, 8, 0.5f, Theme.veil(0.10f));
    }

    /** A line of a list that can be pointed at and chosen: what it sits on, animated. */
    public void entry(String id, boolean chosen, float x, float y, float w, float h) {
        line(x, y, w, h, ease(id, hover(id, x, y, w, h) ? 1 : 0, 18), ease(id + "/chosen", chosen ? 1 : 0, 18));
    }

    /** The way to somewhere else: a pill with a picture and a name, lit while you're there. */
    public boolean pill(String id, String icon, String label, boolean here, float x, float y, float w, float h) {
        boolean clicked = click(id, x, y, w, h);
        float hot = ease(id, hover(id, x, y, w, h) ? 1 : 0, 18), t = ease(id + "/on", here ? 1 : 0, 16);
        control(x, y, w, h, hot);
        lit(x, y, w, h, h / 2, t);
        int color = Theme.mix(Theme.text2(), Theme.text(), Math.max(hot, t));
        c.icon(icon, x + h * 0.62f, y + h / 2, h * 0.45f, color);
        label(Face.SEMIBOLD, 8.2f, label, x + h * 1.12f, y + h / 2, color);
        return clicked;
    }

    /** A label no larger than fits: smaller if that's enough, shortened if it isn't. Returns its width. */
    public float labelInto(Face face, float size, float least, String text, float x, float cy, float room, int color) {
        float fits = Math.max(least, Math.min(size, size * room / Math.max(1, labelWidth(face, size, text))));
        return label(face, fits, labelFit(face, fits, text, room + 0.5f), x, cy, color);
    }

    /** What a line of a list sits on; {@code chosen} and {@code hot} are 0 to 1. */
    public void line(float x, float y, float w, float h, float hot, float chosen) {
        float r = Math.min(h / 2, 8);
        c.rect(x, y, w, h, r, Theme.veil(0.035f + 0.05f * hot));
        c.stroke(x, y, w, h, r, 0.5f, Theme.veil(0.06f + 0.12f * hot));
        soft(x, y, w, h, r, chosen);
    }

    /** Switched on, for something large: a calmer {@link #lit}. */
    public void soft(float x, float y, float w, float h, float radius, float t) {
        if (t <= 0.01f) return;
        int glass = Theme.mix(Theme.mix(Theme.raised(), Theme.text2(), 0.16f), Theme.accent(), 0.17f), edge = Theme.mix(Theme.accent2(), Theme.text2(), 0.42f);
        c.gradientV(x, y, w, h, radius, Theme.fade(glass, 0.86f * t), Theme.fade(glass, 0.66f * t));
        c.strokeV(x, y, w, h, radius, 0.7f, Theme.fade(edge, 0.85f * t), Theme.fade(edge, 0.45f * t));
    }

    /** The square with a module's picture on it. */
    public void tile(String icon, float x, float y, float size, float on, float hot) {
        float r = size * 0.22f;
        c.rect(x, y, size, size, r, Theme.fade(Theme.alpha(Theme.background(), 0xA0), 1 - on));
        c.stroke(x, y, size, size, r, 0.5f, Theme.veil((0.09f + 0.08f * hot) * (1 - on)));
        if (on > 0.01f) {
            int fill = Theme.mix(Theme.accent(), Theme.text2(), 0.42f);
            c.shadow(x, y, size, size, r, 9, Theme.fade(Theme.glow(), 0.42f * on));
            c.gradientV(x, y, size, size, r, Theme.fade(fill, 0.74f * on), Theme.fade(fill, 0.52f * on));
            c.strokeV(x, y, size, size, r, 0.6f, Theme.fade(Theme.mix(Theme.accent2(), 0xFFFFFFFF, 0.3f), 0.7f * on), Theme.fade(Theme.accent2(), 0.35f * on));
        }
        c.icon(icon, x + size / 2, y + size / 2, size * 0.44f, Theme.mix(Theme.mix(Theme.text2(), Theme.text(), hot * 0.6f), 0xFFFFFFFF, on));
    }

    /** A dividing line that fades out at both ends. */
    public void rule(float x, float y, float w) {
        int none = Theme.veil(0), full = Theme.veil(0.15f);
        c.gradientH(x, y, w / 2, 0.5f, 0, none, full);
        c.gradientH(x + w / 2, y, w / 2, 0.5f, 0, full, none);
    }

    public void ruleDown(float x, float y, float h) {
        int none = Theme.veil(0), full = Theme.veil(0.13f);
        c.gradientV(x, y, 0.5f, h / 2, 0, none, full);
        c.gradientV(x, y + h / 2, 0.5f, h / 2, 0, full, none);
    }

    // ------------------------------------------------------------ arriving

    private float arrived = 1000;

    /** A new page: what's on it comes in piece by piece. */
    public void arrive() {
        arrived = 0;
    }

    /** How far the n-th thing on a page has come in, 0 to 1. */
    public float arrival(int n) {
        return Anim.smooth((arrived - Math.min(n, 14) * 0.022f) / 0.2f);
    }

    public boolean button(String id, String label, float x, float y, float w, float h) {
        return button(id, label, x, y, w, h, 0);
    }

    /** @param fill the button's colour, or 0 for a quiet one */
    public boolean button(String id, String label, float x, float y, float w, float h, int fill) {
        boolean clicked = click(id, x, y, w, h);
        float t = ease(id, hover(id, x, y, w, h) ? 1 : 0, 18), r = h / 2;
        boolean down = id.equals(active);
        if (fill == 0) control(x, y, w, h, t);
        else {
            if (t > 0.02f) c.shadow(x, y + 1, w, h, r, 7, Theme.fade(fill, 0.55f * t));
            c.gradientV(x, y, w, h, r, Theme.mix(fill, 0xFFFFFFFF, 0.12f + 0.08f * t), Theme.mix(fill, 0xFF000000, 0.10f - 0.08f * t));
            c.strokeV(x, y, w, h, r, 0.5f, Theme.mix(fill, 0xFFFFFFFF, 0.45f), Theme.mix(fill, 0xFFFFFFFF, 0.12f));
        }
        labelCentered(Face.SEMIBOLD, 8.2f, labelFit(Face.SEMIBOLD, 8.2f, label, w - 10), x + w / 2, y + h / 2 + (down ? 0.5f : 0), fill == 0 ? Theme.mix(Theme.text(), Theme.text2(), 0.25f - 0.25f * t) : ink(fill));
        return clicked;
    }

    /** Text that reads on a coloured button. */
    private static int ink(int fill) {
        double light = 0.299 * (fill >> 16 & 255) + 0.587 * (fill >> 8 & 255) + 0.114 * (fill & 255);
        return light > 165 ? 0xFF0B1220 : 0xFFFFFFFF;
    }

    public boolean icon(String id, String icon, float cx, float cy, float size, String tip) {
        return icon(id, icon, cx, cy, size, Theme.text2(), Theme.text(), tip);
    }

    public boolean icon(String id, String icon, float cx, float cy, float size, int color, int hot, String tip) {
        float r = size * 0.85f;
        boolean clicked = click(id, cx - r, cy - r, r * 2, r * 2), over = hover(id, cx - r, cy - r, r * 2, r * 2);
        float t = ease(id, over ? 1 : 0, 18);
        c.circle(cx, cy, r, Theme.veil(0.10f * t));
        c.icon(icon, cx, cy, size, Theme.mix(color, hot, t));
        if (over && tip != null) tooltip(tip);
        return clicked;
    }

    /** A round button on its own, like the one that closes the window. */
    public boolean round(String id, String icon, float cx, float cy, float radius, boolean on, String tip) {
        boolean clicked = click(id, cx - radius, cy - radius, radius * 2, radius * 2), over = hover(id, cx - radius, cy - radius, radius * 2, radius * 2);
        float t = ease(id, over ? 1 : 0, 18), lit = ease(id + "/on", on ? 1 : 0, 16);
        control(cx - radius, cy - radius, radius * 2, radius * 2, t);
        lit(cx - radius, cy - radius, radius * 2, radius * 2, radius, lit);
        c.icon(icon, cx, cy, radius * 0.92f, Theme.mix(Theme.text2(), Theme.text(), Math.max(Math.max(t, lit), 0.35f)));
        if (over && tip != null) tooltip(tip);
        return clicked;
    }

    /** The moon switch: a crescent when it's off, sliding over and waxing to a full moon when it's on. Returns whether it was clicked. */
    public boolean moonSwitch(String id, boolean on, float x, float y) {
        float w = 27, h = 14;
        boolean clicked = click(id, x - 3, y - 3, w + 6, h + 6);
        float t = ease(id, on ? 1 : 0, 13), hot = ease(id + "/hot", hover(id, x - 3, y - 3, w + 6, h + 6) ? 1 : 0, 18);
        float cx = x + 7 + (w - 14) * t, cy = y + h / 2;
        if (t > 0.05f) c.shadow(x, y, w, h, h / 2, 8, Theme.fade(Theme.glow(), 0.5f * t));
        c.rect(x, y, w, h, h / 2, Theme.mix(Theme.alpha(Theme.background(), 0x70), Theme.veil(0.16f), hot * 0.5f));
        c.gradientH(x, y, w, h, h / 2, Theme.fade(Theme.accent(), t), Theme.fade(Theme.partner(), t));
        c.stroke(x, y, w, h, h / 2, 0.6f, Theme.mix(Theme.veil(0.16f + 0.2f * hot), Theme.alpha(Theme.mix(Theme.accent2(), 0xFFFFFFFF, 0.5f), 0xD0), t));
        if (t > 0.3f) c.glow(cx, cy, 8, Theme.fade(0x90FFFFFF, t));
        c.moon(cx, cy, 4.7f + 0.5f * t, t, Theme.mix(Theme.mix(Theme.text2(), Theme.text(), hot), 0xFFFFFFFF, t));
        return clicked;
    }

    /** A row of choices with a highlight that slides between them. Returns the chosen index. */
    public int segmented(String id, List<String> labels, int index, float x, float y, float w, float h) {
        float each = w / labels.size(), at = ease(id, index, 18), r = h / 2;
        control(x, y, w, h, 0);
        lit(x + 1.5f + at * each, y + 1.5f, each - 3, h - 3, r - 1.5f, 1);
        int chosen = index;
        for (int i = 0; i < labels.size(); i++) {
            String part = id + "/" + i;
            if (click(part, x + i * each, y, each, h)) chosen = i;
            float hot = ease(part, i == index || hover(part, x + i * each, y, each, h) ? 1 : 0, 18);
            labelCentered(Face.SEMIBOLD, 7.6f, labelFit(Face.SEMIBOLD, 7.6f, labels.get(i), each - 6), x + (i + 0.5f) * each, y + h / 2, Theme.mix(Theme.text2(), Theme.text(), hot));
        }
        return chosen;
    }

    /** Page tabs as a row of pills. */
    public int tabs(String id, List<String> labels, int index, float x, float y) {
        return pills(id, labels, null, index, x, y, 10_000);
    }

    public static final float PILL = 20;

    /**
     * A row of pills, one of them chosen. They draw closer together when there's little room.
     *
     * @param counts a number to show in each, or null for none; negative ones are left out
     */
    public int pills(String id, List<String> labels, int[] counts, int index, float x, float y, float room) {
        return pills(id, labels, counts, index, x, y, room, null);
    }

    /** @param end takes where the row ends, if it isn't null */
    public int pills(String id, List<String> labels, int[] counts, int index, float x, float y, float room, float[] end) {
        int n = labels.size(), chosen = index;
        float[] widths = new float[n];
        float sum = 0;
        for (int i = 0; i < n; i++) {
            widths[i] = labelWidth(Face.SEMIBOLD, 8.2f, labels.get(i)) + (counts == null || counts[i] < 0 ? 0 : 5 + c.width(Face.SEMIBOLD, 7.6f, String.valueOf(counts[i])));
            sum += widths[i];
        }
        float pad = Math.max(5, Math.min(11.5f, (room - sum - (n - 1) * 5) / n / 2)), gap = pad < 8 ? 3.5f : 5, at = x;
        for (int i = 0; i < n; i++) {
            float w = widths[i] + pad * 2;
            String part = id + "/" + i;
            if (click(part, at, y, w, PILL)) chosen = i;
            boolean over = hover(part, at, y, w, PILL);
            float t = ease(part, i == index ? 1 : 0, 15), hot = ease(part + "/hot", over ? 1 : 0, 18);
            control(at, y, w, PILL, hot);
            lit(at, y, w, PILL, PILL / 2, t);
            float used = label(Face.SEMIBOLD, 8.2f, labels.get(i), at + pad, y + PILL / 2, Theme.mix(Theme.text2(), Theme.text(), Math.max(t, hot * 0.8f)));
            if (counts != null && counts[i] >= 0) c.textMid(Face.SEMIBOLD, 7.6f, String.valueOf(counts[i]), at + pad + used + 5, y + PILL / 2, Theme.mix(Theme.accent2(), Theme.text(), t * 0.6f));
            at += w + gap;
        }
        if (end != null) end[0] = at - gap;
        return chosen;
    }

    public void select(String id, List<String> labels, int index, float x, float y, float w, float h, IntConsumer choose) {
        boolean open = popupOpen(id);
        boolean clicked = click(id, x, y, w, h);
        float t = ease(id, open || hover(id, x, y, w, h) ? 1 : 0, 18);
        control(x, y, w, h, t);
        c.textMid(Face.REGULAR, 8.5f, c.fit(Face.REGULAR, 8.5f, labels.get(index), w - 26), x + 10, y + h / 2, Theme.text());
        c.icon("chevron-down", x + w - 11, y + h / 2, 8, Theme.mix(Theme.text2(), Theme.text(), t));
        if (!clicked) return;
        float row = 16, shown = Math.min(labels.size(), 10) * row + 8;
        popup(id, x, y + h + 3 + shown > screenH - 4 ? y - shown - 3 : y + h + 3, w, shown, (ui, px, py, pw, ph) -> {
            float at = beginScroll(id + "/list", px, py + 4, pw, ph - 8);
            for (int i = 0; i < labels.size(); i++) {
                String part = id + "/" + i;
                float ry = at + i * row;
                boolean hit = click(part, px + 4, ry, pw - 8, row);
                float hot = ease(part, hover(part, px + 4, ry, pw - 8, row) ? 1 : 0, 24);
                c.rect(px + 4, ry, pw - 8, row, 6, Theme.veil(0.10f * hot));
                c.textMid(i == index ? Face.SEMIBOLD : Face.REGULAR, 8.5f, c.fit(Face.SEMIBOLD, 8.5f, labels.get(i), pw - 32), px + 10, ry + row / 2, i == index ? Theme.accent2() : Theme.text());
                if (i == index) c.icon("check", px + pw - 13, ry + row / 2, 8, Theme.accent2());
                if (hit) {
                    choose.accept(i);
                    closePopup();
                }
            }
            endScroll(px, py + 4, pw, ph - 8, labels.size() * row);
        });
    }

    /** A pill that can be on or off. Returns its width; {@code clicked} runs when it's clicked. */
    public float chip(String id, String label, boolean on, float x, float y, Runnable clicked) {
        float w = c.width(Face.REGULAR, 8, label) + 14, h = 15;
        if (!c.visible(x, y, w, h)) return w;
        boolean hit = click(id, x, y, w, h);
        float t = ease(id, on ? 1 : 0, 16), hot = ease(id + "/hot", hover(id, x, y, w, h) ? 1 : 0, 18);
        control(x, y, w, h, hot);
        lit(x, y, w, h, h / 2, t);
        c.textCentered(Face.REGULAR, 8, label, x + w / 2, y + h / 2, Theme.mix(Theme.text2(), Theme.text(), Math.max(t, hot)));
        if (hit) clicked.run();
        return w;
    }

    /** A track to drag, 0 to 1. Returns the new position, or -1 when it isn't being moved. */
    public float slider(String id, float value, float x, float y, float w) {
        boolean held = drag(id, x - 4, y - 6, w + 8, 12);
        float hot = ease(id, held || hover(id, x - 4, y - 6, w + 8, 12) ? 1 : 0, 18);
        if (hot > 0.5f && (held || hover(id, x - 4, y - 6, w + 8, 12))) cursor = CursorTypes.RESIZE_EW;
        float moved = held ? Math.max(0, Math.min(1, (mouseX - x) / w)) : -1, at = ease(id + "/at", held ? moved : value, 26);
        c.rect(x, y - 1.5f, w, 3, 1.5f, Theme.veil(0.13f));
        c.gradientH(x, y - 1.5f, Math.max(3, w * at), 3, 1.5f, Theme.accent(), Theme.partner());
        float kx = x + w * at;
        c.glow(kx, y, 9 + 3 * hot, Theme.fade(Theme.glow(), 0.55f + 0.35f * hot));
        c.circle(kx, y, 3.8f + 0.5f * hot, 0xFFFFFFFF);
        return moved;
    }

    /** A spinner of moon phases for work in progress. */
    public void waiting(float cx, float cy, float r) {
        float t = (System.currentTimeMillis() % 1600) / 1600f;
        c.moon(cx, cy, r, t < 0.5f ? t * 2 : 2 - t * 2, Theme.accent2());
    }

    // ------------------------------------------------------------ keys

    /** Waits for a key and hands it over; Escape or Backspace mean none. */
    public void capture(String id, IntConsumer then) {
        capture = id;
        captured = then;
    }

    public boolean capturing(String id) {
        return id.equals(capture);
    }

    private void finishCapture(int key) {
        IntConsumer then = captured;
        capture = null;
        captured = null;
        then.accept(key);
    }

    // ------------------------------------------------------------ text

    public void focus(String id, String text) {
        edit = new Edit();
        edit.id = id;
        edit.text = text;
        edit.caret = text.length();
        edit.moved = System.nanoTime();
        // Fields that open with a popup are drawn next frame.
        editSeen = true;
    }

    public boolean focused(String id) {
        return edit != null && edit.id.equals(id);
    }

    public void unfocus() {
        edit = null;
    }

    /** A text field. Returns the text as it stands. */
    public String textField(String id, String text, String placeholder, float x, float y, float w, float h, int max, String icon) {
        place(id, x, y, w, h);
        boolean over = over(x, y, w, h);
        if (over) cursor = CursorTypes.IBEAM;
        float inset = icon == null ? 9 : 22;
        if (over && pressed == 0) {
            if (edit == null || !edit.id.equals("\0" + id)) focus(id, text);
            edit.id = id;
            active = id;
            activeButton = 0;
            edit.caret = edit.anchor = nearest(edit.text, mouseX - x - inset + edit.shift);
            if (twice) {
                edit.anchor = 0;
                edit.caret = edit.text.length();
            }
            edit.moved = System.nanoTime();
        }
        boolean mine = focused(id);
        if (mine) {
            editSeen = true;
            // Changed from outside, by a clear button for instance.
            if (!edit.text.equals(text)) {
                edit.text = text;
                edit.caret = Math.min(edit.caret, text.length());
                edit.anchor = edit.caret;
            }
            if (id.equals(active) && pressed != 0) edit.caret = nearest(edit.text, mouseX - x - inset + edit.shift);
            type(max);
            text = edit.text;
        }
        float t = ease(id, mine ? 1 : over ? 0.4f : 0, 18);
        float lit = ease(id + "/on", mine ? 1 : 0, 18), r = h / 2;
        c.rect(x, y, w, h, r, Theme.veil(0.055f + 0.02f * t));
        if (lit > 0.02f) c.shadow(x, y, w, h, r, 6, Theme.fade(Theme.glow(), 0.35f * lit));
        c.stroke(x, y, w, h, r, 0.5f + 0.25f * lit, Theme.mix(Theme.veil(0.11f + 0.12f * t), Theme.accent2(), lit));
        if (icon != null) c.icon(icon, x + 12, y + h / 2, 9, Theme.mix(Theme.text2(), Theme.accent2(), lit));
        // As it was typed, or the letters wouldn't be where the caret is.
        NameHider.plainly(true);
        float room = w - inset - 9, mid = y + h / 2;
        clip(x + inset - 1, y, room + 2, h);
        if (text.isEmpty() && !mine) c.textMid(Face.REGULAR, 8.5f, c.fit(Face.REGULAR, 8.5f, placeholder, room), x + inset, mid, Theme.faint());
        if (mine) {
            float caret = c.width(Face.REGULAR, 8.5f, text.substring(0, edit.caret));
            if (caret - edit.shift > room) edit.shift = caret - room;
            if (caret < edit.shift) edit.shift = caret;
            float from = c.width(Face.REGULAR, 8.5f, text.substring(0, Math.min(edit.caret, edit.anchor))), to = c.width(Face.REGULAR, 8.5f, text.substring(0, Math.max(edit.caret, edit.anchor)));
            if (to > from) c.rect(x + inset + from - edit.shift, mid - 5.5f, to - from, 11, 1.5f, Theme.fade(Theme.accent(), 0.45f));
            c.textMid(Face.REGULAR, 8.5f, text, x + inset - edit.shift, mid, Theme.text());
            if ((System.nanoTime() - edit.moved) / 500_000_000L % 2 == 0) c.rect(x + inset + caret - edit.shift, mid - 5, 0.9f, 10, 0.4f, Theme.accent2());
        } else {
            c.textMid(Face.REGULAR, 8.5f, c.fit(Face.REGULAR, 8.5f, text, room), x + inset, mid, Theme.text());
        }
        NameHider.plainly(false);
        unclip();
        return text;
    }

    private int nearest(String text, float x) {
        int best = 0;
        NameHider.plainly(true);
        for (int i = 1; i <= text.length(); i++) {
            float a = c.width(Face.REGULAR, 8.5f, text.substring(0, i - 1)), b = c.width(Face.REGULAR, 8.5f, text.substring(0, i));
            if (x > (a + b) / 2) best = i;
        }
        NameHider.plainly(false);
        return best;
    }

    private void type(int max) {
        for (KeyEvent k : keys) {
            boolean ctrl = k.hasControlDownWithQuirk(), shift = k.hasShiftDown();
            edit.moved = System.nanoTime();
            switch (k.key()) {
                case GLFW.GLFW_KEY_LEFT -> move(ctrl ? word(-1) : edit.caret - 1, shift);
                case GLFW.GLFW_KEY_RIGHT -> move(ctrl ? word(1) : edit.caret + 1, shift);
                case GLFW.GLFW_KEY_HOME -> move(0, shift);
                case GLFW.GLFW_KEY_END -> move(edit.text.length(), shift);
                case GLFW.GLFW_KEY_BACKSPACE -> {
                    if (edit.caret == edit.anchor) move(ctrl ? word(-1) : edit.caret - 1, true);
                    replace("", max);
                }
                case GLFW.GLFW_KEY_DELETE -> {
                    if (edit.caret == edit.anchor) move(ctrl ? word(1) : edit.caret + 1, true);
                    replace("", max);
                }
                case GLFW.GLFW_KEY_A -> {
                    if (ctrl) {
                        edit.anchor = 0;
                        edit.caret = edit.text.length();
                    }
                }
                case GLFW.GLFW_KEY_C, GLFW.GLFW_KEY_X -> {
                    if (ctrl && edit.caret != edit.anchor) {
                        UnityClient.mc().keyboardHandler.setClipboard(edit.text.substring(Math.min(edit.caret, edit.anchor), Math.max(edit.caret, edit.anchor)));
                        if (k.key() == GLFW.GLFW_KEY_X) replace("", max);
                    }
                }
                case GLFW.GLFW_KEY_V -> {
                    if (ctrl) replace(UnityClient.mc().keyboardHandler.getClipboard().replaceAll("[\\r\\n]+", " "), max);
                }
                default -> {}
            }
        }
        if (!typedNow.isEmpty()) {
            replace(typedNow, max);
            edit.moved = System.nanoTime();
        }
    }

    private void move(int to, boolean select) {
        if (!select && edit.caret != edit.anchor && Math.abs(to - edit.caret) == 1) to = to < edit.caret ? Math.min(edit.caret, edit.anchor) : Math.max(edit.caret, edit.anchor);
        edit.caret = Math.max(0, Math.min(edit.text.length(), to));
        if (!select) edit.anchor = edit.caret;
    }

    private int word(int way) {
        int i = edit.caret;
        while (way < 0 ? i > 0 && edit.text.charAt(i - 1) == ' ' : i < edit.text.length() && edit.text.charAt(i) == ' ') i += way;
        while (way < 0 ? i > 0 && edit.text.charAt(i - 1) != ' ' : i < edit.text.length() && edit.text.charAt(i) != ' ') i += way;
        return i;
    }

    private void replace(String with, int max) {
        int from = Math.min(edit.caret, edit.anchor), to = Math.max(edit.caret, edit.anchor);
        String fits = with.substring(0, Math.max(0, Math.min(with.length(), max - (edit.text.length() - (to - from)))));
        edit.text = edit.text.substring(0, from) + fits + edit.text.substring(to);
        edit.caret = edit.anchor = from + fits.length();
    }

    /** Forgets presses and prompts, for when the window closes. */
    public void close() {
        active = null;
        edit = null;
        floating = null;
        capture = null;
        clicks.clear();
        nextKeys.clear();
        typed.setLength(0);
        wheel = 0;
    }
}
