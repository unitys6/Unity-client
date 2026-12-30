package unity.gui.components;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.renderer.state.MapRenderState;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import unity.modules.player.ItemPreview;

/** The picture on a map. The server only sends it once a map has been held or hung up near you. */
public final class MapTooltip implements ClientTooltipComponent {
    private static final String MISSING = "Hold it once to see the picture";
    private final MapRenderState state = new MapRenderState();
    private final ItemPreview.Drawing map;
    private final MapItemSavedData data;
    private final int size;

    public MapTooltip(ItemPreview.Drawing map) {
        this.map = map;
        Minecraft mc = Minecraft.getInstance();
        data = mc.level == null ? null : MapItem.getSavedData(map.id(), mc.level);
        size = Math.round(128 * map.scale());
    }

    @Override
    public int getHeight(Font font) {
        return data == null ? 11 : size + 6;
    }

    @Override
    public int getWidth(Font font) {
        return data == null ? font.width(MISSING) : size + 2;
    }

    @Override
    public void renderText(GuiGraphics g, Font font, int x, int y) {
        if (data == null) g.drawString(font, MISSING, x, y + 1, 0xFF8C97AD, true);
    }

    @Override
    public void renderImage(Font font, int x, int y, int width, int height, GuiGraphics g) {
        if (data == null) return;
        Minecraft.getInstance().getMapRenderer().extractRenderState(map.id(), data, state);
        g.fill(x, y + 1, x + size + 2, y + size + 3, 0xFF3A4152);
        g.fill(x + 1, y + 2, x + size + 1, y + size + 2, 0xFFD6BE96);
        g.pose().pushMatrix();
        g.pose().translate(x + 1, y + 2);
        g.pose().scale(size / 128f, size / 128f);
        g.submitMapRenderState(state);
        g.pose().popMatrix();
    }
}
