package unity.gui.themes;

import com.google.gson.JsonObject;
import java.util.List;
import unity.config.JsonStore;
import unity.gui.animations.Anim;
import unity.setting.ColorSetting;

/**
 * The colours everything is drawn with. Switching theme cross-fades: these return the current mix, so
 * nothing else has to know a change is under way.
 */
public final class Theme {
    public static final Palette NEON = Palette.of("Neon", 0x07050B, 0x0D0914, 0x130E1D, 0x1E162D, 0xA03CFF, 0xCFA0FF, 0xE022E8, 0xF8F4FF, 0xA99FBC, 0x645A78, 0x31254A);
    public static final Palette MIDNIGHT = Palette.of("Midnight", 0x080B12, 0x0D121D, 0x111927, 0x172235, 0x2589FF, 0x45B6FF, 0x1677FF, 0xF1F5FC, 0x8796AD, 0x4D5A6E, 0x202D40);
    public static final List<Palette> ALL = List.of(
        MIDNIGHT, NEON,
        Palette.of("Eclipse", 0x070708, 0x0C0C0E, 0x121215, 0x1B1B20, 0xE8EDF7, 0xB9C4D9, 0x9FB2D6, 0xF5F6F8, 0x8F929B, 0x54565E, 0x26272D),
        Palette.of("Abyss", 0x040D10, 0x08151A, 0x0C1E24, 0x122B33, 0x18C5B5, 0x5DE8D4, 0x0FA89C, 0xEEF9F8, 0x83A3A6, 0x486367, 0x1A373F),
        Palette.of("Polar", 0x151B26, 0x1B2331, 0x222C3D, 0x2C384C, 0x6CB6FF, 0xA5D4FF, 0x4F9BEA, 0xF5F8FD, 0xA3B0C5, 0x66738A, 0x37455C),
        Palette.of("Umbra", 0x0B0912, 0x120E1D, 0x191427, 0x231C36, 0x8B6CFF, 0xB49CFF, 0x6F4DF5, 0xF4F1FC, 0x9A91B2, 0x5B5370, 0x2D2543));

    private static Palette palette = MIDNIGHT;
    /** The person's own accent, or 0 to use the palette's. */
    private static int customAccent;
    private static final float[][] shown = new float[11][3];

    static {
        settle();
    }

    private Theme() {}

    private static int target(int slot) {
        // A custom accent recolours the accent, its lighter partner and the glow together.
        if (customAccent != 0 && slot == 4) return customAccent;
        if (customAccent != 0 && slot == 5) return mix(customAccent, 0xFFFFFFFF, 0.3f);
        if (customAccent != 0 && slot == 6) return mix(customAccent, 0xFF000000, 0.12f);
        return palette.colors()[slot];
    }

    private static void settle() {
        for (int i = 0; i < shown.length; i++) for (int k = 0; k < 3; k++) shown[i][k] = target(i) >> (16 - k * 8) & 255;
    }

    /** Once a frame: moves the shown colours towards the chosen ones. */
    public static void update(float dt) {
        for (int i = 0; i < shown.length; i++) {
            int t = target(i);
            for (int k = 0; k < 3; k++) shown[i][k] = Anim.approach(shown[i][k], t >> (16 - k * 8) & 255, 9, dt);
        }
    }

    private static int color(int slot) {
        float[] c = shown[slot];
        return 0xFF000000 | Math.round(c[0]) << 16 | Math.round(c[1]) << 8 | Math.round(c[2]);
    }

    public static int background() {
        return color(0);
    }

    public static int background2() {
        return color(1);
    }

    public static int panel() {
        return color(2);
    }

    public static int raised() {
        return color(3);
    }

    public static int accent() {
        return color(4);
    }

    public static int accent2() {
        return color(5);
    }

    public static int glow() {
        return color(6);
    }

    public static int text() {
        return color(7);
    }

    public static int text2() {
        return color(8);
    }

    public static int disabled() {
        return color(9);
    }

    /** Text that matters least, still readable on glass with a bright world behind it. */
    public static int faint() {
        return mix(disabled(), text2(), 0.6f);
    }

    public static int border() {
        return color(10);
    }

    /** What to write on top of the accent: dark on a pale accent, white otherwise. */
    public static int onAccent() {
        int a = accent();
        return (a >> 16 & 255) * 0.3 + (a >> 8 & 255) * 0.59 + (a & 255) * 0.11 > 170 ? background() : 0xFFFFFFFF;
    }

    public static Palette palette() {
        return palette;
    }

    public static void use(Palette next) {
        palette = next;
    }

    public static int customAccent() {
        return customAccent;
    }

    /** 0 goes back to the palette's own accent. */
    public static void customAccent(int argb) {
        customAccent = argb == 0 ? 0 : argb | 0xFF000000;
    }

    public static Palette find(String name) {
        for (Palette p : ALL) if (p.name().equalsIgnoreCase(name)) return p;
        return null;
    }

    public static int alpha(int color, int alpha) {
        return color & 0xFFFFFF | alpha << 24;
    }

    /** A faint layer of light for controls and panels on glass, 0 to 1. */
    public static int veil(float strength) {
        return alpha(text(), Math.round(255 * Math.max(0, Math.min(1, strength))));
    }

    /** A colour with its own opacity scaled. */
    public static int fade(int color, float by) {
        return color & 0xFFFFFF | Math.round((color >>> 24) * Math.max(0, Math.min(1, by))) << 24;
    }

    public static int mix(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        int out = 0;
        for (int shift = 0; shift < 32; shift += 8) out |= Math.round((a >>> shift & 255) + ((b >>> shift & 255) - (a >>> shift & 255)) * t) << shift;
        return out;
    }

    /** What the accent runs into along bars, switches and signs: magenta beside the purple, a lighter tone elsewhere. */
    public static int partner() {
        return palette == NEON && customAccent == 0 ? glow() : accent2();
    }

    public static void save(JsonObject json) {
        json.addProperty("palette", palette.name());
        if (customAccent != 0) json.addProperty("accent", String.format("#%06X", customAccent & 0xFFFFFF));
    }

    public static void load(JsonObject json, List<String> skipped) {
        String name = JsonStore.string(json, "palette", MIDNIGHT.name());
        Palette found = find(name);
        if (found == null) skipped.add("Unknown theme " + name);
        palette = found == null ? MIDNIGHT : found;
        String accent = JsonStore.string(json, "accent", null);
        Integer parsed = accent == null ? null : ColorSetting.parse(accent);
        if (accent != null && parsed == null) skipped.add("Accent colour " + accent);
        customAccent = parsed == null ? 0 : parsed | 0xFF000000;
    }
}
