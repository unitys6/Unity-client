package unity.modules.movement;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.components.EditBox;
import unity.gui.clickgui.UnityScreen;
import unity.UnityClient;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.*;
import unity.utils.*;

@ModuleInfo(id = "inventory-move", name = "InventoryMove", category = Category.MOVEMENT, icon = "move-3d", shelved = true, description = "Keeps your movement keys working while an inventory or this menu is open.")
public final class InventoryMove extends Module {
    private final BoolSetting containers = add(new BoolSetting("In containers", "Chests, furnaces and the like, not only your own inventory.", true));
    private final BoolSetting menu = add(new BoolSetting("In Unity's menu", "Also while this window is open. Not while you type.", false));
    private final BoolSetting jump = add(new BoolSetting("Jump", "Space jumps too.", true));
    private final BoolSetting sneak = add(new BoolSetting("Sneak", "Off by default: Shift moves whole stacks.", false));
    private boolean moving;

    public InventoryMove() {
        on(Events.Tick.class, e -> {
            if (!allowed()) {
                release();
                return;
            }
            moving = true;
            for (KeyMapping key : new KeyMapping[] {mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight, mc.options.keySprint}) Keys.set(key, Keys.held(key));
            if (jump.get()) Keys.set(mc.options.keyJump, Keys.held(mc.options.keyJump));
            if (sneak.get()) Keys.set(mc.options.keyShift, Keys.held(mc.options.keyShift));
        });
    }

    private boolean allowed() {
        if (mc.screen instanceof UnityScreen unity) return menu.get() && !unity.typing();
        if (!(mc.screen instanceof AbstractContainerScreen<?> screen) || screen.getFocused() instanceof EditBox box && box.isFocused()) return false;
        return containers.get() || mc.player.containerMenu == mc.player.inventoryMenu;
    }

    private void release() {
        if (!moving) return;
        moving = false;
        // Back in the world Minecraft itself reads the keys again; in another screen they have to come up.
        if (mc.screen != null) KeyMapping.releaseAll();
    }

    @Override
    protected void onDisable() {
        release();
    }
}
