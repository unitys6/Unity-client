package unity.mixin;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Which way you looked when Minecraft last told the server. */
@Mixin(LocalPlayer.class)
public interface SentViewAccessor {
    @Accessor("yRotLast")
    float unity$sentYaw();

    @Accessor("xRotLast")
    float unity$sentPitch();
}
