package unity.players;

import com.mojang.authlib.GameProfile;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.util.Util;
import unity.UnityClient;
import unity.modules.render.CustomSkins;
import unity.modules.utility.NameHider;

/** The player's own skin, also before a world is entered. */
public final class OwnSkin {
    private static boolean asked;
    private static volatile GameProfile profile;
    private static volatile Supplier<PlayerSkin> lookup;

    private OwnSkin() {}

    /** The default one until the real one has arrived. */
    public static PlayerSkin get() {
        Minecraft mc = UnityClient.mc();
        if (mc.player != null) return mc.player.getSkin();
        if (!asked) {
            asked = true;
            // Asking for the profile waits for Mojang's answer, which mustn't hold up the game.
            CompletableFuture.supplyAsync(mc::getGameProfile, Util.nonCriticalIoPool()).thenAcceptAsync(p -> {
                lookup = mc.getSkinManager().createLookup(p, false);
                profile = p;
            }, mc);
        }
        GameProfile p = profile;
        PlayerSkin real = p == null ? DefaultPlayerSkin.get(mc.getUser().getProfileId()) : lookup.get();
        return p == null ? real : NameHider.skin(p, CustomSkins.skin(p, real));
    }
}
