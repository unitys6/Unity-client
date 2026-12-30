package unity.gui.components;

import java.awt.Color;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import unity.UnityClient;
import unity.gui.themes.Theme;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.setting.ColorSetting;

/** A swatch that opens a colour picker: saturation and brightness, hue, opacity and a hex code. */
public final class ColorPicker {
    private static final float W = 168;
    // The colour being edited. Kept apart from the value, which loses its hue at black and white.
    private static float hue, saturation, brightness, alpha;
    private static String hex = "";

    private ColorPicker() {}

    static void swatch(Ui ui, String id, ColorSetting setting, float x, float y) {
        if (box(ui, id, setting.argb(), x, y)) {
            open(ui, id, x - W + 26, y + 19, setting::argb, argb -> {
                setting.set(argb);
                UnityClient.get().config.markDirty();
            }, true, setting);
        }
    }

    /** A swatch for an opaque colour that isn't a setting. */
    public static void swatch(Ui ui, String id, int color, float x, float y, IntConsumer set) {
        int[] now = {color};
        if (box(ui, id, color, x, y)) open(ui, id, x - W + 26, y + 19, () -> now[0], argb -> set.accept(now[0] = argb), false, null);
    }

    private static boolean box(Ui ui, String id, int color, float x, float y) {
        boolean clicked = ui.click(id, x, y, 26, 15);
        float t = ui.ease(id, ui.popupOpen(id) || ui.hover(id, x, y, 26, 15) ? 1 : 0, 18);
        if ((color >>> 24) < 255) checker(ui.c, x, y, 26, 15);
        if (t > 0.02f) ui.c.shadow(x, y, 26, 15, 5, 6, Theme.fade(color | 0xFF000000, 0.5f * t));
        ui.c.rect(x, y, 26, 15, 5, color);
        ui.c.stroke(x, y, 26, 15, 5, 0.75f, Theme.veil(0.28f + 0.5f * t));
        return clicked;
    }

    private static void checker(Canvas c, float x, float y, float w, float h) {
        c.rect(x, y, w, h, 5, 0xFF9AA5B8);
        for (int i = 0; i < w / 5; i++) for (int k = 0; k < h / 5; k++) if ((i + k) % 2 == 0) c.rect(x + i * 5 + 0.5f, y + k * 5 + 0.5f, Math.min(5, w - i * 5) - 1, Math.min(5, h - k * 5) - 1, 0, 0xFF5B6678);
    }

    private static void take(int argb) {
        float[] hsb = Color.RGBtoHSB(argb >> 16 & 255, argb >> 8 & 255, argb & 255, null);
        if (hsb[1] > 0 && hsb[2] > 0) hue = hsb[0];
        saturation = hsb[1];
        brightness = hsb[2];
        alpha = (argb >>> 24) / 255f;
        hex = SettingRow.hex(argb);
    }

    private static int argb() {
        return Math.round(alpha * 255) << 24 | Color.HSBtoRGB(hue, saturation, brightness) & 0xFFFFFF;
    }

    private static void open(Ui ui, String id, float x, float y, IntSupplier get, IntConsumer set, boolean seeThrough, ColorSetting accent) {
        hue = 0.6f;
        take(get.getAsInt());
        boolean follows = accent != null && accent.canFollow();
        float h = 150 + (seeThrough ? 14 : 0) + (follows ? 22 : 0);
        ui.popup(id, x, y, W, h, (u, px, py, pw, ph) -> {
            Canvas c = u.c;
            float sx = px + 10, sy = py + 10, sw = pw - 20, sh = 86;
            int pure = 0xFF000000 | Color.HSBtoRGB(hue, 1, 1);
            c.gradientH(sx, sy, sw, sh, 4, 0xFFFFFFFF, pure);
            c.gradientV(sx, sy, sw, sh, 4, 0x00000000, 0xFF000000);
            boolean moved = false;
            if (u.drag(id + "/sb", sx, sy, sw, sh)) {
                saturation = clamp((u.mouseX - sx) / sw);
                brightness = 1 - clamp((u.mouseY - sy) / sh);
                moved = true;
            }
            float dx = sx + saturation * sw, dy = sy + (1 - brightness) * sh;
            c.circle(dx, dy, 4.5f, 0xFF000000);
            c.circle(dx, dy, 3.8f, 0xFFFFFFFF);
            c.circle(dx, dy, 2.8f, argb() | 0xFF000000);
            float hy = sy + sh + 8;
            for (int i = 0; i < 6; i++) c.gradientH(sx + sw * i / 6, hy, sw / 6 + 0.3f, 6, 0, 0xFF000000 | Color.HSBtoRGB(i / 6f, 1, 1), 0xFF000000 | Color.HSBtoRGB((i + 1) / 6f, 1, 1));
            if (u.drag(id + "/hue", sx - 3, hy - 3, sw + 6, 12)) {
                hue = Math.min(0.9999f, clamp((u.mouseX - sx) / sw));
                moved = true;
            }
            knob(c, sx + hue * sw, hy + 3, pure);
            float ay = hy + 8;
            if (seeThrough) {
                ay += 6;
                checker(c, sx, ay, sw, 6);
                c.gradientH(sx, ay, sw, 6, 0, argb() & 0xFFFFFF, argb() | 0xFF000000);
                if (u.drag(id + "/alpha", sx - 3, ay - 3, sw + 6, 12)) {
                    alpha = clamp((u.mouseX - sx) / sw);
                    moved = true;
                }
                knob(c, sx + alpha * sw, ay + 3, argb() | 0xFF000000);
                ay += 8;
            }
            if (moved) {
                hex = SettingRow.hex(argb());
                set.accept(argb());
            }
            float fy = ay + 7;
            u.label(Face.SEMIBOLD, 7.6f, "Hex", sx, fy + 9, Theme.text2());
            String typed = u.textField(id + "/hex", hex, "#2589FF", sx + 26, fy, sw - 26, 17, 9, null);
            if (!typed.equals(hex)) {
                Integer parsed = ColorSetting.parse(typed);
                hex = typed;
                if (parsed != null) {
                    int value = seeThrough ? parsed : parsed | 0xFF000000;
                    take(value);
                    hex = typed;
                    set.accept(value);
                }
            }
            if (follows) {
                u.label(Face.SEMIBOLD, 7.6f, "Follow the theme", sx, fy + 30, Theme.text2());
                if (u.moonSwitch(id + "/follow", accent.followsAccent(), sx + sw - 27, fy + 23)) {
                    accent.followAccent(!accent.followsAccent());
                    take(accent.argb());
                    UnityClient.get().config.markDirty();
                }
            }
        });
    }

    private static void knob(Canvas c, float x, float y, int color) {
        c.circle(x, y, 5, 0xFF000000);
        c.circle(x, y, 4.4f, 0xFFFFFFFF);
        c.circle(x, y, 3.2f, color);
    }

    private static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }
}
