package unity.mixin;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.UnityClient;

@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
    @Inject(method = "keyPress", at = @At("HEAD"))
    private void unity$keybinds(long window, int action, KeyEvent event, CallbackInfo ci) {
        if (UnityClient.ready() && window == UnityClient.mc().getWindow().handle()) UnityClient.get().keybinds.input(event.key(), action);
    }
}
