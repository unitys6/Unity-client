package unity.modules.utility;

import java.util.List;
import unity.UnityClient;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.hud.TextHud;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.setting.*;
import unity.utils.*;

@ModuleInfo(id = "fps", name = "FPS", category = Category.UTILITY, icon = "monitor", description = "Frames per second, and the slowest one percent if you like.")
public final class Fps extends TextHud {
    private final BoolSetting low = add(new BoolSetting("1% low", "How smooth the worst moments are, over the last few seconds.", false));
    private final float[] frames = new float[400], sorted = new float[400];
    private long last;
    private int at, count;
    private String lowText = "-";

    public Fps() {
        super(0.1601f, 0.0389f);
        on(Events.HudRender.class, e -> {
            if (!low.get()) return;
            long now = System.nanoTime();
            if (last != 0) {
                frames[at] = (now - last) / 1e6f;
                at = (at + 1) % frames.length;
                count = Math.min(count + 1, frames.length);
            }
            last = now;
            if (at % 40 != 0 || count < 100) return;
            System.arraycopy(frames, 0, sorted, 0, count);
            java.util.Arrays.sort(sorted, 0, count);
            lowText = String.valueOf(Math.round(1000 / sorted[(int) (count * 0.99f)]));
        });
    }

    @Override
    protected void rows(List<Row> out, boolean preview) {
        out.add(new Row("FPS", String.valueOf(mc.getFps())));
        if (low.get()) out.add(new Row("1% low", lowText));
    }
}
