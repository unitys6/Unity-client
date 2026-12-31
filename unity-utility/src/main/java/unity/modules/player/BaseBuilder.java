package unity.modules.player;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import unity.UnityClient;
import unity.builder.Builder;
import unity.builder.Design;
import unity.builder.Library;
import unity.builder.Site;
import unity.config.JsonStore;
import unity.core.Keybind;
import unity.core.NotificationManager;
import unity.core.Session;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.WorldCanvas;
import unity.setting.BlocksSetting;
import unity.setting.BoolSetting;
import unity.setting.KeySetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;
import unity.gui.themes.Theme;

/**
 * Builds whole bases from a design. This is only the switch and what's around it: the choice of a design, its place in
 * the world, the settings, and remembering it all. The building itself is done by {@link Builder}.
 */
@ModuleInfo(id = "base-builder", name = "Base Builder", category = Category.PLAYER, icon = "hammer", since = "2.6", description = "Auto Build (Untested) controls movement, camera and block placement. Movement can look unnatural. Preview designs on the Builder page.")
public final class BaseBuilder extends Module {
    /** So many outlines at most, and so far around you. */
    private static final int OUTLINES = 700, AROUND = 24;

    public final NumberSetting speed = add(new NumberSetting("Speed", "How many blocks it places a second at most. A slow server or a long way to turn makes it slower by itself.", 5, 1, 10, 0.5, " blocks/s"));
    private final BoolSetting clears = add(new BoolSetting("Clear the space", "Takes out blocks that are in the way of the design, with the best tool in your hotbar. Off: they stay, and you're told how many there are.", false));
    private final BlocksSetting helpers = add(new BlocksSetting("Helper blocks", "What it stands on where it's too high from the ground. It takes them away again.", List.of("minecraft:dirt", "minecraft:netherrack", "minecraft:cobblestone", "minecraft:cobbled_deepslate", "minecraft:oak_planks")));
    private final BoolSetting ghost = add(new BoolSetting("Show the design", "Outlines what's still missing around you.", true));

    public final Builder builder = new Builder(this, new Builder.Wishes() {
        @Override
        public double speed() {
            return speed.get();
        }

        @Override
        public boolean clears() {
            return clears.get();
        }

        @Override
        public Collection<String> helpers() {
            return helpers.get();
        }
    }, (good, title, text) -> UnityClient.get().notifications.post(good ? NotificationManager.Type.SUCCESS : NotificationManager.Type.WARNING, title, text));

    /** What's chosen, by its key in the {@link Library}, and how it's turned. */
    private String key = "";
    private Design design;
    private String problem;
    private int turns;
    private boolean mirrored, loading;
    private Path file;
    private int clock;
    private Builder.State before = Builder.State.IDLE;
    private List<BlockPos> outlines = List.of();

    public BaseBuilder() {
        add(new KeySetting("Start or pause key", "Starts the build, pauses it and goes on, without opening the menu.", Keybind.NONE, this::startOrPause));
        on(Events.WorldChange.class, e -> enter());
        on(Events.BlockChange.class, e -> builder.changed(e.pos()));
        on(Events.Tick.class, e -> tick());
        on(Events.WorldRender.class, e -> draw(e.canvas()));
    }

    // ------------------------------------------------------------ choosing

    /** Takes one from the library. The place of the last one is kept if there was one. */
    public void choose(String key) {
        if (key.equals(this.key) && design != null) return;
        builder.cancel();
        this.key = key;
        design = null;
        problem = null;
        loading = true;
        Library.open(key, (d, wrong) -> {
            if (!key.equals(this.key)) return;
            loading = false;
            design = d;
            problem = wrong;
        });
    }

    public String key() {
        return key;
    }

    public Design design() {
        return design;
    }

    /** Why the design can't be shown, or null. */
    public String problem() {
        return problem;
    }

    public boolean loading() {
        return loading;
    }

    public int turns() {
        return turns;
    }

