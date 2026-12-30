package unity.modules.exploration;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallSkullBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.config.JsonStore;
import unity.core.CommandManager;
import unity.core.NotificationManager;
import unity.core.Session;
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
import unity.travel.View;
import unity.utils.Behind;
import unity.utils.ChunkSweep;
import unity.utils.Format;
import unity.utils.SearchPattern;
import unity.world.mapping.ExploredLog;
import unity.world.seed.Locator;

/**
 * Finds the ships of End cities by the shape of their bow, and item frames with an elytra once the server shows them.
 * If it's told to it goes there, and with nothing left to go to it looks at the places where End cities can be.
 */
@ModuleInfo(id = "elytra-finder", name = "Elytra Finder", category = Category.EXPLORATION, icon = "feather", since = "1.7", description = "Marks End ships and elytras in item frames, and can travel to them and search the End by itself. Servers only show item frames when you're close, so from further away it marks the ship.")
public final class ElytraFinder extends Module {
    /** SHIP: there should be a frame, but the server hasn't shown it yet. GONE: you're beside where it was, and there's none. */
    public enum State { SHIP, ELYTRA, EMPTY, GONE, TAKEN }

    /** @param at where the item frame is, or has to be */
    public record Place(BlockPos at, boolean ship, State state, boolean visited) {}

    /** Something in an item frame. */
    public record Framed(BlockPos at, String item) {}

    private enum Step { NEXT, GO, SEARCH, TAKE, PICK_UP, STOPPED }

    /**
     * End cities stand on a grid of 20 chunks, in the first nine of each square, on the islands further out than 1000 blocks.
     * Their ships reach a little further.
     */
    private static final int GRID = 20, LEG = 95, MIDDLE = 4, REACH = 8, NOTHING = 64;
    /** Purpur in the bow of a ship: to the side, up, and back from the dragon's head. */
    private static final int[][] BOW = {{0, -1, 1}, {0, -1, 2}, {0, -1, 3}, {0, -1, 4}, {-1, -1, 5}, {0, -1, 5}, {1, -1, 5}, {0, -2, 3}, {0, -2, 4}, {0, -2, 5}, {0, -3, 4}, {0, -3, 5}, {-1, -3, 6}, {0, -3, 6}, {1, -3, 6}, {0, -4, 5}, {-1, -4, 6}, {0, -4, 6}, {1, -4, 6}};
    /** Any server shows an item frame from this near, so one that isn't there is gone. */
    private static final double SHOWN = 20;
    /** How far from your eyes a frame can be to hit it, with a little to spare, and to look at it. */
    private static final double ARM = 2.8, LOOK = 3.5;
    private static final int LOOKS = 6, STUCK = 3, HOPELESS = 800, SHIPS = 8;

    private final BoolSetting all = add(new BoolSetting("All item frames", "Also marks every other item frame the server shows, with what's in it.", false));
    private final BoolSetting tracer = add(new BoolSetting("Tracer", "A line to the nearest elytra or ship you haven't been to.", true));
    private final BoolSetting notify = add(new BoolSetting("Notify", "A message with the coordinates for each new one.", true));
    private final ColorSetting color = add(new ColorSetting("Colour", "Of elytras and ships.", 0xFFC9A0FF));
    private final BoolSetting travel = add(new BoolSetting("Travel there", "Goes to the nearest one you haven't been to. In the End it searches when it knows of none.", false));
    private final ModeSetting<Travel.Way> way = add(Setting.when(travel::get, new ModeSetting<>("Way", "Auto flies when you wear an elytra, have rockets and it's far. In the Nether it always walks.", Travel.Way.AUTO)));
    private final BoolSetting stop = add(Setting.when(travel::get, new BoolSetting("Stop at each", "Waits beside an elytra until you press Go on.", true)));
    private final BoolSetting take = add(Setting.when(travel::get, new BoolSetting("Take it", "Hits the frame as you would, and walks onto the elytra that drops.", false)));
    private final NumberSetting farthest = add(Setting.when(travel::get, new NumberSetting("Farthest", "How far from where it began it searches.", 10_000, 1000, 100_000, 1000, " m")));

