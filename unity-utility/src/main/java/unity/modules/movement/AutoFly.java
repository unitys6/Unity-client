package unity.modules.movement;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.core.CommandManager;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.*;
import unity.travel.Pace;
import unity.travel.Rockets;
import unity.travel.Travel;
import unity.utils.Behind;
import unity.utils.Clicks;
import unity.utils.Finds;
import unity.utils.Format;
import unity.utils.Keys;
import unity.world.WorldIntel;
import unity.world.underground.UndergroundIntel;
import unity.world.waypoints.Portals;
import unity.world.waypoints.Waypoint;

/**
 * Flies an elytra by itself: takes off, keeps a height, goes over and round what's in the way and lands before anything
 * runs out. It looks where it flies and uses real rockets with the ordinary keys, so it can do what you can and no more.
 */
@ModuleInfo(id = "auto-elytra-fly", name = "Auto Elytra Fly", category = Category.MOVEMENT, icon = "navigation", since = "1.8", description = "Flies your elytra by itself and keeps a height. Turn with the mouse or A and D, go higher and lower with Space and Shift. It uses rockets when it needs them, flies over mountains, and lands before the rockets or the elytra run out.")
public final class AutoFly extends Module {
    public enum Height { WHERE_I_AM, SET_HEIGHT }

    public enum Where { WHERE_I_LOOK, COORDINATES, WAYPOINT }

    public enum Off { GIVE_ME_CONTROL, LAND }

    /** From this near the elytra comes down, more from high up. */
    private static final int NEAR = 250, CIRCLE = 48, SAME = 128, WORN = 45, REACH = 10;

    private final ModeSetting<Height> keep = add(new ModeSetting<>("Height", "Where I am keeps the height you switch it on at. From the ground it always climbs to the set height.", Height.SET_HEIGHT));
    private final NumberSetting height = add(new NumberSetting("Set height", "The Y it flies at, as on F3. Over higher mountains it climbs by itself and comes back down.", 200, -50, 1000, 5, ""));
    private final ModeSetting<Where> where = add(new ModeSetting<>("Fly to", "Where I look goes on for ever. The others land when they're there.", Where.WHERE_I_LOOK));
    private final TextSetting coordinates = add(Setting.when(() -> where.get() == Where.COORDINATES, new TextSetting("Coordinates", "X and Z, such as 1200 -3400.", "", 40)));
    private final TextSetting waypoint = add(Setting.when(() -> where.get() == Where.WAYPOINT, new TextSetting("Waypoint", "Its name. Empty takes the nearest one.", "", 40)));
    private final ModeSetting<Pace> pace = add(new ModeSetting<>("Rockets", "Normal goes about 100 blocks on one, Save rockets about 120 and slower, Fast about 60. No rockets dives and climbs in waves of 60 blocks under your height, for as long as the elytra lasts.", Pace.NORMAL));
    private final BoolSetting steer = add(new BoolSetting("Steer", "The mouse or A and D turn it, Space and Shift change the height. To only look around, use Freelook.", true));
    private final BoolSetting swap = add(new BoolSetting("Swap elytra", "Puts on another one you carry before this one is worn out.", true));
    private final BoolSetting refill = add(new BoolSetting("Refill rockets", "Takes more rockets from your inventory into the hotbar.", true));
    private final BoolSetting circle = add(new BoolSetting("Circle over finds", "Stops and flies in circles when it passes hidden blocks or signs of players, until you turn it or press Go on. Trial chambers and other structures don't count.", false));
    private final NumberSetting below = add(Setting.when(circle::get, new NumberSetting("Ignore above", "Hidden blocks at this height and above don't count.", 64, -60, 320, 4, "")));
    private final ModeSetting<Off> off = add(new ModeSetting<>("Switched off", "What happens in the air when you switch it off.", Off.GIVE_ME_CONTROL));

    private final List<Finds.Hit> seen = new ArrayList<>();
    private Finds.Hit over;
    private double course, hold;
    private boolean started, arriving;
    private BlockPos goal;
    /** Ticks to let changed elytras arrive, and how often they were changed before taking off. */
    private int clock, wait, swaps;

    public AutoFly() {
        add(new KeySetting("Land", "Comes down right here and then switches off.", unity.core.Keybind.NONE, this::land));
        add(Setting.when(circle::get, new ActionSetting("Go on", "Leaves what it circles over and flies on.", "Go on", this::goOn)));
        on(Events.WorldChange.class, e -> {
            // Through a portal, or gone: that's a new flight.
            if (started) quit(null);
        });
        on(Events.Tick.class, e -> tick());
    }

    /** Called once every module exists: finds are worked out while they're wanted. */
    public void connect(UndergroundIntel underground, WorldIntel world) {
        underground.user(() -> isEnabled() && circle.get());
        world.user(() -> isEnabled() && circle.get());
    }

