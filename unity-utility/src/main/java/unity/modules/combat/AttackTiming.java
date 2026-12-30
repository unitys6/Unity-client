package unity.modules.combat;

import net.minecraft.world.phys.AABB;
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

@ModuleInfo(id = "attack-timing", name = "Attack Timing", category = Category.COMBAT, icon = "timer", description = "Measures how charged your hits are, the time between them and the distance they land at.")
public final class AttackTiming extends TextHud {
    private final BoolSetting reach = add(new BoolSetting("Reach", "Distance from your eye to where the hit lands.", true));
    private final BoolSetting average = add(new BoolSetting("Averages", "Also shows the average of your last twenty hits.", true));
    private final float[] charges = new float[20];
    private long last;
    private int hits, full;
    private double gap, distance;
    private float charge;

    public AttackTiming() {
        super(0.1746f, 0.167f, true);
        add(new ActionSetting("Session", "Starts counting afresh.", "Reset", this::clear));
        on(Events.Attack.class, e -> {
            long now = System.nanoTime();
            charge = mc.player.getAttackStrengthScale(0.5f);
            gap = last == 0 || now - last > 5_000_000_000L ? 0 : (now - last) / 1e6;
            last = now;
            Vec3 eye = mc.player.getEyePosition();
            AABB box = e.target().getBoundingBox();
            distance = Math.sqrt(box.distanceToSqr(eye));
            charges[hits++ % charges.length] = charge;
            if (charge > 0.9f) full++;
        });
    }

    private void clear() {
        hits = full = 0;
        last = 0;
        gap = distance = charge = 0;
    }

    public int hits() {
        return hits;
    }

    @Override
    protected void rows(List<Row> out, boolean preview) {
        out.add(new Row("Charge", Math.round(charge * 100) + "%", hits == 0 ? 0 : charge > 0.9f ? 0xFF3DD68C : charge > 0.5f ? 0xFFF5B83D : 0xFFF2555A));
        out.add(new Row("Since last hit", gap == 0 ? "-" : Math.round(gap) + " ms"));
        out.add(new Row("Full charge takes", Math.round(mc.player.getCurrentItemAttackStrengthDelay() * 50) + " ms"));
        if (reach.get()) out.add(new Row("Reach", hits == 0 ? "-" : Format.number(distance, 2) + " m"));
        if (!average.get()) return;
        float sum = 0;
        int n = Math.min(hits, charges.length);
        for (int i = 0; i < n; i++) sum += charges[i];
        out.add(new Row("Average charge", n == 0 ? "-" : Math.round(sum / n * 100) + "%"));
        out.add(new Row("Fully charged", hits == 0 ? "-" : full + " of " + hits));
    }

    @Override
    protected void onDisable() {
        clear();
    }
}
