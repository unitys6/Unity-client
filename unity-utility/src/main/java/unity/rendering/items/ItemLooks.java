package unity.rendering.items;

import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import unity.UnityClient;
import unity.modules.render.CustomPearls;
import unity.modules.render.CustomTotems;
import unity.modules.render.Knives;
import unity.modules.render.TotemSkin;

/** Items that look different on this screen. Only the picture changes: the item stays what it is. */
public final class ItemLooks {
    private ItemLooks() {}

    /** @return whether something else is drawn in the place of Minecraft's model */
    public static boolean draw(ItemStackRenderState state, ItemStack stack, ItemDisplayContext context, ItemOwner owner) {
        if (!UnityClient.ready()) return false;
        var modules = UnityClient.get().modules;
        return modules.get(TotemSkin.class).draw(state, stack, context, owner) || modules.get(Knives.class).draw(state, stack, context, owner);
    }

    /** Once Minecraft's model is set up: other colours for some of them. */
    public static void restyle(ItemStackRenderState state, ItemStack stack, ItemOwner owner) {
        if (!UnityClient.ready()) return;
        var modules = UnityClient.get().modules;
        modules.get(CustomTotems.class).restyle(state, stack, owner);
        modules.get(CustomPearls.class).restyle(state, stack, owner);
    }

    /** Where the item sits, in the units of Minecraft's model files: degrees and sixteenths of a block. */
    public static ItemTransform at(float rx, float ry, float rz, float x, float y, float z, float scale) {
        return new ItemTransform(new Vector3f(rx, ry, rz), new Vector3f(x / 16, y / 16, z / 16), new Vector3f(scale, scale, scale));
    }
}
