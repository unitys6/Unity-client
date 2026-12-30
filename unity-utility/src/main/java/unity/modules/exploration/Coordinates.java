package unity.modules.exploration;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import unity.UnityClient;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.setting.BoolSetting;
import unity.setting.ModeSetting;
import unity.utils.Format;
import unity.world.waypoints.Portals;

@ModuleInfo(id = "coordinates", name = "Coordinates", category = Category.EXPLORATION, icon = "locate-fixed", description = "Where you are, and the matching place in the other dimension underneath.", enabled = true)
public final class Coordinates extends HudModule {
    public enum Style { BLOCKS, LABELS }

    private static final float SIZE = 8.5f, LINE = 11.5f;

    /** One line: a block that stands for the dimension or a word, then the numbers. */
    private record Line(ItemStack block, String icon, String label, String value, boolean main) {}

    private final ModeSetting<Style> style = add(new ModeSetting<>("Style", "A block for each dimension, or its name.", Style.BLOCKS));
    private final BoolSetting decimals = add(new BoolSetting("Decimals", "One digit after the point.", false));
    private final BoolSetting linked = add(new BoolSetting("Nether and Overworld", "Also shows the matching place in the other dimension.", true));
    private final BoolSetting chunk = add(new BoolSetting("Chunk", "The chunk and your place in it.", false));
    private final BoolSetting hide = add(new BoolSetting("Hide numbers", "For streaming: shows dots instead.", false));
    private final List<Line> lines = new ArrayList<>();

    public Coordinates() {
        super(0, 0.0398f);
    }

    private static ItemStack block(String dimension) {
        return new ItemStack(dimension.equals(Portals.NETHER) ? Items.NETHERRACK : dimension.equals(Portals.OVERWORLD) ? Items.GRASS_BLOCK : Items.END_STONE);
    }

    private static String name(String dimension) {
        return dimension.equals(Portals.NETHER) ? "Nether" : dimension.equals(Portals.OVERWORLD) ? "Overworld" : "XYZ";
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        lines.clear();
        double x = mc.player.getX(), y = mc.player.getY(), z = mc.player.getZ();
        String here = UnityClient.get().session.dimension(), other = here.equals(Portals.OVERWORLD) ? Portals.NETHER : Portals.OVERWORLD;
        int height0 = (int) Math.floor(y);
        String own = decimals.get() ? Format.number(x, 1) + "  " + Format.number(y, 1) + "  " + Format.number(z, 1) : (int) Math.floor(x) + "  " + height0 + "  " + (int) Math.floor(z);
        lines.add(new Line(block(here), null, "XYZ", hide.get() ? "•••  •••  •••" : own, true));
        if (linked.get() && Portals.linked(here, other)) {
            lines.add(new Line(block(other), null, name(other), hide.get() ? "•••  •••  •••" : Portals.convert(mc.player.getBlockX(), here, other) + "  " + height0 + "  " + Portals.convert(mc.player.getBlockZ(), here, other), false));
        }
        if (chunk.get()) {
            String at = mc.player.chunkPosition().x + "  " + mc.player.chunkPosition().z + "   in it " + (mc.player.getBlockX() & 15) + "  " + (mc.player.getBlockZ() & 15);
            lines.add(new Line(null, "grid-3x3", "Chunk", hide.get() ? "•••" : at, false));
        }
        width = 0;
        for (Line line : lines) width = Math.max(width, lead(c, line) + c.width(face(), SIZE, line.value));
        width += pad() * 2;
        height = lines.size() * LINE + (lines.size() - 1) * (pad() - 5) + pad() * 2 - 4;
    }

    private float lead(Canvas c, Line line) {
        return style.get() == Style.BLOCKS ? 13.5f : c.width(Face.REGULAR, SIZE, line.label) + pad();
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        float y = pad() - 2 + LINE / 2;
        for (Line line : lines) {
            if (style.get() == Style.LABELS) c.textMid(Face.REGULAR, SIZE, line.label, pad(), y, label());
            else if (line.block != null) c.item(line.block, pad(), y - 5, 10, false);
            else c.icon(line.icon, pad() + 5, y, 9, accent.argb());
            c.textMid(face(), SIZE, line.value, pad() + lead(c, line), y, line.main ? text() : Theme.mix(text(), Theme.text2(), 0.7f));
            y += LINE + pad() - 5;
        }
    }
}
