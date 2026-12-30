package unity.modules.diagnostics;

import net.minecraft.world.phys.Vec3;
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

/** Measures knockback; changes nothing about it. */
@ModuleInfo(id = "velocity-test", name = "Velocity Test", category = Category.DIAGNOSTICS, icon = "wind", shelved = true, description = "Compares the knockback the server sends with how you actually move. Only measures: your knockback isn't changed.")
public final class VelocityTest extends TextHud {
    private Vec3 sent, from;
    private int wait = -1, hits;
    private double response, travelled;
    private int travelTicks;

    public VelocityTest() {
        super(0.169f, 0.5419f, true);
        add(new ActionSetting("Session", "Starts counting afresh.", "Reset", this::clear));
        on(Events.Knockback.class, e -> {
            sent = e.sent();
            hits++;
            wait = 0;
            from = mc.player.position();
            travelled = 0;
            travelTicks = 0;
        });
        on(Events.Tick.class, e -> {
            if (wait < 0) return;
            Vec3 moved = mc.player.position().subtract(from);
            // The first tick after the packet moves by the sent velocity, plus your own input.
            if (wait++ == 0 && sent.horizontalDistance() > 0.01) response = moved.horizontalDistance() / sent.horizontalDistance();
            travelled = Math.max(travelled, moved.horizontalDistance());
            travelTicks = wait;
            if (wait > 20) wait = -1;
        });
    }

    private void clear() {
        sent = null;
        wait = -1;
        hits = 0;
        response = travelled = 0;
    }

    public int hits() {
        return hits;
    }

    @Override
    protected void rows(List<Row> out, boolean preview) {
        out.add(new Row("Knockbacks", String.valueOf(hits)));
        out.add(new Row("Sent, sideways", sent == null ? "-" : Format.number(sent.horizontalDistance() * 20, 1) + " m/s"));
        out.add(new Row("Sent, up", sent == null ? "-" : Format.number(sent.y * 20, 1) + " m/s"));
        out.add(new Row("First tick moved", sent == null ? "-" : Math.round(response * 100) + "% of sent"));
        out.add(new Row("Carried", sent == null ? "-" : Format.number(travelled, 2) + " m in " + travelTicks + " ticks"));
    }

    @Override
    protected void onDisable() {
        clear();
    }
}
