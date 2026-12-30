package unity.gui.components;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.world.item.ItemStack;
import unity.gui.themes.Theme;
import unity.modules.player.ItemPreview;
import unity.utils.Format;

/** What's inside a box, as slots in the colour of the box. */
public final class BoxTooltip implements ClientTooltipComponent {
    private static final int SLOT = 18, EDGE = 3;
    private final ItemPreview.Box box;
    private final int rows;

    public BoxTooltip(ItemPreview.Box box) {
        this.box = box;
        rows = Math.max(1, (box.items().size() + box.columns() - 1) / box.columns());
    }

    @Override
    public int getHeight(Font font) {
        return rows * SLOT + EDGE * 2 + 4;
    }

    @Override
    public int getWidth(Font font) {
        return box.columns() * SLOT + EDGE * 2;
    }

    @Override
    public void renderImage(Font font, int x, int y, int width, int height, GuiGraphics g) {
        int w = getWidth(font), h = rows * SLOT + EDGE * 2;
        y += 1;
        int color = box.color() | 0xFF000000;
        // Rounded at the corners by a pixel, like the slots.
        g.fill(x + 1, y, x + w - 1, y + h, Theme.mix(color, 0xFF000000, 0.45f));
        g.fill(x, y + 1, x + w, y + h - 1, Theme.mix(color, 0xFF000000, 0.45f));
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, Theme.mix(color, 0xFF0B1220, 0.68f));
        for (int i = 0; i < rows * box.columns(); i++) {
            int sx = x + EDGE + i % box.columns() * SLOT, sy = y + EDGE + i / box.columns() * SLOT;
            g.fill(sx + 1, sy + 1, sx + SLOT - 1, sy + SLOT - 1, 0x66060A14);
            if (i >= box.items().size()) continue;
            ItemStack item = box.items().get(i);
            if (item.isEmpty()) continue;
            g.renderItem(item, sx + 1, sy + 1);
            g.renderItemDecorations(font, item, sx + 1, sy + 1, box.sums() ? Format.count(item.getCount()) : null);
        }
    }
}
