package unity.rendering;

import com.mojang.blaze3d.platform.NativeImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Screenshot;
import unity.UnityClient;
import unity.core.EventManager;
import unity.events.Events;

/** Pictures of what you see, without the HUD, scaled down and saved as PNG away from the game's thread. */
public final class Snapshot {
    /** So many ticks without a frame, with the HUD hidden for instance, and there's no picture. */
    private static final int PATIENCE = 40;

    private static final class Wanted {
        final Path to;
        final int width;
        final Consumer<Boolean> then;
        int waited;

        Wanted(Path to, int width, Consumer<Boolean> then) {
            this.to = to;
            this.width = width;
            this.then = then;
        }
    }

    private static final List<Wanted> WANTED = new ArrayList<>();

    private Snapshot() {}

    public static void start(EventManager events) {
        // The world is drawn by now, and nothing over it yet.
        events.on(Events.HudRender.class, e -> {
            if (WANTED.isEmpty()) return;
            List<Wanted> now = List.copyOf(WANTED);
            WANTED.clear();
            Screenshot.takeScreenshot(UnityClient.mc().getMainRenderTarget(), full -> UnityClient.get().workers.io(() -> {
                try (full) {
                    for (Wanted w : now) save(full, w);
                }
            }));
        });
        events.on(Events.Tick.class, e -> WANTED.removeIf(w -> {
            if (++w.waited <= PATIENCE) return false;
            w.then.accept(false);
            return true;
        }));
        events.on(Events.WorldChange.class, e -> {
            List<Wanted> late = List.copyOf(WANTED);
            WANTED.clear();
            late.forEach(w -> w.then.accept(false));
        });
    }

    /**
     * Takes one with the next frame.
     *
     * @param width at the most, in pixels
     * @param then  on the client thread, with whether there is one
     */
    public static void take(Path to, int width, Consumer<Boolean> then) {
        WANTED.add(new Wanted(to, width, then));
    }

    private static void save(NativeImage full, Wanted w) {
        boolean done = false;
        double k = Math.min(1, w.width / (double) full.getWidth());
        try {
            Files.createDirectories(w.to.getParent());
            if (k == 1) {
                full.writeToFile(w.to);
            } else try (NativeImage small = new NativeImage(Math.max(1, (int) Math.round(full.getWidth() * k)), Math.max(1, (int) Math.round(full.getHeight() * k)), false)) {
                full.resizeSubRectTo(0, 0, full.getWidth(), full.getHeight(), small);
                small.writeToFile(w.to);
            }
            done = true;
        } catch (Exception error) {
            UnityClient.LOG.warn("Couldn't save a picture", error);
        }
        boolean there = done;
        UnityClient.mc().execute(() -> w.then.accept(there));
    }
}
