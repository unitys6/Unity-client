package unity.rendering.pictures;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.resources.Identifier;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import unity.UnityClient;
import unity.core.NotificationManager;

/** The player's own pictures and animations, in config/unityutility/pictures. Loaded when shown, let go of when not. */
public final class OwnPictures {
    /** Animations are made smaller until all of their pictures together need less than this. */
    private static final long MOST = 96L << 20, LARGEST = 48L << 20;
    private static final int[] SIZES = {64, 128, 192, 256, 384, 512, 768, 1024, 1536, 2048};
    private static final Map<String, OwnPictures> SHOWN = new HashMap<>();
    private static List<String> names = List.of();
    private static long listed;
    private static int serial;

    private final String name;
    /** What's on the graphics card, and the size it was made for. */
    private Identifier id;
    private SmoothTexture texture;
    private List<NativeImage> frames = List.of();
    private int[] ends = {0};
    private int now, wanted;
    private long used, begun;
    private boolean loading, failed;
    private float ratio = 1;

    private OwnPictures(String name) {
        this.name = name;
    }

    public static Path folder() {
        return UnityClient.get().config.folder.resolve("pictures");
    }

    public static boolean usable(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".gif");
    }

    /** What's in the folder, looked up again every other second. */
    public static List<String> names() {
        long time = System.nanoTime();
        if (listed != 0 && time - listed < 2_000_000_000L) return names;
        listed = time;
        try (Stream<Path> files = Files.isDirectory(folder()) ? Files.list(folder()) : Stream.empty()) {
            names = files.filter(Files::isRegularFile).map(f -> f.getFileName().toString()).filter(OwnPictures::usable).sorted(String.CASE_INSENSITIVE_ORDER).limit(300).toList();
        } catch (IOException e) {
            names = List.of();
        }
        return names;
    }

    /** The names with something for none of them in front, to choose from in a setting. */
    public static List<String> orNone(String none) {
        List<String> out = new ArrayList<>(names());
        out.addFirst(none);
        return out;
    }

    /** The folder has changed and is looked at again right away. */
    public static void changed() {
        listed = 0;
        for (OwnPictures p : SHOWN.values()) p.failed = false;
    }

    /** @param pixels how wide or high it's going to be on the screen, whichever is more */
    public static OwnPictures get(String name, float pixels) {
        OwnPictures p = SHOWN.computeIfAbsent(name, OwnPictures::new);
        p.used = System.nanoTime();
        int size = SIZES[SIZES.length - 1];
        for (int s : SIZES) if (s >= pixels) {
            size = s;
            break;
        }
        if (!p.loading && !p.failed && size != p.wanted) p.load(size);
        return p;
    }

    /** Every tick: what hasn't been shown for a while gives its memory back. */
    public static void tick() {
        if (SHOWN.isEmpty()) return;
        long time = System.nanoTime();
        SHOWN.values().removeIf(p -> {
            if (p.loading || time - p.used < 20_000_000_000L) return false;
            p.free();
            return true;
        });
    }

    /** How many animations and pictures are in memory. */
    public static int loaded() {
        return SHOWN.size();
    }

    public boolean ready() {
        return id != null;
    }

    public boolean failed() {
        return failed;
    }

    /** Width over height. */
    public float ratio() {
        return ratio;
    }

    public int frames() {
        return frames.size();
    }

    /** The texture with the picture for this moment on it. */
    public Identifier texture(float speed) {
        if (frames.size() > 1 && speed > 0) {
            int all = ends[ends.length - 1], at = (int) ((long) ((System.nanoTime() - begun) / 1_000_000 * (double) speed) % all), i = 0;
            while (ends[i] <= at) i++;
            if (i != now) {
                now = i;
                RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture.getTexture(), frames.get(i));
            }
        }
        return id;
    }

    public int width() {
        return frames.getFirst().getWidth();
    }

    public int height() {
        return frames.getFirst().getHeight();
    }

    /** The first picture as 0xAARRGGBB, row by row. */
    public int[] pixels() {
        NativeImage image = frames.getFirst();
        int[] out = new int[image.getWidth() * image.getHeight()];
        for (int y = 0, i = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) out[i++] = image.getPixel(x, y);
        return out;
    }

    private void free() {
        if (id != null) UnityClient.mc().getTextureManager().release(id);
        // The first belongs to the texture and went with it.
        for (int i = 1; i < frames.size(); i++) frames.get(i).close();
        frames = List.of();
        id = null;
    }

    private void load(int size) {
        loading = true;
        wanted = size;
        UnityClient.get().workers.io(() -> {
            List<NativeImage> made = new ArrayList<>();
            List<Integer> times = new ArrayList<>();
            float[] shape = {1};
            String wrong = null;
            try {
                Path file = folder().resolve(name).normalize();
                if (!file.getParent().equals(folder().normalize()) || !usable(name)) throw new IOException("it isn't in the folder");
                if (!Files.isRegularFile(file)) throw new IOException("the file is gone");
                if (Files.size(file) > LARGEST) throw new IOException("it's larger than 48 MB");
                read(Files.readAllBytes(file), size, made, times, shape);
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                UnityClient.LOG.warn("Can't show {}: {}", name, e.toString());
                wrong = e instanceof IOException && e.getMessage() != null ? e.getMessage() : "the file is broken";
                made.forEach(NativeImage::close);
                made.clear();
            }
            String problem = wrong;
            UnityClient.mc().execute(() -> {
                loading = false;
                if (problem != null) {
                    failed = true;
                    UnityClient.get().notifications.post(NotificationManager.Type.ERROR, "Can't show " + name, problem);
                    return;
                }
                free();
                frames = made;
                ends = new int[made.size()];
                int sum = 0;
                for (int i = 0; i < ends.length; i++) ends[i] = sum += times.get(i);
                ratio = shape[0];
                now = 0;
                begun = System.nanoTime();
                Identifier made2 = UnityClient.id("own/" + serial++);
                texture = new SmoothTexture(made2::toString, made.getFirst());
                UnityClient.mc().getTextureManager().register(made2, texture);
                id = made2;
            });
        });
    }

    private static void read(byte[] file, int size, List<NativeImage> out, List<Integer> times, float[] shape) throws IOException {
        if (file.length > 3 && file[0] == 'G' && file[1] == 'I' && file[2] == 'F') {
            Gif gif = new Gif(file);
            int count = Math.min(1500, Math.max(1, gif.count()));
            double by = Math.min(1, size / (double) Math.max(gif.width, gif.height));
            by = Math.min(by, Math.sqrt(MOST / 4.0 / count / ((double) gif.width * gif.height)));
            int w = Math.max(1, (int) Math.round(gif.width * by)), h = Math.max(1, (int) Math.round(gif.height * by));
            shape[0] = gif.width / (float) gif.height;
            gif.read((pixels, millis) -> {
                out.add(image(Shrink.to(pixels, gif.width, gif.height, w, h), w, h));
                times.add(millis);
                return out.size() < count;
            });
            return;
        }
        ByteBuffer bytes = MemoryUtil.memAlloc(file.length).put(file).flip();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer x = stack.mallocInt(1), y = stack.mallocInt(1), parts = stack.mallocInt(1);
            // Asked first, since a few bytes can claim to be a picture that fills all of the memory.
            if (!STBImage.stbi_info_from_memory(bytes, x, y, parts)) throw new IOException("this isn't a picture that's known: PNG, JPG and GIF are");
            if ((long) x.get(0) * y.get(0) > 50_000_000) throw new IOException("it has more than 50 million pixels");
            ByteBuffer raw = STBImage.stbi_load_from_memory(bytes, x, y, parts, 4);
            if (raw == null) throw new IOException("the file is broken");
            int w = x.get(0), h = y.get(0);
            int[] pixels = new int[w * h];
            for (int i = 0; i < pixels.length; i++) {
                int c = raw.getInt(i * 4);
                pixels[i] = c & 0xFF00FF00 | (c & 255) << 16 | c >> 16 & 255;
            }
            STBImage.stbi_image_free(raw);
            double by = Math.min(1, size / (double) Math.max(w, h));
            int nw = Math.max(1, (int) Math.round(w * by)), nh = Math.max(1, (int) Math.round(h * by));
            shape[0] = w / (float) h;
            out.add(image(Shrink.to(pixels, w, h, nw, nh), nw, nh));
            times.add(1000);
        } finally {
            MemoryUtil.memFree(bytes);
        }
    }

    private static NativeImage image(int[] argb, int w, int h) {
        NativeImage out = new NativeImage(w, h, false);
        for (int y = 0, i = 0; y < h; y++) for (int x = 0; x < w; x++) out.setPixel(x, y, argb[i++]);
        return out;
    }
}
