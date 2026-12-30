package unity.modules.movement;

import unity.UnityClient;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.setting.ActionSetting;
import unity.setting.BoolSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;
import unity.utils.Format;

@ModuleInfo(id = "speed-meter", name = "Speed Meter", category = Category.MOVEMENT, icon = "gauge", description = "How fast you're really going, however you travel, with a trace of the last seconds.")
public final class SpeedMeter extends HudModule {
    public enum Unit {
        BLOCKS_PER_SECOND("b/s", 1), KILOMETRES_PER_HOUR("km/h", 3.6);

        final String text;
        final double factor;

        Unit(String text, double factor) {
            this.text = text;
            this.factor = factor;
        }
    }

    private static final int SAMPLES = 80;
    private final ModeSetting<Unit> unit = add(new ModeSetting<>("Unit", "One block is one metre.", Unit.BLOCKS_PER_SECOND));
    private final BoolSetting trace = add(new BoolSetting("Trace", "The last four seconds as a curve.", true));
    private final NumberSetting limit = add(new NumberSetting("Too fast at", "Turns red and says so above this many blocks a second: chunks may pass by before they've arrived. 0 turns it off.", 0, 0, 120, 1, " b/s"));
    private final float[] samples = new float[SAMPLES];
    private int at;
    private boolean fast;

    public SpeedMeter() {
        super(0.334f, 0.1033f);
        add(new ActionSetting("Top speed", "Starts measuring it afresh.", "Reset", () -> UnityClient.get().speed.clearTop()));
        on(Events.Tick.class, e -> {
            samples[at++ % SAMPLES] = (float) UnityClient.get().speed.now();
            boolean now = limit.get() > 0 && UnityClient.get().speed.now() > limit.get();
            if (now && !fast) UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "Slow down", "Above " + limit.i() + " b/s chunks may not have arrived when you pass");
            fast = now;
        });
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        width = 86 + pad() * 2;
        height = (trace.get() ? 38 : 16) + pad() * 2;
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        double now = UnityClient.get().speed.now(), top = UnityClient.get().speed.top();
        float x = pad(), y = pad(), k = (float) unit.get().factor;
        int color = fast ? 0xFFF2555A : accent.argb();
        float w = c.textMid(face(), 14, Format.number(now * k, 1), x, y + 7, fast ? color : text());
        c.textMid(Face.REGULAR, 7.5f, unit.get().text, x + w + 3, y + 9.5f, label());
        c.textRight(Face.REGULAR, 6.5f, "top", width - pad(), y + 3, label());
        c.textRight(face(), 7.5f, Format.number(top * k, 1), width - pad(), y + 11, label());
        if (!trace.get()) return;
        float most = 8, tall = 18, base = y + 38, step = 86f / (SAMPLES - 1);
        for (float s : samples) most = Math.max(most, s);
        c.rect(x, base, 86, 0.5f, 0, Theme.veil(0.12f));
        for (int i = 1; i < SAMPLES; i++) {
            float a = samples[(at + i - 1) % SAMPLES] / most * tall, b = samples[(at + i) % SAMPLES] / most * tall;
            float x0 = x + (i - 1) * step, x1 = x + i * step;
            c.gradientV(x0, base - (a + b) / 2, step + 0.05f, (a + b) / 2, 0, Theme.fade(color, 0.34f), Theme.fade(color, 0.03f));
            c.line(x0, base - a, x1, base - b, 1, color);
        }
    }

    @Override
    public String status() {
        return Format.number(UnityClient.get().speed.now(), 1);
    }

    @Override
    protected void onEnable() {
        java.util.Arrays.fill(samples, 0);
        fast = false;
    }
}
