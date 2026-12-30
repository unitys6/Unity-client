package unity.rendering.effects;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector4f;
import unity.rendering.Projector;

/** Mirrors the picture in every surface of it that lies flat. Runs once the world is drawn, while its depth is still there. */
public final class MirrorPass {
    private static final RenderPipeline MIRROR = Passes.pipeline("mirror", "mirror").withSampler("InSampler").withSampler("DepthSampler").build();
    private static TextureTarget copy;

    private MirrorPass() {}

    /**
     * @param strength how clear the reflection is, 0 to 1
     * @param dark     how much darker wet ground is, 0 to 1
     * @param ripples  how much it moves, 0 for a mirror
     * @param sky      the colour of the sky where it isn't on the screen, as 0xRRGGBB, or -1 under a roof
     */
    public static void apply(float strength, float dark, float ripples, int sky, float seconds) {
        RenderTarget main = Passes.main();
        copy = Passes.target(copy, "Unity mirror", main.width, main.height);
        RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(main.getColorTexture(), copy.getColorTexture(), 0, 0, 0, 0, 0, main.width, main.height);
        Vec3 at = Projector.camera();
        // The waves repeat, and small numbers keep them exact far from the middle of the world.
        Vector3f where = new Vector3f(seconds, (float) (at.x % 6283.1853), (float) (at.z % 6283.1853));
        Passes.run(MIRROR, main.getColorTextureView(), Passes.numbers(Projector.back(), new Vector4f(strength, dark, ripples, sky), where, Projector.matrix()),
            new Passes.In("InSampler", copy.getColorTextureView(), true), new Passes.In("DepthSampler", main.getDepthTextureView(), false));
    }
}