    private final BoolSetting straight = add(Setting.when(travel::get, new BoolSetting("Straight to ships", "Goes from ship to ship without searching once Seed Finder has the world's seed: Structure Locator works out from it where they are.", true)));

    private static final class Find {
        final BlockPos at;
        boolean ship;
        State state = State.SHIP;
        /** Which way the frame looks, or null. */
        Direction faces;
        boolean visited, told, unreachable;
        /** How many looks in a row nothing was there. */
        int missing;

        Find(BlockPos at, boolean ship) {
            this.at = at;
            this.ship = ship;
        }

        /** Where to stand for it: in front, and not on the floor above. */
        BlockPos front() {
            return faces == null || faces.getAxis().isVertical() ? at : at.relative(faces).below();
        }

        boolean open() {
            return !visited && !unreachable && (state == State.SHIP || state == State.ELYTRA);
        }
    }

    /** Where a ship's item frame has to be, and which way it looks. */
    private record Ship(BlockPos frame, Direction faces) {}

    private final ChunkSweep<Ship> ships = new ChunkSweep<>(this::ships);
    private final Map<BlockPos, Find> finds = new HashMap<>();
    /** Stops of the search it has been to, as "column row". */
    private final Set<String> been = new HashSet<>();
    private final Set<SearchPattern.Stop> skipped = new HashSet<>();
    private List<Framed> framed = List.of();
    private ExploredLog seen;
    private Path file;
    private boolean dirty, travelling, inEnd;
    private Step step = Step.STOPPED;
    private Find goal;
    private SearchPattern pattern;
    private double heading;
    private SearchPattern.Stop next;
    /** Ships worked out from the seed, and whether it asked for them. With none left it searches as without a seed. */
    private List<Locator.Place> told = List.of();
    private Locator.Place ship;
    private boolean asking, none;
    private int clock, waited, before, stuck, height;
    private String why = "";
    /** Where Travel was last asked to go, or null when nothing it says is about this any more. */
    private BlockPos asked;
    private double least;
    private int since;

    public ElytraFinder() {
        add(Setting.when(travel::get, new ActionSetting("Go on", "Travels again after it has stopped.", "Go on", this::goOn)));
        on(Events.WorldChange.class, e -> {
            leave();
            // Not by itself when you join: that's for you to say. Through a portal it goes on.
            if (e.level() == null) step = Step.STOPPED;
            else enter();
        });
        on(Events.Tick.class, e -> tick());
        on(Events.WorldRender.class, e -> draw(e.canvas()));
        on(Events.HudRender.class, e -> label(e.labels()));
    }

    // ------------------------------------------------------------ what's known about this server

    private void enter() {
        inEnd = mc.level.dimension() == Level.END;
        String name = Session.fileName(UnityClient.get().session.dimension());
        file = UnityClient.get().session.folder("elytras").resolve(name + ".json");
        ExploredLog log = seen = new ExploredLog(file.resolveSibling(name + ".gz"));
        JsonObject json = JsonStore.read(file).json();
        UnityClient.get().workers.io(log::open);
        if (json == null) return;
        for (JsonElement e : JsonStore.array(json, "places")) {
            if (!(e instanceof JsonObject o)) continue;
            Find f = new Find(new BlockPos((int) JsonStore.number(o, "x", 0), (int) JsonStore.number(o, "y", 0), (int) JsonStore.number(o, "z", 0)), JsonStore.bool(o, "ship", true));
            for (State s : State.values()) if (s.name().equals(JsonStore.string(o, "state", ""))) f.state = s;
            f.faces = Direction.byName(JsonStore.string(o, "faces", ""));
            f.visited = JsonStore.bool(o, "visited", false);
            f.told = true;
            finds.put(f.at, f);
        }
        for (JsonElement e : JsonStore.array(json, "searched")) if (e.isJsonPrimitive()) been.add(e.getAsString());
    }

