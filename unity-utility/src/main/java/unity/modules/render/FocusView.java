package unity.modules.render;

import unity.UnityClient;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.BoolSetting;
import unity.setting.NumberSetting;

/** Reduce visual clutter without changing any detector or its saved settings. */
@ModuleInfo(id="focus-view", name="Focus View", category=Category.RENDER, icon="eye", since="2.6",
    description="Keep the crosshair clear, soften nearby red squares and hide the HUD behind Unity's menu.")
public final class FocusView extends Module {
    private final NumberSetting labels = add(new NumberSetting("Find labels", "Maximum names of finds on screen. Players and your own marks stay.", 3, 1, 12, 1, ""));
    private final BoolSetting centre = add(new BoolSetting("Clear centre", "Keep labels away from the middle of the screen.", true));
    private final BoolSetting soften = add(new BoolSetting("Fade nearby squares", "Reduce the red tint as the camera approaches a marked square.", true));
    private final BoolSetting menu = add(new BoolSetting("Quiet menu", "Hide Unity's HUD while its menu is open.", true));

    public static FocusView current() {
        return UnityClient.get().modules.get(FocusView.class);
    }

    public int limit(int usual) { return isEnabled() ? labels.i() : usual; }
    public boolean clearCentre() { return isEnabled() && centre.get(); }
    public boolean quietMenu() { return isEnabled() && menu.get(); }

    public float square(double dx, double dy, double dz) {
        if (!isEnabled() || !soften.get()) return 1;
        double x = Math.max(0, Math.abs(dx)-8), z = Math.max(0, Math.abs(dz)-8);
        double t = Math.min(1, Math.sqrt(x*x+dy*dy+z*z)/14);
        return (float)(0.15 + 0.85*t*t*(3-2*t));
    }
}
