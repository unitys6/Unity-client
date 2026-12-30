package unity.modules.exploration;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.inventory.ClickType;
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
import unity.travel.Travel;
import unity.utils.Behind;
import unity.utils.Finds;
import unity.utils.Leave;
import unity.utils.SearchPattern;
import unity.world.Landings;
import unity.world.WorldIntel;
import unity.world.predictions.Area;
import unity.world.predictions.MobNumbers.Reach;
import unity.world.underground.UndergroundIntel;

/**
 * Sends the server's random teleport command, waits until the ground around the new place has arrived, and looks for
 * chests and the like the server listed without their blocks, and for signs of players. It stops at the first place that
 * has some. Blocks changing don't count: servers that hide the ground do that by themselves. The command is an ordinary
 * one, and there's always a wait before the next.
 */
@ModuleInfo(id = "auto-rtp", name = "Auto RTP", category = Category.EXPLORATION, icon = "route", since = "1.6", description = "Finds bases by itself with random teleports: teleports, looks for hidden chests and signs of players, and teleports again if there's nothing. When there is something it digs down until it's certain, then logs out and says you found a base.")
public final class AutoRtp extends Module {
    private enum Step { WAIT, SENT, LOOK, HUNT, CHECK, LEAVE, FOUND, STOPPED }

    /** What to do with a find: stop there, dig to it and make sure, or do that and leave the server once it's certain. */
    public enum Then { STOP, DIG, DIG_AND_LOG_OUT }

    /** Blocks away from where it was sent, or gone in one tick, that make it a teleport. Nobody flies that far in a tick. */
    private static final int MOVED = 200, JUMPED = 48;
    private static final int PATIENCE = 600, TRIES = 5, SETTLED = 80, HURT = 200;
    /** Chunks from one stop of a hunt to the next, and how many in a row it may fail to get to. */
    private static final int SPACING = 10, STUCK = 4;
    /** Skips in a row after which it looks anyway: the server may only teleport to one small area. */
    private static final int SKIPS = 6;
    /** Chunks each way that must have been seen before for it to be known land, blocks from a known find that are still the same one, and ticks for messages and pictures to get out. */
    private static final int AROUND = 4, SAME = 48, GOODBYE = 60;
    private static final String HIDDEN = "Hidden blocks", PLAYERS = "Player activity", SOMEBODY = "Hidden players";

    private final TextSetting command = add(new TextSetting("Command", "What you type to teleport at random, without the slash.", "rtp", 100));
    private final NumberSetting slot = add(new NumberSetting("Menu slot", "If the command opens a menu, which slot to click, counted from 1 at the top left. 0 clicks nothing.", 0, 0, 54, 1, ""));
    private final NumberSetting pause = add(new NumberSetting("Wait between", "Before the next teleport. Many servers have a cooldown of their own.", 15, 5, 300, 5, " s"));
    private final MultiSetting reasons = add(new MultiSetting("Stop at", "Player activity: blocks only players place, digging, or ground that was kept loaded for long. Hidden players: where Player Finder says somebody is right now, or keeps the land loaded. Never structures.", List.of(HIDDEN, PLAYERS, SOMEBODY), Set.of(HIDDEN, PLAYERS, SOMEBODY)));
    private final NumberSetting below = add(new NumberSetting("Ignore above", "Hidden blocks at this height and above don't count. Deepslate starts at 0.", 64, -60, 320, 4, ""));
    private final NumberSetting range = add(new NumberSetting("Look within", "How far around you it looks. What the server hasn't sent can't be found.", 256, 32, 512, 16, " m"));
    private final NumberSetting least = add(new NumberSetting("Stop from", "So many hidden blocks close together make it stop. 1 stops at anything. Containers packed side by side always do.", 1, 1, 50, 1, ""));
    private final BoolSetting natural = add(new BoolSetting("Count nature's own", "Also stop for trial chambers, dungeons, ancient cities and the like.", false));
    private final BoolSetting hunt = add(new BoolSetting("Hunt around", "Goes through the land around each place in widening rings before it teleports again.", false));
    private final NumberSetting radius = add(Setting.when(hunt::get, new NumberSetting("Hunt radius", "How far around the place it landed.", 400, 100, 3000, 50, " m")));
    private final NumberSetting longest = add(Setting.when(hunt::get, new NumberSetting("Hunt for at most", "Then it teleports again, however much is left.", 5, 1, 60, 1, " min")));
    private final ModeSetting<Travel.Way> way = add(Setting.when(hunt::get, new ModeSetting<>("Hunt by", "Auto flies when you wear an elytra, have rockets and it's far.", Travel.Way.AUTO)));
    private final ModeSetting<Then> then = add(new ModeSetting<>("When it finds one", "Stop: waits there for you. Dig: digs down to it, goes on if it's nothing, and stops once it's certain that it's a base. Dig and log out: does the same, then leaves the server and says where the base is.", Then.DIG_AND_LOG_OUT));
    private final BoolSetting skip = add(new BoolSetting("Skip the same place", "Goes on at once where it, or you, have looked before. The same jungle counts as the same place too. It remembers places after you leave.", true));
    private final NumberSetting apart = add(Setting.when(skip::get, new NumberSetting("Same place within", "Of where it landed before. In the same kind of land it's three times as far, as with one huge jungle.", 400, 50, 3000, 50, " m")));
    private final BaseCheck check = new BaseCheck();
    /** What turned out to be nothing, or is known already. */
    private final List<Finds.Hit> known = new ArrayList<>();
    /** Where it stopped for somebody out of sight already. */
    private final List<Reach> told = new ArrayList<>();
    private boolean placed;
    private int looked, skipped, inRow;
    private String here = "";
    private SearchPattern pattern;
    private SearchPattern.Stop next;
    private BlockPos asked;
    private final Set<SearchPattern.Stop> done = new HashSet<>();
    private int since, stuck, hunted;
    private Step step = Step.STOPPED;
    private int clock, failures, chunks, still, hurt;
    private float health;
    /** Whether it stands where it teleported to: what's around when you switch it on doesn't stop it. */
    private boolean arrived;
    private boolean clicked;
    private Vec3 from = Vec3.ZERO, last = Vec3.ZERO;
    private String dimension = "", server = "", coords = "";
    private long gone;

