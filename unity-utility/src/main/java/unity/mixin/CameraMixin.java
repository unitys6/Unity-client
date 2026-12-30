package unity.mixin;

import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.rendering.camera.CameraAccess;
import unity.rendering.camera.CameraRig;

/** Lets {@link CameraRig} move the camera once Minecraft has placed it. */
@Mixin(Camera.class)
public abstract class CameraMixin implements CameraAccess {
    @Shadow private boolean detached;

    @Shadow protected abstract void setRotation(float yaw, float pitch);

    @Shadow protected abstract void setPosition(double x, double y, double z);

    @Shadow protected abstract void move(float forward, float up, float left);

    @Shadow private float getMaxZoom(float distance) {
        throw new AssertionError();
    }

    @Inject(method = "setup", at = @At("RETURN"))
    private void unity$placed(Level level, Entity entity, boolean detached, boolean mirrored, float partial, CallbackInfo ci) {
        CameraRig rig = CameraRig.get();
        if (rig != null) rig.place((Camera) (Object) this, partial);
    }

    @Override
    public void unity$place(double x, double y, double z, float yaw, float pitch, boolean away) {
        setRotation(yaw, pitch);
        setPosition(x, y, z);
        detached = away;
    }

    @Override
    public float unity$room(float distance) {
        return getMaxZoom(distance);
    }

    @Override
    public void unity$back(float distance) {
        move(-distance, 0, 0);
    }
}
