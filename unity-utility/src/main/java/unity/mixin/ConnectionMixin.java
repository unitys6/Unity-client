package unity.mixin;

import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.UnityClient;
import unity.events.Events;

/**
 * Read-only taps on the connection, for the diagnostics. Packets are never changed, delayed, dropped or
 * added here. Only the client's own end counts, not a singleplayer server's.
 */
@Mixin(Connection.class)
public abstract class ConnectionMixin {
    @Shadow public abstract PacketFlow getReceiving();

    @Inject(method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"))
    private void unity$received(ChannelHandlerContext context, Packet<?> packet, CallbackInfo ci) {
        if (watched(Events.PacketIn.class)) UnityClient.get().events.post(new Events.PacketIn(packet, System.nanoTime()));
    }

    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;Z)V", at = @At("HEAD"))
    private void unity$sent(Packet<?> packet, ChannelFutureListener listener, boolean flush, CallbackInfo ci) {
        if (watched(Events.PacketOut.class)) UnityClient.get().events.post(new Events.PacketOut(packet, System.nanoTime()));
    }

    private boolean watched(Class<?> type) {
        return UnityClient.ready() && getReceiving() == PacketFlow.CLIENTBOUND && UnityClient.get().events.hasListeners(type);
    }
}
