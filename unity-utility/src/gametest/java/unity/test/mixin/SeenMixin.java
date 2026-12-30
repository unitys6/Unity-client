package unity.test.mixin;

import net.minecraft.network.chat.Style;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import unity.test.Seen;

/** Listens where Minecraft turns letters into pictures. */
@Mixin(targets = "net.minecraft.client.gui.Font$PreparedTextBuilder")
abstract class SeenMixin {
    @Inject(method = "<init>(Lnet/minecraft/client/gui/Font;FFIIZZ)V", at = @At("TAIL"))
    private void test$line(CallbackInfo ci) {
        Seen.line();
    }

    @Inject(method = "accept(ILnet/minecraft/network/chat/Style;I)Z", at = @At("HEAD"))
    private void test$letter(int i, Style style, int c, CallbackInfoReturnable<Boolean> cir) {
        Seen.letter(c);
    }
}
