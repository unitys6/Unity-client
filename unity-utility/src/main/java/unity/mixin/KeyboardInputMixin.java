package unity.mixin;

import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.rendering.camera.CameraRig;

/** Freecam: while your keys fly the camera, your body gets no input and stands there, or goes on with what it was doing. */
@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin extends ClientInput {
    @Inject(method = "tick", at = @At("RETURN"))
    private void unity$still(CallbackInfo ci) {
        CameraRig rig = CameraRig.get();
        if (rig == null || !rig.still()) return;
        Input kept = rig.body().input();
        if (kept != null) {
            keyPresses = kept;
            moveVector = unity.rendering.camera.KeepGoing.direction(kept);
            return;
        }
        keyPresses = new Input(false, false, false, false, false, rig.sneaking(), false);
        moveVector = Vec2.ZERO;
    }
}
