package unity.modules.exploration;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.core.CommandManager;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.modules.world.NewChunks;
import unity.rendering.WorldCanvas;
import unity.setting.*;
import unity.travel.Pace;
import unity.travel.Travel;
import unity.utils.Finds;
import unity.utils.Format;
import unity.world.WorldIntel;
import unity.world.growth.Trail;
import unity.world.underground.UndergroundIntel;

/**
 * Follows the strip of chunks somebody left behind on their way through new land. Goes by what New Chunks makes of the
 * chunks around: an estimate, so it takes them all together and never one by itself.
 */
@ModuleInfo(id = "trail-follower", name = "Trail Follower", category = Category.EXPLORATION, icon = "footprints", since = "1.8", description = "Follows the trail of older chunks somebody left while travelling through new land, by elytra or on foot. Works best on servers with a fresh, large world.")
public final class TrailFollower extends Module {
    public enum By { AUTO, FLY, WALK, SHOW }

    private enum Step { LOOK, FOLLOW, BACK, DONE }

    /** How many chunks around you count, how long it looks before it sets off, and how often in a row the end has to show. */
    private static final int REACH = 10, FIRST = 100, PATIENCE = 400, SURE = 6;
    /** How often it goes back to look for another way on without having got anywhere, and how long that may take. */
    private static final int RETRIES = 4, RETURN = 1200;

    private final ModeSetting<By> by = add(new ModeSetting<>("Go by", "Auto flies with an elytra and rockets, otherwise it walks. Show only draws the way.", By.AUTO));
    private final NumberSetting height = add(Setting.when(() -> by.get() != By.WALK && by.get() != By.SHOW, new NumberSetting("Flying height", "The height it keeps.", 180, 70, 400, 10, "")));
    private final ModeSetting<Pace> pace = add(Setting.when(() -> by.get() != By.WALK && by.get() != By.SHOW, new ModeSetting<>("Rockets", "How soon it uses the next one.", Pace.NORMAL)));
    private final NumberSetting lost = add(new NumberSetting("Give up after", "So far without an old chunk.", 800, 100, 5000, 100, " m"));
    private final BoolSetting finds = add(new BoolSetting("Stop at finds", "Stops where players have built or dug something along the way.", true));
    private final ColorSetting color = add(new ColorSetting("Colour", "Of the line that shows where it goes on.", 0xFF3DD68C));

    private final Trail.Path path = new Trail.Path();
    private Step step = Step.DONE;
    private Trail.Way way;
    private double course;
    private Vec3 last = Vec3.ZERO, began = Vec3.ZERO;
    private int clock, ends, stuck, since;
    /** Where it goes back to after flying past a bend, in chunks, and all such places since it last got on. */
    private double[] bend;
    private final List<double[]> tried = new ArrayList<>();
    /** Whether it's on its way to where the land hadn't come yet, and how often it was. */
    private boolean waits;
    private int waited;
    private boolean flies;
    private BlockPos asked;
    private String why = "";

    public TrailFollower() {
        on(Events.WorldChange.class, e -> {
            if (step != Step.DONE) stop("You're in another world now", false);
        });
        on(Events.Tick.class, e -> tick());
        on(Events.WorldRender.class, e -> draw(e.canvas()));
    }

    /** Called once every module exists: what's old and what stands out is worked out while it's on. */
    public void connect(UndergroundIntel underground, WorldIntel world) {
        underground.user(() -> isEnabled() && finds.get());
        world.user(this::isEnabled);
    }

    private static NewChunks chunks() {
        return UnityClient.get().modules.get(NewChunks.class);
    }

    private Trail.Chunks seen() {
        NewChunks chunks = chunks();
        return (x, z) -> mc.level.getChunkSource().hasChunk(x, z) ? chunks.state(x, z) : null;
    }

    private void tick() {
        if (step == Step.DONE) return;
        clock++;
        if (mc.player.isDeadOrDying()) {
            stop("You died", false);
            return;
        }
        if (step == Step.LOOK) {
            if (clock % 10 == 0 && clock >= FIRST) begin();
            return;
        }
        if (step == Step.BACK) returning();
        else if (clock % 10 == 0 && !read()) return;
        if (step == Step.DONE) return;
        if (by.get() != By.SHOW) travel();
        else course = way.sure() ? way.yaw() : course;
    }

    private void begin() {
        way = Trail.start(seen(), mc.player.getX() / 16, mc.player.getZ() / 16, mc.player.getYRot(), REACH);
        if (!way.sure()) {
            // What's new only shows once its water has started to run.
            if (clock > PATIENCE) stop("There's no trail here: none of the chunks around you look older than the rest", false);
            return;
        }
        course = Mth.wrapDegrees(way.yaw());
        last = began = mc.player.position();
        flies = by.get() == By.FLY || by.get() == By.AUTO;
        ends = stuck = 0;
        asked = null;
        path.clear();
        tried.clear();
        waited = 0;
        step = Step.FOLLOW;
        UnityClient.get().notifications.post(NotificationManager.Type.INFO, "Following a trail", way.old() + " of the chunks ahead were here before");
    }

