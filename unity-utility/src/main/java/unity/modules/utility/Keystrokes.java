package unity.modules.utility;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import unity.UnityClient;
import unity.events.Events;
import unity.gui.animations.Anim;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.utils.ClickStats;

@ModuleInfo(id = "keystrokes", name = "Keystrokes", category = Category.UTILITY, icon = "keyboard", description = "Your movement keys and mouse buttons, lit while you hold them.")
public final class Keystrokes extends HudModule {
    private static final float KEY = 18, GAP = 2.5f;
    private final BoolSetting mouse = add(new BoolSetting("Mouse buttons", "Attack and use.", true));
    private final BoolSetting clicks = add(new BoolSetting("Clicks per second", "Under the mouse buttons' names.", false));
    private final BoolSetting jump = add(new BoolSetting("Jump key", "A bar for the space key.", true));
    private final ColorSetting pressed = add(ColorSetting.accent("Pressed", "The colour of a key while it's held.", 0xFF));
    private final ClickStats left = new ClickStats(64), right = new ClickStats(64);
    private final Map<KeyMapping, Float> press = new HashMap<>();

    public Keystrokes() {
        super(0, 1);
        on(Events.Click.class, e -> {
            if (e.button() == 0) left.click(e.nanos());
            if (e.button() == 1) right.click(e.nanos());
        });
    }

    @Override
    protected boolean ownPanel() {
        return true;
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        width = KEY * 3 + GAP * 2;
        height = KEY * 2 + GAP + (mouse.get() ? KEY + GAP : 0) + (jump.get() ? 13 + GAP : 0);
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        float step = KEY + GAP, half = (width - GAP) / 2;
        key(c, mc.options.keyUp, null, step, 0, KEY, KEY);
        key(c, mc.options.keyLeft, null, 0, step, KEY, KEY);
        key(c, mc.options.keyDown, null, step, step, KEY, KEY);
        key(c, mc.options.keyRight, null, step * 2, step, KEY, KEY);
        float y = step * 2;
        long now = System.nanoTime();
        if (mouse.get()) {
            key(c, mc.options.keyAttack, clicks.get() ? left.cps(now) + " cps" : null, 0, y, half, KEY);
            key(c, mc.options.keyUse, clicks.get() ? right.cps(now) + " cps" : null, half + GAP, y, half, KEY);
            y += step;
        }
        if (jump.get()) key(c, mc.options.keyJump, null, 0, y, width, 13);
    }

    private void key(Canvas c, KeyMapping key, String under, float x, float y, float w, float h) {
        float t = Anim.approach(press.getOrDefault(key, 0f), key.isDown() ? 1 : 0, 26, dt());
        press.put(key, t);
        // A held key sits a little deeper.
        float in = t * 0.6f;
        x += in;
        y += in;
        w -= in * 2;
        h -= in * 2;
        if (background.get()) panel(c, x, y, w, h, 4.5f);
        int lit = pressed.argb();
        if (t > 0.01f) {
            c.shadow(x, y, w, h, 4.5f, 6 * t, Theme.fade(lit, 0.45f * t));
            c.gradientV(x, y, w, h, 4.5f, Theme.fade(Theme.mix(lit, 0xFFFFFFFF, 0.18f), t), Theme.fade(lit, t));
        }
        boolean pale = (lit >> 16 & 255) * 0.3 + (lit >> 8 & 255) * 0.59 + (lit & 255) * 0.11 > 170;
        int ink = Theme.mix(text(), pale ? Theme.background() : 0xFFFFFFFF, t);
        String label = key == mc.options.keyAttack ? "LMB" : key == mc.options.keyUse ? "RMB" : key.getTranslatedKeyMessage().getString().toUpperCase(Locale.ROOT);
        float size = label.length() == 1 ? 8.5f : 7, track = label.length() == 1 ? 0 : 0.1f, mid = y + h / 2 - (under == null ? 0 : 3);
        label = c.fit(face(), size, label, w - 4, track);
        c.spaced(face(), size, label, x + (w - c.spacedWidth(face(), size, label, track)) / 2, mid, track, ink);
        if (under != null) c.textCentered(Face.REGULAR, 5.5f, under, x + w / 2, mid + 7, Theme.fade(ink, 0.75f));
    }
}
