package unity.modules.exploration;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.core.CommandManager;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.WorldLabels;
import unity.rendering.camera.CameraRig;
import unity.setting.*;
import unity.travel.Rockets;
import unity.travel.Travel;
import unity.utils.Behind;
import unity.utils.Finds;
import unity.utils.Format;
import unity.utils.Leave;
import unity.utils.SearchPattern;
import unity.world.WorldIntel;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Evidence;
import unity.world.predictions.MobNumbers.Reach;
import unity.world.underground.UndergroundIntel;

/**
 * Travels through land in long straight ways, or patch by patch, and looks at each chunk the server sends on the way, until one has something in
 * it that somebody left there. Chunks that never arrived are never taken for empty: they're what it goes to next.
 */
@ModuleInfo(id = "base-hunter", name = "Base Hunter", category = Category.EXPLORATION, icon = "binoculars", since = "1.7", description = "Travels around by itself, in long straight ways through land you haven't seen, and finds bases: blocks only players place, containers packed together, or blocks the server listed without sending them. Trial chambers, villages and other structures don't count.")
public final class BaseHunter extends Module {
    private enum Step { SEARCH, CHECK, GO, DIG, LEAVE, FOUND, STOPPED }

    /** What to do with a find: wait there, write it down and search on, dig to it and make sure, or do that and leave the server once it's certain. */
    public enum Then { STOP, GO_ON, DIG, DIG_AND_LOG_OUT }

    /** Long ways: far and straight, then off in another direction. Patches: everything near where it began first, which turns all the time. */
    public enum Route { LONG_WAYS, PATCHES }

    /** @param x where it is, in blocks */
    public record Found(int x, int y, int z, String what) {}

    private static final String HIDDEN = "Hidden blocks", PACKED = "Packed storage", BLOCKS = "Base blocks";
    /** A structure is known by the chunks around it, and what comes late can still explain a find. */
    private static final int NEIGHBOURS = 3, SETTLED = 3000, CHECKED = 80, PATIENCE = 400;
    /** Finds this near to each other are one place. */
    private static final int SAME = 64, STUCK = 6, GOODBYE = 60, TURN = 110, EVERYWHERE = 10_000, HOPELESS = 800;

    private final MultiSetting reasons = add(new MultiSetting("Stop at", "Hidden blocks: ones the server listed and didn't send. Packed storage: containers side by side. Base blocks: ones only players place.", List.of(HIDDEN, PACKED, BLOCKS), Set.of(HIDDEN, PACKED, BLOCKS)));
    private final NumberSetting least = add(new NumberSetting("Base blocks from", "So many of them near each other make a base. One furnace alone can be anybody's.", 3, 1, 30, 1, ""));
    private final ModeSetting<Travel.Way> way = add(new ModeSetting<>("Way", "Auto flies when you wear an elytra, have rockets and it's far. In the Nether it always walks.", Travel.Way.AUTO));
    private final ModeSetting<Route> route = add(new ModeSetting<>("Route", "Long ways: far and straight through new land, then off in another direction. Patches: leaves nothing out near where it began, but turns all the time.", Route.LONG_WAYS));
    private final NumberSetting far = add(Setting.when(() -> route.get() == Route.LONG_WAYS, new NumberSetting("Way length", "How far it flies before it turns. On foot it's a third of that.", 1500, 300, 10_000, 100, " m")));
    private final NumberSetting spacing = add(new NumberSetting("Spacing", "Chunks from one line it travels to the next. Up to twice the server's view distance leaves nothing out.", 12, 4, 40, 1, " chunks"));
    private final NumberSetting farthest = add(new NumberSetting("Farthest", "How far from where it began it searches.", 5000, 250, 100_000, 250, " m"));
    private final BoolSetting skip = add(new BoolSetting("Skip what you've seen", "Leaves out land you've been near before, on earlier days too.", true));
    private final BoolSetting follow = add(new BoolSetting("Look for hidden players", "Goes to where Player Finder says somebody keeps the land loaded, before anywhere else.", true));
    private final ModeSetting<Then> then = add(new ModeSetting<>("When it finds one", "Stop: waits for you. Go on: writes it in the base book and searches on. Dig: digs down to it and stops once it's certain that it's a base. Dig and log out: does the same, then leaves the server and says where the base is.", Then.STOP));
    private final BoolSetting visit = add(Setting.when(() -> then.get() == Then.STOP, new BoolSetting("Go to it", "Walks to above what it found before it waits for you.", true)));
    private final ColorSetting color = add(new ColorSetting("Colour", "Of the mark on what it found.", 0xFFFFB454));

