package unity.modules.exploration;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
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
import unity.setting.NumberSetting;
import unity.utils.Format;
import unity.world.regions.RegionGrid;

@ModuleInfo(id = "region-map", name = "Region Map", category = Category.EXPLORATION, icon = "land-plot", description = "Which numbered region of the server you're in, on servers that split their world up. Comes with Donut SMP's.")
public final class RegionMap extends HudModule {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static final float LEGEND = 62;
    private final NumberSetting cell = add(new NumberSetting("Region size", "Of each square on the map.", 14, 8, 26, 1, ""));
    private final BoolSetting numbers = add(new BoolSetting("Numbers", "In the squares.", true));
    private final BoolSetting text = add(new BoolSetting("Where you are", "Your position and region in words, underneath.", true));
    private final BoolSetting legend = add(new BoolSetting("Legend", "What the colours stand for, with the time there.", false));
    private final BoolSetting always = add(new BoolSetting("On every server", "Also shows the first map where none belongs to the server.", false));
    private List<RegionGrid> grids = List.of();
    private RegionGrid grid;

    public RegionMap() {
        super(1, 0);
        add(new ActionSetting("Map files", "Reads the maps again after you've changed one in the regions folder.", "Reload", this::load));
        on(Events.WorldChange.class, e -> choose());
    }

    private void load() {
        List<String> problems = new ArrayList<>();
        grids = RegionGrid.loadAll(problems);
        choose();
        for (String problem : problems) UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "Region map left out", problem);
    }

    private void choose() {
        String here = UnityClient.get().session.label();
        grid = null;
        for (RegionGrid g : grids) {
            if (g.covers(here)) {
                grid = g;
                return;
            }
        }
    }

    private RegionGrid shown(boolean preview) {
        return grid != null || !(always.get() || preview) || grids.isEmpty() ? grid : grids.getFirst();
    }

    /** The region around the player, or null. */
    public RegionGrid.Cell here() {
        RegionGrid g = shown(false);
        return g == null ? null : g.cell((int) Math.floor(g.column(mc.player.getX())), (int) Math.floor(g.row(mc.player.getZ())));
    }

    @Override
    protected boolean hasContent() {
        RegionGrid g = shown(false);
        return g != null && g.dimension.equals(UnityClient.get().session.dimension());
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        RegionGrid g = shown(preview);
        if (g == null) {
            width = height = 40;
            return;
        }
        float pitch = cell.f() + 1.2f;
        width = Math.max(g.columns() * pitch - 1.2f + (legend.get() ? LEGEND : 0) + pad() * 2, text.get() ? 118 : 0);
        height = HEADING + g.rows() * pitch - 1.2f + pad() + (text.get() ? 23 : 0);
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        RegionGrid g = shown(preview);
        if (g == null) return;
        double column = g.column(mc.player.getX()), row = g.row(mc.player.getZ());
        RegionGrid.Cell mine = g.cell((int) Math.floor(column), (int) Math.floor(row));
        heading(c, "land-plot", "Regions", mine == null ? "" : "#" + mine.number());
        float size = cell.f(), pitch = size + 1.2f, x0 = pad(), y0 = HEADING;
        for (int r = 0; r < g.rows(); r++) {
            for (int k = 0; k < g.columns(); k++) {
                RegionGrid.Cell at = g.cell(k, r);
                float x = x0 + k * pitch, y = y0 + r * pitch;
                boolean here = at == mine;
                int color = here ? Theme.mix(at.group().color(), 0xFFFFFFFF, 0.28f) : at.group().color();
                if (here) c.glow(x + size / 2, y + size / 2, size * 1.25f, Theme.alpha(color, 0xB0));
                c.gradientV(x, y, size, size, size * 0.2f, Theme.mix(color, 0xFFFFFFFF, 0.10f), Theme.mix(color, 0xFF000000, 0.12f));
                if (numbers.get()) c.textCentered(Face.SEMIBOLD, Math.min(7.5f, size * 0.5f), String.valueOf(at.number()), x + size / 2, y + size / 2, Theme.alpha(0xFFFFFF, here ? 0xFF : 0xE0));
                if (here) c.stroke(x - 0.8f, y - 0.8f, size + 1.6f, size + 1.6f, size * 0.2f + 0.8f, 1.1f, 0xFFFFFFFF);
            }
        }
        // You, turned the way you look.
        if (mine != null) {
            float px = x0 + (float) column * pitch, py = y0 + (float) row * pitch;
            double look = Math.toRadians(mc.player.getViewYRot(1)) + Math.PI;
            Radar.arrow(c, px, py, look, 4.2f, Theme.background());
            Radar.arrow(c, px, py, look, 3.2f, 0xFFFFFFFF);
        }
        if (legend.get()) {
            float x = x0 + g.columns() * pitch + 5, y = y0 + 4;
            for (RegionGrid.Group group : g.groups) {
                c.circle(x + 2, y, 2, Theme.mix(group.color(), 0xFFFFFFFF, 0.15f));
                c.textMid(Face.SEMIBOLD, 7.2f, group.name(), x + 8, y, mine != null && mine.group() == group ? text() : label());
                if (group.zone() != null) c.textMid(Face.REGULAR, 6.2f, CLOCK.format(ZonedDateTime.now(group.zone())), x + 8, y + 7.5f, label());
                y += 18;
            }
        }
        if (!text.get()) return;
        float y = y0 + g.rows() * pitch + 6;
        line(c, "Position", "X " + (int) Math.floor(mc.player.getX()) + "  Z " + (int) Math.floor(mc.player.getZ()), y);
        line(c, "Region", mine == null ? "off the map" : mine.number() + " (" + mine.group().name() + ")", y + 10);
    }

    private void line(Canvas c, String label, String value, float y) {
        c.textMid(Face.REGULAR, 7.5f, label, pad() + 1, y, label());
        c.textRight(Face.SEMIBOLD, 7.5f, value, width - pad() - 1, y, text());
    }

    @Override
    protected void onEnable() {
        load();
    }

    @Override
    public String status() {
        RegionGrid.Cell cell = mc.player == null ? null : here();
        return cell == null ? null : "#" + cell.number();
    }
}