    /** @return false when it's over */
    private boolean read() {
        Vec3 me = mc.player.position();
        way = Trail.ahead(seen(), me.x / 16, me.z / 16, course, REACH);
        if (finds.get() && clock % 40 == 0) {
            Finds.Hit hit = Finds.best(mc.player.chunkPosition().x, mc.player.chunkPosition().z, 6, 320);
            if (hit != null) {
                UnityClient.get().events.post(new Events.Found(hit.hidden() ? Events.Found.Kind.HIDDEN : Events.Found.Kind.BASE, "Something on the trail", hit.what(), hit.x(), hit.y(), hit.z()));
                stop(Character.toUpperCase(hit.what().charAt(0)) + hit.what().substring(1) + " at " + hit.x() + " " + hit.y() + " " + hit.z(), true);
                return false;
            }
        }
        if (way.sure()) {
            course = Trail.turn(course, way.yaw(), 12);
            double[] end = path.at(me.x / 16, me.z / 16, course);
            if (end != null) {
                if (goesOn(end[0], end[1])) return true;
                stop("The trail ends here, at " + (int) (end[0] * 16) + " " + (int) (end[1] * 16) + ", after " + Format.distance(Math.hypot(end[0] * 16 - began.x, end[1] * 16 - began.z)) + ". It only goes back from there", true);
                return false;
            }
            if (Math.hypot(me.x - last.x, me.z - last.z) > 0) last = me;
            // Far from where it last had to turn back, those places are history.
            if (!tried.isEmpty() && Math.hypot(me.x / 16 - tried.getLast()[0], me.z / 16 - tried.getLast()[1]) > 24) tried.clear();
            ends = 0;
            return true;
        }
        // On a slow server only a few of the chunks ahead are there at a time. As long as none is old, that's no reason to start over.
        ends = way.over() ? ends + 1 : way.old() == 0 ? ends : 0;
        if (ends >= SURE) {
            if (goesOn(last.x / 16, last.z / 16)) return true;
            stop("The trail ends here, " + lastSeen() + ". Everything ahead is new", true);
            return false;
        }
        if (Math.hypot(me.x - last.x, me.z - last.z) > lost.get()) {
            if (goesOn(last.x / 16, last.z / 16)) return true;
            stop("Lost the trail: no old chunk for " + Format.distance(lost.get()) + ", " + lastSeen(), false);
            return false;
        }
        return true;
    }

    /**
     * Whether the trail only turned off somewhere behind you, or the land around its end isn't there yet. Then that's where
     * it goes next.
     *
     * @param x where it seems to end, in chunks
     */
    private boolean goesOn(double x, double z) {
        if (tried.size() >= RETRIES) return false;
        double[] at = path.further((cx, cz) -> chunks().state(cx, cz), tried);
        waits = at == null;
        if (waits && (++waited > RETRIES || !gaps(x, z))) return false;
        bend = waits ? new double[] {x, z} : at;
        if (!waits) tried.add(at);
        ends = 0;
        since = clock;
        step = Step.BACK;
        return true;
    }

    /** Heads for where the trail goes on, and follows it from there. */
    private void returning() {
        double dx = bend[0] * 16 - mc.player.getX(), dz = bend[1] * 16 - mc.player.getZ();
        course = Math.toDegrees(Math.atan2(-dx, dz));
        if (Math.hypot(dx, dz) > 48) {
            if (clock - since > RETURN) stop("Lost the trail at a bend, " + lastSeen(), false);
            return;
        }
        // Round and round until the land is there: what's missing isn't empty.
        if (gaps(bend[0], bend[1]) && clock - since < RETURN) return;
        if (waits) {
            waits = false;
            double[] at = path.further((x, z) -> chunks().state(x, z), tried);
            if (at != null) {
                bend = at;
                tried.add(at);
                since = clock;
                return;
            }
        }
        double on = path.back(bend[0], bend[1]);
        way = Trail.start(seen(), mc.player.getX() / 16, mc.player.getZ() / 16, on, REACH);
        course = Mth.wrapDegrees(way.sure() ? way.yaw() : on);
        last = mc.player.position();
        step = Step.FOLLOW;
    }

    private boolean gaps(double x, double z) {
        NewChunks chunks = chunks();
        return Trail.gaps((cx, cz) -> mc.level.getChunkSource().hasChunk(cx, cz) || chunks.state(cx, cz) != unity.world.growth.Freshness.State.UNKNOWN ? chunks.state(cx, cz) : null,
            x, z, Math.clamp(mc.options.getEffectiveRenderDistance() - 3, 2, 7));
    }

