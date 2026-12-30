package unity.modules.render;

import net.minecraft.util.Mth;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.camera.View;
import unity.setting.BoolSetting;
import unity.setting.NumberSetting;
import unity.utils.Format;

@ModuleInfo(id = "zoom", name = "Zoom", category = Category.RENDER, icon = "zoom-in", description = "Brings what you look at closer while you hold its key.", since = "1.2")
public final class Zoom extends Module implements View {
    private static final double MOST = 40;
    private final NumberSetting factor = add(new NumberSetting("Magnification", "How much larger things get.", 4, 1.5, MOST, 0.5, "x"));
    private final NumberSetting ease = add(new NumberSetting("Ease", "Time it takes to zoom in and out.", 0.15, 0, 1, 0.05, " s"));
    private final BoolSetting wheel = add(new BoolSetting("Wheel", "Scrolling zooms further in or out until you let go.", true));
    private final BoolSetting slower = add(new BoolSetting("Slower mouse", "The mouse turns less, so it feels the same at any magnification.", true));
    private final BoolSetting steady = add(new BoolSetting("Steady", "Evens out small movements of the mouse.", false));
    private final BoolSetting hands = add(new BoolSetting("Hide hands", "Nothing in front of the picture.", true));
    private double live = 4;
    /** The magnification in the picture now. */
    private double shown = 1;
    private long last, scrolled;

    public Zoom() {
        bind.holdFirst = bind.hold = true;
    }

    @Override
    protected void onEnable() {
        live = factor.get();
    }

    @Override
    public boolean viewing() {
        return isEnabled() && mc.player != null;
    }

    @Override
    public boolean scroll(double by) {
        if (!wheel.get()) return false;
        live = Mth.clamp(live * Math.pow(1.25, Math.signum(by)), 1.5, MOST);
        scrolled = System.currentTimeMillis();
        return true;
    }

    /** The field of view that shows things larger, eased towards what's wanted. Asked every frame, also while off. */
    public float apply(float fov) {
        long now = System.nanoTime();
        double dt = Math.min(0.1, (now - last) / 1e9), target = viewing() ? live : 1;
        last = now;
        // Eased by ratio, so zooming from 1 to 2 looks as fast as from 10 to 20.
        shown = ease.get() == 0 || Math.abs(shown - target) < 0.002 ? target : Math.exp(Mth.lerp(1 - Math.exp(-dt * 4.2 / ease.get()), Math.log(shown), Math.log(target)));
        return shown == 1 ? fov : (float) Math.toDegrees(2 * Math.atan(Math.tan(Math.toRadians(fov) / 2) / shown));
    }

    /** What to multiply the mouse's movement with. */
    public double sensitivity() {
        return slower.get() ? 1 / shown : 1;
    }

    public boolean steadies() {
        return steady.get() && viewing();
    }

    public boolean hidesHands() {
        return hands.get() && shown > 1.05;
    }

    public double magnification() {
        return shown;
    }

    @Override
    public String status() {
        return Format.number(live, live < 10 && live % 1 != 0 ? 1 : 0) + "x";
    }

    @Override
    public Status viewStatus() {
        return new Status(icon, "Zoom", status(), (float) (Math.log(live / 1.5) / Math.log(MOST / 1.5)), scrolled);
    }
}
