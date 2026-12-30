package unity.modules.render;

import unity.gui.animations.Anim;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.NumberSetting;

@ModuleInfo(id = "fullbright", name = "Fullbright", category = Category.RENDER, icon = "sun", description = "Lights up dark places. Your Brightness setting isn't changed.")
public final class Fullbright extends Module {
    private final NumberSetting strength = add(new NumberSetting("Strength", "100% is as bright as day everywhere.", 100, 10, 100, 5, "%"));
    private final NumberSetting fade = add(new NumberSetting("Fade time", "How gradually it comes and goes.", 0.4, 0, 2, 0.1, " s"));
    private float level;
    private long last;

    /** The brightness the lightmap should use, or -1 for the real setting. */
    public double gamma() {
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - last) / 1e9f);
        last = now;
        float target = isEnabled() ? 1 : 0;
        if (level != target) level = fade.get() == 0 ? target : level + Math.signum(target - level) * Math.min(Math.abs(target - level), dt / fade.f());
        if (level <= 0) return -1;
        double real = mc.options.gamma().get();
        // Rounded, so the lightmap is only redrawn while something visibly changes.
        return Math.round((real + (strength.get() / 100 * 15 - real) * Math.pow(Anim.smooth(level), 2)) * 50) / 50.0;
    }
}