    public AutoRtp() {
        add(new ActionSetting("Go on", "Teleports again after it has stopped.", "Go on", this::goOn));
        on(Events.WorldChange.class, e -> {
            if (e.level() == null) {
                gone = System.currentTimeMillis();
                // Some servers hand you to another machine for a teleport. Anything else is you leaving.
                if (step != Step.SENT) step = Step.STOPPED;
            } else if (step == Step.SENT && (!UnityClient.get().session.label().equals(server) || gone > 0 && System.currentTimeMillis() - gone > 60_000)) step = Step.STOPPED;
            if (e.level() != null) gone = 0;
        });
        // Chunks can be sent once more with the real ground in them.
        on(Events.ChunkLoad.class, e -> still = step == Step.LOOK ? 0 : still);
        on(Events.Tick.class, e -> tick());
    }

    /** Called once every module exists: what it goes by is worked out while it's on. */
    public void connect(UndergroundIntel underground, WorldIntel world) {
        underground.user(this::isEnabled);
        world.user(this::isEnabled);
    }

    public void goOn() {
        if (!isEnabled() || mc.player == null || step != Step.FOUND && step != Step.STOPPED) return;
        failures = inRow = 0;
        arrived = false;
        String place = UnityClient.get().session.place();
        if (!place.equals(here)) {
            known.clear();
            told.clear();
            looked = skipped = 0;
        }
        here = place;
        go(Step.WAIT);
        // The first one needn't wait long.
        clock = pause.i() * 20 - 20;
        if (reasons.has(SOMEBODY) && !UnityClient.get().modules.get(PlayerFinder.class).isEnabled()) {
            UnityClient.get().modules.get(PlayerFinder.class).setEnabled(true);
            CommandManager.say("Auto RTP switched Player Finder on to look for hidden players.");
        }
    }

    private void go(Step next) {
        step = next;
        clock = still = 0;
        chunks = -1;
        clicked = false;
    }

    private void tick() {
        if (mc.player.getHealth() < health - 0.01f) hurt = HURT;
        else if (hurt > 0) hurt--;
        health = mc.player.getHealth();
        since++;
        switch (step) {
            case WAIT -> {
                // Not out of a chest you're using, and not out of a fight.
                // Where it stands now was looked at already, but the server may have sent more since.
                if (arrived && ++still % 10 == 0 && UnityClient.get().world.waiting() == 0 && seen()) return;
                if (clock < pause.i() * 20) clock++;
                else if (!Behind.busy() && hurt == 0 && !travelling()) send();
            }
            case SENT -> sent();
            case LOOK -> look();
            case HUNT -> hunt();
            case CHECK -> check();
            case LEAVE -> {
                if (++clock < GOODBYE) return;
                step = Step.FOUND;
                Leave.server("You found a base!", check.what() + "\n\nat " + coords + "\n\nIt's in your base book.");
            }
            default -> {}
        }
    }

