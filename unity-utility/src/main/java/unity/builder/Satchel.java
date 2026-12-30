package unity.builder;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import unity.mixin.SlotScreenAccessor;
import unity.utils.Behind;
import unity.utils.Clicks;
import unity.utils.Keys;

/**
 * Gets blocks into the hand the way you would: a hotbar key, and for what's further back the inventory key, clicks on
 * the slots in the window that opens, and closing it again.
 */
final class Satchel {
    enum Got { YES, SOON, NONE }

    /** Ticks after the window opens, and between two clicks in it. */
    private static final int LAND = 5, BETWEEN = 3, PATIENCE = 60, SLOW = 4;
    private static final Minecraft mc = Minecraft.getInstance();
    /** From one slot to another, both as the inventory counts them. */
    private final Deque<int[]> moves = new ArrayDeque<>();
    private InventoryScreen window;
    private boolean asked;
    private int wait, age, stage;
    /** Blocks in a row that were dug by hand, and times in a row that the inventory didn't open. */
    private int slow, shut;

    /** How many of something you carry. */
    static int count(Item item) {
        Inventory all = mc.player.getInventory();
        int n = 0;
        for (int i = 0; i < 36; i++) if (all.getItem(i).is(item)) n += all.getItem(i).getCount();
        return n;
    }

    /** Whether it's busy with the inventory. Nothing else may use the hands then. */
    boolean busy() {
        return asked || window != null;
    }

    /** Whether it has tried again and again and the inventory won't open. */
    boolean shut() {
        return shut > 4;
    }

    /** Whether the window that's open is the one it opened. */
    boolean open() {
        return window != null && mc.screen == window;
    }

    /**
     * Has something in the main hand, or begins to get it there.
     *
     * @param soon what will be needed next, to take it along if the inventory has to be opened
     */
    Got hold(Item item, List<Item> soon) {
        Inventory all = mc.player.getInventory();
        if (mc.player.getMainHandItem().is(item)) return Got.YES;
        for (int i = 0; i < 9; i++) if (all.getItem(i).is(item)) {
            select(i);
            return Got.SOON;
        }
        // In creative another window opens, with everything in it.
        if (find(item) < 0 || mc.player.hasInfiniteMaterials()) return Got.NONE;
        plan(item, soon);
        asked = true;
        age = 0;
        return Got.SOON;
    }

    static void select(int slot) {
        if (mc.player.getInventory().getSelectedSlot() != slot) Keys.click(mc.options.keyHotbarSlots[slot]);
    }

    /**
     * Gets ready to break a block. A tool in the inventory is worth getting out where nothing would drop without it, and
     * where it's a lot faster and there's more than a little to dig.
     *
     * @return false while it's on its way
     */
    boolean arm(BlockState state) {
        Inventory all = mc.player.getInventory();
        int near = 0, best = 0;
        for (int i = 0; i < 36; i++) {
            float s = speed(all.getItem(i), state);
            if (s > speed(all.getItem(best), state)) best = i;
            if (i < 9 && s > speed(all.getItem(near), state)) near = i;
        }
        if (best >= 9 && !mc.player.hasInfiniteMaterials() && speed(all.getItem(best), state) > 2.5f * speed(all.getItem(near), state)) {
            boolean lost = state.requiresCorrectToolForDrops() && !all.getItem(near).isCorrectToolForDrops(state);
            if (lost || slow > SLOW) return hold(all.getItem(best).getItem(), List.of()) == Got.YES;
        }
        tool(state);
        return true;
    }

    /** A block is out. */
    void dug(BlockState state) {
        slow = speed(mc.player.getMainHandItem(), state) > 1.5f ? 0 : slow + 1;
    }

    /** One that's about to break stays whole. */
    private static boolean worn(ItemStack stack) {
        return stack.isDamageableItem() && stack.getMaxDamage() - stack.getDamageValue() < 10;
    }

