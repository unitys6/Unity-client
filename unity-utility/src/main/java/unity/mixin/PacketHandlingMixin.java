package unity.mixin;

import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.UnityClient;

/** For PacketSense: how long the game takes over a packet once it gets to it. Only looks on. */
@Mixin(targets = "net.minecraft.network.PacketProcessor$ListenerAndPacket")
public abstract class PacketHandlingMixin {
    @Shadow @Final private PacketListener listener;
    @Shadow @Final private Packet<?> packet;

    @Inject(method = "handle", at = @At("HEAD"))
    private void unity$before(CallbackInfo ci) {
        if (unity$watched()) UnityClient.get().packets.handling(packet);
    }

    @Inject(method = "handle", at = @At("RETURN"))
    private void unity$after(CallbackInfo ci) {
        if (unity$watched()) UnityClient.get().packets.handled(packet);
    }

    /** The client's own end only: a singleplayer server has a queue like this as well. */
    @Unique
    private boolean unity$watched() {
        return listener.flow() == PacketFlow.CLIENTBOUND && UnityClient.ready() && UnityClient.get().packets.active();
    }
}
