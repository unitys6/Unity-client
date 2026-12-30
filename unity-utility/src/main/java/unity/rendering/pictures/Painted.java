package unity.rendering.pictures;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.resources.Identifier;
import unity.UnityClient;

/** Pictures that are worked out beside the game the first time they're wanted. The last few are kept. */
public final class Painted<K> {
    /** Colours as 0xAARRGGBB, line by line. */
    public record Pixels(int width, int height, int[] argb) {}

    private static int serial;

    private final String folder;
    private final int most;
    private final Function<K, Pixels> painter;
    private final Map<K, Identifier> done = new LinkedHashMap<>(16, 0.75f, true);
    private K painting;

    public Painted(String folder, int most, Function<K, Pixels> painter) {
        this.folder = folder;
        this.most = most;
        this.painter = painter;
    }

    /** The picture, or null while it's being painted. */
    public Identifier get(K wish) {
        Identifier id = done.get(wish);
        if (id == null && painting == null) {
            painting = wish;
            UnityClient.get().workers.analysis(() -> {
                Pixels pixels = painter.apply(wish);
                UnityClient.mc().execute(() -> {
                    painting = null;
                    keep(wish, pixels);
                });
            });
        }
        return id;
    }

    /** The one used last that would do in its place, or null. */
    public Identifier like(Predicate<K> alike) {
        Identifier found = null;
        for (var e : done.entrySet()) if (alike.test(e.getKey())) found = e.getValue();
        return found;
    }

    /** Painted at once, for small ones. */
    public Identifier now(K wish) {
        Identifier id = done.get(wish);
        return id != null ? id : keep(wish, painter.apply(wish));
    }

    private Identifier keep(K wish, Pixels pixels) {
        NativeImage image = new NativeImage(pixels.width, pixels.height, false);
        for (int y = 0, i = 0; y < pixels.height; y++) for (int x = 0; x < pixels.width; x++) image.setPixel(x, y, pixels.argb[i++]);
        Identifier id = UnityClient.id(folder + "/" + serial++);
        UnityClient.mc().getTextureManager().register(id, new SmoothTexture(id::toString, image));
        done.put(wish, id);
        Iterator<Identifier> old = done.values().iterator();
        while (done.size() > most && old.hasNext()) {
            UnityClient.mc().getTextureManager().release(old.next());
            old.remove();
        }
        return id;
    }
}
