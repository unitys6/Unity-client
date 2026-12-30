package unity.modules.player;

import net.minecraft.world.item.ItemStack;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.rendering.Canvas;
import unity.setting.BoolSetting;

@ModuleInfo(id = "inventory-view", name = "Inventory View", category = Category.PLAYER, icon = "blocks", description = "Your inventory's three rows, always in sight without opening it.")
public final class InventoryView extends HudModule {
    private static final float PITCH = 16.5f, TILE = 15.5f, ITEM = 13;
    private final BoolSetting title = add(new BoolSetting("Title", "A line above with the name and the free slots.", true));
    private final BoolSetting hotbar = add(new BoolSetting("Hotbar", "Adds the hotbar as a fourth row.", false));
    private final BoolSetting tiles = add(new BoolSetting("Slots", "Marks each slot, filled or not.", true));
    private final BoolSetting hide = add(new BoolSetting("Hide when empty", "Only appears once there's something in it.", false));

    public InventoryView() {
        super(1, 1);
    }

    @Override
    protected boolean hasContent() {
        if (!hide.get()) return true;
        for (int i = 9; i < 36; i++) if (!mc.player.getInventory().getItem(i).isEmpty()) return true;
        return false;
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        width = 9 * PITCH - 1 + pad() * 2;
        height = (title.get() ? HEADING + 1 : pad()) + (hotbar.get() ? 4 : 3) * PITCH - 1 + pad() + (hotbar.get() ? 2 : 0);
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        float top = title.get() ? HEADING + 1 : pad();
        if (title.get()) heading(c, "blocks", "Inventory", InventoryManager.free() + " free");
        for (int row = 0; row < (hotbar.get() ? 4 : 3); row++) {
            for (int column = 0; column < 9; column++) {
                float x = pad() + column * PITCH, y = top + row * PITCH + (row == 3 ? 2 : 0);
                boolean held = row == 3 && column == mc.player.getInventory().getSelectedSlot();
                if (tiles.get() || held) c.rect(x, y, TILE, TILE, 3, held ? Theme.fade(accent.argb(), 0.45f) : Theme.veil(0.05f));
                ItemStack stack = mc.player.getInventory().getItem(row == 3 ? column : 9 + row * 9 + column);
                if (!stack.isEmpty()) c.item(stack, x + (TILE - ITEM) / 2, y + (TILE - ITEM) / 2, ITEM, true);
            }
        }
    }
}