    private final BaseCheck checking = new BaseCheck();
    private final List<Found> finds = new ArrayList<>();
    /** When the reports each chunk was judged by were made. */
    private final Map<Long, Long> judged = new HashMap<>();
    private final Set<SearchPattern.Stop> done = new HashSet<>();
    /** Where somebody was said to keep the land loaded: each is gone to once. */
    private final List<Reach> followed = new ArrayList<>();
    private Step step = Step.STOPPED;
    private SearchPattern pattern;
    private SearchPattern.Stop next;
    private Found last;
    private int clock, waited, stuck, height;
    private String place = "", why = "";
    /** Where Travel was last asked to go, or null when nothing it says is about this any more. */
    private BlockPos asked;
    private double closest, heading;
    private boolean begun;
    private int since;

    public BaseHunter() {
        add(new ActionSetting("Go on", "Searches on after it has stopped.", "Go on", this::goOn));
        on(Events.WorldChange.class, e -> {
            boolean was = step != Step.STOPPED && step != Step.FOUND;
            forget();
            if (was && e.level() != null) stop("You're in another world now");
            step = Step.STOPPED;
        });
        on(Events.Tick.class, e -> tick());
        on(Events.WorldRender.class, e -> draw(e.canvas()));
        on(Events.HudRender.class, e -> {
            if (last != null) e.labels().add(this, last.x + 0.5, last.y + 1.4, last.z + 0.5, "Found", last.what, color.argb(), WorldLabels.Mark.DIAMOND, 1, 1);
        });
    }

    /** Called once every module exists: what it goes by is worked out while it's on. */
    public void connect(UndergroundIntel underground, WorldIntel world) {
        underground.user(this::isEnabled);
        world.user(this::isEnabled);
    }

    private void forget() {
        begun = false;
        if (step == Step.DIG) checking.cancel();
        halt();
        judged.clear();
        followed.clear();
        done.clear();
        pattern = null;
        next = null;
        last = null;
    }

    public void goOn() {
        if (!isEnabled() || mc.player == null || step != Step.FOUND && step != Step.STOPPED) return;
        halt();
        String here = UnityClient.get().session.place() + " " + UnityClient.get().session.dimension();
        if (!here.equals(place)) finds.clear();
        place = here;
        if (step == Step.STOPPED) {
            // From here on, with another try at what it couldn't get to.
            pattern = null;
            begun = false;
            done.clear();
        }
        next = null;
        last = null;
        why = "";
        stuck = 0;
        step(Step.SEARCH);
    }

    private void step(Step to) {
        step = to;
        waited = 0;
    }

    /** Off to another place. In the air it flies straight on; coming down at every corner would be one circle after another. */
    private void turn() {
        Travel t = Travel.get();
        if (!(t.owner() == this && t.travelling() && mc.player.isFallFlying())) {
            // Or its last word would be taken for one about the next place.
            halt();
            return;
        }
        asked = null;
        closest = Double.MAX_VALUE;
        since = 0;
    }

    private void halt() {
        if (Travel.get().owner() == this) Travel.get().stop(this);
        asked = null;
        closest = Double.MAX_VALUE;
        since = 0;
    }

    private boolean mine(Travel.State state) {
        Travel t = Travel.get();
        return asked != null && t.owner() == this && asked.equals(t.target()) && t.state() == state;
    }

    private void tick() {
        clock++;
        waited++;
        if (step == Step.STOPPED || step == Step.FOUND) return;
        if (mc.player.isDeadOrDying()) {
            stop("You died");
            return;
        }
        if (mine(Travel.State.IDLE)) {
            // You're in charge now. What it found stays marked.
            if (step == Step.GO) step(Step.FOUND);
            else stop(Travel.get().reason());
            asked = null;
            return;
        }
        switch (step) {
            case SEARCH -> {
                if (clock % 10 == 0) last = judge();
                if (last == null) search();
                else {
                    // It stands still until the rest has arrived: a structure can still turn out to explain it.
                    halt();
                    step(Step.CHECK);
                }
            }
            case CHECK -> check();
            case DIG -> dig();
            case LEAVE -> {
                if (waited < GOODBYE) return;
                step = Step.FOUND;
                Leave.server("You found a base!", checking.what() + "\n\nat " + last.x + " " + last.y + " " + last.z + "\n\nIt's in your base book.");
            }
            case GO -> {
                if (mine(Travel.State.ARRIVED) || mine(Travel.State.STUCK) || nowhere() || Math.hypot(last.x + 0.5 - mc.player.getX(), last.z + 0.5 - mc.player.getZ()) < 3) {
                    halt();
                    step(Step.FOUND);
                } else to(new BlockPos(last.x, ground(last.x, last.z, last.y), last.z), 2);
            }
            default -> {}
        }
    }