    public void land() {
        Travel.get().land(this, "");
        arriving = false;
        goal = null;
    }

    public void goOn() {
        if (over == null) return;
        over = null;
        course = mc.player.getYRot();
    }

    // ------------------------------------------------------------ every tick

    private void tick() {
        clock++;
        if (!started) {
            begin();
            return;
        }
        Travel t = Travel.get();
        if (t.owner() != this || !t.travelling()) {
            boolean there = t.owner() == this && t.state() == Travel.State.ARRIVED;
            quit(there ? "You're there" : t.owner() == this ? t.reason() : "Something else is flying");
            return;
        }
        if (clock % 10 == 0) supplies();
        if (arriving) return;
        if (goal != null && toGoal()) return;
        if (steer.get()) steer();
        if (circle.get() && clock % 10 == 5) look();
        if (over != null) round();
        t.onward(this, course, hold, pace.get());
    }

    private void begin() {
        if (mc.player.isSpectator() || Behind.busy()) return;
        goal = goal();
        if (goal == null && where.get() != Where.WHERE_I_LOOK) {
            quit(where.get() == Where.COORDINATES ? "Set the coordinates first, such as 1200 -3400" : "There's no waypoint like that here");
            return;
        }
        course = goal == null ? mc.player.getYRot() : toward();
        hold = keep.get() == Height.WHERE_I_AM && !mc.player.onGround() ? Math.round(mc.player.getY()) : height.get();
        // Changed elytras count once the server has them on you.
        if (wait > 0) {
            wait--;
            return;
        }
        if (swap.get() && swaps < 3 && Rockets.wear() < Rockets.FRESH && spare()) {
            swaps++;
            wait = 10;
            return;
        }
        if (refill.get()) rockets();
        if (Travel.get().travelling() && Travel.get().owner() != this) {
            quit(Travel.get().owner().name + " is travelling");
            return;
        }
        if (!Travel.get().onward(this, course, hold, pace.get())) {
            quit(Travel.get().reason());
            return;
        }
        started = true;
    }

    private BlockPos goal() {
        if (where.get() == Where.COORDINATES) {
            String[] part = coordinates.get().strip().split("[\\s,;]+");
            try {
                // Three numbers have the height in the middle.
                return part.length < 2 ? null : new BlockPos((int) Math.floor(Double.parseDouble(part[0])), 64, (int) Math.floor(Double.parseDouble(part[part.length > 2 ? 2 : 1])));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if (where.get() != Where.WAYPOINT) return null;
        String here = UnityClient.get().session.dimension();
        BlockPos best = null;
        double least = Double.MAX_VALUE;
        for (Waypoint w : UnityClient.get().waypoints.all()) {
            if (!w.dimension.equals(here) && !Portals.linked(w.dimension, here) || !waypoint.get().isBlank() && !w.name.equalsIgnoreCase(waypoint.get().strip())) continue;
            BlockPos at = new BlockPos(Portals.convert(w.x, w.dimension, here), w.y, Portals.convert(w.z, w.dimension, here));
            double far = Math.hypot(at.getX() - mc.player.getX(), at.getZ() - mc.player.getZ());
            if (far >= least) continue;
            least = far;
            best = at;
        }
        return best;
    }

    private double toward() {
        return Math.toDegrees(Math.atan2(mc.player.getX() - goal.getX() - 0.5, goal.getZ() + 0.5 - mc.player.getZ()));
    }

    /** @return whether the rest is up to the way there */
    private boolean toGoal() {
        double left = Math.hypot(goal.getX() + 0.5 - mc.player.getX(), goal.getZ() + 0.5 - mc.player.getZ());
        if (over == null) course = toward();
        if (left > Math.max(NEAR, (mc.player.getY() - goal.getY()) * 3) || !mc.player.isFallFlying()) return false;
        if (!mc.level.getChunkSource().hasChunk(goal.getX() >> 4, goal.getZ() >> 4)) return false;
        arriving = Travel.get().go(this, down(goal), 4, Travel.Way.FLY);
        return arriving;
    }

    /** The ground there: coordinates come without a height, and a waypoint may be under it. */
    private static BlockPos down(BlockPos goal) {
        if (mc.level.dimensionType().hasCeiling()) return goal;
        int top = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, goal.getX(), goal.getZ());
        return top <= mc.level.getMinY() || goal.getY() > top && !mc.level.getBlockState(goal.below()).isAir() ? goal : goal.atY(top);
    }

    private void steer() {
        float turned = Travel.get().turned();
        boolean keys = mc.screen == null, left = keys && Keys.held(mc.options.keyLeft), right = keys && Keys.held(mc.options.keyRight);
        if (over != null && (left || right || Math.abs(turned) > 8)) goOn();
        if (goal == null && over == null) course = Mth.wrapDegrees(course + turned + (left ? -4 : 0) + (right ? 4 : 0));
        if (keys && Keys.held(mc.options.keyJump)) hold += 1;
        if (keys && Keys.held(mc.options.keyShift)) hold -= 1;
        hold = Mth.clamp(hold, mc.level.getMinY(), 5000);
    }

    // ------------------------------------------------------------ supplies

    private void supplies() {
        if (!Clicks.free() || !Clicks.still()) return;
        if (swap.get() && Rockets.wear() < WORN && spare()) return;
        if (refill.get() && Rockets.count() < 5) rockets();
    }

    /** Puts on the least worn elytra you carry. */
    private boolean spare() {
        if (!Clicks.free()) return false;
        int best = -1, most = Math.max(Rockets.wear(), 0) + 60;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            int wear = Rockets.wear(mc.player.getInventory().getItem(i));
            if (wear <= most) continue;
            most = wear;
            best = i;
        }
        if (best < 0) return false;
        Clicks.wear(best, InventoryMenu.ARMOR_SLOT_START + 1);
        UnityClient.get().notifications.post(NotificationManager.Type.INFO, "New elytra", "The other one was nearly worn out");
        return true;
    }