    private String lastSeen() {
        return "last seen at " + (int) last.x + " " + (int) last.z + ", after " + Format.distance(Math.hypot(last.x - began.x, last.z - began.z));
    }

    // ------------------------------------------------------------ travelling

    private void travel() {
        Travel t = Travel.get();
        if (flies) {
            if (t.onward(this, course, height.get(), pace.get())) return;
            if (t.owner() != this && t.travelling()) {
                stop(t.owner().name + " is travelling", false);
                return;
            }
            // In the air already, and brought down for a reason.
            if (by.get() == By.FLY || asked != null || Math.hypot(mc.player.getX() - began.x, mc.player.getZ() - began.z) > 64) {
                stop(t.reason(), false);
                return;
            }
            flies = false;
        }
        boolean mine = asked != null && t.owner() == this && asked.equals(t.target());
        if (mine && t.state() == Travel.State.IDLE) {
            stop(t.reason(), false);
            return;
        }
        if (mine && t.state() == Travel.State.STUCK && ++stuck > 5) {
            stop(t.reason(), false);
            return;
        }
        if (mine && t.travelling() && clock % 100 != 0) return;
        if (mine && t.state() == Travel.State.ARRIVED) stuck = 0;
        // After a failure a little to one side of it, then to the other.
        double yaw = Math.toRadians(course + (stuck == 0 ? 0 : (stuck % 2 == 0 ? 25 : -25) * (stuck + 1) / 2));
        int x = Mth.floor(mc.player.getX() - Math.sin(yaw) * 56), z = Mth.floor(mc.player.getZ() + Math.cos(yaw) * 56);
        BlockPos at = new BlockPos(x, mc.level.getChunkSource().hasChunk(x >> 4, z >> 4) ? mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) : mc.player.getBlockY(), z);
        if (t.go(this, at, 10, Travel.Way.WALK)) asked = at;
    }

    private void halt() {
        if (Travel.get().owner() == this && Travel.get().travelling()) Travel.get().stop(this);
        asked = null;
        step = Step.DONE;
    }

    private void stop(String reason, boolean good) {
        halt();
        why = reason;
        if (mc.player != null) {
            UnityClient.get().notifications.post(good ? NotificationManager.Type.SUCCESS : NotificationManager.Type.WARNING, good ? "Something on the trail" : "Trail Follower stopped", reason);
            CommandManager.say("Trail Follower: " + reason + ".");
            if (good) mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1, 0.6f));
        }
        setEnabled(false);
    }

    private void draw(WorldCanvas c) {
        if (step != Step.FOLLOW && step != Step.BACK || way == null) return;
        c.throughWalls(false);
        double fx = -Math.sin(Math.toRadians(course)), fz = Math.cos(Math.toRadians(course)), x = mc.player.getX(), z = mc.player.getZ(), px = 0, py = 0, pz = 0;
        for (int i = 1; i <= 16; i++) {
            double nx = x + fx * i * 5, nz = z + fz * i * 5;
            if (!mc.level.getChunkSource().hasChunk(Mth.floor(nx) >> 4, Mth.floor(nz) >> 4)) return;
            double ny = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(nx), Mth.floor(nz)) + 0.25;
            if (i > 1) c.line(px, py, pz, nx, ny, nz, 3, Theme.fade(color.argb(), 1 - (i - 1) / 16f), Theme.fade(color.argb(), 1 - i / 16f));
            px = nx;
            py = ny;
            pz = nz;
        }
    }

    /** Which way it goes, as Minecraft counts degrees, or NaN while it doesn't. */
    public double course() {
        return step == Step.FOLLOW || step == Step.BACK ? course : Double.NaN;
    }

    /** What it said last when it stopped, or "" while it's at work. */
    public String why() {
        return why;
    }

    @Override
    protected void onEnable() {
        step = Step.DONE;
        why = "";
        if (mc.player == null || mc.level == null) return;
        if (!chunks().isEnabled()) {
            chunks().setEnabled(true);
            UnityClient.get().notifications.post(NotificationManager.Type.INFO, "New Chunks is on now", "The trail is read from what it sees");
        }
        clock = 0;
        way = null;
        step = Step.LOOK;
    }

    @Override
    protected void onDisable() {
        if (step != Step.DONE) halt();
    }

    @Override
    public String status() {
        return switch (step) {
            case LOOK -> "looking";
            case FOLLOW -> way == null ? null : way.old() + " old, " + way.fresh() + " new";
            case BACK -> waits ? "waiting for the land" : "back to the bend";
            case DONE -> null;
        };
    }
}
