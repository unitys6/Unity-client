package unity.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.SpriteContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The picture of a block's side, for drawing it in a preview. Only read. */
@Mixin(SpriteContents.class)
public interface SpriteImageAccessor {
    @Accessor("originalImage")
    NativeImage unity$image();
}
