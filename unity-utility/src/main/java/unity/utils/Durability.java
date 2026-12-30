package unity.utils;

import net.minecraft.world.item.ItemStack;
import unity.gui.themes.Theme;

public final class Durability {
    private Durability() {}

    /** Share of an item's durability that's left, 0 to 1. */
    public static float left(ItemStack stack) {
        return stack.isDamageableItem() ? 1 - stack.getDamageValue() / (float) stack.getMaxDamage() : 1;
    }

    /** The given colour while there's plenty, turning amber and then red. */
    public static int color(float left, int plenty) {
        if (left > 0.5f) return plenty;
        return left > 0.2f ? Theme.mix(0xFFF5B83D, plenty, (left - 0.2f) / 0.3f) : Theme.mix(0xFFF2555A, 0xFFF5B83D, left / 0.2f);
    }
}
