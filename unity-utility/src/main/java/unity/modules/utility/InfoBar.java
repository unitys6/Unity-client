package unity.modules.utility;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.Direction;
import unity.UnityClient;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.setting.BoolSetting;
import unity.setting.ModeSetting;
import unity.setting.MultiSetting;
import unity.utils.Format;

@ModuleInfo(id = "info-bar", name = "Info Bar", category = Category.UTILITY, icon = "panel-top", description = "Frame rate, ping, server speed, your own speed and more, side by side in one slim bar.", enabled = true)
public final class InfoBar extends HudModule {
    public enum Style { BAR, PILLS }

    private static final List<String> PARTS = List.of("Name", "FPS", "Ping", "Server TPS", "Speed", "Coordinates", "Facing", "Clock", "Server");
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static final float SIZE = 8.2f, UNIT = 7.2f, HEIGHT = 17, ICON = 12.5f;

    private record Part(String icon, String value, String unit, int color, float width) {}

    private final ModeSetting<Style> style = add(new ModeSetting<>("Style", "One bar, or a pill for each value.", Style.BAR));
    private final MultiSetting parts = add(new MultiSetting("Shows", "The values in the bar.", PARTS, Set.of("FPS", "Ping", "Server TPS", "Speed")));
    private final BoolSetting icons = add(new BoolSetting("Icons", "In front of each value.", true));
    private final List<Part> shown = new ArrayList<>();

    public InfoBar() {
        super(0, 0);
    }

    @Override
    protected boolean ownPanel() {
        return style.get() == Style.PILLS;
    }

    private void part(Canvas c, String icon, String value, String unit, int color) {
        // Digits take the same room whatever they are, so the bar doesn't tremble.
        float w = (icons.get() ? ICON : 0) + c.width(face(), SIZE, value.replaceAll("[0-9]", "0")) + (unit.isEmpty() ? 0 : c.width(Face.REGULAR, UNIT, unit) + 2.5f);
        shown.add(new Part(icon, value, unit, color, w));
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        shown.clear();
        for (String name : PARTS) {
            if (!parts.has(name)) continue;
            switch (name) {
                case "Name" -> part(c, "user", mc.player.getGameProfile().name(), "", 0);
                case "FPS" -> part(c, "gauge", String.valueOf(mc.getFps()), "fps", 0);
                case "Ping" -> {
                    int ping = Ping.ping();
                    part(c, "signal", mc.hasSingleplayerServer() && ping <= 0 ? "local" : ping < 0 ? "-" : String.valueOf(ping), mc.hasSingleplayerServer() && ping <= 0 ? "" : "ms", Ping.color(ping));
                }
                case "Server TPS" -> part(c, "timer", UnityClient.get().clock.text(), "tps", UnityClient.get().clock.color());
                case "Speed" -> part(c, "zap", Format.number(UnityClient.get().speed.now(), 1), "b/s", 0);
                case "Coordinates" -> part(c, "map-pin", mc.player.getBlockX() + " " + mc.player.getBlockY() + " " + mc.player.getBlockZ(), "", 0);
                case "Facing" -> part(c, "compass", facing(), "", 0);
                case "Clock" -> part(c, "clock", CLOCK.format(LocalTime.now()), "", 0);
                default -> part(c, "server", UnityClient.get().session.label(), "", 0);
            }
        }
        if (shown.isEmpty()) part(c, "info", "Nothing chosen", "", 0);
        float between = style.get() == Style.PILLS ? pad() * 2 + 3 : pad() * 2 + 1;
        width = pad() * 2 + 2 + between * (shown.size() - 1);
        for (Part p : shown) width += p.width;
        height = HEIGHT;
    }

    private static String facing() {
        Direction d = mc.player.getDirection();
        return Character.toUpperCase(d.getName().charAt(0)) + d.getName().substring(1).toLowerCase(Locale.ROOT);
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        float x = pad() + 1, mid = HEIGHT / 2;
        for (int i = 0; i < shown.size(); i++) {
            Part p = shown.get(i);
            if (style.get() == Style.PILLS) {
                if (background.get()) panel(c, x - pad() - 1, 0, p.width + pad() * 2 + 2, HEIGHT);
            } else if (i > 0) {
                c.gradientV(x - pad() - 0.5f, 3, 0.6f, HEIGHT / 2 - 3, 0, Theme.veil(0), Theme.veil(0.28f));
                c.gradientV(x - pad() - 0.5f, HEIGHT / 2, 0.6f, HEIGHT / 2 - 3, 0, Theme.veil(0.28f), Theme.veil(0));
            }
            float at = x;
            if (icons.get()) {
                c.icon(p.icon, at + 4.5f, mid, 9, accent.argb());
                at += ICON;
            }
            float unit = p.unit.isEmpty() ? 0 : c.width(Face.REGULAR, UNIT, p.unit) + 2.5f;
            // Right-aligned in its room, next to the unit.
            c.textRight(face(), SIZE, p.value, x + p.width - unit, mid, p.color == 0 ? text() : p.color);
            if (unit > 0) c.textRight(Face.REGULAR, UNIT, p.unit, x + p.width, mid + 0.3f, label());
            x += p.width + (style.get() == Style.PILLS ? pad() * 2 + 3 : pad() * 2 + 1);
        }
    }
}
