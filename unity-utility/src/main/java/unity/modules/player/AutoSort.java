package unity.modules.player;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import unity.UnityClient;
import unity.core.Keybind;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.*;
import unity.utils.Clicks;
import unity.utils.SlotSort;

/**
 * Sorts by picking stacks up and putting them down, as you would. Each move is finished within its tick, so nothing
 * is ever on the cursor in between, and the next one starts from what the slots hold then.
 */
@ModuleInfo(id = "auto-sort", name = "Auto Sort", category = Category.PLAYER, icon = "backpack", since = "1.6", description = "Sorts chests and your inventory, and puts half-full stacks together. Your hotbar, armour and offhand stay as they are.")
public final class AutoSort extends Module {
    private static final String CHEST = "Open chest", INVENTORY = "Inventory";
    /** Ticks for the contents to arrive after a chest opens. */
    private static final int SETTLE = 4;
    /** Ticks from one click to the next. */
    private static final int PACE = 2;

    private final KeySetting key = add(new KeySetting("Sort key", "Works with a chest or your inventory open, and without. Middle click to begin with.", Keybind.MOUSE + GLFW.GLFW_MOUSE_BUTTON_MIDDLE, this::sort));
    private final MultiSetting what = add(new MultiSetting("Key sorts", "With a chest open. Otherwise it's always your inventory.", List.of(CHEST, INVENTORY), Set.of(CHEST)));
    private final BoolSetting opening = add(new BoolSetting("Sort when opened", "Sorts chests, barrels and shulker boxes by itself as you open them. Leaves out ones with a name of their own, as server menus look the same.", true));
    private final BoolSetting calm = add(new BoolSetting("One click at a time", "Ten clicks a second, about as fast as a quick hand. Off does whole moves at once, which anti-cheats object to.", true));
    private final NumberSetting speed = add(Setting.when(() -> !calm.get(), new NumberSetting("Moves per tick", "A move is two or three clicks. Some servers don't like many at once.", 1, 1, 5, 1, "")));
    private final Deque<List<Slot>> areas = new ArrayDeque<>();
    private AbstractContainerMenu menu, seen;
    private List<ItemStack> expected;
    private int open, budget, surprises, moves;
    private boolean down;
    /** The move under way when it goes click by click, and how many of its clicks are done. */
    private Slot from, to;
    private int clicks, beat;

    public AutoSort() {
        on(Events.WorldChange.class, e -> stop());
        on(Events.Tick.class, e -> {
            keys();
            opened();
            if (sorting()) step();
        });
    }

    /** Keys only reach modules while no screen is open, so in one this looks for itself. */
    private void keys() {
        boolean now = mc.screen instanceof AbstractContainerScreen<?> s && !typing(s) && pressed(key.get());
        if (now && !down) sort();
        down = now;
    }

    private static boolean typing(AbstractContainerScreen<?> screen) {
        return screen instanceof CreativeModeInventoryScreen || screen.getFocused() instanceof EditBox || screen.getFocused() instanceof RecipeBookComponent<?> book && book.isVisible();
    }

    private static boolean pressed(int key) {
        if (key == Keybind.NONE) return false;
        return key >= Keybind.MOUSE ? GLFW.glfwGetMouseButton(mc.getWindow().handle(), key - Keybind.MOUSE) == GLFW.GLFW_PRESS : InputConstants.isKeyDown(mc.getWindow(), key);
    }

    private void opened() {
        AbstractContainerMenu now = mc.player.containerMenu;
        if (now != seen) {
            seen = now;
            open = 0;
        }
        if (open <= SETTLE && ++open == SETTLE && opening.get() && !sorting() && chest(now) && mc.screen instanceof AbstractContainerScreen<?> s && ordinary(s)) begin(List.of(chestSlots(now)));
    }

    /** Whether it's called what Minecraft calls it. Shops and menus of servers come as chests too, and there a click can buy something. */
    private static boolean ordinary(AbstractContainerScreen<?> screen) {
        return screen.getTitle().getContents() instanceof TranslatableContents t && (t.getKey().startsWith("container.") || t.getKey().startsWith("entity.minecraft."));
    }

    private static boolean chest(AbstractContainerMenu menu) {
        return menu instanceof ChestMenu || menu instanceof ShulkerBoxMenu;
    }

    private static List<Slot> chestSlots(AbstractContainerMenu menu) {
        return menu.slots.stream().filter(s -> s.container != mc.player.getInventory()).toList();
    }

    private static List<Slot> ownSlots(AbstractContainerMenu menu) {
        return menu.slots.stream().filter(s -> s.container == mc.player.getInventory() && s.getContainerSlot() >= 9 && s.getContainerSlot() < 36).toList();
    }

    /** What the key does: sorts what's open, or your inventory. */
    public void sort() {
        if (mc.player == null || mc.player.isSpectator() || mc.screen instanceof CreativeModeInventoryScreen || sorting()) return;
        AbstractContainerMenu now = mc.player.containerMenu;
        if (now == mc.player.inventoryMenu) {
            begin(List.of(ownSlots(now)));
        } else if (chest(now)) {
            List<List<Slot>> chosen = new ArrayList<>();
            if (what.has(CHEST)) chosen.add(chestSlots(now));
            if (what.has(INVENTORY)) chosen.add(ownSlots(now));
            begin(chosen);
        }
    }

