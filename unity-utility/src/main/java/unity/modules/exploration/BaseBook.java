package unity.modules.exploration;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.config.JsonStore;
import unity.core.CommandManager;
import unity.core.Keybind;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.events.Events.Found.Kind;
import unity.gui.clickgui.UnityScreen;
import unity.modules.*;
import unity.modules.Module;
import unity.rendering.Snapshot;
import unity.rendering.WorldLabels;
import unity.setting.*;
import unity.world.bases.Base;
import unity.world.bases.BaseLog;

/**
 * Writes down every base the finders turn up, with a picture, its coordinates and your notes. One book for each world or
 * server, kept on your computer.
 */
@ModuleInfo(id = "base-book", name = "Base Book", category = Category.EXPLORATION, icon = "clipboard-list", since = "1.8", enabled = true, description = "Writes down every base that's found, with a picture, the coordinates and your own notes. Look through it on the World Intel page.")
public final class BaseBook extends Module {
    private static final List<Kind> KINDS = List.of(Kind.BASE, Kind.HIDDEN, Kind.CHANGED, Kind.PLACE, Kind.STAYED);
    private static final int WIDTH = 960, THERE = 24;

    private final MultiSetting from = add(new MultiSetting("Write down", "Bases: from World Finds, Base Hunter and Auto RTP. Hidden blocks: listed by the server without being sent. Not from the seed: from Seed Compare.", KINDS.stream().map(k -> k.label).toList(), Set.of(Kind.BASE.label, Kind.HIDDEN.label, Kind.CHANGED.label)));
    private final BoolSetting pictures = add(new BoolSetting("Pictures", "One when it's found, and a better one once you're there and look at it.", true));
    private final BoolSetting marks = add(new BoolSetting("Marks", "Every base of the book gets a mark in the world.", false));
    private final NumberSetting distance = add(Setting.when(marks::get, new NumberSetting("Mark distance", "Bases further away aren't marked.", 2000, 100, 50_000, 100, " m")));
    private final ColorSetting color = add(Setting.when(marks::get, new ColorSetting("Mark colour", "Of the marks in the world.", 0xFFFFB454)));
    private final BoolSetting waypoints = add(new BoolSetting("Waypoints too", "Also adds a waypoint for each.", false));

    private BaseLog log = new BaseLog();
    /** Where the book lies, or null outside a world. */
    private Path folder;
    private boolean dirty;
    private int clock, version;

    public BaseBook() {
        add(new KeySetting("Write down key", "Writes down the place you're looking at, or where you stand.", Keybind.NONE, this::here));
        add(new ActionSetting("The book", "Everything in it, with pictures and notes.", "Open", () -> UnityScreen.open("bases")));
        on(Events.WorldChange.class, e -> enter());
        on(Events.Found.class, e -> {
            if (from.has(e.kind().label)) write(e.kind() == Kind.BASE ? "Base" : e.kind().label, e.what().isEmpty() ? e.title() : e.what(), e.x(), e.y(), e.z(), false);
        });
        on(Events.Tick.class, e -> {
            if (folder == null) enter();
            if (++clock % 10 == 0) visit();
            if (dirty && clock % 40 == 0) save();
        });
        on(Events.HudRender.class, e -> {
            if (!marks.get()) return;
            Vec3 me = mc.player.position();
            String here = UnityClient.get().session.dimension();
            for (Base b : log.all()) if (b.dimension.equals(here) && Math.hypot(b.x - me.x, b.z - me.z) < distance.get()) {
                e.labels().add("book/" + b.id, b.x + 0.5, Math.hypot(b.x - me.x, b.z - me.z) < 200 ? b.y + 1.5 : me.y + 1.5, b.z + 0.5, b.name, b.note.isEmpty() ? null : b.note, color.argb(), WorldLabels.Mark.DIAMOND, 0.95f, 1);
            }
        });
    }

    // ------------------------------------------------------------ the book

    private void enter() {
        Path next = mc.level == null ? null : UnityClient.get().session.folder("bases");
        if (Objects.equals(next, folder)) return;
        save();
        folder = next;
        log = new BaseLog();
        version++;
        if (folder == null) return;
        JsonStore.Result read = JsonStore.read(folder.resolve("book.json"));
        if (read.state() == JsonStore.State.CORRUPT) UnityClient.get().notifications.post(NotificationManager.Type.ERROR, "The base book was damaged", "The file is kept as .corrupt, and a new one was started");
        log = BaseLog.load(read.json());
    }

