package unity.players;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import unity.UnityClient;
import unity.rendering.pictures.Painted;
import unity.rendering.pictures.Painted.Pixels;

/** The glass that Glass Skin puts in the place of a skin and of armour. */
public final class GlassLook {
    /** @param armor the texture of a piece of armour, or null for the skin itself */
    private record Key(Identifier armor, boolean slim, int tint, int clear, int shine, int packs) {}

    private static final Painted<Key> PAINTED = new Painted<>("glass", 32, GlassLook::paint);
    /** What was painted as a skin, to know a figure of glass again. */
    private static final Set<Identifier> SKINS = new HashSet<>();

    private GlassLook() {}

    /** @param clear in percent, like {@code shine} */
    public static Identifier skin(boolean slim, int tint, int clear, int shine) {
        Identifier id = PAINTED.now(new Key(null, slim, tint, clear, shine, 0));
        if (SKINS.size() > 200) SKINS.clear();
        SKINS.add(id);
        return id;
    }

    public static PlayerSkin of(PlayerSkin skin, int tint, int clear, int shine) {
        Identifier id = skin(skin.model() == PlayerModelType.SLIM, tint, clear, shine);
        return new PlayerSkin(new ClientAsset.ResourceTexture(id, id), skin.cape(), skin.elytra(), skin.model(), skin.secure());
    }

    public static boolean is(PlayerSkin skin) {
        return skin != null && SKINS.contains(skin.body().texturePath());
    }

    public static Identifier armor(Identifier texture, int tint, int clear, int shine) {
        return PAINTED.now(new Key(texture, false, tint, clear, shine, UnityClient.mc().getResourcePackRepository().getSelectedIds().hashCode()));
    }

    private static Pixels paint(Key k) {
        if (k.armor == null) return GlassArt.skin(k.slim, k.tint, k.clear / 100.0, k.shine / 100.0);
        try (InputStream in = UnityClient.mc().getResourceManager().open(k.armor); NativeImage image = NativeImage.read(in)) {
            int w = image.getWidth(), h = image.getHeight();
            int[] argb = new int[w * h];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) argb[y * w + x] = image.getPixel(x, y);
            return GlassArt.armor(w, h, argb, k.tint, k.clear / 100.0, k.shine / 100.0);
        } catch (IOException e) {
            UnityClient.LOG.warn("Can't read {}", k.armor, e);
            return new Pixels(1, 1, new int[1]);
        }
    }
}
