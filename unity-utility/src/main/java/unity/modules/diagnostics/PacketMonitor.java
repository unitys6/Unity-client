package unity.modules.diagnostics;

import unity.networking.PacketStats;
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

@ModuleInfo(id = "packet-monitor", name = "Packet Monitor", category = Category.DIAGNOSTICS, icon = "activity", shelved = true, description = "Traffic per second, how evenly your movement packets go out, and server corrections.")
public final class PacketMonitor extends TextHud {
    private final BoolSetting types = add(new BoolSetting("Busiest types", "Lists the three most common packets each way.", false));
    private final PacketStats stats = new PacketStats();
    private int in, out, lastIn, lastOut, clock, corrections;

    public PacketMonitor() {
        super(0.8115f, 0.9052f, true);
        add(new ActionSetting("Session", "Starts counting afresh.", "Reset", this::clear));
        on(Events.PacketIn.class, e -> stats.received(e.packet()));
        on(Events.PacketOut.class, e -> stats.sent(e.packet(), e.nanos()));
        on(Events.Correction.class, e -> corrections++);
        on(Events.Tick.class, e -> {
            if (++clock % 20 != 0) return;
            PacketStats.Summary s = stats.summary();
            in = s.in() - lastIn;
            out = s.out() - lastOut;
            lastIn = s.in();
            lastOut = s.out();
        });
    }

    private void clear() {
        stats.reset();
        in = out = lastIn = lastOut = corrections = 0;
    }

    public PacketStats stats() {
        return stats;
    }

    @Override
    protected void rows(List<Row> rows, boolean preview) {
        PacketStats.Summary s = stats.summary();
        rows.add(new Row("Received", in + "/s"));
        rows.add(new Row("Sent", out + "/s"));
        rows.add(new Row("Movement spacing", s.movement() == 0 ? "-" : Format.number(s.meanGap(), 1) + " ms"));
        rows.add(new Row("Jitter", s.movement() == 0 ? "-" : Format.number(s.jitter(), 1) + " ms"));
        rows.add(new Row("Bursts", String.valueOf(s.bursts())));
        rows.add(new Row("Corrections", String.valueOf(corrections), corrections > 0 ? 0xFFF5B83D : 0));
        if (!types.get()) return;
        stats.top(true, 3).forEach(t -> rows.add(new Row("in  " + t.getKey(), Format.count(t.getValue()))));
        stats.top(false, 3).forEach(t -> rows.add(new Row("out  " + t.getKey(), Format.count(t.getValue()))));
    }

    @Override
    protected void onDisable() {
        clear();
    }
}
