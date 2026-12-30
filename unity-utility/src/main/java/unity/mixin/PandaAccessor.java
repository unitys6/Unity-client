package unity.mixin;

import net.minecraft.world.entity.animal.panda.Panda;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** How far a panda has sat down, for the one that's a pet. */
@Mixin(Panda.class)
public interface PandaAccessor {
    @Accessor("sitAmount")
    float unity$sitting();

    @Accessor("sitAmount")
    void unity$sitting(float amount);

    @Accessor("sitAmountO")
    void unity$sat(float amount);
}