    private void send() {
        String line = command.get().strip();
        while (line.startsWith("/")) line = line.substring(1).strip();
        if (line.isEmpty()) {
            stop("There's no command to send");
            return;
        }
        from = last = mc.player.position();
        dimension = UnityClient.get().session.dimension();
        server = UnityClient.get().session.label();
        go(Step.SENT);
        mc.getConnection().sendCommand(line);
    }

    private void sent() {
        clock++;
        Vec3 at = mc.player.position();
        boolean jumped = at.subtract(last).horizontalDistance() > JUMPED;
        last = at;
        if (jumped || !UnityClient.get().session.dimension().equals(dimension) || at.subtract(from).horizontalDistance() > MOVED) {
            failures = 0;
            arrived = true;
            placed = false;
            since = 0;
            go(Step.LOOK);
            return;
        }
        if (mc.screen instanceof AbstractContainerScreen<?> && mc.player.containerMenu != mc.player.inventoryMenu && !clicked) {
            if (slot.i() == 0) {
                stop("The command opens a menu. Set \"Menu slot\" to the one to click");
                return;
            }
            // Its contents arrive a moment after the menu.
            if (++still < 10) return;
            var menu = mc.player.containerMenu;
            if (slot.i() > menu.slots.size()) {
                stop("The menu has no slot " + slot.i());
                return;
            }
            clicked = true;
            mc.gameMode.handleInventoryMouseClick(menu.containerId, slot.i() - 1, 0, ClickType.PICKUP, mc.player);
        }
        if (clock < PATIENCE) return;
        if (clicked && mc.screen instanceof AbstractContainerScreen<?>) mc.player.closeContainer();
        if (++failures >= TRIES) stop("\"/" + command.get().strip().replaceFirst("^/+", "") + "\" didn't move you " + TRIES + " times in a row");
        else go(Step.WAIT);
    }

    /** Whether it landed where it has been, or in the same jungle as before. */
    private boolean before() {
        int cx = mc.player.chunkPosition().x, cz = mc.player.chunkPosition().z;
        if (placed || !mc.level.getChunkSource().hasChunk(cx, cz)) return false;
        placed = true;
        var explored = UnityClient.get().world.explored();
        int all = 0, seen = 0;
        for (int x = cx - AROUND; x <= cx + AROUND; x++) for (int z = cz - AROUND; z <= cz + AROUND; z++) {
            all++;
            var log = explored == null ? null : explored.get(x, z);
            // Not what has just arrived.
            if (log != null && System.currentTimeMillis() - log.first() > 60_000) seen++;
        }
        String biome = mc.level.getBiome(mc.player.blockPosition()).unwrapKey().map(k -> k.identifier().getPath().replace('_', ' ')).orElse("");
        Landings.Place now = new Landings.Place(UnityClient.get().session.dimension(), mc.player.getBlockX(), mc.player.getBlockZ(), biome);
        Landings.Place same = UnityClient.get().landings.same(now, apart.get());
        if (skip.get() && inRow < SKIPS && (same != null || seen > all * 0.7)) {
            skipped++;
            inRow++;
            return true;
        }
        inRow = 0;
        looked++;
        UnityClient.get().landings.add(now);
        return false;
    }

    private void look() {
        clock++;
        if (before()) {
            leave();
            return;
        }
        int reach = range.i() / 16, here = 0, cx = mc.player.chunkPosition().x, cz = mc.player.chunkPosition().z;
        for (int x = cx - reach; x <= cx + reach; x++) for (int z = cz - reach; z <= cz + reach; z++) if (UnityClient.get().underground.report(x, z) != null) here++;
        // Judged only once it's quiet: a trial chamber is recognised by the chunks around it.
        still = here == chunks && here > 0 && UnityClient.get().world.waiting() == 0 ? still + 1 : 0;
        chunks = here;
        if (still < SETTLED && clock < PATIENCE) return;
        if (seen()) return;
        if (hunt.get()) beginHunt();
        else leave();
    }

    // ------------------------------------------------------------ hunting

    private boolean travelling() {
        return Travel.get().owner() == this && Travel.get().travelling();
    }

