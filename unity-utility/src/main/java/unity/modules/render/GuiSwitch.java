package unity.modules.render;

import unity.gui.clickgui.UnityScreen;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;

/** The module's saved state selects the menu, including when a profile is loaded. */
@ModuleInfo(id = "gui-switch", name = "GUI Switch", category = Category.RENDER, icon = "layout-dashboard",
    description = "On opens the dropdown lists. Switch off to return to the original panel.")
public final class GuiSwitch extends Module {
    @Override protected void onEnable() { change(true); }
    @Override protected void onDisable() { change(false); }

    private void change(boolean columns) {
        if (mc.screen instanceof UnityScreen menu) menu.layoutChanged(columns);
    }
}
