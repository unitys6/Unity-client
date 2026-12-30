package unity.mixin;

import com.mojang.brigadier.suggestion.Suggestions;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.UnityClient;

/** Tab completion for Unity's commands, in Minecraft's own suggestion list. */
@Mixin(CommandSuggestions.class)
public abstract class CommandSuggestionsMixin {
    @Shadow @Final EditBox input;
    @Shadow @Final private List<FormattedCharSequence> commandUsage;
    @Shadow private CompletableFuture<Suggestions> pendingSuggestions;
    @Shadow boolean keepSuggestions;

    @Shadow public abstract void showSuggestions(boolean narrate);

    @Inject(method = "updateCommandInfo", at = @At("TAIL"))
    private void unity$suggest(CallbackInfo ci) {
        if (!UnityClient.ready() || keepSuggestions || !UnityClient.get().commands.isCommand(input.getValue())) return;
        commandUsage.clear();
        pendingSuggestions = CompletableFuture.completedFuture(UnityClient.get().commands.suggest(input.getValue(), input.getCursorPosition()));
        showSuggestions(false);
    }
}
