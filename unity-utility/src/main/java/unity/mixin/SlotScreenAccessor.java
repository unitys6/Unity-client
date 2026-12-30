package unity.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Where the inventory is on the screen, to click on a slot in it. */
@Mixin(AbstractContainerScreen.class)
public interface SlotScreenAccessor {
    @Accessor("leftPos")
    int unity$left();

    @Accessor("topPos")
    int unity$top();
}
