package unity.modules.exploration;

import net.minecraft.util.Mth;
import unity.world.waypoints.Portals;
import unity.world.waypoints.Waypoint;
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

@ModuleInfo(id = "direction", name = "Direction", category = Category.EXPLORATION, icon = "compass", description = "Your heading and where your waypoints are, as a strip or a round dial.", enabled = true)
public final class Compass extends HudModule {
    private static final String[] NAMES = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
    private static final String[] AXES = {"+Z", "-X +Z", "-X", "-X -Z", "-Z", "+X -Z", "+X", "+X +Z"};
    public enum Style { STRIP, DIAL }

    private final ModeSetting<Style> style = add(new ModeSetting<>("Style", "A strip for the top of the screen, or a round dial that turns with you.", Style.STRIP));
    private final NumberSetting length = add(Setting.when(() -> style.get() == Style.STRIP, new NumberSetting("Length", "Of the strip.", 180, 80, 400, 10, "")));
    private final NumberSetting size = add(Setting.when(() -> style.get() == Style.DIAL, new NumberSetting("Dial size", "Across.", 76, 50, 160, 2, "")));
    private final BoolSetting axis = add(new BoolSetting("Axis", "Also names the coordinate that changes.", true));
    private final BoolSetting waypoints = add(new BoolSetting("Waypoints", "Marks them on the compass.", true));

    public Compass() {
        super(0.5f, 0.0396f);
    }

    @Override
    protected boolean ownPanel() {
        return style.get() == Style.DIAL;
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        boolean dial = style.get() == Style.DIAL;
        width = dial ? size.f() : length.f();
        height = dial ? size.f() : 22 + pad();
    }

    private float yaw() {
        return Mth.wrapDegrees(mc.player.getViewYRot(mc.getDeltaTracker().getGameTimeDeltaPartialTick(true)));
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        if (style.get() == Style.DIAL) dial(c, yaw());
        else strip(c, yaw());
    }

    /** Degrees from straight ahead to a waypoint, clockwise. */
    private static float bearing(Waypoint w, String here, float yaw) {
        double dx = Portals.convert(w.x, w.dimension, here) + 0.5 - mc.player.getX(), dz = Portals.convert(w.z, w.dimension, here) + 0.5 - mc.player.getZ();
        return Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(dz, dx)) - 90 - yaw);
    }

    private static String heading(float yaw) {
        return Math.round((yaw + 360) % 360) % 360 + "\u00b0";
    }

    private static String axis(float yaw) {
        return AXES[Math.floorMod(Math.round(yaw / 45), 8)];
    }

    /** The letters go round; you always look up. */
    private void dial(Canvas c, float yaw) {
        float r = size.f() / 2, inner = r * 0.46f;
        if (background.get()) {
            float solid = backgroundOpacity.f() / 100;
            c.glass(0, 0, r * 2, r * 2, r, Theme.fade(Theme.panel(), 0.9f * solid), Theme.fade(Theme.background(), solid));
        }
        c.ring(r, r, r, 1, Theme.veil(0.55f));
        c.circle(r, r, inner, Theme.fade(Theme.background(), 0.35f));
        c.ring(r, r, inner, 0.7f, Theme.veil(0.22f));
        for (int deg = 0; deg < 360; deg += 15) {
            double at = Math.toRadians(deg - yaw);
            float sin = (float) Math.sin(at), cos = (float) -Math.cos(at), out = r * 0.93f;
            if (deg % 90 == 0) c.textCentered(Face.SEMIBOLD, r * 0.23f, NAMES[deg / 45], r + sin * r * 0.74f, r + cos * r * 0.74f, deg == 180 ? accent.argb() : text());
            else c.line(r + sin * out, r + cos * out, r + sin * (out - (deg % 45 == 0 ? 4 : 2)), r + cos * (out - (deg % 45 == 0 ? 4 : 2)), 0.7f, Theme.veil(deg % 45 == 0 ? 0.5f : 0.25f));
        }
        if (waypoints.get()) {
            String here = UnityClient.get().session.dimension();
            for (Waypoint w : UnityClient.get().waypoints.all()) {
                if (!w.visible || !Portals.linked(w.dimension, here)) continue;
                double at = Math.toRadians(bearing(w, here, yaw));
                c.circle(r + (float) Math.sin(at) * r, r - (float) Math.cos(at) * r, 2, w.color);
            }
        }
        boolean words = axis.get() && r >= 32;
        Radar.arrow(c, r, r - (words ? r * 0.12f : 0), 0, r * 0.15f, text());
        if (words) c.textCentered(Face.SEMIBOLD, r * 0.155f, heading(yaw), r, r + r * 0.22f, label());
    }

    private void strip(Canvas c, float yaw) {
        float span = 200, per = width / span, mid = width / 2;
        for (int deg = 0; deg < 360; deg += 15) {
            float off = Mth.wrapDegrees(deg - yaw);
            if (Math.abs(off) > span / 2 - 4) continue;
            float x = mid + off * per, edge = 1 - Math.abs(off) / (span / 2);
            c.pushAlpha(Math.min(1, edge * 2.5f));
            if (deg % 45 == 0) c.textCentered(deg % 90 == 0 ? face() : Face.REGULAR, deg % 90 == 0 ? 9 : 7.5f, NAMES[deg / 45], x, 8, deg % 90 == 0 ? text() : label());
            else c.rect(x - 0.4f, 6, 0.8f, 4, 0.4f, Theme.disabled());
            c.popAlpha();
        }
        if (waypoints.get()) {
            String here = UnityClient.get().session.dimension();
            for (Waypoint w : UnityClient.get().waypoints.all()) {
                if (!w.visible || !Portals.linked(w.dimension, here)) continue;
                float off = bearing(w, here, yaw);
                if (Math.abs(off) < span / 2 - 4) c.circle(mid + off * per, 14.5f, 1.8f, w.color);
            }
        }
        c.poly(accent.argb(), mid - 3, 0, mid + 3, 0, mid, 3, mid, 3);
        String heading = heading(yaw);
        if (axis.get()) heading += "   " + axis(yaw);
        c.textCentered(Face.REGULAR, 7, heading, mid, height - 6, label());
    }
}