    private void begin(List<List<Slot>> chosen) {
        stop();
        areas.addAll(chosen);
        menu = mc.player.containerMenu;
        budget = chosen.stream().mapToInt(List::size).sum() * 2 + 10;
    }

    private void step() {
        // Closed, or you're moving something yourself.
        if (mc.player.containerMenu != menu || menu.getCarried().isEmpty() != (clicks == 0) || !mc.player.isAlive()) {
            stop();
            return;
        }
        if (calm.get() || clicks > 0) {
            if (++beat < PACE || !Clicks.still()) return;
            beat = 0;
            if (clicks > 0) {
                goOn();
                return;
            }
        }
        if (expected != null && !matches(areas.peek()) && ++surprises > 2) {
            stop();
            UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "Sorting stopped", "The contents changed meanwhile, or the server doesn't allow it");
            return;
        }
        for (int i = 0; i < (calm.get() ? 1 : speed.i()) && !areas.isEmpty(); i++) {
            List<Slot> slots = areas.peek().stream().filter(AutoSort::movable).toList();
            int[] move = SlotSort.next(piles(slots));
            if (move == null) {
                areas.poll();
                expected = null;
                continue;
            }
            if (calm.get() && budget-- > 0) {
                from = slots.get(move[0]);
                to = slots.get(move[1]);
                click(from);
                clicks = 1;
                return;
            }
            if (budget-- <= 0 || !move(slots.get(move[0]), slots.get(move[1]))) {
                stop();
                return;
            }
        }
        remember();
    }

    /** Puts down what was picked up, and what didn't fit there back where it was. */
    private void goOn() {
        click(clicks == 1 ? to : from);
        if (menu.getCarried().isEmpty()) {
            clicks = 0;
            moves++;
            remember();
        } else if (++clicks > 2) stop();
    }

    private void remember() {
        expected = areas.isEmpty() ? null : areas.peek().stream().map(s -> s.getItem().copy()).toList();
    }

    private boolean matches(List<Slot> slots) {
        for (int i = 0; i < slots.size(); i++) if (!ItemStack.matches(slots.get(i).getItem(), expected.get(i))) return false;
        return true;
    }

    /** A bundle on the cursor swallows what it's put on, and bigger stacks than usual come apart: both stay where they are. */
    private static boolean movable(Slot slot) {
        ItemStack stack = slot.getItem();
        return stack.isEmpty() ? slot.isActive() : !stack.has(DataComponents.BUNDLE_CONTENTS) && stack.getCount() <= stack.getMaxStackSize() && slot.mayPickup(mc.player) && slot.mayPlace(stack);
    }

    /** Whether the cursor is empty again afterwards, as it should be. */
    private boolean move(Slot from, Slot to) {
        click(from);
        click(to);
        if (!menu.getCarried().isEmpty()) click(from);
        moves++;
        return menu.getCarried().isEmpty();
    }

    private void click(Slot slot) {
        mc.gameMode.handleInventoryMouseClick(menu.containerId, slot.index, GLFW.GLFW_MOUSE_BUTTON_LEFT, ClickType.PICKUP, mc.player);
    }

    private static SlotSort.Pile[] piles(List<Slot> slots) {
        List<ItemStack> kinds = new ArrayList<>();
        for (Slot s : slots) if (!s.getItem().isEmpty() && kind(kinds, s.getItem()) < 0) kinds.add(s.getItem());
        kinds.sort(ORDER);
        return slots.stream().map(s -> s.getItem().isEmpty() ? SlotSort.Pile.EMPTY : new SlotSort.Pile(kind(kinds, s.getItem()), s.getItem().getCount(), Math.min(s.getItem().getMaxStackSize(), s.getMaxStackSize(s.getItem())))).toArray(SlotSort.Pile[]::new);
    }

    private static int kind(List<ItemStack> kinds, ItemStack stack) {
        for (int i = 0; i < kinds.size(); i++) if (ItemStack.isSameItemSameComponents(kinds.get(i), stack)) return i;
        return -1;
    }

    /** The last two only so that things with one name keep their order from move to move. */
    private static final Comparator<ItemStack> ORDER = Comparator.comparingInt(AutoSort::category).thenComparing(s -> s.getHoverName().getString(), String.CASE_INSENSITIVE_ORDER)
        .thenComparing(s -> BuiltInRegistries.ITEM.getKey(s.getItem()).toString()).thenComparingInt(ItemStack::hashItemAndComponents);

    /** Tools and weapons, what's worn, food, potions, other things, blocks. */
    private static int category(ItemStack stack) {
        if (stack.has(DataComponents.TOOL) || stack.has(DataComponents.WEAPON)) return 0;
        if (stack.isDamageableItem()) return stack.has(DataComponents.EQUIPPABLE) ? 1 : 0;
        if (stack.has(DataComponents.FOOD)) return 2;
        if (stack.has(DataComponents.POTION_CONTENTS)) return 3;
        return stack.getItem() instanceof BlockItem ? 5 : 4;
    }

    private void stop() {
        areas.clear();
        menu = null;
        expected = null;
        from = to = null;
        surprises = clicks = beat = 0;
    }

    public boolean sorting() {
        return !areas.isEmpty();
    }

    /** Moves made so far. */
    public int moves() {
        return moves;
    }

    @Override
    protected void onDisable() {
        stop();
        seen = null;
        down = false;
    }

    @Override
    public String status() {
        return sorting() ? "Sorting" : null;
    }
}
