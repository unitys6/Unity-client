package unity.modules.player;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.state.BlockState;
import unity.UnityClient;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.*;
import unity.utils.*;

@ModuleInfo(id = "auto-tool", name = "AutoTool", category = Category.PLAYER, icon = "pickaxe", description = "Switches to the best tool in your hotbar when you start breaking a block.")
public final class AutoTool extends Module {
    public enum Prefer { SPEED, FORTUNE, SILK_TOUCH }

    private final ModeSetting<Prefer> prefer = add(new ModeSetting<>("Prefer", "Which to pick when several tools fit.", Prefer.SPEED));
    private final BoolSetting back = add(new BoolSetting("Switch back", "Returns to what you held when you're done.", true));
    private final NumberSetting spare = add(new NumberSetting("Protect tools below", "Leaves tools alone that have this little durability left.", 5, 0, 50, 1, "%"));
    private final BoolSetting sneak = add(new BoolSetting("Not while sneaking", "Sneak to use what's in your hand.", true));
    private int before = -1, chosen = -1, released;

    public AutoTool() {
        on(Events.BlockHit.class, e -> {
            if (mc.player.isCreative() || sneak.get() && mc.player.isShiftKeyDown()) return;
            int best = best(e.pos());
            Inventory inventory = mc.player.getInventory();
            if (best < 0 || best == inventory.getSelectedSlot()) return;
            if (before < 0 || inventory.getSelectedSlot() != chosen) before = inventory.getSelectedSlot();
            inventory.setSelectedSlot(chosen = best);
        });
        on(Events.Tick.class, e -> {
            if (before < 0) return;
            Inventory inventory = mc.player.getInventory();
            if (inventory.getSelectedSlot() != chosen) {
                // You switched yourself: that's what you want to hold.
                before = -1;
                return;
            }
            released = mc.options.keyAttack.isDown() ? 0 : released + 1;
            if (released < 4) return;
            if (back.get()) inventory.setSelectedSlot(before);
            before = -1;
        });
    }

    /** The hotbar slot to break a block with, or -1 when nothing beats what's held. */
    private int best(BlockPos pos) {
        BlockState state = mc.level.getBlockState(pos);
        if (state.getDestroySpeed(mc.level, pos) <= 0) return -1;
        int held = mc.player.getInventory().getSelectedSlot(), best = -1;
        double top = score(mc.player.getInventory().getItem(held), state);
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = mc.player.getInventory().getItem(slot);
            double score = slot == held ? 0 : score(stack, state);
            if (score > top + 0.01) {
                top = score;
                best = slot;
            }
        }
        return best;
    }

    private double score(ItemStack stack, BlockState state) {
        if (stack.isDamageableItem() && (stack.getMaxDamage() - stack.getDamageValue()) * 100.0 / stack.getMaxDamage() < spare.get()) return 0.5;
        double speed = stack.getDestroySpeed(state);
        if (speed > 1) speed += Math.pow(level(stack, Enchantments.EFFICIENCY), 2);
        boolean drops = !state.requiresCorrectToolForDrops() || stack.isCorrectToolForDrops(state);
        double score = drops ? speed : speed / 100;
        if (!drops) return score;
        // A preferred enchantment wins among tools that work at all; speed settles ties.
        if (prefer.get() == Prefer.FORTUNE && speed > 1) score += level(stack, Enchantments.FORTUNE) * 100;
        if (prefer.get() == Prefer.SILK_TOUCH && speed > 1) score += level(stack, Enchantments.SILK_TOUCH) * 100;
        return score;
    }

    private static int level(ItemStack stack, net.minecraft.resources.ResourceKey<net.minecraft.world.item.enchantment.Enchantment> key) {
        return mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(key).map(h -> EnchantmentHelper.getItemEnchantmentLevel(h, stack)).orElse(0);
    }

    @Override
    protected void onDisable() {
        before = -1;
    }
}