    private void forget() {
        told = List.of();
        ship = null;
        asking = none = false;
    }

    private void leave() {
        halt();
        save();
        ships.clear();
        finds.clear();
        been.clear();
        skipped.clear();
        framed = List.of();
        goal = null;
        pattern = null;
        forget();
        next = null;
        seen = null;
        file = null;
        if (step != Step.STOPPED) step = Step.NEXT;
    }

    private void save() {
        if (seen != null) UnityClient.get().workers.io(seen::save);
        if (!dirty || file == null) return;
        dirty = false;
        JsonObject json = new JsonObject();
        JsonArray places = new JsonArray(), searched = new JsonArray();
        for (Find f : finds.values()) {
            JsonObject o = new JsonObject();
            o.addProperty("x", f.at.getX());
            o.addProperty("y", f.at.getY());
            o.addProperty("z", f.at.getZ());
            o.addProperty("ship", f.ship);
            o.addProperty("state", f.state.name());
            o.addProperty("visited", f.visited);
            if (f.faces != null) o.addProperty("faces", f.faces.getName());
            places.add(o);
        }
        been.forEach(searched::add);
        json.add("places", places);
        json.add("searched", searched);
        Path to = file;
        UnityClient.get().workers.io(() -> {
            try {
                JsonStore.write(to, json);
            } catch (IOException e) {
                UnityClient.LOG.warn("Couldn't save where the elytras are", e);
            }
        });
    }

    // ------------------------------------------------------------ finding

    private void tick() {
        if (seen == null) enter();
        clock++;
        if (inEnd) ships.tick(mc.options.getEffectiveRenderDistance() * 16);
        if (clock % 10 == 0) look();
        if (clock % 1200 == 0) save();
        boolean wanted = travel.get();
        if (wanted != travelling) {
            travelling = wanted;
            if (wanted) goOn();
            else {
                step = Step.STOPPED;
                halt();
            }
        }
        if (step != Step.STOPPED) go();
    }

    /** Where the item frames of the ships in a chunk are. Every chunk the server sends comes by here. */
    private List<Ship> ships(LevelChunk chunk) {
        if (seen.get(chunk.getPos().x, chunk.getPos().z) == null) seen.seen(chunk.getPos().x, chunk.getPos().z, System.currentTimeMillis());
        List<Ship> out = new ArrayList<>();
        for (int s = 0; s < chunk.getSections().length; s++) {
            LevelChunkSection section = chunk.getSections()[s];
            if (section.hasOnlyAir() || !section.maybeHas(b -> b.is(Blocks.DRAGON_WALL_HEAD) || b.is(Blocks.OBSIDIAN)) || !section.maybeHas(ElytraFinder::purpur)) continue;
            for (int i = 0; i < 4096; i++) {
                BlockState b = section.getBlockState(i & 15, i >> 8, i >> 4 & 15);
                if (!b.is(Blocks.DRAGON_WALL_HEAD) && !b.is(Blocks.OBSIDIAN)) continue;
                BlockPos p = new BlockPos(chunk.getPos().getMinBlockX() + (i & 15), chunk.getSectionYFromSectionIndex(s) * 16 + (i >> 8), chunk.getPos().getMinBlockZ() + (i >> 4 & 15));
                Ship ship = b.is(Blocks.OBSIDIAN) ? byKeel(p) : bow(p, b.getValue(WallSkullBlock.FACING)) ? behind(p, b.getValue(WallSkullBlock.FACING)) : null;
                if (ship != null && !out.contains(ship)) out.add(ship);
            }
        }
        return out;
    }

