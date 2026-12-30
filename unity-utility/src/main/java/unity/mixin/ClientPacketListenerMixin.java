package unity.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.BitSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.PacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData;
import net.minecraft.network.protocol.game.ClientboundPlayerRotationPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.UnityClient;
import unity.events.Events;

/** Watches what the server does to the player. Nothing here changes how a packet is handled. */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    @WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;setValuesFromPositionPacket(Lnet/minecraft/world/entity/PositionMoveRotation;Ljava/util/Set;Lnet/minecraft/world/entity/Entity;Z)Z"))
    private boolean unity$correction(PositionMoveRotation change, Set<Relative> relatives, Entity player, boolean lerp, Operation<Boolean> original) {
        Vec3 before = player.position();
        boolean result = original.call(change, relatives, player, lerp);
        if (UnityClient.ready()) UnityClient.get().events.post(new Events.Correction(before, player.position()));
        return result;
    }

    @Inject(method = "handleRotatePlayer", at = @At("TAIL"))
    private void unity$rotation(ClientboundPlayerRotationPacket packet, CallbackInfo ci) {
        if (UnityClient.ready()) UnityClient.get().events.post(new Events.ServerRotation(packet.yRot(), packet.xRot()));
    }

    @Inject(method = "handleAddEntity", at = @At("TAIL"))
    private void unity$arrived(ClientboundAddEntityPacket packet, CallbackInfo ci) {
        if (!UnityClient.ready() || !UnityClient.get().events.hasListeners(Events.EntityArrived.class)) return;
        Entity entity = UnityClient.mc().level.getEntity(packet.getId());
        if (entity != null) UnityClient.get().events.post(new Events.EntityArrived(entity));
    }

    @Inject(method = "handleSetEntityMotion", at = @At("HEAD"))
    private void unity$knockback(ClientboundSetEntityMotionPacket packet, CallbackInfo ci) {
        Minecraft mc = UnityClient.mc();
        // HEAD runs twice: once on the network thread, which only queues it for this one.
        if (!mc.isSameThread() || !UnityClient.ready() || mc.player == null || packet.getId() != mc.player.getId()) return;
        UnityClient.get().events.post(new Events.Knockback(mc.player.getDeltaMovement(), packet.getMovement()));
    }

    /** For PacketSense: packets that come tied together are timed one by one. */
    @WrapOperation(method = "handleBundlePacket", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/Packet;handle(Lnet/minecraft/network/PacketListener;)V"))
    private void unity$bundled(Packet<?> packet, PacketListener listener, Operation<Void> original) {
        boolean watched = UnityClient.ready() && UnityClient.get().packets.active();
        if (watched) UnityClient.get().packets.handling(packet);
        original.call(packet, listener);
        if (watched) UnityClient.get().packets.handled(packet);
    }

    /** Light waits in a line of its own, some frames behind the blocks. This is where it has arrived. */
    @Inject(method = "applyLightData", at = @At("TAIL"))
    private void unity$light(int x, int z, ClientboundLightUpdatePacketData data, boolean update, CallbackInfo ci) {
        if (!UnityClient.ready()) return;
        BitSet sections = (BitSet) data.getBlockYMask().clone(), sky = (BitSet) data.getSkyYMask().clone();
        sections.or(data.getEmptyBlockYMask());
        sky.or(data.getEmptySkyYMask());
        UnityClient.get().events.post(new Events.LightArrived(x, z, sections, sky, data, update));
        if (update && !sections.isEmpty()) UnityClient.get().events.post(new Events.LightChange(x, z, sections));
    }

    @Inject(method = "handleSystemChat", at = @At("HEAD"))
    private void unity$message(ClientboundSystemChatPacket packet, CallbackInfo ci) {
        if (!UnityClient.mc().isSameThread() || !UnityClient.ready()) return;
        UnityClient.get().events.post(new Events.ServerMessage(packet.content().getString()));
        if (!(packet.content().getContents() instanceof TranslatableContents t) || !t.getKey().equals("commands.seed.success") || t.getArgs().length == 0) return;
        String said = (t.getArgs()[0] instanceof Component c ? c.getString() : String.valueOf(t.getArgs()[0])).replaceAll("[^0-9-]", "");
        if (said.matches("-?[0-9]{1,19}")) UnityClient.get().events.post(new Events.SeedTold(new java.math.BigInteger(said).longValue()));
    }
}
