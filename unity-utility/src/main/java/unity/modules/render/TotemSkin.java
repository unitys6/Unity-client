package unity.modules.render;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.players.OwnSkin;
import unity.rendering.items.Doll;
import unity.setting.BoolSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;

@ModuleInfo(id = "totem-skin", name = "Totem Skin", category = Category.RENDER, icon = "person-standing", since = "1.9", description = "Totems of undying look like a small you, with your own skin: in your hand, in the inventory and when one saves you. Only on your screen.")
public final class TotemSkin extends Module {
    private final ModeSetting<Doll.Pose> pose = add(new ModeSetting<>("Pose", "How it stands.", Doll.Pose.TOTEM));
    private final NumberSetting head = add(new NumberSetting("Head", "How large its head is.", 1.35, 1, 1.8, 0.05, "x"));
    private final BoolSetting others = add(new BoolSetting("Others too", "Totems that other players hold look like them.", false));

    public boolean draw(ItemStackRenderState state, ItemStack stack, ItemDisplayContext context, ItemOwner owner) {
        if (!isEnabled() || !stack.is(Items.TOTEM_OF_UNDYING)) return false;
        var skin = OwnSkin.get();
        if (owner != null && owner.asLivingEntity() instanceof AbstractClientPlayer holder && holder != mc.player) {
            if (!others.get()) return false;
            skin = holder.getSkin();
        }
        Doll.add(state, new Doll.Look(skin, pose.get(), head.f()), context, stack.hasFoil());
        return true;
    }
}
