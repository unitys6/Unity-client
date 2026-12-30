package unity.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import unity.modules.utility.NameHider;

/** Name Hider: what's drawn and how wide it is, in the one place that all of Minecraft's text goes through. */
@Mixin(Font.class)
public abstract class FontMixin {
    @ModifyVariable(method = {"prepareText(Ljava/lang/String;FFIZI)Lnet/minecraft/client/gui/Font$PreparedText;", "width(Ljava/lang/String;)I"}, at = @At("HEAD"), argsOnly = true)
    private String unity$name(String text) {
        return NameHider.shown(text);
    }

    @ModifyVariable(method = {"prepareText(Lnet/minecraft/util/FormattedCharSequence;FFIZZI)Lnet/minecraft/client/gui/Font$PreparedText;", "drawInBatch8xOutline", "width(Lnet/minecraft/util/FormattedCharSequence;)I"}, at = @At("HEAD"), argsOnly = true)
    private FormattedCharSequence unity$name(FormattedCharSequence text) {
        return NameHider.shown(text);
    }

    @Inject(method = "width(Lnet/minecraft/network/chat/FormattedText;)I", at = @At("HEAD"), cancellable = true)
    private void unity$width(FormattedText text, CallbackInfoReturnable<Integer> cir) {
        if (NameHider.active()) cir.setReturnValue(((Font) (Object) this).width(Language.getInstance().getVisualOrder(text)));
    }
}
