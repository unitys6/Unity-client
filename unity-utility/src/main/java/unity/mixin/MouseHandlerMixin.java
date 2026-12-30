package unity.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.UnityClient;
import unity.core.Keybind;
import unity.events.Events;
import unity.rendering.camera.CameraRig;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Inject(method = "onButton", at = @At("HEAD"))
    private void unity$buttons(long window, MouseButtonInfo button, int action, CallbackInfo ci) {
        if (!UnityClient.ready() || window != UnityClient.mc().getWindow().handle()) return;
        if (action == 1 && UnityClient.mc().screen == null) UnityClient.get().events.post(new Events.Click(button.button(), System.nanoTime()));
        UnityClient.get().keybinds.input(Keybind.MOUSE + button.button(), action);
    }

    /** Freecam and freelook turn the camera instead of the player, zoom turns more slowly. */
    @WrapOperation(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
    private void unity$turn(LocalPlayer player, double x, double y, Operation<Void> original, double seconds) {
        CameraRig rig = CameraRig.get();
        if (rig == null) original.call(player, x, y);
        else rig.turn(x, y, seconds, (dx, dy) -> original.call(player, dx, dy));
    }

    @Inject(method = "onScroll", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/ScrollWheelHandler;onMouseScroll(DD)Lorg/joml/Vector2i;"), cancellable = true)
    private void unity$wheel(long window, double x, double y, CallbackInfo ci) {
        CameraRig rig = CameraRig.get();
        if (rig != null && rig.scroll(y)) ci.cancel();
    }
}
