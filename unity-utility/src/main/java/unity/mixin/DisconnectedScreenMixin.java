package unity.mixin;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.UnityClient;
import unity.modules.utility.AutoReconnect;

/** Auto Reconnect's button, under the ones Minecraft has there. */
@Mixin(DisconnectedScreen.class)
public abstract class DisconnectedScreenMixin extends Screen {
    @Shadow
    @Final
    private DisconnectionDetails details;
    @Shadow
    @Final
    private LinearLayout layout;

    private DisconnectedScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void unity$again(CallbackInfo ci) {
        if (!UnityClient.ready()) return;
        int y = Math.min(layout.getY() + layout.getHeight() + 2, height - 22);
        Button button = UnityClient.get().modules.get(AutoReconnect.class).lost(title.getString() + " " + details.reason().getString(), width / 2 - 100, y, 200);
        if (button != null) addRenderableWidget(button);
    }

    @Inject(method = "repositionElements", at = @At("TAIL"))
    private void unity$place(CallbackInfo ci) {
        int y = Math.min(layout.getY() + layout.getHeight() + 2, height - 22);
        for (var child : children()) if (child instanceof Button b && UnityClient.ready() && UnityClient.get().modules.get(AutoReconnect.class).owns(b)) b.setPosition(width / 2 - 100, y);
    }

    @Override
    public void tick() {
        if (UnityClient.ready()) UnityClient.get().modules.get(AutoReconnect.class).tick();
    }

    @Override
    public void removed() {
        if (UnityClient.ready()) UnityClient.get().modules.get(AutoReconnect.class).closed();
    }
}