    // ------------------------------------------------------------ judging

    /** Something in the chunks that were sent and looked at since the last time, or null. */
    private Found judge() {
        int reach = mc.options.getEffectiveRenderDistance() + 1, cx = mc.player.chunkPosition().x, cz = mc.player.chunkPosition().z;
        long now = System.currentTimeMillis();
        for (int x = cx - reach; x <= cx + reach; x++) {
            for (int z = cz - reach; z <= cz + reach; z++) {
                long made = settled(x, z, now);
                if (made < 0 || judged.getOrDefault(ChunkReport.key(x, z), -1L) == made) continue;
                Found f = look(x, z);
                if (f != null && finds.stream().noneMatch(o -> Math.abs(o.x - f.x) < SAME && Math.abs(o.z - f.z) < SAME)) return f;
                judged.put(ChunkReport.key(x, z), made);
            }
        }
        return null;
    }

    /** When the newest report on a chunk and those around it was made, or -1 while there isn't one of each or they're too fresh. */
    private static long settled(int cx, int cz, long now) {
        long newest = -1;
        for (int x = cx - NEIGHBOURS; x <= cx + NEIGHBOURS; x++) {
            for (int z = cz - NEIGHBOURS; z <= cz + NEIGHBOURS; z++) {
                ChunkReport r = UnityClient.get().world.report(x, z);
                if (r == null || now - r.time < SETTLED) return -1;
                newest = Math.max(newest, r.time);
            }
        }
        return newest;
    }

    private Found look(int cx, int cz) {
        if (reasons.has(HIDDEN)) {
            Finds.Hit hit = Finds.hidden(cx, cz, 0, EVERYWHERE, 1, false);
            if (hit != null && !hit.what().contains("side by side")) return new Found(hit.x(), hit.y(), hit.z(), hit.what() + ", listed but not sent");
        }
        ChunkReport report = UnityClient.get().world.report(cx, cz);
        if (reasons.has(BLOCKS) && !report.spots.isEmpty()) {
            // A base can lie across the edge of a chunk.
            Map<String, Integer> kinds = new TreeMap<>();
            for (int x = cx - 1; x <= cx + 1; x++) for (int z = cz - 1; z <= cz + 1; z++) for (ChunkReport.Spot s : UnityClient.get().world.report(x, z).spots) kinds.merge(s.block().replace('_', ' '), 1, Integer::sum);
            ChunkReport.Spot at = report.spots.getFirst();
            if (kinds.values().stream().mapToInt(n -> n).sum() >= least.i()) return new Found(at.x(), at.y(), at.z(), kinds.entrySet().stream().sorted(Comparator.comparingInt(k -> -k.getValue())).limit(4).map(k -> k.getValue() + " " + k.getKey()).collect(Collectors.joining(", ")));
        }
        if (reasons.has(PACKED)) for (Evidence e : report.evidence) if (e.box() != null && e.title().contains("side by side")) return new Found(e.box()[0], e.box()[1], e.box()[2], e.title());
        return null;
    }

