package unity.modules.player;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.client.rendering.v1.TooltipComponentCallback;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.saveddata.maps.MapId;
import unity.UnityClient;
import unity.gui.components.BoxTooltip;
import unity.gui.components.MapTooltip;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.BoolSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;

@ModuleInfo(id = "item-preview", name = "Item Preview", category = Category.PLAYER, icon = "package", since = "1.9", enabled = true, description = "Shows what's inside a shulker box, and the picture on a map, when you point at them in your inventory.")
public final class ItemPreview extends Module {
    private final BoolSetting boxes = add(new BoolSetting("Shulker boxes", "And other containers that keep what's in them.", true));
    private final BoolSetting together = add(Setting.when(boxes::get, new BoolSetting("Add up the same items", "Each kind of item once, with how many there are in all.", false)));
    private final BoolSetting list = add(Setting.when(boxes::get, new BoolSetting("Keep Minecraft's list", "The names of the first five items.", false)));
    private final BoolSetting maps = add(new BoolSetting("Maps", "The picture, as far as the server has sent it.", true));
    private final NumberSetting size = add(Setting.when(maps::get, new NumberSetting("Map size", "Of the picture.", 100, 50, 200, 10, "%")));

    /** @param columns how many slots there are side by side */
    public record Box(List<ItemStack> items, int columns, int color, boolean sums) implements TooltipComponent {}

    public record Drawing(MapId id, float scale) implements TooltipComponent {}

    public ItemPreview() {
        TooltipComponentCallback.EVENT.register(data -> data instanceof Box box ? new BoxTooltip(box) : data instanceof Drawing drawing ? new MapTooltip(drawing) : null);
    }

    private static ItemPreview on() {
        if (!UnityClient.ready() || !UnityClient.mc().isSameThread()) return null;
        ItemPreview me = UnityClient.get().modules.get(ItemPreview.class);
        return me.isEnabled() ? me : null;
    }

    /** What to draw under an item's name, if there's something. */
    public static Optional<TooltipComponent> of(ItemStack stack) {
        ItemPreview me = on();
        if (me == null) return Optional.empty();
        if (me.maps.get()) {
            MapId map = stack.get(DataComponents.MAP_ID);
            if (map != null) return Optional.of(new Drawing(map, me.size.f() / 100));
        }
        ItemContainerContents inside = stack.get(DataComponents.CONTAINER);
        if (!me.boxes.get() || inside == null || inside.nonEmptyStream().findAny().isEmpty()) return Optional.empty();
        var block = stack.getItem() instanceof BlockItem item ? item.getBlock() : null;
        int color = block instanceof ShulkerBoxBlock box && box.getColor() != null ? box.getColor().getTextureDiffuseColor() : block instanceof ShulkerBoxBlock ? 0xFF976797 : 0xFF6E7F9C;
        if (me.together.get()) {
            List<ItemStack> sums = sums(inside.nonEmptyStream().toList());
            return Optional.of(new Box(sums, Math.min(9, sums.size()), color, true));
        }
        int slots = block instanceof DispenserBlock ? 9 : block instanceof HopperBlock ? 5 : 27;
        // Servers can put more into one than would fit.
        slots = Math.max(slots, (int) inside.stream().count());
        NonNullList<ItemStack> items = NonNullList.withSize(slots, ItemStack.EMPTY);
        inside.copyInto(items);
        return Optional.of(new Box(items, block instanceof DispenserBlock ? 3 : block instanceof HopperBlock ? 5 : 9, color, false));
    }

    /** One stack for each kind of item, the most first. */
    static List<ItemStack> sums(List<ItemStack> items) {
        List<ItemStack> out = new ArrayList<>();
        next:
        for (ItemStack item : items) {
            for (ItemStack known : out) if (ItemStack.isSameItemSameComponents(known, item)) {
                known.grow(item.getCount());
                continue next;
            }
            out.add(item.copy());
        }
        out.sort((a, b) -> b.getCount() - a.getCount());
        return out;
    }

    /** Whether Minecraft's own list of a box's contents is left out, because the picture says it all. */
    public static boolean listed(ItemContainerContents inside) {
        ItemPreview me = on();
        return me != null && me.boxes.get() && !me.list.get();
    }
}
