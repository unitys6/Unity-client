package unity.rendering.pictures;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import java.util.function.Supplier;
import net.minecraft.client.renderer.texture.DynamicTexture;

/** A texture that's blended between its dots, unlike Minecraft's own. */
public final class SmoothTexture extends DynamicTexture {
    public SmoothTexture(Supplier<String> label, NativeImage image) {
        super(label, image);
        sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
    }
}