    private void check() {
        if (waited < CHECKED || UnityClient.get().world.waiting() > 0 && waited < PATIENCE) return;
        Found still = null;
        int cx = last.x >> 4, cz = last.z >> 4;
        for (int x = cx - 1; x <= cx + 1 && still == null; x++) for (int z = cz - 1; z <= cz + 1 && still == null; z++) if (settled(x, z, Long.MAX_VALUE) >= 0) still = look(x, z);
        if (still == null) {
            last = null;
            step(Step.SEARCH);
            return;
        }
        last = still;
        finds.add(still);
        String coords = still.x + " " + still.y + " " + still.z;
        UnityClient.get().notifications.post(NotificationManager.Type.SUCCESS, "Base found", still.what + ", at " + coords, color.argb(), 0);
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1, 0.6f));
        UnityClient.get().events.post(new Events.Found(Events.Found.Kind.BASE, "Base found", still.what, still.x, still.y, still.z));
        CommandManager.say("Base Hunter found " + still.what + " at ", coords, ".");
        switch (then.get()) {
            case STOP -> step(visit.get() ? Step.GO : Step.FOUND);
            case GO_ON -> {
                last = null;
                step(Step.SEARCH);
            }
            default -> {
                checking.begin(new Finds.Hit(still.x, still.y, still.z, still.what, still.what.contains("listed but not sent")));
                step(Step.DIG);
            }
        }
    }

    private void dig() {
        switch (checking.tick()) {
            case CERTAIN -> {
                CommandManager.say("Base Hunter is certain, it's a base: " + checking.what() + ", at ", last.x + " " + last.y + " " + last.z, "");
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1, 0.6f));
                step(then.get() == Then.DIG_AND_LOG_OUT ? Step.LEAVE : Step.FOUND);
            }
            // Down in a shaft there's no going on by itself.
            case NOTHING, STUCK -> stop("It couldn't make sure (" + checking.percent() + "%). " + checking.why());
            case YOURS -> step(Step.FOUND);
            default -> {}
        }
    }

    // ------------------------------------------------------------ travelling

    private void search() {
        Vec3 me = mc.player.position();
        double cx = me.x / 16, cz = me.z / 16;
        int size = spacing.i();
        if (pattern == null || pattern.spacing() != size) {
            pattern = new SearchPattern(pattern == null ? Mth.floor(cx) : pattern.startX(), pattern == null ? Mth.floor(cz) : pattern.startZ(), size, size / 2, Math.max(1, farthest.i() / 16 / size));
            done.clear();
            next = null;
        }
        // What it goes through on the way is done as well.
        SearchPattern.Stop here = pattern.at(cx, cz);
        if (Math.max(Math.abs(here.x() + 0.5 - cx), Math.abs(here.z() + 0.5 - cz)) < size * 0.3) done.add(here);
        // In the air it turns before it would begin to come down.
        boolean over = next != null && mc.player.isFallFlying() && Math.hypot(next.x() + 0.5 - cx, next.z() + 0.5 - cz) * 16 < TURN;
        if (next != null && (over || mine(Travel.State.ARRIVED) || Math.max(Math.abs(next.x() + 0.5 - cx), Math.abs(next.z() + 0.5 - cz)) < 1.5)) {
            done.add(next);
            stuck = 0;
            next = null;
        } else if (next != null && (mine(Travel.State.STUCK) || nowhere())) {
            done.add(next);
            next = null;
            if (++stuck >= STUCK) {
                stop("It can't get any further" + (mine(Travel.State.STUCK) ? ": " + Travel.get().reason() : " from here"));
                return;
            }
        } else if (next != null && waited % 20 == 0 && followed.stream().noneMatch(r -> r.cx() == next.x() && r.cz() == next.z()) && done(next)) next = null;
        Reach lead = follow.get() && (next == null || waited % 20 == 0) ? lead() : null;
        if (lead != null) {
            followed.add(lead);
            CommandManager.say("Base Hunter: somebody, or a chunk loader, keeps the land loaded here. It has a look around ", (lead.cx() * 16 + 8) + " " + (lead.cz() * 16 + 8), ".");
            SearchPattern.Stop on = pattern.at(lead.cx() + 0.5, lead.cz() + 0.5);
            // Its square may have been looked at from afar.
            done.remove(on);
            turn();
            next = new SearchPattern.Stop(on.col(), on.row(), lead.cx(), lead.cz());
            height = mc.player.getBlockY();
            heading = Math.atan2(next.z() + 0.5 - cz, next.x() + 0.5 - cx);
            begun = true;
            waited = 0;
        }
        if (next == null) {
            // What arrived where it stands is looked at first: that can save the way.
            if (waited < 40 && UnityClient.get().world.waiting() > 0) return;
            turn();
            next = choose(cx, cz);
            height = mc.player.getBlockY();
            waited = 0;
            if (next == null) {
                stop("It has been everywhere within " + Format.distance(farthest.get()));
                return;
            }
        }
        to(target(), 16);
    }

    /** Where somebody nobody sees keeps chunks loaded, as long as it hasn't been there for that. */
    private Reach lead() {
        double most = farthest.get() / 16;
        for (Reach r : UnityClient.get().modules.get(PlayerFinder.class).reaches()) {
            if (Math.abs(r.cx() - pattern.startX()) > most || Math.abs(r.cz() - pattern.startZ()) > most || followed.stream().anyMatch(r::near)) continue;
            return r;
        }
        return null;
    }

    private SearchPattern.Stop choose(double cx, double cz) {
        SearchPattern.Stop to = null;
        if (route.get() == Route.LONG_WAYS) {
            double yaw = Math.toRadians(mc.player.getYRot());
            boolean flies = mc.player.isFallFlying() || way.get() != Travel.Way.WALK && Rockets.wear() >= Rockets.FRESH && Rockets.count() >= 2;
            // The first one goes where you look.
            to = pattern.leg(cx, cz, begun ? heading : Math.atan2(Math.cos(yaw), -Math.sin(yaw)), far.get() / 16 / (flies ? 1 : 3), this::done, begun ? ThreadLocalRandom.current() : () -> 0);
        }
        if (to == null) to = pattern.next(cx, cz, this::done);
        if (to != null) heading = Math.atan2(to.z() + 0.5 - cz, to.x() + 0.5 - cx);
        begun = true;
        return to;
    }

    private BlockPos target() {
        int x = next.x() * 16 + 8, z = next.z() * 16 + 8;
        return new BlockPos(x, ground(x, z, height), z);
    }

    /** Whether it's been on its way for long without coming any nearer, as on an island with no way off it. */
    private boolean nowhere() {
        if (asked == null || Behind.busy() || CameraRig.get() != null && CameraRig.get().still()) return false;
        double left = Math.hypot(asked.getX() + 0.5 - mc.player.getX(), asked.getZ() + 0.5 - mc.player.getZ());
        if (left < closest - 4) {
            closest = left;
            since = 0;
        }
        return ++since > HOPELESS;
    }

    /** Asks once: while it's on its way there, nothing changes. */
    private void to(BlockPos at, int within) {
        if (at.equals(asked) && Travel.get().owner() == this || waited % 20 != 1) return;
        if (Travel.get().go(this, at, within, way.get())) asked = at;
    }

    /** Whether all of a stop's square has been looked at. */
    private boolean done(SearchPattern.Stop s) {
        if (done.contains(s)) return true;
        var world = UnityClient.get().world;
        int x0 = s.col() * spacing.i(), z0 = s.row() * spacing.i();
        for (int x = x0; x < x0 + spacing.i(); x++) for (int z = z0; z < z0 + spacing.i(); z++) if (world.report(x, z) == null && (!skip.get() || world.explored() == null || world.explored().get(x, z) == null)) return false;
        done.add(s);
        return true;
    }

    /** Where you'd stand there, or {@code otherwise} as long as that hasn't been sent. */
    private static int ground(int x, int z, int otherwise) {
        return mc.level.getChunkSource().hasChunk(x >> 4, z >> 4) ? mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) : otherwise;
    }

    private void stop(String reason) {
        halt();
        step(Step.STOPPED);
        why = reason;
        UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "Base Hunter stopped", reason);
        CommandManager.say("Base Hunter stopped. " + reason + ".");
        if (mc.player != null) UnityClient.get().events.post(new Events.Found(Events.Found.Kind.STOPPED, "Base Hunter stopped", reason, mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ()));
    }

    private void draw(unity.rendering.WorldCanvas c) {
        if (last == null) return;
        c.throughWalls(true);
        AABB box = new AABB(last.x, last.y, last.z, last.x + 1, last.y + 1, last.z + 1).inflate(0.03);
        c.fill(box, Theme.fade(color.argb(), 0.25f), Theme.fade(color.argb(), 0.1f));
        c.corners(box, 0.3f, 2, color.argb());
        c.tracer(last.x + 0.5, last.y + 0.5, last.z + 0.5, 1.25f, color.argb(), 0.8f);
    }

    /** What it stopped at, or null while it's searching. */
    public Found found() {
        return step == Step.GO || step == Step.FOUND ? last : null;
    }

    /** How many it has found in this world. */
    public int count() {
        return finds.size();
    }

    /** Whether it has finished moving and waits for you. */
    public boolean waiting() {
        return step == Step.FOUND || step == Step.STOPPED;
    }

    /** The chunk it's on its way to, as {x, z}, or null. */
    public int[] heading() {
        return next == null ? null : new int[] {next.x(), next.z()};
    }

    @Override
    protected void onEnable() {
        // Not by itself when the game starts or you join: that's for you to say.
        step = Step.STOPPED;
        why = "";
        goOn();
    }

    @Override
    protected void onDisable() {
        forget();
        step = Step.STOPPED;
    }

    @Override
    public String status() {
        Travel t = Travel.get();
        if (step != Step.STOPPED && step != Step.FOUND && t.owner() != null && t.owner() != this && (t.state() == Travel.State.PLANNING || t.state() == Travel.State.MOVING)) return "waiting for " + t.owner().name;
        return switch (step) {
            case SEARCH -> judged.size() + " chunks" + (finds.isEmpty() ? "" : ", " + finds.size() + (finds.size() == 1 ? " base" : " bases"));
            case CHECK -> "checking";
            case GO -> "going to it";
            case DIG -> "digging to it, " + checking.percent() + "% sure";
            case LEAVE -> "a base! Logging out";
            case FOUND -> "found";
            case STOPPED -> why.isEmpty() ? "stopped" : why;
        };
    }
}
