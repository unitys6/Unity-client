package unity.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** How long until the use button, held down, clicks again by itself. */
@Mixin(Minecraft.class)
public interface ClickPaceAccessor {
    @Accessor("rightClickDelay")
    void unity$rightClickDelay(int ticks);
}