    /** Two rows of obsidian lie in the keel, also when the head has been taken. {@code p} is one of its blocks. */
    private static Ship byKeel(BlockPos p) {
        for (Direction f : Direction.Plane.HORIZONTAL) {
            if (mc.level.getBlockState(p.relative(f)).is(Blocks.OBSIDIAN) || !mc.level.getBlockState(p.relative(f.getOpposite())).is(Blocks.OBSIDIAN)) continue;
            for (int side = -1; side <= 1; side += 2) {
                BlockPos head = p.above(6).relative(f, 12).relative(f.getClockWise(), side);
                if (bow(head, f)) return behind(head, f);
            }
        }
        return null;
    }

    /** Whether the bow of a ship is behind a dragon's head here. Not while part of it hasn't been sent. */
    private static boolean bow(BlockPos head, Direction facing) {
        int there = 0;
        for (int[] o : BOW) {
            BlockPos p = head.relative(facing.getOpposite(), o[2]).relative(facing.getClockWise(), o[0]).above(o[1]);
            if (!mc.level.getChunkSource().hasChunk(p.getX() >> 4, p.getZ() >> 4)) return false;
            if (purpur(mc.level.getBlockState(p))) there++;
        }
        return there >= BOW.length * 3 / 4;
    }

    private static Ship behind(BlockPos head, Direction facing) {
        return new Ship(head.relative(facing.getOpposite(), 7).below(3), facing.getOpposite());
    }

    private static boolean purpur(BlockState b) {
        return b.is(Blocks.PURPUR_BLOCK) || b.is(Blocks.PURPUR_PILLAR);
    }

