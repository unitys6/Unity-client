package unity.modules.player;

import java.util.ArrayList;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import unity.core.NotificationManager;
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

@ModuleInfo(id = "durability-hud", name = "Durability HUD", category = Category.PLAYER, icon = "hammer", description = "Exact uses left on what you're holding, and a warning before something breaks.")
public final class DurabilityHud extends HudModule {
    private final BoolSetting offhand = add(new BoolSetting("Off hand", "Includes your other hand.", true));
    private final NumberSetting warn = add(new NumberSetting("Warn below", "Tells you when a held or worn item gets this low. 0 turns warnings off.", 10, 0, 50, 1, "%"));
    private final List<ItemStack> held = new ArrayList<>();
    private final boolean[] warned = new boolean[EquipmentSlot.values().length];

    public DurabilityHud() {
        super(0.0768f, 1);
        on(Events.Tick.class, e -> {
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                ItemStack stack = mc.player.getItemBySlot(slot);
                boolean low = stack.isDamageableItem() && Durability.left(stack) * 100 < warn.get();
                if (low && !warned[slot.ordinal()]) UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "Nearly broken", stack.getHoverName().getString() + ", " + (stack.getMaxDamage() - stack.getDamageValue()) + " uses left");
                warned[slot.ordinal()] = low;
            }
        });
    }

    @Override
    protected boolean hasContent() {
        collect();
        return !held.isEmpty();
    }

    private void collect() {
        held.clear();
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = mc.player.getItemInHand(hand);
            if (stack.isDamageableItem() && (hand == InteractionHand.MAIN_HAND || offhand.get())) held.add(stack);
        }
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        collect();
        if (preview && held.isEmpty()) held.add(new ItemStack(Items.NETHERITE_PICKAXE));
        width = 16 + 62 + pad() * 3;
        height = held.size() * 16 + (held.size() - 1) * pad() + pad() * 2;
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        float y = pad();
        for (ItemStack stack : held) {
            c.item(stack, pad(), y, 16, false);
            float x = pad() * 2 + 16, left = Durability.left(stack);
            int max = stack.getMaxDamage(), uses = max - stack.getDamageValue();
            float w = c.textMid(face(), 8.5f, String.valueOf(uses), x, y + 5, Durability.color(left, text()));
            c.textMid(Face.REGULAR, 7, "/ " + max, x + w + 3, y + 5.5f, label());
            c.rect(x, y + 12, 62, 2, 1, Theme.raised());
            c.rect(x, y + 12, Math.max(2, 62 * left), 2, 1, Durability.color(left, accent.argb()));
            y += 16 + pad();
        }
    }
}