    private void halt() {
        if (travelling()) Travel.get().stop(this);
        asked = null;
    }

    private void beginHunt() {
        go(Step.HUNT);
        pattern = new SearchPattern(mc.player.chunkPosition().x, mc.player.chunkPosition().z, SPACING, SPACING / 2, radius.i() / 16 / SPACING + 1);
        done.clear();
        next = null;
        asked = null;
        stuck = hunted = 0;
    }

    private void hunt() {
        clock++;
        if (clock % 10 == 0 && UnityClient.get().world.waiting() < 8 && seen()) return;
        Travel t = Travel.get();
        boolean mine = asked != null && t.owner() == this && asked.equals(t.target());
        if (mine && t.state() == Travel.State.IDLE) {
            stop(t.reason());
            return;
        }
        if (clock > longest.i() * 1200 || stuck >= STUCK || mc.player.isDeadOrDying()) {
            leave();
            return;
        }
        double cx = mc.player.getX() / 16, cz = mc.player.getZ() / 16;
        if (next != null) {
            boolean there = Math.max(Math.abs(next.x() + 0.5 - cx), Math.abs(next.z() + 0.5 - cz)) < 1.5 || mine && t.state() == Travel.State.ARRIVED, no = mine && t.state() == Travel.State.STUCK;
            if (!there && !no) {
                if (asked == null && clock % 20 == 0) set();
                return;
            }
            done.add(next);
            if (there) hunted++;
            stuck = there ? 0 : stuck + 1;
            asked = null;
        }
        next = pattern.next(cx, cz, s -> done.contains(s) || Math.hypot(s.x() - pattern.startX(), s.z() - pattern.startZ()) * 16 > radius.get());
        if (next == null) leave();
        else set();
    }

