package unity.mixin;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import unity.modules.render.CustomSkins;
import unity.modules.utility.NameHider;

/** Custom Skins, and Name Hider: faces give a name away, too. */
@Mixin(PlayerInfo.class)
public abstract class PlayerInfoMixin {
    @Shadow
    @Final
    private GameProfile profile;

    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void unity$skin(CallbackInfoReturnable<PlayerSkin> cir) {
        PlayerSkin shown = NameHider.skin(profile, CustomSkins.skin(profile, cir.getReturnValue()));
        if (shown != cir.getReturnValue()) cir.setReturnValue(shown);
    }
}
