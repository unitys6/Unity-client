package unity.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import unity.rendering.camera.CameraRig;
import unity.rendering.camera.KeepGoing;
import unity.utils.Behind;

/** Freecam: clicks don't reach a world your body sees and you don't. */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Shadow
    protected int missTime;
    @Shadow
    private int rightClickDelay;
    @Shadow
    public LocalPlayer player;

    @Shadow
    private void continueAttack(boolean down) {}

    @Shadow
    private void startUseItem() {}

    /** Minecraft leaves its keys alone while a window is open. The ones Unity presses go on behind some. */
    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;tick()V"))
    private void unity$behind(CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (player == null || mc.gameMode == null || mc.getOverlay() != null || !Behind.open()) return;
        missTime = 0;
        for (int i = 0; i < 9; i++) while (mc.options.keyHotbarSlots[i].consumeClick()) player.getInventory().setSelectedSlot(i);
        while (mc.options.keyUse.consumeClick()) startUseItem();
        if (mc.options.keyUse.isDown() && rightClickDelay == 0 && !player.isUsingItem()) startUseItem();
        continueAttack(mc.options.keyAttack.isDown());
    }

    private static boolean unity$handsOff() {
        CameraRig rig = CameraRig.get();
        return rig != null && rig.handsOff();
    }

    /** The button was down when the camera left, and stays down. */
    private static boolean unity$kept(KeepGoing.Key key) {
        return CameraRig.get().keeps(key);
    }

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void unity$noAttack(CallbackInfoReturnable<Boolean> cir) {
        if (unity$handsOff()) cir.setReturnValue(false);
    }

    /** As if the button were up, so a block that's being mined is let go properly. */
    @ModifyVariable(method = "continueAttack", at = @At("HEAD"), argsOnly = true)
    private boolean unity$noMining(boolean down) {
        return down && (!unity$handsOff() || unity$kept(KeepGoing.Key.ATTACK));
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void unity$noUse(CallbackInfo ci) {
        if (unity$handsOff() && !unity$kept(KeepGoing.Key.USE)) ci.cancel();
    }

    @Inject(method = "pickBlock", at = @At("HEAD"), cancellable = true)
    private void unity$noPick(CallbackInfo ci) {
        if (unity$handsOff()) ci.cancel();
    }
}