    /** On to the next stop. Its height is known once its chunk is here; until then it's about where you are. */
    private void set() {
        int x = next.x() * 16 + 8, z = next.z() * 16 + 8, y = mc.level.getChunkSource().hasChunk(next.x(), next.z()) ? mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) : mc.player.getBlockY();
        BlockPos at = new BlockPos(x, y, z);
        if (Travel.get().go(this, at, 16, way.get())) asked = at;
    }

    private void leave() {
        halt();
        int waited = Math.min(since, pause.i() * 20 - 60);
        go(Step.WAIT);
        clock = Math.max(0, waited);
    }

    /** Stops when there's something here. Asked again until the moment of the next teleport: some of it comes late. */
    private boolean seen() {
        int reach = range.i() / 16, cx = mc.player.chunkPosition().x, cz = mc.player.chunkPosition().z;
        if (reasons.has(SOMEBODY)) {
            PlayerFinder finder = UnityClient.get().modules.get(PlayerFinder.class);
            for (Area a : finder.areas()) {
                if (Math.abs(a.cx() - cx) > reach || Math.abs(a.cz() - cz) > reach) continue;
                found("Somebody is around here", Math.round(a.sure() * 100) + "% sure, " + a.words(), new int[] {a.middleX(), a.y(), a.middleZ()}, "Auto RTP stopped. Somebody is most likely within the 3x3 chunks around ");
                return true;
            }
            // However deep they are, the animals above them were there before you.
            for (Reach r : finder.reaches()) {
                if (Math.abs(r.cx() - cx) > reach || Math.abs(r.cz() - cz) > reach || told.stream().anyMatch(r::near)) continue;
                told.add(r);
                int x = r.cx() * 16 + 8, z = r.cz() * 16 + 8;
                String size = (r.maxX() - r.minX() + 1) + "\u00d7" + (r.maxZ() - r.minZ() + 1);
                UnityClient.get().events.post(new Events.Found(Events.Found.Kind.AREA, "Auto RTP stopped here", "Somebody keeps the land here loaded", x, mc.player.getBlockY(), z));
                found("Somebody lives around here", Math.round(r.sure() * 100) + "% sure, somewhere within " + size + " chunks", new int[] {x, mc.player.getBlockY(), z}, "Auto RTP stopped. Somebody, or a chunk loader, keeps the land here loaded, within " + size + " chunks around ");
                return true;
            }
        }
        Finds.Hit hit = reasons.has(HIDDEN) ? Finds.hidden(cx, cz, reach, below.i(), least.i(), natural.get()) : null;
        if (hit == null && reasons.has(PLAYERS)) hit = Finds.players(cx, cz, reach);
        if (hit == null) return false;
        if (old(hit)) return false;
        // Dig Down only goes where there's something to stand on.
        if (then.get() != Then.STOP) {
            halt();
            go(Step.CHECK);
            CommandManager.say("Auto RTP: " + hit.what() + (hit.hidden() ? " listed but not sent" : "") + " here. Going down to make sure, at ", hit.x() + " " + hit.y() + " " + hit.z(), "");
            check.begin(hit);
            return true;
        }
        int[] at = {hit.x(), hit.y(), hit.z()};
        UnityClient.get().events.post(new Events.Found(hit.hidden() ? Events.Found.Kind.HIDDEN : Events.Found.Kind.BASE, "Auto RTP stopped here", hit.what(), at[0], at[1], at[2]));
        if (hit.hidden()) found("Hidden blocks under you", hit.what(), at, "Auto RTP stopped. The server listed " + hit.what() + " without sending them, at ");
        else found("Players were here", hit.what(), at, "Auto RTP stopped. Signs of players, " + hit.what() + ", at ");
        return true;
    }

    private boolean old(Finds.Hit hit) {
        return known.stream().anyMatch(k -> Math.abs(k.x() - hit.x()) < SAME && Math.abs(k.z() - hit.z()) < SAME);
    }

    private void check() {
        Finds.Hit hit = check.hit();
        int[] at = {hit.x(), hit.y(), hit.z()};
        switch (check.tick()) {
            case CERTAIN -> {
                known.add(hit);
                UnityClient.get().events.post(new Events.Found(Events.Found.Kind.BASE, "Base found", check.what(), at[0], at[1], at[2]));
                found("You found a base!", check.what(), at, "Auto RTP found a base for certain: " + check.what() + ", at ");
                if (then.get() == Then.DIG_AND_LOG_OUT) go(Step.LEAVE);
            }
            case NOTHING -> {
                known.add(hit);
                CommandManager.say("Auto RTP: that's no base for certain (" + check.percent() + "%). " + check.why() + ". It goes on.");
                leave();
            }
            case STUCK -> {
                UnityClient.get().events.post(new Events.Found(hit.hidden() ? Events.Found.Kind.HIDDEN : Events.Found.Kind.BASE, "Auto RTP stopped here", hit.what(), at[0], at[1], at[2]));
                found("Something is here", hit.what(), at, "Auto RTP can't dig down to make sure. " + check.why() + ". It's at ");
            }
            case YOURS -> stop("You took over");
            default -> {}
        }
    }

    private void found(String title, String what, int[] at, String line) {
        halt();
        go(Step.FOUND);
        coords = at[0] + " " + at[1] + " " + at[2];
        UnityClient.get().notifications.post(NotificationManager.Type.SUCCESS, title, what + ", at " + coords);
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1, 0.6f));
        CommandManager.say(line, coords, "");
    }

    private void stop(String why) {
        halt();
        go(Step.STOPPED);
        UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "Auto RTP stopped", why);
        CommandManager.say("Auto RTP stopped. " + why + ".");
        if (mc.player != null) UnityClient.get().events.post(new Events.Found(Events.Found.Kind.STOPPED, "Auto RTP stopped", why, mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ()));
    }

    /** Where it stopped, as "x y z", or null while it hasn't found anything. */
    public String found() {
        return step == Step.FOUND ? coords : null;
    }

    @Override
    protected void onEnable() {
        // Not by itself when the game starts or you join: that's for you to say.
        step = Step.STOPPED;
        health = 0;
        hurt = 0;
        goOn();
    }

    @Override
    protected void onDisable() {
        if (step == Step.CHECK) check.cancel();
        halt();
        step = Step.STOPPED;
    }

    private String places() {
        return looked + skipped == 0 ? "" : ", " + looked + " places" + (skipped > 0 ? ", " + skipped + " skipped" : "");
    }

    @Override
    public String status() {
        return switch (step) {
            case WAIT -> clock < pause.i() * 20 ? "waiting " + (pause.i() * 20 - clock + 19) / 20 + " s" + places() : hurt > 0 ? "waiting, you were hurt" : "waiting";
            case SENT -> "teleporting";
            case LOOK -> "looking";
            case HUNT -> "hunting, " + hunted + " stops";
            case CHECK -> "digging to it, " + check.percent() + "% sure";
            case LEAVE -> "a base! Logging out";
            case FOUND -> "found";
            case STOPPED -> "stopped";
        };
    }
}
