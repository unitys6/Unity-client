package unity.mixin;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import unity.UnityClient;
import unity.events.Events;
import unity.modules.player.SpeedMine;

@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin {
    @Inject(method = "attack", at = @At("HEAD"))
    private void unity$attack(Player player, Entity target, CallbackInfo ci) {
        if (UnityClient.ready()) UnityClient.get().events.post(new Events.Attack(target));
    }

    @Inject(method = "startDestroyBlock", at = @At("HEAD"))
    private void unity$startBreaking(BlockPos pos, Direction side, CallbackInfoReturnable<Boolean> cir) {
        if (!UnityClient.ready()) return;
        UnityClient.get().events.post(new Events.BlockHit(pos));
        // Minecraft tells the server about the hit first and about another tool after it. A block that breaks at once would be broken with the old one there, and come back.
        ensureHasSentCarriedItem();
    }

    @Shadow private int destroyDelay;

    // Vanilla sets five only on completion or in creative. Leave existing countdowns alone.
    @Inject(method = "continueDestroyBlock", at = @At("RETURN"))
    private void unity$afterMining(BlockPos pos, Direction side, CallbackInfoReturnable<Boolean> cir) {
        if (destroyDelay != 5 || !UnityClient.ready()) return;
        var player = UnityClient.mc().player;
        if (player == null || player.isCreative() || player.isSpectator()) return;
        SpeedMine mine = UnityClient.get().modules.get(SpeedMine.class);
        if (mine != null && mine.isEnabled()) destroyDelay = mine.pauseTicks();
    }

    @Shadow
    private void ensureHasSentCarriedItem() {}
}