    public boolean mirrored() {
        return mirrored;
    }

    // ------------------------------------------------------------ its place

    /** Puts it in front of you: on the block you look at, or where you stand. */
    public void place() {
        if (design == null || mc.player == null) return;
        if (!isEnabled()) setEnabled(true);
        BlockPos at = mc.player.blockPosition();
        if (mc.player.pick(24, 1, false) instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) at = hit.getBlockPos().relative(hit.getDirection());
        Site site = new Site(design, at, turns, mirrored);
        // The middle of the side that's nearest to you, not a corner.
        BlockPos corner = switch (mc.player.getDirection()) {
            case NORTH -> at.offset(-site.wide / 2, 0, -site.deep + 1);
            case SOUTH -> at.offset(-site.wide / 2, 0, 0);
            case WEST -> at.offset(-site.wide + 1, 0, -site.deep / 2);
            default -> at.offset(0, 0, -site.deep / 2);
        };
        set(site.at(corner));
    }

    /** Puts it exactly there. */
    public void place(BlockPos corner) {
        if (design != null) set(new Site(design, corner, turns, mirrored));
    }

    private void set(Site site) {
        builder.set(site);
        save();
    }

    public void move(int x, int y, int z) {
        Site s = builder.site();
        if (s != null && builder.state() != Builder.State.BUILDING) set(s.at(s.corner.offset(x, y, z)));
    }

    /** A quarter turn to the right, around its middle. */
    public void turn() {
        turns = turns + 1 & 3;
        again();
    }

    public void mirror() {
        mirrored = !mirrored;
        again();
    }

    private void again() {
        Site s = builder.site();
        if (s == null || design == null || builder.state() == Builder.State.BUILDING) return;
        Site next = new Site(design, s.corner, turns, mirrored);
        set(next.at(s.corner.offset((s.wide - next.wide) / 2, 0, (s.deep - next.deep) / 2)));
    }

    // ------------------------------------------------------------ building

    public void start() {
        if (!isEnabled()) setEnabled(true);
        builder.start();
        save();
    }

    public void startOrPause() {
        if (builder.state() == Builder.State.BUILDING) builder.pause("Paused");
        else if (builder.site() != null) start();
        else UnityClient.get().notifications.post(NotificationManager.Type.INFO, "Choose a design first", "On the Builder page, and then its place");
    }

    public void cancel() {
        builder.cancel();
        save();
    }

    private void tick() {
        clock++;
        builder.tick();
        if (builder.state() != before) {
            before = builder.state();
            save();
        } else if (builder.state() == Builder.State.BUILDING && clock % 200 == 0) save();
        if (clock % 10 == 0) outlines = outline();
    }

    // ------------------------------------------------------------ remembering

