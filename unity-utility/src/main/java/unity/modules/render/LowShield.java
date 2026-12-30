package unity.modules.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import unity.UnityClient;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.NumberSetting;

@ModuleInfo(id = "low-shield", name = "Low Shield", category = Category.RENDER, icon = "shield", shelved = true, since = "2.1", description = "Lowers your shield so it doesn't cover the screen. It still blocks just the same, and others see it as always.")
public final class LowShield extends Module {
    private final NumberSetting held = add(new NumberSetting("Held", "How far down it is while you only carry it.", 45, 0, 100, 5, "%"));
    private final NumberSetting raised = add(new NumberSetting("Blocking", "How far down it is while you block with it.", 35, 0, 100, 5, "%"));
    /** Where it is now: it glides from one to the other. */
    private double low;
    private long last;

    /** Moves the hand down when there's a shield in it. {@code done}: how far View Model has lowered it already, in blocks. */
    public static void place(PoseStack pose, InteractionHand hand, ItemStack item, double done) {
        LowShield it = UnityClient.get().modules.get(LowShield.class);
        if (!it.isEnabled() || !(item.getItem() instanceof ShieldItem) || mc.player == null) return;
        long now = System.nanoTime();
        double to = (mc.player.isUsingItem() && mc.player.getUsedItemHand() == hand ? it.raised : it.held).get() / 100 * 0.6;
        it.low += (to - it.low) * (1 - Math.exp(-Math.min(0.2, (now - it.last) / 1e9) * 18));
        it.last = now;
        if (it.low > done) pose.translate(0, done - it.low, 0);
    }
}
