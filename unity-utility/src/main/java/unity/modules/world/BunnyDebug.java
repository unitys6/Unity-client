package unity.modules.world;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.util.Util;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;
import unity.UnityClient;
import unity.core.CommandManager;
import unity.core.Keybind;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.networking.sense.PacketTape;
import unity.rendering.Bunny;
import unity.rendering.WorldCanvas;
import unity.setting.*;
import unity.utils.Format;

/**
 * Whatever {@link ChunkSleuth} makes out as sus gets a bunny the size of a house. It also writes down what the server
 * sends, see {@link PacketTape}. Neither finds anything by itself.
 */
@ModuleInfo(id = "bunny-debug", name = "Bunny Debug", category = Category.WORLD, icon = "rabbit", since = "2.5", enabled = true, description = "Records what the server sends with one key, into a file you can send on. A giant bunny on every sus chunk, if you want one.")
public final class BunnyDebug extends Module {
    /** Where one stands: the middle of the chunk that says the most, just above its square. */
    public record Spot(double x, double y, double z) {}

    /** More than that at once is a zoo. */
    private static final int MOST = 24;
    private static final long MEGABYTE = 1 << 20;

    private final KeySetting record = add(new KeySetting("Record packets", "Starts writing down what the server sends, and stops again. Coordinates are in the file. Chat, names, signs and the server's address are not.", GLFW.GLFW_KEY_F8, this::press));
    private final ActionSetting folder = add(new ActionSetting("Recordings", "The folder the files are in.", "Open folder", () -> Util.getPlatform().openPath(folder())));
    private final NumberSetting minutes = add(new NumberSetting("Stop after", "It also stops when you leave the server or turn this off.", 10, 1, 60, 1, " min"));
    private final NumberSetting most = add(new NumberSetting("Largest file", "It stops once it's this big. The land takes nearly all of it.", 25, 5, 200, 5, " MB"));
    private final BoolSetting show = add(new BoolSetting("Bunnies", "A giant bunny hops on every sus chunk.", false));
    private final NumberSetting size = add(Setting.when(show::get, new NumberSetting("Size", "How long each one is.", 12, 2, 40, 1, " blocks")));
    private final ColorSetting fur = add(Setting.when(show::get, new ColorSetting("Fur", "Its colour, and how much shows through it.", 0xF2FF5A68)));
    private final BoolSetting hop = add(Setting.when(show::get, new BoolSetting("Hop", "Off, they sit still.", true)));
    private final BoolSetting watch = add(Setting.when(show::get, new BoolSetting("Look at you", "They turn their nose to where you are.", true)));
    private final BoolSetting walls = add(Setting.when(show::get, new BoolSetting("Through walls", "Also seen through hills and from underground.", true)));
    private final long started = System.nanoTime();
    /** Written to by the network thread. */
    private volatile PacketTape tape;
    private Vec3 told;

    public BunnyDebug() {
        on(Events.PacketIn.class, e -> {
            PacketTape to = tape;
            if (to != null) to.take(e.packet(), e.nanos());
        });
        on(Events.Tick.class, e -> tick());
        on(Events.WorldRender.class, e -> {
            List<Spot> all = spots();
            if (all.isEmpty()) return;
            WorldCanvas c = e.canvas();
            Vec3 eye = c.eyes();
            if (all.size() > 1) {
                all = new ArrayList<>(all);
                all.sort(Comparator.comparingDouble((Spot s) -> eye.distanceToSqr(s.x, s.y, s.z)).reversed());
                if (all.size() > MOST) all = all.subList(all.size() - MOST, all.size());
            }
            boolean opaque = !walls.get();
            if (opaque) c.bodies();
            else c.throughWalls(true);
            double now = (System.nanoTime() - started) / 1e9;
            for (Spot s : all) {
                // Not all of them at the same moment.
                double own = Math.floorMod(Math.round(s.x) * 31 + Math.round(s.z) * 17, 24) / 10.0;
                double yaw = watch.get() ? Math.atan2(eye.x - s.x, eye.z - s.z) : own * Math.PI;
                Bunny.draw(c, s.x, s.y, s.z, size.get(), yaw, hop.get() ? now + own : 1.5, opaque ? Theme.alpha(fur.argb(), 255) : fur.argb());
            }
            c.throughWalls(true);
        });
    }

    public static Path folder() {
        return UnityClient.get().config.folder.resolve("recordings");
    }

    public boolean recording() {
        return tape != null;
    }

    private void press() {
        if (mc.level == null) return;
        if (tape == null) begin();
        else end("");
    }

    private void begin() {
        Path file = folder().resolve("packets-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss")) + ".zip");
        PacketTape own = new PacketTape(file, most.i() * MEGABYTE, done -> mc.execute(() -> finished(done)));
        told = null;
        // What was sent before is only known from what's left of it.
        own.note("you " + mc.player.getId() + " " + mc.level.dimension().identifier() + " view " + mc.getConnection().serverChunkRadius + " height " + mc.level.getMinY() + " " + mc.level.getMaxY());
        own.note("loaded " + UnityClient.get().world.reports().size() + " chunks before");
        tape = own;
        UnityClient.get().notifications.post(NotificationManager.Type.INFO, "Recording", "Fly around for a bit. " + Keybind.label(record.get()) + " again saves it.", fur.argb(), 0);
    }

    private void end(String why) {
        PacketTape own = tape;
        if (own == null) return;
        tape = null;
        own.stop();
        if (!why.isEmpty()) UnityClient.get().notifications.post(NotificationManager.Type.INFO, "Recording stopped", why, fur.argb(), 0);
    }

    private void finished(Path file) {
        if (tape != null && file == null) tape = null;
        if (file == null) UnityClient.get().notifications.post(NotificationManager.Type.ERROR, "Nothing recorded", "The file couldn't be written.", 0xFFFF5A5A, 0);
        else {
            UnityClient.get().notifications.post(NotificationManager.Type.SUCCESS, "Recording saved", file.getFileName().toString(), fur.argb(), 0);
            if (mc.player != null) CommandManager.say("Bunny Debug: saved ", file.getFileName().toString(), " in " + folder());
        }
    }

    private void tick() {
        PacketTape own = tape;
        if (own == null) return;
        if (mc.player == null || own.seconds() >= minutes.i() * 60L) end(mc.player == null ? "" : "That was " + minutes.i() + " minutes.");
        else if (own.full()) end("The file is as big as it may get.");
        else if (mc.player.tickCount % 20 == 0 && (told == null || told.distanceToSqr(mc.player.position()) > 1)) {
            told = mc.player.position();
            own.note(String.format(java.util.Locale.ROOT, "at %.1f %.1f %.1f", told.x, told.y, told.z));
        }
    }

    @Override
    public String status() {
        PacketTape own = tape;
        return own == null ? null : "REC " + own.seconds() / 60 + ":" + String.format("%02d", own.seconds() % 60) + " \u00b7 " + Format.count((int) own.packets());
    }

    @Override
    protected void onDisable() {
        end("");
    }

    /** Where they are right now. */
    public List<Spot> spots() {
        return isEnabled() && show.get() ? UnityClient.get().modules.get(ChunkSleuth.class).bunnies() : List.of();
    }
}
