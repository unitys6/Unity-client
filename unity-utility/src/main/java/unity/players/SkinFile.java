package unity.players;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import unity.UnityClient;
import unity.core.NotificationManager;
import unity.rendering.pictures.OwnPictures;

/** A skin from a PNG in the pictures folder. One at a time. */
public final class SkinFile {
    private static String name = "";
    private static Identifier id;
    private static boolean thin, loading;
    private static int serial;

    private SkinFile() {}

    /** The real one in this skin, or as it is while there's none. */
    public static PlayerSkin on(PlayerSkin real, String file, PlayerModelType model) {
        if (!file.equals(name) && !loading) load(file);
        if (id == null) return real;
        return new PlayerSkin(new ClientAsset.ResourceTexture(id, id), real.cape(), real.elytra(), model != null ? model : thin ? PlayerModelType.SLIM : PlayerModelType.WIDE, real.secure());
    }

    /** Read again when it's asked for next. */
    public static void changed() {
        name = "";
    }

    private static void load(String file) {
        loading = true;
        UnityClient.get().workers.io(() -> {
            NativeImage made = null;
            String wrong = null;
            try {
                Path path = OwnPictures.folder().resolve(file).normalize();
                if (!path.getParent().equals(OwnPictures.folder().normalize()) || !Files.isRegularFile(path)) throw new IOException("the file is gone");
                if (Files.size(path) > 8 << 20) throw new IOException("it's larger than 8 MB");
                try (InputStream in = Files.newInputStream(path)) {
                    made = skin(NativeImage.read(in));
                }
            } catch (IOException | RuntimeException e) {
                UnityClient.LOG.warn("Can't wear {}: {}", file, e.toString());
                wrong = e instanceof IOException && e.getMessage() != null ? e.getMessage() : "this isn't a PNG";
            }
            NativeImage image = made;
            String problem = wrong;
            UnityClient.mc().execute(() -> {
                loading = false;
                name = file;
                if (id != null) UnityClient.mc().getTextureManager().release(id);
                id = null;
                if (image == null) {
                    UnityClient.get().notifications.post(NotificationManager.Type.ERROR, "Can't wear " + file, problem);
                    return;
                }
                thin = thin(image);
                Identifier made2 = UnityClient.id("skin/" + serial++);
                UnityClient.mc().getTextureManager().register(made2, new DynamicTexture(made2::toString, image));
                id = made2;
            });
        });
    }

    /** As the game wants it: square. Skins from before 1.8 have only one arm and one leg, and get the others from those. */
    static NativeImage skin(NativeImage image) throws IOException {
        int w = image.getWidth(), h = image.getHeight(), k = w / 64;
        if (k < 1 || w % 64 != 0 || h != w && h != w / 2) {
            image.close();
            throw new IOException("a skin has 64 by 64 dots, or that times two, four and so on, and this has " + w + " by " + h);
        }
        if (h == w) return image;
        NativeImage out = new NativeImage(w, w, true);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) out.setPixel(x, y, image.getPixel(x, y));
        image.close();
        // Each face of the leg and the arm, mirrored.
        for (int[] c : new int[][] {{0, 16, 16, 48}, {40, 16, 32, 48}}) {
            for (int[] f : new int[][] {{4, 0, 4, 0, 4, 4}, {8, 0, 8, 0, 4, 4}, {0, 4, 8, 4, 4, 12}, {4, 4, 4, 4, 4, 12}, {8, 4, 0, 4, 4, 12}, {12, 4, 12, 4, 4, 12}}) {
                for (int y = 0; y < f[5] * k; y++) for (int x = 0; x < f[4] * k; x++) out.setPixel((c[2] + f[2]) * k + x, (c[3] + f[3]) * k + y, out.getPixel((c[0] + f[0] + f[4]) * k - 1 - x, (c[1] + f[1]) * k + y));
            }
        }
        return out;
    }

    /** Whether its arms are three wide: then the last two columns where the fourth would be are empty. */
    static boolean thin(NativeImage image) {
        int k = image.getWidth() / 64;
        for (int y = 20 * k; y < 32 * k; y++) for (int x = 54 * k; x < 56 * k; x++) if (image.getPixel(x, y) >>> 24 > 25) return false;
        return true;
    }
}
