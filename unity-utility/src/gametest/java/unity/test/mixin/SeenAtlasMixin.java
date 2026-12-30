package unity.test.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.rendering.fonts.FontAtlas;
import unity.test.Seen;

/** The same for Unity's own letters, where they're drawn and not where they're only measured. */
@Mixin(value = Canvas.class, remap = false)
abstract class SeenAtlasMixin {
    @Inject(method = {"text", "spaced"}, at = @At("HEAD"))
    private void test$line(CallbackInfoReturnable<Float> cir) {
        Seen.line();
    }

    @WrapOperation(method = {"text", "spaced"}, at = @At(value = "INVOKE", target = "Lunity/rendering/fonts/FontAtlas;glyph(Lunity/rendering/fonts/Face;I)Lunity/rendering/fonts/FontAtlas$Glyph;"))
    private FontAtlas.Glyph test$letter(FontAtlas atlas, Face face, int c, Operation<FontAtlas.Glyph> original) {
        Seen.letter(c);
        return original.call(atlas, face, c);
    }
}
