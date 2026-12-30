package unity.utils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import org.lwjgl.glfw.GLFW;
import unity.UnityClient;
import unity.gui.clickgui.UnityScreen;
import unity.gui.wheel.EmoteWheel;
import unity.hud.editor.HudEditorScreen;

/**
 * Windows that Unity's own walking, flying, digging, building and eating goes on behind: its menu, the HUD editor and the
 * pause menu. In a chest or the inventory you use your hands yourself, and in the chat you type, so there everything waits.
 */
public final class Behind {
    /** What was open before the inventory was looked into, and where the pointer was in it. */
    private static Screen covered;
    private static double x, y;

    private Behind() {}

    /** Whether a window is open that has to be closed first. */
    public static boolean busy() {
        Screen open = Minecraft.getInstance().screen;
        return open != null && !leaves(open);
    }

    /** Whether one is open that nothing has to wait for. */
    public static boolean open() {
        Screen open = Minecraft.getInstance().screen;
        return open != null && leaves(open);
    }

    /** Opens your inventory for something Unity does in it. A window that's open now comes back with {@link #uncover}. */
    public static InventoryScreen inventory() {
        Minecraft mc = Minecraft.getInstance();
        covered = open() ? mc.screen : null;
        x = mc.mouseHandler.xpos();
        y = mc.mouseHandler.ypos();
        InventoryScreen opened = new InventoryScreen(mc.player);
        mc.setScreen(opened);
        return opened;
    }

    /** Closes the inventory as you would, and shows what was open before, with the pointer where it was. */
    public static void uncover(InventoryScreen opened) {
        Minecraft mc = Minecraft.getInstance();
        Screen before = covered;
        covered = null;
        if (mc.screen != opened) return;
        opened.onClose();
        if (before == null || mc.screen != null) return;
        mc.setScreen(before);
        GLFW.glfwSetCursorPos(mc.getWindow().handle(), x, y);
    }

    private static boolean leaves(Screen s) {
        if (!UnityClient.ready() || !UnityClient.get().options.behind.get()) return false;
        return s instanceof UnityScreen || s instanceof HudEditorScreen || s instanceof EmoteWheel || s instanceof PauseScreen || s instanceof OptionsScreen || s instanceof OptionsSubScreen;
    }
}
