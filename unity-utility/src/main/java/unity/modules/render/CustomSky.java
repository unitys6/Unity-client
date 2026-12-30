package unity.modules.render;

import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.effects.SkyPainter;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;

@ModuleInfo(id = "custom-sky", name = "Custom Sky", category = Category.RENDER, icon = "cloud-moon", description = "A living sky in place of Minecraft's, in the Overworld and the End. Only you see it.", since = "1.2")
public final class CustomSky extends Module {
    /** The colours each sky has unless you choose your own; {@code haze} is what the horizon and the fog take on. */
    public enum Style {
        MIDNIGHT(0xFF45B6FF, 0xFF1677FF, 0xFF14233F),
        AURORA(0xFFBFE6FF, 0xFF2C6FB8, 0xFFBFE0F5),
        GALAXY(0xFFE45CFF, 0xFF5A24D6, 0xFF4A0F52),
        STORM(0xFFDCE4F2, 0xFF2C3036, 0xFF2A2E35);

        final int color, second, haze;

        Style(int color, int second, int haze) {
            this.color = color;
            this.second = second;
            this.haze = haze;
        }
    }

    private final ModeSetting<Style> style = add(new ModeSetting<>("Sky", "Midnight is dark and quiet, Aurora icy streaks, Galaxy clouds of gas, Storm threads of light.", Style.MIDNIGHT));
    private final BoolSetting own = add(new BoolSetting("Own colours", "Colours you choose instead of the sky's.", false));
    private final ColorSetting color = add(Setting.when(own::get, new ColorSetting("Light", "Of whatever shines.", 0xFF45B6FF)));
    private final ColorSetting second = add(Setting.when(own::get, new ColorSetting("Depth", "Behind the light.", 0xFF1677FF)));
    private final ColorSetting haze = add(Setting.when(own::get, new ColorSetting("Horizon", "Where the world ends.", 0xFF14233F)));
    private final NumberSetting speed = add(new NumberSetting("Speed", "How fast it moves. 0 stands still.", 1, 0, 8, 0.25, "x"));
    private final NumberSetting brightness = add(new NumberSetting("Brightness", "Of the whole sky.", 100, 20, 200, 5, "%"));
    private final NumberSetting stars = add(new NumberSetting("Stars", "How many there are.", 100, 0, 200, 10, "%"));
    private final BoolSetting falling = add(new BoolSetting("Shooting stars", "One falls now and then.", true));
    private final NumberSetting planets = add(new NumberSetting("Planets", "How large they are: a giant with rings, and a small moon across from it. 0 for none.", 0, 0, 200, 10, "%"));
    private final BoolSetting bodies = add(new BoolSetting("Sun and moon", "Minecraft's own, in front of the sky.", true));
    private final BoolSetting clouds = add(new BoolSetting("Clouds", "Minecraft's block clouds.", false));
    private final BoolSetting dark = add(new BoolSetting("Dark below", "Black under the horizon, like the void.", false));
    private final BoolSetting fog = add(new BoolSetting("Matching fog", "The distance fades into the sky's horizon.", true));
    private double seconds;
    private long last;

    /** Draws it. Called in place of Minecraft's sky. */
    public void paint() {
        long now = System.nanoTime();
        seconds = (seconds + Math.min(0.1, (now - last) / 1e9) * speed.get()) % 36_000;
        last = now;
        Style s = style.get();
        SkyPainter.paint(s.ordinal(), own.get() ? color.argb() : s.color, own.get() ? second.argb() : s.second, own.get() ? haze.argb() : s.haze, (float) seconds, brightness.f() / 100, stars.f() / 100, dark.get(), planets.f() / 100, falling.get() && s != Style.STORM);
    }

    public boolean keepsBodies() {
        return bodies.get();
    }

    public boolean hidesClouds() {
        return isEnabled() && !clouds.get();
    }

    /** What the distance fades into, or 0 for what Minecraft has. */
    public int fog() {
        if (!isEnabled() || !fog.get()) return 0;
        int base = own.get() ? haze.argb() : style.get().haze;
        float b = Math.min(1.6f, brightness.f() / 100);
        return 0xFF000000 | Math.min(255, Math.round((base >> 16 & 0xFF) * b)) << 16 | Math.min(255, Math.round((base >> 8 & 0xFF) * b)) << 8 | Math.min(255, Math.round((base & 0xFF) * b));
    }
}