    private void save() {
        if (!dirty || folder == null) return;
        dirty = false;
        JsonObject json = log.save();
        Path to = folder.resolve("book.json");
        UnityClient.get().workers.io(() -> {
            try {
                JsonStore.write(to, json);
            } catch (IOException error) {
                UnityClient.LOG.error("Couldn't save the base book", error);
            }
        });
    }

    private Base write(String name, String what, int x, int y, int z, boolean yours) {
        if (folder == null) enter();
        if (folder == null) return null;
        Base b = log.add(name, what, x, y, z, UnityClient.get().session.dimension(), System.currentTimeMillis(), yours);
        if (b == null) return null;
        changed();
        version++;
        if (pictures.get()) picture(b);
        if (waypoints.get()) UnityClient.get().waypoints.add(b.name, "Bases", new BlockPos(x, y, z), b.dimension, color.argb());
        return b;
    }

    /** By key: the block you're looking at, however far away. */
    private void here() {
        if (mc.player == null) return;
        var hit = mc.player.pick(256, 1, false);
        BlockPos at = hit instanceof net.minecraft.world.phys.BlockHitResult b && b.getType() != net.minecraft.world.phys.HitResult.Type.MISS ? b.getBlockPos() : mc.player.blockPosition();
        Base b = write("Base", "Written down by you", at.getX(), at.getY(), at.getZ(), true);
        if (b != null) {
            UnityClient.get().notifications.post(NotificationManager.Type.SUCCESS, "In the base book", b.name + " at " + b.x + " " + b.y + " " + b.z);
            return;
        }
        Base same = log.at(at.getX(), at.getZ(), UnityClient.get().session.dimension());
        if (same != null) CommandManager.say("The base book has " + same.name + " there already, at ", same.x + " " + same.y + " " + same.z, ".");
    }

    // ------------------------------------------------------------ pictures

    /** Whether it's in view with nothing in between, and how far off. -1 when it isn't. */
    private static double looking(Base b) {
        Vec3 eye = mc.player.getEyePosition(), to = new Vec3(b.x + 0.5 - eye.x, b.y + 0.5 - eye.y, b.z + 0.5 - eye.z);
        double far = to.length();
        return far < 1 || to.scale(1 / far).dot(mc.player.getViewVector(1)) > 0.86 ? far : -1;
    }

    private void visit() {
        String here = UnityClient.get().session.dimension();
        for (Base b : log.all()) {
            if (!b.dimension.equals(here)) continue;
            double flat = Math.hypot(b.x + 0.5 - mc.player.getX(), b.z + 0.5 - mc.player.getZ());
            if (flat > 200) continue;
            if (b.visited == 0 && flat < THERE && Math.abs(b.y - mc.player.getY()) < THERE) {
                b.visited = System.currentTimeMillis();
                changed();
            }
            // From much nearer than the last, and with it in the middle of the view.
            double far = looking(b);
            if (pictures.get() && mc.screen == null && far >= 0 && far < 80 && far < b.from * 0.5 && far > 4) picture(b);
        }
    }

    /** Takes a new picture of what you see for one of the book. */
    public void picture(Base b) {
        double far = looking(b);
        // Counts at once, or every look until it's saved would take another.
        b.from = far < 0 ? 400 : far;
        Path to = folder;
        String name = b.id + "-" + System.currentTimeMillis() % 100_000_000 + ".png", old = b.picture;
        Snapshot.take(to.resolve(name), WIDTH, there -> {
            if (!there) return;
            b.picture = name;
            changed();
            version++;
            if (!old.isEmpty()) UnityClient.get().workers.io(() -> delete(to.resolve(old)));
        });
    }

    private static void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException error) {
            UnityClient.LOG.warn("Couldn't delete {}", file.getFileName(), error);
        }
    }

    // ------------------------------------------------------------ for the page

    public List<Base> bases() {
        return log.all();
    }

    /** Changes whenever there's something new to see. */
    public int version() {
        return version;
    }

    /** Where its picture lies, or null when it has none. */
    public Path file(Base b) {
        return b.picture.isEmpty() || folder == null ? null : folder.resolve(b.picture);
    }

    /** After editing one's fields. */
    public void changed() {
        dirty = true;
    }

    public void remove(Base b) {
        Path file = file(b);
        log.remove(b);
        changed();
        version++;
        if (file != null) UnityClient.get().workers.io(() -> delete(file));
    }

    /** Writes down where you stand. */
    public Base add() {
        BlockPos at = mc.player.blockPosition();
        return write("Base", "Written down by you", at.getX(), at.getY(), at.getZ(), true);
    }

    @Override
    protected void onDisable() {
        save();
    }

    @Override
    public String status() {
        return log.all().isEmpty() ? null : String.valueOf(log.all().size());
    }
}
