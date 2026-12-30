package unity.gui.components;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import unity.UnityClient;
import unity.gui.themes.Theme;
import unity.rendering.fonts.Face;

/** Pictures from disk on a page: read and scaled down away from the game's thread, and let go of with the page. */
public final class Pictures {
    private static final class Loaded {
        Identifier id;
        int width, height;
        boolean failed;
    }

    private static int serial;
    private final Map<Path, Loaded> all = new HashMap<>();
    private final int largest;
    private int session;

    /** @param largest how wide they're kept, in pixels */
    public Pictures(int largest) {
        this.largest = largest;
    }

    public void close() {
        session++;
        all.values().forEach(t -> {
            if (t.id != null) UnityClient.mc().getTextureManager().release(t.id);
        });
        all.clear();
    }

    private Loaded get(Path file) {
        Loaded known = all.get(file);
        if (known != null) return known;
        Loaded out = new Loaded();
        all.put(file, out);
        int asked = session;
        UnityClient.get().workers.io(() -> {
            NativeImage small = null;
            try (InputStream in = Files.newInputStream(file); NativeImage full = NativeImage.read(in)) {
                float k = Math.min(1, largest / (float) full.getWidth());
                small = new NativeImage(Math.max(1, Math.round(full.getWidth() * k)), Math.max(1, Math.round(full.getHeight() * k)), false);
                full.resizeSubRectTo(0, 0, full.getWidth(), full.getHeight(), small);
            } catch (IOException | RuntimeException e) {
                UnityClient.LOG.warn("Couldn't read {}", file.getFileName(), e);
            }
            NativeImage image = small;
            UnityClient.mc().execute(() -> {
                if (image == null) {
                    out.failed = true;
                } else if (asked != session) {
                    image.close();
                } else {
                    out.width = image.getWidth();
                    out.height = image.getHeight();
                    Identifier id = UnityClient.id("picture/" + serial++);
                    UnityClient.mc().getTextureManager().register(id, new DynamicTexture(id::toString, image));
                    out.id = id;
                }
            });
        });
        return out;
    }

    /** Fills the box with it, cut at the sides that are too long. {@code file} may be null for none. */
    public void fill(Ui ui, Path file, float x, float y, float w, float h) {
        ui.c.rect(x, y, w, h, 4, Theme.alpha(Theme.background(), 0xC0));
        Loaded t = file == null ? null : get(file);
        if (t == null || t.id == null) {
            if (t == null) ui.c.icon("image", x + w / 2, y + h / 2, Math.min(14, h * 0.4f), Theme.disabled());
            else if (t.failed) ui.c.textCentered(Face.REGULAR, 7.5f, "Can't be read", x + w / 2, y + h / 2, Theme.text2());
            else ui.waiting(x + w / 2, y + h / 2, 5);
            return;
        }
        float k = Math.max(w / t.width, h / t.height);
        int uw = Math.min(t.width, Math.round(w / k)), vh = Math.min(t.height, Math.round(h / k));
        ui.c.image(t.id, x, y, w, h, (t.width - uw) / 2f, (t.height - vh) / 2f, uw, vh, t.width, t.height, -1);
    }
}
