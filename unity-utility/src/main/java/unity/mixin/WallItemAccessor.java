package unity.mixin;

import net.minecraft.core.Direction;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Torches, signs and banners: one item, two blocks. */
@Mixin(StandingAndWallBlockItem.class)
public interface WallItemAccessor {
    @Accessor("wallBlock")
    Block unity$wall();

    @Accessor("attachmentDirection")
    Direction unity$attached();
}