    private void enter() {
        builder.elsewhere();
        builder.cancel();
        before = Builder.State.IDLE;
        outlines = List.of();
        file = null;
        if (mc.level == null) return;
        file = UnityClient.get().session.folder("builder").resolve(Session.fileName(UnityClient.get().session.dimension()) + ".json");
        JsonObject json = JsonStore.read(file).json();
        if (json == null || JsonStore.string(json, "design", "").isEmpty()) return;
        String saved = JsonStore.string(json, "design", "");
        turns = (int) JsonStore.number(json, "turns", 0) & 3;
        mirrored = JsonStore.bool(json, "mirrored", false);
        BlockPos corner = new BlockPos((int) JsonStore.number(json, "x", 0), (int) JsonStore.number(json, "y", 0), (int) JsonStore.number(json, "z", 0));
        List<BlockPos> stands = new ArrayList<>();
        for (JsonElement e : JsonStore.array(json, "helpers")) if (e instanceof JsonArray a && a.size() == 3) stands.add(new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()));
        boolean unfinished = JsonStore.bool(json, "unfinished", true);
        Path mine = file;
        key = saved;
        design = null;
        loading = true;
        Library.open(saved, (d, wrong) -> {
            if (!saved.equals(key) || mine != file) return;
            loading = false;
            design = d;
            problem = wrong;
            if (d == null || !unfinished) return;
            builder.set(new Site(d, corner, turns, mirrored));
            builder.helpers(stands);
            UnityClient.get().notifications.post(NotificationManager.Type.INFO, d.name() + " isn't finished", "Open the Builder page to go on");
        });
    }

    private void save() {
        if (file == null) return;
        JsonObject json = new JsonObject();
        Site s = builder.site();
        if (s != null) {
            json.addProperty("design", key);
            json.addProperty("turns", s.turns);
            json.addProperty("mirrored", s.mirrored);
            json.addProperty("x", s.corner.getX());
            json.addProperty("y", s.corner.getY());
            json.addProperty("z", s.corner.getZ());
            json.addProperty("unfinished", builder.state() != Builder.State.DONE);
            JsonArray stands = new JsonArray();
            for (BlockPos p : builder.helpers()) {
                JsonArray a = new JsonArray();
                a.add(p.getX());
                a.add(p.getY());
                a.add(p.getZ());
                stands.add(a);
            }
            json.add("helpers", stands);
        }
        Path to = file;
        UnityClient.get().workers.io(() -> {
            try {
                JsonStore.write(to, json);
            } catch (IOException e) {
                UnityClient.LOG.warn("Can't save the build", e);
            }
        });
    }

    @Override
    protected void onEnable() {
        if (file == null && mc.level != null) enter();
        if (mc.player != null && mc.screen == null && builder.site() == null && !loading) mc.execute(() -> unity.gui.clickgui.UnityScreen.open("builder"));
    }

    @Override
    protected void onDisable() {
        builder.pause("Switched off");
        save();
    }

    // ------------------------------------------------------------ showing

    /** What's missing near you, the lowest layers first, so that it's clear what comes next. */
    private List<BlockPos> outline() {
        Site s = builder.site();
        if (s == null || !ghost.get() || mc.player == null) return List.of();
        List<BlockPos> out = new ArrayList<>();
        BlockPos me = mc.player.blockPosition();
        int x0 = Math.max(0, me.getX() - AROUND - s.corner.getX()), x1 = Math.min(s.wide - 1, me.getX() + AROUND - s.corner.getX());
        int z0 = Math.max(0, me.getZ() - AROUND - s.corner.getZ()), z1 = Math.min(s.deep - 1, me.getZ() + AROUND - s.corner.getZ());
        for (int y = 0; y < s.high; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) {
            int i = (y * s.deep + z) * s.wide + x;
            if (!s.piece(i).placed() || !builder.progress().missing(i)) continue;
            out.add(s.pos(i));
            if (out.size() >= OUTLINES) return out;
        }
        return out;
    }

    private void draw(WorldCanvas c) {
        Site s = builder.site();
        if (s == null || mc.level == null) return;
        c.throughWalls(true);
        BlockPos far = s.far().offset(1, 1, 1);
        c.edges(new AABB(s.corner.getX(), s.corner.getY(), s.corner.getZ(), far.getX(), far.getY(), far.getZ()).inflate(0.02), 2, Theme.fade(Theme.accent(), 0.8f));
        c.throughWalls(false);
        for (BlockPos p : outlines) c.edges(new AABB(p).deflate(0.06), 1, Theme.fade(Theme.accent(), 0.4f));
        BlockPos next = builder.next();
        if (next == null) return;
        c.throughWalls(true);
        c.fill(new AABB(next).deflate(0.02), Theme.fade(Theme.accent(), 0.35f), Theme.fade(Theme.accent(), 0.15f));
    }

    @Override
    public String status() {
        return switch (builder.state()) {
            case IDLE -> null;
            case PAUSED -> "paused";
            case DONE -> "done";
            case BUILDING -> Math.round(builder.progress().part() * 100) + "%";
        };
    }
}
