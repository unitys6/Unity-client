package unity.mixin;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import unity.travel.View;

/** What modules turned your view by is drawn smoothly between ticks. The mouse is as direct as ever. */
@Mixin(LocalPlayer.class)
public abstract class ViewMixin {
    @Inject(method = "getViewYRot", at = @At("RETURN"), cancellable = true)
    private void unity$yaw(float partial, CallbackInfoReturnable<Float> cir) {
        LocalPlayer me = (LocalPlayer) (Object) this;
        float back = me.isPassenger() ? 0 : View.yaw(me, partial);
        if (back != 0) cir.setReturnValue(cir.getReturnValueF() - back);
    }

    @Inject(method = "getViewXRot", at = @At("RETURN"), cancellable = true)
    private void unity$pitch(float partial, CallbackInfoReturnable<Float> cir) {
        float back = View.pitch((LocalPlayer) (Object) this, partial);
        if (back != 0) cir.setReturnValue(cir.getReturnValueF() - back);
    }
}