    private void look() {
        Set<BlockPos> shown = new HashSet<>();
        List<Framed> others = new ArrayList<>();
        for (Ship s : ships.all()) {
            Find f = finds.computeIfAbsent(s.frame, k -> new Find(k, true));
            f.faces = s.faces;
            f.ship = true;
        }
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof ItemFrame frame)) continue;
            BlockPos at = frame.getPos();
            ItemStack item = frame.getItem();
            boolean elytra = item.is(Items.ELYTRA);
            Find f = elytra ? finds.computeIfAbsent(at, k -> new Find(k, false)) : finds.get(at);
            if (f != null) {
                shown.add(at);
                f.missing = 0;
                f.faces = frame.getDirection();
                state(f, elytra ? State.ELYTRA : f.state == State.TAKEN ? State.TAKEN : State.EMPTY);
            }
            if (!elytra && all.get() && !item.isEmpty()) others.add(new Framed(at, item.getHoverName().getString() + (item.getCount() > 1 ? " x" + item.getCount() : "")));
        }
        framed = others;
        for (Find f : finds.values()) {
            if (shown.contains(f.at) || f.state == State.GONE || f.state == State.TAKEN) continue;
            // Far away it says nothing that a frame isn't shown.
            f.missing = f.at.closerToCenterThan(mc.player.position(), SHOWN) && mc.level.getChunkSource().hasChunk(f.at.getX() >> 4, f.at.getZ() >> 4) ? f.missing + 1 : 0;
            if (f.missing >= LOOKS) state(f, State.GONE);
        }
        for (Find f : finds.values()) if (!f.told) tell(f);
    }

    private void state(Find f, State state) {
        if (f.state == state) return;
        // It's been put back.
        if (state == State.ELYTRA && f.state != State.SHIP) f.visited = false;
        f.state = state;
        dirty = true;
    }

    private void tell(Find f) {
        f.told = true;
        dirty = true;
        UnityClient.get().events.post(new Events.Found(f.state == State.ELYTRA ? Events.Found.Kind.ELYTRA : Events.Found.Kind.SHIP, f.state == State.ELYTRA ? "Elytra found" : "End ship found", "", f.at.getX(), f.at.getY(), f.at.getZ()));
        if (!notify.get()) return;
        String title = f.state == State.ELYTRA ? "Elytra found" : "End ship found", at = coords(f.at);
        UnityClient.get().notifications.post(NotificationManager.Type.SUCCESS, title, "At " + at, color.argb(), 0);
        CommandManager.say(title + " at ", at, ".");
    }

    private static String coords(BlockPos p) {
        return p.getX() + " " + p.getY() + " " + p.getZ();
    }

    // ------------------------------------------------------------ going there

    public void goOn() {
        if (!isEnabled() || mc.player == null || !travel.get() || step != Step.STOPPED) return;
        finds.values().forEach(f -> f.unreachable = false);
        skipped.clear();
        stuck = 0;
        pattern = null;
        forget();
        step(Step.NEXT);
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
        least = Double.MAX_VALUE;
        since = 0;
    }

    private void halt() {
        if (Travel.get().owner() == this) Travel.get().stop(this);
        asked = null;
        least = Double.MAX_VALUE;
        since = 0;
    }

    private void stop(NotificationManager.Type type, String title, String text) {
        halt();
        step(Step.STOPPED);
        why = title;
        UnityClient.get().notifications.post(type, title, text);
        if (type == NotificationManager.Type.SUCCESS) mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1, 0.6f));
        CommandManager.say(title + ". " + text + ".");
    }

    private void go() {
        waited++;
        if (mc.player.isDeadOrDying()) {
            stop(NotificationManager.Type.WARNING, "Elytra Finder stopped", "You died");
            return;
        }
        if (mine(Travel.State.IDLE)) {
            stop(NotificationManager.Type.INFO, "Elytra Finder stopped", Travel.get().reason());
            return;
        }
        switch (step) {
            case NEXT -> {
                goal = nearest();
                if (goal != null) step(Step.GO);
                else if (inEnd) step(Step.SEARCH);
            }
            case GO -> there();
            case SEARCH -> search();
            case TAKE -> take();
            case PICK_UP -> pickUp();
            default -> {}
        }
    }

    private Find nearest() {
        Vec3 me = mc.player.position();
        return finds.values().stream().filter(Find::open).min(Comparator.comparingDouble(f -> f.at.distToCenterSqr(me))).orElse(null);
    }

    private void there() {
        if (!goal.open()) {
            halt();
            step(Step.NEXT);
            return;
        }
        Travel t = Travel.get();
        ItemFrame frame = frame(goal.at);
        boolean near = frame != null && frame.getBoundingBox().getCenter().closerThan(mc.player.getEyePosition(), take.get() ? ARM : LOOK) && inView(goal.at) || mine(Travel.State.ARRIVED);
        // The server shows the frame, or it's plain that there's none, a moment after you get there.
        if (near && goal.state == State.ELYTRA) {
            halt();
            goal.visited = true;
            dirty = true;
            stuck = 0;
            if (take.get()) {
                before = carried();
                step(Step.TAKE);
            } else done("At an elytra", "In the item frame at " + coords(goal.at));
        } else if (mine(Travel.State.STUCK) || nowhere()) {
            goal.unreachable = true;
            CommandManager.say("Elytra Finder can't get to ", coords(goal.at), ". " + (mine(Travel.State.STUCK) ? t.reason() : "It didn't come any nearer") + ".");
            halt();
            step(Step.NEXT);
        } else if (!near) to(goal.front(), take.get() ? 1 : 2);
    }

    private static ItemFrame frame(BlockPos at) {
        for (ItemFrame f : mc.level.getEntitiesOfClass(ItemFrame.class, new AABB(at).inflate(0.5))) if (f.getPos().equals(at)) return f;
        return null;
    }

    private static boolean inView(BlockPos p) {
        return mc.level.clip(new ClipContext(mc.player.getEyePosition(), Vec3.atCenterOf(p), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player)).getType() == HitResult.Type.MISS;
    }

    private void done(String title, String text) {
        if (stop.get()) stop(NotificationManager.Type.SUCCESS, title, text);
        else step(Step.NEXT);
    }

    private boolean mine(Travel.State state) {
        Travel t = Travel.get();
        return asked != null && t.owner() == this && asked.equals(t.target()) && t.state() == state;
    }

    /** Whether it's been on its way for long without coming any nearer, as on an island with no way off it. */
    private boolean nowhere() {
        if (asked == null || Behind.busy() || CameraRig.get() != null && CameraRig.get().still()) return false;
        double left = Math.hypot(asked.getX() + 0.5 - mc.player.getX(), asked.getZ() + 0.5 - mc.player.getZ());
        if (left < least - 4) {
            least = left;
            since = 0;
        }
        return ++since > HOPELESS;
    }

    /** Asks once: while it's on its way there, nothing changes. */
    private void to(BlockPos at, int within) {
        if (at.equals(asked) && Travel.get().owner() == this || waited % 20 != 1) return;
        if (Travel.get().go(this, at, within, way.get())) asked = at;
    }

    private void search() {
        if (nearest() != null) {
            halt();
            next = null;
            step(Step.NEXT);
            return;
        }
        Vec3 me = mc.player.position();
        double cx = me.x / 16, cz = me.z / 16;
        if (pattern == null) pattern = new SearchPattern(Mth.floor(cx), Mth.floor(cz), GRID, MIDDLE, Math.max(1, farthest.i() / 16 / GRID));
        boolean over = next != null && mc.player.isFallFlying() && Math.hypot(next.x() + 0.5 - cx, next.z() + 0.5 - cz) * 16 < 110;
        if (next != null && (over || mine(Travel.State.ARRIVED) || Math.max(Math.abs(next.x() + 0.5 - cx), Math.abs(next.z() + 0.5 - cz)) < 1.5)) {
            been.add(next.col() + " " + next.row());
            dirty = true;
            stuck = 0;
            next = null;
        } else if (next != null && (mine(Travel.State.STUCK) || nowhere())) {
            skipped.add(next);
            next = null;
            if (++stuck >= STUCK) {
                stop(NotificationManager.Type.WARNING, "Elytra Finder stopped", "It can't get any further" + (mine(Travel.State.STUCK) ? ": " + Travel.get().reason() : " from here"));
                return;
            }
        }
        // What the server sends on the way there can be enough.
        if (next != null && waited % 20 == 0 && searched(next)) next = null;
        if ((next == null || ship == null && waited % 20 == 0) && ship(me)) return;
        if (next == null) {
            turn();
            ship = null;
            // Flying from island to island in small patches would be one long turn: far and straight sees more.
            next = mc.player.isFallFlying() || way.get() != Travel.Way.WALK && Rockets.wear() >= Rockets.FRESH && Rockets.count() >= 2 ? pattern.leg(cx, cz, heading, LEG, this::searched, ThreadLocalRandom.current()) : null;
            if (next == null) next = pattern.next(cx, cz, this::searched);
            if (next != null) heading = Math.atan2(next.z() + 0.5 - cz, next.x() + 0.5 - cx);
            height = mc.player.getBlockY();
            waited = 0;
            if (next == null) {
                stop(NotificationManager.Type.INFO, "Elytra Finder stopped", "It has looked everywhere within " + Format.distance(farthest.get()));
                return;
            }
        }
        if (ship != null) {
            to(new BlockPos(ship.x(), ship.y(), ship.z()), 16);
            return;
        }
        int x = next.x() * 16 + 8, z = next.z() * 16 + 8, top = mc.level.getChunkSource().hasChunk(next.x(), next.z()) ? mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) : mc.level.getMinY();
        // Nothing but void there, or not known yet: about as high as here.
        to(new BlockPos(x, top > mc.level.getMinY() ? top : height, z), 16);
    }

    /** Off to the nearest ship the seed tells of, if there's one it hasn't been to. */
    private boolean ship(Vec3 me) {
        StructureLocator locator = UnityClient.get().modules.get(StructureLocator.class);
        if (!straight.get() || !locator.knows()) return false;
        double far = farthest.get();
        Locator.Place best = told.stream().filter(p -> Math.hypot(p.x() - pattern.startX() * 16.0, p.z() - pattern.startZ() * 16.0) <= far && !searched(stop(p))).min(Comparator.comparingDouble(p -> Math.hypot(p.x() - me.x, p.z() - me.z))).orElse(null);
        // The nearest it knows of can be further than one it hasn't asked for: those come around where it asked.
        if (best == null && !asking && !none) {
            asking = true;
            int most = told.size() + SHIPS;
            locator.near(Locator.Kind.END_SHIP, (int) me.x, (int) me.z, most, far, all -> {
                asking = false;
                none = all.size() < most && all.size() <= told.size();
                told = all.stream().filter(Locator.Place::sure).toList();
            });
        }
        if (best == null) return false;
        turn();
        ship = best;
        next = stop(best);
        heading = Math.atan2(next.z() + 0.5 - me.z / 16, next.x() + 0.5 - me.x / 16);
        waited = 0;
        return true;
    }

    private static SearchPattern.Stop stop(Locator.Place p) {
        return new SearchPattern.Stop(Math.floorDiv(p.x() >> 4, GRID), Math.floorDiv(p.z() >> 4, GRID), p.x() >> 4, p.z() >> 4);
    }

    /** The ship it's on its way to by the seed, or null. */
    public Locator.Place ship() {
        return step == Step.SEARCH ? ship : null;
    }

    private boolean searched(SearchPattern.Stop s) {
        if (skipped.contains(s) || been.contains(s.col() + " " + s.row()) || Math.hypot(s.x(), s.z()) < NOTHING) return true;
        for (int x = s.x() - REACH; x <= s.x() + REACH; x++) for (int z = s.z() - REACH; z <= s.z() + REACH; z++) if (seen.get(x, z) == null) return false;
        return true;
    }

    private void take() {
        ItemFrame frame = frame(goal.at);
        if (frame == null || !frame.getItem().is(Items.ELYTRA)) {
            step(Step.PICK_UP);
            return;
        }
        if (waited > 200) {
            stop(NotificationManager.Type.WARNING, "Elytra not taken", "Something is in the way of the frame at " + coords(goal.at));
            return;
        }
        if (Behind.busy() || !aim(frame.getBoundingBox().getCenter()) || waited % 10 != 0) return;
        if (mc.hitResult instanceof EntityHitResult hit && hit.getEntity() == frame) {
            mc.gameMode.attack(mc.player, frame);
            mc.player.swing(InteractionHand.MAIN_HAND);
        }
    }

    private void pickUp() {
        if (carried() > before) {
            halt();
            goal.state = State.TAKEN;
            dirty = true;
            done("Elytra taken", "It was at " + coords(goal.at));
            return;
        }
        if (waited > 400 || mine(Travel.State.STUCK)) {
            stop(NotificationManager.Type.WARNING, "Elytra not picked up", mc.player.getInventory().getFreeSlot() < 0 ? "Your inventory is full" : "It's somewhere near " + coords(goal.at));
            return;
        }
        ItemEntity item = mc.level.getEntitiesOfClass(ItemEntity.class, new AABB(goal.at).inflate(12), i -> i.getItem().is(Items.ELYTRA)).stream().min(Comparator.comparingDouble(i -> i.distanceToSqr(mc.player))).orElse(null);
        if (item != null && item.onGround()) to(item.blockPosition(), 0);
    }

    private static int carried() {
        return mc.player.getInventory().countItem(Items.ELYTRA);
    }

    /** Turns towards something. Whether you look at it. */
    private static boolean aim(Vec3 to) {
        Vec3 d = to.subtract(mc.player.getEyePosition());
        float yaw = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-d.x, d.z)) - mc.player.getYRot()), pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z))) - mc.player.getXRot();
        View.by(Mth.clamp(yaw, -20, 20), Mth.clamp(pitch, -20, 20));
        return Math.abs(yaw) < 20 && Math.abs(pitch) < 20;
    }

    // ------------------------------------------------------------ showing

    private void draw(unity.rendering.WorldCanvas c) {
        c.throughWalls(true);
        for (Find f : finds.values()) {
            if (!marked(f)) continue;
            boolean open = f.state == State.SHIP || f.state == State.ELYTRA;
            int own = open ? color.argb() : Theme.fade(0xFF9AA3B5, 0.7f);
            AABB box = new AABB(f.at).deflate(0.08);
            if (open) c.fill(box, Theme.fade(own, 0.22f), Theme.fade(own, 0.08f));
            c.corners(box, 0.3f, 2, own);
        }
        for (Framed f : framed) c.edges(new AABB(f.at).deflate(0.12), 1.25f, Theme.fade(0xFFE8D9B0, 0.8f));
        Find to = tracer.get() ? nearest() : null;
        if (to != null) {
            Vec3 at = Vec3.atCenterOf(to.at);
            c.tracer(at.x, at.y, at.z, 1.25f, color.argb(), 0.8f);
        }
    }

    private void label(WorldLabels labels) {
        for (Find f : finds.values()) {
            if (!marked(f)) continue;
            boolean open = f.state == State.SHIP || f.state == State.ELYTRA;
            labels.add(f.at, f.at.getX() + 0.5, f.at.getY() + 1.3, f.at.getZ() + 0.5, name(f.state), coords(f.at), open ? color.argb() : 0xFF9AA3B5, WorldLabels.Mark.DIAMOND, 1, open ? 1 : 2);
        }
        for (Framed f : framed) labels.add(f, f.at.getX() + 0.5, f.at.getY() + 1.1, f.at.getZ() + 0.5, f.item, null, 0xFFE8D9B0, WorldLabels.Mark.DOT, 0.9f);
    }

    /** Those there's nothing to get from are only shown while you're near. */
    private static boolean marked(Find f) {
        return f.state == State.SHIP || f.state == State.ELYTRA || f.at.closerToCenterThan(mc.player.position(), 128);
    }

    private static String name(State s) {
        return switch (s) {
            case SHIP -> "End ship";
            case ELYTRA -> "Elytra";
            case EMPTY -> "Frame is empty";
            case GONE -> "Elytra is gone";
            case TAKEN -> "Elytra taken";
        };
    }

    /** What it knows of here, the nearest first. */
    public List<Place> places() {
        Vec3 me = mc.player.position();
        return finds.values().stream().sorted(Comparator.comparingDouble(f -> f.at.distToCenterSqr(me))).map(f -> new Place(f.at, f.ship, f.state, f.visited)).toList();
    }

    /** The other item frames shown now. */
    public List<Framed> framed() {
        return framed;
    }

    /** Whether it travels no further until it's told to. */
    public boolean stopped() {
        return step == Step.STOPPED;
    }

    /** The chunk it's searching towards, as {x, z}, or null. */
    public int[] heading() {
        return next == null ? null : new int[] {next.x(), next.z()};
    }

    @Override
    protected void onEnable() {
        step = Step.STOPPED;
        why = "";
        travelling = travel.get();
        if (mc.level != null && mc.player != null) {
            enter();
            goOn();
        }
    }

    @Override
    protected void onDisable() {
        leave();
        step = Step.STOPPED;
    }

    @Override
    public String status() {
        Travel t = Travel.get();
        if (travel.get() && step != Step.STOPPED && t.owner() != null && t.owner() != this && (t.state() == Travel.State.PLANNING || t.state() == Travel.State.MOVING)) return "waiting for " + t.owner().name;
        String now = !travel.get() ? "" : switch (step) {
            case GO -> "going to one";
            case SEARCH -> ship == null ? "searching" : "ship " + Format.distance(Math.hypot(ship.x() - mc.player.getX(), ship.z() - mc.player.getZ()));
            case TAKE, PICK_UP -> "taking it";
            case STOPPED -> why.isEmpty() ? "stopped" : why;
            case NEXT -> "";
        };
        if (!now.isEmpty()) return now;
        long open = finds.values().stream().filter(Find::open).count();
        return open == 0 ? null : String.valueOf(open);
    }
}
