package unity.mixin;

import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.UnityClient;

/** Chat lines that start with the command prefix run here and are never sent to the server. */
@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin {
    @Inject(method = "handleChatInput", at = @At("HEAD"), cancellable = true)
    private void unity$runCommand(String line, boolean remember, CallbackInfo ci) {
        String text = line.strip();
        if (!UnityClient.ready() || !UnityClient.get().commands.isCommand(text)) return;
        if (remember) UnityClient.mc().gui.getChat().addRecentChat(text);
        UnityClient.get().commands.run(text);
        ci.cancel();
    }
}
