package unity.modules.render;

import com.mojang.authlib.GameProfile;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.renderer.PlayerSkinRenderCache;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.component.ResolvableProfile;
import unity.UnityClient;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.players.SkinFile;
import unity.rendering.pictures.OwnPictures;
import unity.setting.ChoiceSetting;
import unity.setting.ModeSetting;
import unity.setting.Setting;
import unity.setting.TextSetting;

@ModuleInfo(id = "custom-skins", name = "Custom Skins", category = Category.RENDER, icon = "users", since = "2.1", description = "Wear any player's skin by their name, or a PNG of your own. Only you see it: others see your real one.")
public final class CustomSkins extends Module {
    public enum From { PLAYER, PICTURE }
    public enum Arms { AUTO, WIDE, SLIM }

    private static final String NONE = "None";
    private static CustomSkins on;

    private final ModeSetting<From> from = add(new ModeSetting<>("From", "Player: somebody's, which Minecraft fetches from Mojang by their name. Picture: a PNG in config/unityutility/pictures.", From.PLAYER));
    private final TextSetting player = add(Setting.when(() -> from.get() == From.PLAYER, new TextSetting("Player", "Their name.", "", 16)));
    private final ChoiceSetting picture = add(Setting.when(() -> from.get() == From.PICTURE, new ChoiceSetting("Picture", "Drop a skin onto the menu to add it.", NONE, () -> OwnPictures.orNone(NONE).stream().filter(n -> n.equals(NONE) || n.toLowerCase(java.util.Locale.ROOT).endsWith(".png")).toList())));
    private final ModeSetting<Arms> arms = add(new ModeSetting<>("Arms", "Auto goes by the skin.", Arms.AUTO));
    private String typed = "", asked = "";
    private int still;
    private CompletableFuture<Optional<PlayerSkinRenderCache.RenderInfo>> answer;
    private PlayerSkin theirs;

    public CustomSkins() {
        on(Events.Tick.class, e -> {
            if (from.get() != From.PLAYER) return;
            String name = player.get().strip();
            if (!name.equals(typed)) {
                typed = name;
                still = 0;
            }
            // Only once you've stopped typing, or it would ask for every letter.
            if (++still == 15 && !name.equals(asked)) ask(name);
        });
    }

    private void ask(String name) {
        asked = name;
        theirs = null;
        answer = null;
        if (!name.matches("[A-Za-z0-9_]{1,16}")) return;
        var mine = answer = mc.playerSkinRenderCache().lookup(ResolvableProfile.createUnresolved(name));
        mine.whenCompleteAsync((found, wrong) -> {
            // Somebody else's name has been typed since.
            if (answer != mine) return;
            if (wrong != null || found.isEmpty() || found.get().gameProfile().properties().get("textures").isEmpty()) {
                UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "No skin found for " + name, "Mojang knows nobody by that name, or can't be reached");
                return;
            }
            theirs = found.get().playerSkin();
        }, mc);
    }

    /** What a player looks like to you. Asked for a great deal. */
    public static PlayerSkin skin(GameProfile who, PlayerSkin real) {
        CustomSkins me = on;
        return me == null || !me.mine(who) ? real : me.wear(real);
    }

    private boolean mine(GameProfile who) {
        return mc.player != null ? who.id().equals(mc.player.getUUID()) : who.id().equals(mc.getUser().getProfileId());
    }

    private PlayerSkin wear(PlayerSkin real) {
        PlayerModelType model = arms.get() == Arms.AUTO ? null : arms.get() == Arms.SLIM ? PlayerModelType.SLIM : PlayerModelType.WIDE;
        if (from.get() == From.PICTURE) return picture.get().equals(NONE) ? real : SkinFile.on(real, picture.get(), model);
        PlayerSkin s = theirs;
        // Their skin with your cape.
        return s == null ? real : new PlayerSkin(s.body(), real.cape(), real.elytra(), model != null ? model : s.model(), real.secure());
    }

    @Override
    protected void onEnable() {
        on = this;
        asked = "";
        still = 0;
        SkinFile.changed();
    }

    @Override
    protected void onDisable() {
        on = null;
    }
}
