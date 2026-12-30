package unity.craft;

import java.util.List;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AbstractCraftingMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Crafts in an open grid with the clicks you'd make: takes a stack, spreads it over its squares, puts the rest back,
 * takes what comes out and clears the grid. The server says what comes out, so it waits for that.
 */
public final class Bench {
    public enum State { WORKING, DONE, FAILED }

    /** Something that goes into the grid, and the squares it goes into. */
    public record Part(Predicate<ItemStack> what, int... squares) {}

    private enum Step { TAKE, SPREAD, BACK, WAIT, RESULT, PUT_DOWN, CLEAR }

    private static final Minecraft mc = Minecraft.getInstance();
    /** Ticks between two clicks, and how long an answer from the server may take. */
    private static final int PACE = 3, PATIENCE = 60;

    private final AbstractCraftingMenu menu;
    private final List<Part> parts;
    private final int crafts;
    private Step step = Step.TAKE;
    private int part, from = -1, square = -1, wait = PACE, idle, made;
    private String why = "";

    public Bench(AbstractCraftingMenu menu, List<Part> parts, int crafts) {
        this.menu = menu;
        this.parts = parts;
        this.crafts = crafts;
    }

    /** Call it once a tick while the grid is open. */
    public State tick() {
        if (mc.player.containerMenu != menu) return fail("the grid was closed");
        if (wait-- > 0) return State.WORKING;
        wait = PACE - 1;
        switch (step) {
            case TAKE -> {
                Part p = parts.get(part);
                from = most(p.what);
                if (from < 0) return fail("something is missing");
                click(from, 0, ClickType.PICKUP);
                square = -1;
                step = Step.SPREAD;
            }
            case SPREAD -> spread(parts.get(part).squares);
            case BACK -> {
                if (!menu.getCarried().isEmpty()) click(from, 0, ClickType.PICKUP);
                else wait = 0;
                step = ++part < parts.size() ? Step.TAKE : Step.WAIT;
                idle = 0;
            }
            case WAIT -> {
                wait = 0;
                if (!menu.getResultSlot().getItem().isEmpty()) step = Step.RESULT;
                else if (idle++ > PATIENCE) return fail("nothing came out");
            }
            case RESULT -> {
                Slot result = menu.getResultSlot();
                if (made >= crafts || laid() == 0) {
                    step = Step.PUT_DOWN;
                    wait = 0;
                } else if (result.getItem().isEmpty()) {
                    wait = 0;
                    if (idle++ > PATIENCE) step = Step.PUT_DOWN;
                } else if (!menu.getCarried().isEmpty() && menu.getCarried().getCount() + result.getItem().getCount() > menu.getCarried().getMaxStackSize()) {
                    if (!putDown()) return fail("your inventory is full");
                } else {
                    idle = 0;
                    if (laid() <= crafts - made && menu.getCarried().isEmpty()) {
                        // All of it at once.
                        made += laid();
                        click(result.index, 0, ClickType.QUICK_MOVE);
                        step = Step.CLEAR;
                        wait = 10;
                    } else {
                        made++;
                        click(result.index, 0, ClickType.PICKUP);
                    }
                }
            }
            case PUT_DOWN -> {
                if (!menu.getCarried().isEmpty() && !putDown()) return fail("your inventory is full");
                step = Step.CLEAR;
            }
            case CLEAR -> {
                Slot left = menu.getInputGridSlots().stream().filter(Slot::hasItem).findFirst().orElse(null);
                if (left == null || idle++ > menu.getInputGridSlots().size() * 2) return State.DONE;
                click(left.index, 0, ClickType.QUICK_MOVE);
            }
        }
        return State.WORKING;
    }

    /** A click for a single square; for more of them, the stack is dragged over all. */
    private void spread(int[] squares) {
        if (squares.length == 1) {
            click(grid(squares[0]), 0, ClickType.PICKUP);
            step = Step.BACK;
            return;
        }
        if (square < 0) click(AbstractContainerMenu.SLOT_CLICKED_OUTSIDE, AbstractContainerMenu.getQuickcraftMask(0, 0), ClickType.QUICK_CRAFT);
        else if (square < squares.length) click(grid(squares[square]), AbstractContainerMenu.getQuickcraftMask(1, 0), ClickType.QUICK_CRAFT);
        else {
            click(AbstractContainerMenu.SLOT_CLICKED_OUTSIDE, AbstractContainerMenu.getQuickcraftMask(2, 0), ClickType.QUICK_CRAFT);
            step = Step.BACK;
            return;
        }
        // Minecraft sends a drag in one go.
        wait = 0;
        square++;
    }

    private int grid(int square) {
        return menu.getInputGridSlots().get(square).index;
    }

    /** How often what lies in the grid can be crafted. */
    private int laid() {
        return parts.stream().flatMapToInt(p -> IntStream.of(p.squares)).map(s -> menu.getInputGridSlots().get(s).getItem().getCount()).min().orElse(0);
    }

    /** What's on the cursor goes to more of its kind, or to an empty slot. */
    private boolean putDown() {
        ItemStack held = menu.getCarried();
        Slot best = null;
        for (Slot s : menu.slots) {
            if (!yours(s)) continue;
            ItemStack there = s.getItem();
            if (ItemStack.isSameItemSameComponents(there, held) && there.getCount() + held.getCount() <= there.getMaxStackSize()) {
                best = s;
                break;
            }
            if (there.isEmpty() && best == null) best = s;
        }
        if (best == null) return false;
        click(best.index, 0, ClickType.PICKUP);
        return true;
    }

    private int most(Predicate<ItemStack> what) {
        Slot best = null;
        for (Slot s : menu.slots) if (yours(s) && what.test(s.getItem()) && (best == null || s.getItem().getCount() > best.getItem().getCount())) best = s;
        return best == null ? -1 : best.index;
    }

    private static boolean yours(Slot s) {
        return s.container == mc.player.getInventory() && s.getContainerSlot() < 36;
    }

    private void click(int slot, int button, ClickType type) {
        mc.gameMode.handleInventoryMouseClick(menu.containerId, slot, button, type, mc.player);
    }

    private State fail(String reason) {
        why = reason;
        return State.FAILED;
    }

    /** Why it failed, in plain words. */
    public String why() {
        return why;
    }

    /** How often it has crafted so far. */
    public int made() {
        return made;
    }
}