    /** Takes the best tool from the hotbar for a block. */
    static void tool(BlockState state) {
        Inventory all = mc.player.getInventory();
        int best = all.getSelectedSlot();
        float most = speed(all.getItem(best), state);
        for (int i = 0; i < 9; i++) {
            float s = speed(all.getItem(i), state);
            if (s > most + 0.01f) {
                most = s;
                best = i;
            }
        }
        select(best);
    }

    private static float speed(ItemStack stack, BlockState state) {
        if (worn(stack)) return 0;
        return stack.getDestroySpeed(state) * (state.requiresCorrectToolForDrops() && !stack.isCorrectToolForDrops(state) ? 0.3f : 1);
    }

    private static int find(Item item) {
        Inventory all = mc.player.getInventory();
        for (int i = 9; i < 36; i++) if (all.getItem(i).is(item)) return i;
        return -1;
    }

    private void plan(Item first, List<Item> soon) {
        moves.clear();
        Inventory all = mc.player.getInventory();
        List<Item> wanted = new ArrayList<>(List.of(first));
        for (Item i : soon) if (!wanted.contains(i)) wanted.add(i);
        List<Integer> room = new ArrayList<>();
        for (int i = 0; i < 9; i++) if (all.getItem(i).isEmpty()) room.add(i);
        for (int i = 8; i >= 0; i--) {
            ItemStack s = all.getItem(i);
            if (!s.isEmpty() && !wanted.contains(s.getItem()) && !s.isDamageableItem() && !s.has(DataComponents.FOOD) && s.getMaxStackSize() > 1) room.add(i);
        }
        // Everything there is of use. The one that's needed now goes before the last of the others.
        if (room.isEmpty()) for (int i = 8; i >= 0 && room.isEmpty(); i--) if (!all.getItem(i).isDamageableItem()) room.add(i);
        if (room.isEmpty()) room.add(all.getSelectedSlot());
        for (Item item : wanted) {
            if (moves.size() == Math.min(5, room.size())) break;
            boolean there = false;
            for (int i = 0; i < 9; i++) there |= all.getItem(i).is(item);
            int from = find(item);
            if (!there && from >= 0) moves.add(new int[] {from, room.get(moves.size())});
        }
    }

    void tick() {
        age++;
        if (window == null) {
            if (mc.screen instanceof InventoryScreen s) {
                window = s;
                asked = false;
                wait = LAND;
                stage = 0;
            } else if (Behind.busy() || age > PATIENCE) {
                asked = false;
                shut++;
            } else if (Clicks.still() && Clicks.free() && mc.player.getDeltaMovement().horizontalDistance() < 0.01) {
                // Behind Unity's menu or the pause menu the key does nothing, so it's opened over them.
                if (mc.screen == null) Keys.click(mc.options.keyInventory);
                else window = Behind.inventory();
                if (window == null) return;
                asked = false;
                wait = LAND;
                stage = 0;
            }
            return;
        }
        shut = 0;
        // You closed it, or something else came up.
        if (mc.screen != window) {
            window = null;
            return;
        }
        if (wait-- > 0) return;
        wait = BETWEEN;
        int[] move = moves.peek();
        boolean holds = !window.getMenu().getCarried().isEmpty();
        if (move == null) {
            Behind.uncover(window);
            window = null;
            return;
        }
        switch (stage++) {
            case 0 -> click(move[0]);
            case 1 -> click(move[1]);
            default -> {
                // What was in that slot of the hotbar goes where the other came from.
                if (holds) click(move[0]);
                moves.poll();
                stage = 0;
            }
        }
    }

    /** The left mouse button on a slot, as the window gets it from the mouse. */
    private void click(int slot) {
        Slot s = window.getMenu().getSlot(Clicks.menu(slot));
        SlotScreenAccessor at = (SlotScreenAccessor) window;
        MouseButtonEvent event = new MouseButtonEvent(at.unity$left() + s.x + 8, at.unity$top() + s.y + 8, new MouseButtonInfo(0, 0));
        window.mouseClicked(event, false);
        window.mouseReleased(event);
    }

    /** Leaves everything as it is, with nothing on the cursor. */
    void stop() {
        if (open()) Behind.uncover(window);
        window = null;
        asked = false;
        moves.clear();
        slow = shut = 0;
    }
}
