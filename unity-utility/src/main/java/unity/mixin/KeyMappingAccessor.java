package unity.mixin;

import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** One press of a key, as Minecraft counts them. */
@Mixin(KeyMapping.class)
public interface KeyMappingAccessor {
    @Accessor("clickCount")
    int unity$clicks();

    @Accessor("clickCount")
    void unity$clicks(int count);
}