    /** From the inventory to the hotbar: onto what's left there, or into an empty place. Never in place of something else. */
    private void rockets() {
        if (!Clicks.free()) return;
        Inventory all = mc.player.getInventory();
        int from = -1, to = -1;
        for (int i = 9; i < Inventory.INVENTORY_SIZE; i++) if (Rockets.good(all.getItem(i)) && (from < 0 || all.getItem(i).getCount() > all.getItem(from).getCount())) from = i;
        if (from < 0) return;
        for (int i = 8; i >= 0; i--) {
            ItemStack here = all.getItem(i);
            if (here.isEmpty() && to < 0) to = i;
            if (Rockets.good(here) && here.getCount() < 5) {
                to = i;
                break;
            }
        }
        if (to >= 0) Clicks.swap(from, to);
    }

    // ------------------------------------------------------------ finds

    private void look() {
        if (over != null || !mc.player.isFallFlying()) return;
        Finds.Hit hit = Finds.best(mc.player.chunkPosition().x, mc.player.chunkPosition().z, REACH, below.i());
        if (hit == null || seen.stream().anyMatch(o -> Math.abs(o.x() - hit.x()) < SAME && Math.abs(o.z() - hit.z()) < SAME)) return;
        seen.add(hit);
        over = hit;
        String coords = hit.x() + " " + hit.y() + " " + hit.z();
        UnityClient.get().notifications.post(NotificationManager.Type.SUCCESS, "Something down there", hit.what() + ", at " + coords);
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1, 0.6f));
        UnityClient.get().events.post(new Events.Found(hit.hidden() ? Events.Found.Kind.HIDDEN : Events.Found.Kind.BASE, "Something down there", hit.what(), hit.x(), hit.y(), hit.z()));
        CommandManager.say("Auto Elytra Fly circles over " + hit.what() + " at ", coords, ".");
    }

    /** Aims at a point a bit further round the circle. */
    private void round() {
        Vec3 me = mc.player.position();
        double at = Math.atan2(me.z - over.z() - 0.5, me.x - over.x() - 0.5) + 0.7;
        double x = over.x() + 0.5 + Math.cos(at) * CIRCLE, z = over.z() + 0.5 + Math.sin(at) * CIRCLE;
        course = Math.toDegrees(Math.atan2(me.x - x, z - me.z));
    }

    // ------------------------------------------------------------ on and off

    private void quit(String why) {
        reset();
        if (why != null && !why.isEmpty()) {
            UnityClient.get().notifications.post(NotificationManager.Type.INFO, name, why);
            CommandManager.say(name + ": " + why + ".");
        }
        setEnabled(false);
    }

    private void reset() {
        started = arriving = false;
        over = null;
        goal = null;
    }

    /** The height it keeps. */
    public double hold() {
        return hold;
    }

    public double course() {
        return course;
    }

    /** What it circles over, or null. */
    public Finds.Hit over() {
        return over;
    }

    @Override
    protected void onEnable() {
        reset();
        seen.clear();
        clock = wait = swaps = 0;
    }

    @Override
    protected void onDisable() {
        if (Travel.get().owner() == this) {
            if (off.get() == Off.LAND) Travel.get().stop(this);
            else Travel.get().letGo(this);
        }
        reset();
    }

    @Override
    public String status() {
        if (!started) return null;
        if (over != null) return "circling";
        if (goal != null) return Format.distance(Math.hypot(goal.getX() - mc.player.getX(), goal.getZ() - mc.player.getZ()));
        return "Y " + Math.round(hold);
    }
}
