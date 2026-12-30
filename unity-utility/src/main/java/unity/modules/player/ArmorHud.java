package unity.modules.player;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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

@ModuleInfo(id = "armor-hud", name = "Armor HUD", category = Category.PLAYER, icon = "shield", description = "What you're wearing, with how much of each piece is left.")
public final class ArmorHud extends HudModule {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private final BoolSetting vertical = add(new BoolSetting("Vertical", "Stacks the pieces.", false));
    private final BoolSetting number = add(new BoolSetting("Percentages", "Writes the number under each piece.", true));
    private final BoolSetting colors = add(new BoolSetting("Colour by wear", "Green while a piece is good, then yellow and red.", true));
    private final ItemStack[] stacks = new ItemStack[4];

    public ArmorHud() {
        super(0.7683f, 1);
    }

    @Override
    protected boolean hasContent() {
        for (EquipmentSlot slot : SLOTS) if (!mc.player.getItemBySlot(slot).isEmpty()) return true;
        return false;
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        boolean example = preview && !hasContent();
        ItemStack[] shown = {new ItemStack(Items.NETHERITE_HELMET), new ItemStack(Items.NETHERITE_CHESTPLATE), new ItemStack(Items.NETHERITE_LEGGINGS), new ItemStack(Items.NETHERITE_BOOTS)};
        for (int i = 0; i < 4; i++) stacks[i] = example ? shown[i] : mc.player.getItemBySlot(SLOTS[i]);
        float along = 4 * 16 + 3 * pad() + pad() * 2, across = 16 + pad() * 2;
        width = vertical.get() ? across + (number.get() ? 24 : 0) : along;
        height = vertical.get() ? along : across + (number.get() ? 9 : 0);
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        for (int i = 0; i < 4; i++) {
            float at = pad() + i * (16 + pad()), x = vertical.get() ? pad() : at, y = vertical.get() ? at : pad();
            ItemStack stack = stacks[i];
            if (stack.isEmpty()) {
                c.stroke(x + 1, y + 1, 14, 14, 3, 0.5f, Theme.alpha(Theme.disabled(), 0x90));
                continue;
            }
            c.item(stack, x, y, 16, false);
            if (!stack.isDamageableItem()) continue;
            float left = Durability.left(stack);
            int color = Durability.color(left, colors.get() ? 0xFF62D98B : text());
            if (number.get()) {
                String label = Math.round(left * 100) + "%";
                if (vertical.get()) c.textMid(face(), 8, label, x + 19, y + 8, color);
                else c.textCentered(face(), 7, label, x + 8, y + 21, color);
            } else {
                c.rect(x, y + 17, 16, 1.5f, 0.75f, Theme.alpha(Theme.raised(), 0xFF));
                c.rect(x, y + 17, 16 * left, 1.5f, 0.75f, color);
            }
        }
    }
}
