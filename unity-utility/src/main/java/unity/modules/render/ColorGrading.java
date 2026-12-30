package unity.modules.render;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.effects.GradePass;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;

@ModuleInfo(id = "color-grading", name = "Colour Grading", category = Category.RENDER, icon = "contrast", description = "Saturation, contrast, warmth and a tint for the world. The interface isn't touched.", since = "1.2")
public final class ColorGrading extends Module {
    /** Ready-made looks: saturation, contrast, brightness, warmth, vignette (all in percent), tint. */
    public enum Look {
        MIDNIGHT(108, 108, 97, -14, 26, 0x1E1677FF), VIVID(138, 108, 102, 4, 0, 0), FILM(84, 114, 98, 12, 34, 0x14FFB070), COLD(88, 106, 100, -34, 14, 0x181677FF), MONO(0, 116, 100, 0, 30, 0), CUSTOM(100, 100, 100, 0, 0, 0);

        final int saturation, contrast, brightness, warmth, vignette, tint;

        Look(int saturation, int contrast, int brightness, int warmth, int vignette, int tint) {
            this.saturation = saturation;
            this.contrast = contrast;
            this.brightness = brightness;
            this.warmth = warmth;
            this.vignette = vignette;
            this.tint = tint;
        }
    }

    private final ModeSetting<Look> look = add(new ModeSetting<>("Look", "Ready-made, or your own.", Look.MIDNIGHT));
    private final NumberSetting saturation = add(own(new NumberSetting("Saturation", "0 is black and white.", 110, 0, 250, 5, "%")));
    private final NumberSetting contrast = add(own(new NumberSetting("Contrast", "Between dark and light.", 105, 50, 180, 1, "%")));
    private final NumberSetting brightness = add(own(new NumberSetting("Brightness", "Of everything.", 100, 50, 180, 1, "%")));
    private final NumberSetting warmth = add(own(new NumberSetting("Warmth", "Towards orange, or below zero towards blue.", 0, -100, 100, 2, "%")));
    private final NumberSetting vignette = add(own(new NumberSetting("Vignette", "Darkens the corners.", 0, 0, 100, 2, "%")));
    private final ColorSetting tint = add(own(new ColorSetting("Tint", "Laid over everything, as strongly as it's opaque.", 0x001677FF)));
    private final NumberSetting strength = add(new NumberSetting("Strength", "How much of the look you get.", 100, 5, 100, 5, "%"));
    private final BoolSetting hands = add(new BoolSetting("Hands too", "Otherwise your hands and items keep their own colours.", true));

    private <T extends Setting<?>> T own(T setting) {
        return Setting.when(() -> look.get() == Look.CUSTOM, setting);
    }

    /** Called when the world is drawn but the hands aren't yet, and again when they are. */
    public void apply(boolean withHands) {
        if (!isEnabled() || withHands != hands.get() || mc.level == null) return;
        Look l = look.get();
        boolean own = l == Look.CUSTOM;
        float part = strength.f() / 100;
        int t = own ? tint.argb() : l.tint;
        Vector4f color = new Vector4f((t >> 16 & 0xFF) / 255f, (t >> 8 & 0xFF) / 255f, (t & 0xFF) / 255f, (t >>> 24) / 255f * part);
        float s = blend(own ? saturation.f() : l.saturation, part), c = blend(own ? contrast.f() : l.contrast, part), b = blend(own ? brightness.f() : l.brightness, part);
        Matrix4f more = new Matrix4f().setColumn(0, new Vector4f((own ? warmth.f() : l.warmth) / 100 * part, (own ? vignette.f() : l.vignette) / 100 * part, 0, 0));
        GradePass.apply(color, new Vector3f(s, c, b), more);
    }

    private static float blend(float percent, float part) {
        return 1 + (percent / 100 - 1) * part;
    }
}
