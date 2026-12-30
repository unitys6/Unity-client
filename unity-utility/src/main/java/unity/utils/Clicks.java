package unity.utils;

import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.inventory.ClickType;
import unity.UnityClient;
import unity.core.EventManager;
import unity.events.Events;
import unity.modules.player.AutoSort;

/** Ordinary clicks in your own inventory. Slots are counted as the inventory does: 0 to 8 are the hotbar, 9 to 35 the rest. */
public final class Clicks {
    /** Ticks from one click to the next: ten a second, about as fast as a quick hand gets from slot to slot. */
    private static final int PACE = 2;
    /** Clicks still to be made. {@code rest}: only if something is left on the cursor. */
    private static final Deque<Click> NEXT = new ArrayDeque<>();
    private static int beat;

    private record Click(int slot, int button, ClickType type, boolean rest) {}

    private Clicks() {}

    /** Called once: makes the waiting clicks, one after the other. */
    public static void start(EventManager events) {
        events.on(Events.WorldChange.class, e -> NEXT.clear());
        events.on(Events.Tick.class, e -> tick());
    }

    private static void tick() {
        if (beat > 0) beat--;
        Minecraft mc = Minecraft.getInstance();
        if (NEXT.isEmpty() || beat > 0) return;
        if (!mc.player.isAlive()) NEXT.clear();
        // With a chest open they wait: its slots have other numbers.
        else if (mc.player.containerMenu == mc.player.inventoryMenu && !(mc.screen instanceof CreativeModeInventoryScreen)) {
            Click c = NEXT.poll();
            if (!c.rest || !mc.player.inventoryMenu.getCarried().isEmpty()) make(c);
        }
    }

    /**
     * Whether you stand still with no movement key down, as you always do with the inventory open in Minecraft itself.
     * Servers with Grim or a similar anti-cheat refuse clicks from anybody who moves.
     */
    public static boolean still() {
        Minecraft mc = Minecraft.getInstance();
        Input keys = mc.player.input.keyPresses;
        return !keys.forward() && !keys.backward() && !keys.left() && !keys.right() && !keys.shift() && !mc.player.isSprinting();
    }

    /** Whether your own inventory can be clicked in: nothing else is open, nothing is on the cursor, and nothing is being sorted or still being moved. */
    public static boolean free() {
        Minecraft mc = Minecraft.getInstance();
        return NEXT.isEmpty() && mc.player.isAlive() && !mc.player.isSpectator() && mc.player.containerMenu == mc.player.inventoryMenu && mc.player.inventoryMenu.getCarried().isEmpty()
                && !(mc.screen instanceof CreativeModeInventoryScreen) && !UnityClient.get().modules.get(AutoSort.class).sorting();
    }

    /** The number the inventory's own screen has for a slot. */
    public static int menu(int slot) {
        return slot < 9 ? 36 + slot : slot;
    }

    /** What pressing a hotbar number over a slot does. */
    public static void swap(int menuSlot, int hotbar) {
        add(new Click(menuSlot, hotbar, ClickType.SWAP, false));
    }

    /** Changes what's worn for something you carry. By way of the hotbar, so nothing is ever on the cursor: from there one press of a number does it. */
    public static void wear(int from, int armorSlot) {
        int over = from < 9 ? from : Minecraft.getInstance().player.getInventory().getSelectedSlot();
        if (from >= 9) swap(from, over);
        swap(armorSlot, over);
        if (from >= 9) swap(from, over);
    }

    /** Picks a stack up, puts down on another as much as fits there, and the rest back where it was. */
    public static void topUp(int from, int to) {
        add(new Click(menu(from), 0, ClickType.PICKUP, false));
        add(new Click(menu(to), 0, ClickType.PICKUP, true));
        add(new Click(menu(from), 0, ClickType.PICKUP, true));
    }

    /** The first one goes out right away. */
    private static void add(Click click) {
        if (NEXT.isEmpty() && beat == 0) make(click);
        else NEXT.add(click);
    }

    private static void make(Click click) {
        Minecraft mc = Minecraft.getInstance();
        beat = PACE;
        mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId, click.slot, click.button, click.type, mc.player);
    }
}
