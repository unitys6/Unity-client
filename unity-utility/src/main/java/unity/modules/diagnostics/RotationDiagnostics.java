package unity.modules.diagnostics;

import net.minecraft.util.Mth;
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

@ModuleInfo(id = "rotation-diagnostics", name = "Rotation Diagnostics", category = Category.DIAGNOSTICS, icon = "rotate-ccw", shelved = true, description = "How fast and how far you turn each tick, and when the server turns you.")
public final class RotationDiagnostics extends HudModule {
    private final NumberSetting snap = add(new NumberSetting("Snap at", "Counts single-tick turns larger than this.", 40, 10, 180, 5, "°"));
    private final float[] turns = new float[60];
    private float lastYaw, lastPitch, peak;
    private int at, snaps, server;
    private boolean primed;

    public RotationDiagnostics() {
        super(0.1794f, 0.7078f);
        add(new ActionSetting("Session", "Starts counting afresh.", "Reset", this::clear));
        on(Events.ServerRotation.class, e -> {
            server++;
            primed = false;
        });
        on(Events.Tick.class, e -> {
            float yaw = mc.player.getYRot(), pitch = mc.player.getXRot();
            float turn = primed ? (float) Math.hypot(Mth.wrapDegrees(yaw - lastYaw), pitch - lastPitch) : 0;
            primed = true;
            lastYaw = yaw;
            lastPitch = pitch;
            turns[at++ % turns.length] = turn;
            peak = Math.max(peak, turn);
            if (turn > snap.get()) snaps++;
        });
    }

    private void clear() {
        java.util.Arrays.fill(turns, 0);
        peak = 0;
        snaps = server = 0;
        primed = false;
    }

    public int snaps() {
        return snaps;
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        width = 128 + pad() * 2;
        height = 60 + pad() * 2;
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        float x = pad(), y = pad(), now = turns[Math.floorMod(at - 1, turns.length)], max = 20;
        for (float t : turns) max = Math.max(max, t);
        figure(c, x, y, "Now", Format.number(now, 1) + "°");
        figure(c, x + 43, y, "Peak", Format.number(peak, 1) + "°");
        figure(c, x + 86, y, "Snaps", String.valueOf(snaps));
        float base = y + 48, tall = 24, step = 128f / turns.length;
        c.rect(x, base, 128, 0.5f, 0, Theme.border());
        for (int i = 0; i < turns.length; i++) {
            float t = turns[(at + i) % turns.length], h = t / max * tall;
            if (h > 0.2f) c.rect(x + i * step, base - h, step - 0.6f, h, 0.7f, t > snap.get() ? 0xFFF5B83D : accent.argb());
        }
        c.textMid(Face.REGULAR, 7, "Last 3 s, top " + Math.round(max) + "°/tick", x, y + 56, label());
        c.textRight(Face.REGULAR, 7, server + " by server", x + 128, y + 56, label());
    }

    private void figure(Canvas c, float x, float y, String name, String value) {
        c.textMid(Face.REGULAR, 7, name, x, y + 4, label());
        c.textMid(face(), 9.5f, value, x, y + 15, text());
    }

    @Override
    protected void onDisable() {
        clear();
    }
}
