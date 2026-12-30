package unity.modules.exploration;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.level.LightLayer;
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
import unity.modules.render.LinesOff;
import unity.players.LocatorBar;
import unity.rendering.WorldCanvas;
import unity.rendering.WorldLabels;
import unity.setting.*;
import unity.utils.Strangers;
import unity.world.predictions.Area;
import unity.world.predictions.Area.Hint;
import unity.world.predictions.MobNumbers.Reach;
import unity.world.underground.Clue;
import unity.world.underground.UndergroundIntel;

/**
 * Works out where a player must be whom the server doesn't show: from blocks being mined, sounds, chests that open and
 * the like, and from players who vanish right in front of you. Names three by three chunks, never a spot, and always
 * says how sure it is. It knows nothing the server hasn't sent.
 */
@ModuleInfo(id = "player-finder", name = "Player Finder", category = Category.EXPLORATION, icon = "scan-search", since = "2.1", enabled = true, description = "Marks the 3×3 chunks where a hidden player most likely is, going by what the server lets through: mining, sounds, opened chests, dropped items, players who vanish close to you, and mobs that were loaded before you came.")
public final class PlayerFinder extends Module {
    /** How near somebody must have been when they vanished, as part of how far players are shown at all. */
    private static final double NEAR = 0.75, SHOWN = 40;
    /** Seconds after which somebody who vanished is as likely to be elsewhere, and how long that's followed. */
    private static final double FADES = 240;
    private static final long FORGOTTEN = 10 * 60_000, AGAIN = 10 * 60_000, STAYS = 60_000;
    private static final int MOST = 4, NAMED = 8;
    /** Further off than this nothing is drawn: after a teleport that would only be lines to nowhere. */
    private static final double DRAWN = 1000;
    /** One chunk by itself can be an animal that wandered in. */
    private static final int SIGNS = 2;

    private final NumberSetting least = add(new NumberSetting("At least", "How sure it must be before a place is marked.", 50, 20, 95, 5, "%"));
    private final NumberSetting age = add(new NumberSetting("Look back", "What happened longer ago than this doesn't count.", 10, 1, 60, 1, " min"));
    private final BoolSetting vanished = add(new BoolSetting("Players who vanish", "Somebody close to you who's gone in a blink and still online was either hidden by the server or teleported. By itself that only counts when they were under the ground.", true));
    private final BoolSetting outside = add(new BoolSetting("Above ground too", "Blocks placed, chests opened and sounds of players up there, where nobody is in view.", true));
    private final BoolSetting locator = add(new BoolSetting("Locator bar", "Reads the game's own locator bar, unless the server has it off: the block for players in loaded chunks, the chunk up to 332 blocks away, and the direction beyond that. Move sideways and two directions make a place.", true));
    private final BoolSetting mobs = add(new BoolSetting("Old mobs", "The server numbers every animal and monster as it loads them. One with a number from before you came was there already, so somebody else keeps its chunk loaded: a player, however deep down, or a chunk loader. Marks where they can be. Moving around makes it smaller.", true));
    private final BoolSetting friends = add(new BoolSetting("Ignore friends", "Those marked as a friend on the Players page.", true));
    private final ColorSetting color = add(new ColorSetting("Colour", "Of the area and its beam.", 0xFFFF2E3E));
    private final BoolSetting beam = add(new BoolSetting("Beam", "A column of light in the middle.", true));
    private final BoolSetting tracer = add(new BoolSetting("Tracer", "A thin line to it.", true));
    private final BoolSetting label = add(new BoolSetting("Label", "How sure it is, and why.", true));
    private final BoolSetting notify = add(new BoolSetting("Notify", "A message with a sound.", true));
    private final BoolSetting chat = add(new BoolSetting("Chat lines", "In your own chat, where a click copies the coordinates. Nobody else sees them.", true));

    /** Where somebody was when last seen. @param below whether they were under the ground */
    private record Last(String name, double x, double y, double z, long time, double away, boolean below) {}

    /** An area somebody turned up in. */
    private record Met(Area area, String name, long time) {}

    private record Told(Area area, long time) {}

    private record Said(Reach reach, long time) {}

    private final Map<UUID, Last> here = new HashMap<>(), gone = new HashMap<>();
    private final List<Told> told = new ArrayList<>();
    private final List<Met> met = new ArrayList<>();
    private List<Area> areas = List.of();
    /** Those the locator bar gives away, the nearest first, and when each was last told about. */
    private List<LocatorBar.Located> located = List.of();
    private final Map<UUID, Long> named = new HashMap<>();
    /** Where somebody can be who had chunks loaded before you came, and which of those were told about. */
    private final OldMobs old = new OldMobs();
    private final List<Said> said = new ArrayList<>();
    private List<Reach> reaches = List.of();
    private double furthest = SHOWN;
    private Vec3 was;
    private int clock;

    public PlayerFinder() {
        on(Events.WorldChange.class, e -> {
            clear();
            old.world();
        });
        on(Events.EntityArrived.class, e -> old.arrived(mc, e.entity()));
        on(Events.Tick.class, e -> {
            watch();
            old.tick(mc);
            if (++clock % 10 == 0) find();
            if (clock % 20 == 5) reach();
            if (clock % 4 == 0) locate();
        });
        on(Events.WorldRender.class, e -> draw(e.canvas()));
        on(Events.HudRender.class, e -> {
            if (!label.get()) return;
            for (LocatorBar.Located l : located) name(e.labels(), l);
            for (Reach r : reaches) if (about(middle(r.cx()), middle(r.cz()))) e.labels().add("reach " + r.cx() + " " + r.cz(), middle(r.cx()), ground(r.cx(), r.cz()) + 3, middle(r.cz()), "Somebody has this loaded", percent(r) + " \u00b7 within " + size(r) + ", " + chunks(r), color.argb(), WorldLabels.Mark.RING, 1, 1);
            for (Area a : areas) if (about(a.middleX(), a.middleZ())) e.labels().add("area " + a.cx() + " " + a.cz(), a.middleX(), height(a) + 3, a.middleZ(), title(a), percent(a) + " \u00b7 " + a.words(), color.argb(), WorldLabels.Mark.RING, 1, 1);
        });
    }

    /** Called once every module exists: signs of players are only collected while somebody wants them. */
    public void connect(UndergroundIntel underground) {
        underground.user(this::isEnabled);
    }

    // ------------------------------------------------------------ who's there and who isn't any more

    private void watch() {
        long now = System.currentTimeMillis();
        Vec3 me = mc.player.position();
        // You were moved: of course nobody from before is here.
        boolean jumped = was != null && was.distanceToSqr(me) > 24 * 24;
        was = me;
        Set<UUID> seen = new HashSet<>();
        for (AbstractClientPlayer p : Strangers.within(Double.MAX_VALUE, friends.get(), "")) {
            UUID id = p.getUUID();
            seen.add(id);
            gone.remove(id);
            double away = p.distanceTo(mc.player);
            furthest = Math.max(furthest, Math.min(away, 256));
            boolean below = mc.level.dimensionType().hasSkyLight() && mc.level.getBrightness(LightLayer.SKY, p.blockPosition().above()) == 0;
            String name = p.getGameProfile().name();
            if (here.put(id, new Last(name, p.getX(), p.getY(), p.getZ(), now, away, below)) == null) appeared(name, p.getX(), p.getY(), p.getZ(), now);
        }
        here.entrySet().removeIf(e -> {
            if (seen.contains(e.getKey())) return false;
            Last last = e.getValue();
            boolean online = mc.getConnection() != null && mc.getConnection().getPlayerInfo(e.getKey()) != null;
            if (!jumped && online && last.away < furthest * NEAR) gone.put(e.getKey(), last);
            return true;
        });
        gone.entrySet().removeIf(e -> now - e.getValue().time > FORGOTTEN || mc.getConnection() == null || mc.getConnection().getPlayerInfo(e.getKey()) == null);
    }

    private void appeared(String name, double x, double y, double z, long now) {
        for (Area a : areas) {
            if (!a.holds(x, z)) continue;
            met.removeIf(m -> m.area.near(a));
            met.add(new Met(a, name, now));
            String at = (int) Math.floor(x) + " " + (int) Math.floor(y) + " " + (int) Math.floor(z);
            if (chat.get()) CommandManager.say("Player Finder: " + name + " showed up in that area, at ", at, "");
            if (notify.get()) UnityClient.get().notifications.post(NotificationManager.Type.SUCCESS, "Player Finder was right", name + " showed up at " + at);
            return;
        }
    }

    // ------------------------------------------------------------ the locator bar

    private void locate() {
        if (!locator.get()) {
            located = List.of();
            return;
        }
        var players = UnityClient.get().players;
        List<LocatorBar.Located> now = new ArrayList<>(UnityClient.get().locator.unseen());
        now.removeIf(l -> friends.get() && players.friend(l.id()));
        now.sort(Comparator.comparingDouble(l -> l.away(mc.player)));
        located = now.size() > NAMED ? List.copyOf(now.subList(0, NAMED)) : now;
        long time = System.currentTimeMillis();
        for (LocatorBar.Located l : located) {
            if (l.kind() == LocatorBar.Kind.WAY) continue;
            Long last = named.put(l.id(), time);
            // Once when they turn up, and again when they were gone for a while.
            if (last == null || time - last > AGAIN) tell(l);
        }
    }

    private void tell(LocatorBar.Located l) {
        double away = l.away(mc.player);
        if (UnityClient.get().modules.get(PlayerDetection.class).covers(away)) return;
        boolean flat = Double.isNaN(l.y());
        int x = (int) Math.floor(l.x()), z = (int) Math.floor(l.z());
        String at = flat ? x + " " + z : x + " " + (int) l.y() + " " + z;
        UnityClient.get().events.post(new Events.Found(Events.Found.Kind.PLAYER, l.name() + " found", Math.round(away) + " m away from you, from the locator bar", x, flat ? mc.player.getBlockY() : (int) l.y(), z));
        if (chat.get()) CommandManager.say("Player Finder: " + l.name() + " is " + Math.round(away) + " m away, " + (flat ? "in the chunk at " : "at "), at, " (locator bar)");
        if (notify.get()) UnityClient.get().notifications.post(NotificationManager.Type.WARNING, l.name() + " found", Math.round(away) + " m away, " + (flat ? "in the chunk at " : "at ") + at, color.argb(), 0);
    }

    /** What the label says after the name. */
    private static String about(LocatorBar.Located l) {
        return switch (l.kind()) {
            case SPOT -> "not shown to you";
            case CHUNK -> "in this chunk";
            case WAY -> l.known() ? "give or take " + Math.round(l.off()) + " m" : "that way, over 332 m. Move sideways for a place";
        };
    }

    private void name(WorldLabels labels, LocatorBar.Located l) {
        if (l.known()) {
            labels.add("located " + l.id(), l.x(), (l.kind() == LocatorBar.Kind.WAY ? mc.player.getY() + 1 : foot(l)) + 2.4, l.z(), l.name(), about(l), color.argb(), l.kind() == LocatorBar.Kind.SPOT ? WorldLabels.Mark.DOT : WorldLabels.Mark.RING, 1, 0);
            return;
        }
        Vec3 me = mc.player.getPosition(mc.getDeltaTracker().getGameTimeDeltaPartialTick(true));
        labels.add("located " + l.id(), me.x - Math.sin(l.yaw()) * 300, me.y + 2, me.z + Math.cos(l.yaw()) * 300, l.name(), about(l), color.argb(), WorldLabels.Mark.DIAMOND, 1, 0, false);
    }

    /** Where they stand, or the ground of their chunk when only that is known. */
    private static double foot(LocatorBar.Located l) {
        if (!Double.isNaN(l.y())) return l.y();
        int x = (int) Math.floor(l.x()), z = (int) Math.floor(l.z());
        return mc.level.getChunkSource().hasChunk(x >> 4, z >> 4) ? mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 0.5 : mc.player.getY();
    }

    private void located(WorldCanvas c, LocatorBar.Located l) {
        if (!l.known()) return;
        double y = l.kind() == LocatorBar.Kind.WAY ? mc.player.getY() : foot(l);
        int own = color.argb();
        if (l.kind() == LocatorBar.Kind.SPOT) {
            AABB body = new AABB(l.x() - 0.4, y, l.z() - 0.4, l.x() + 0.4, y + 1.8, l.z() + 0.4);
            c.fill(body, Theme.fade(own, 0.3f), Theme.fade(own, 0.12f));
            c.edges(body, 2, own);
        } else if (l.kind() == LocatorBar.Kind.CHUNK) {
            double x0 = Math.floor(l.x() / 16) * 16, z0 = Math.floor(l.z() / 16) * 16;
            sheet(c, x0, z0, x0 + 16, z0 + 16, y, Theme.fade(own, 0.2f));
            frame(c, x0, z0, x0 + 16, z0 + 16, y, 2, own);
        }
        if (beam.get() && !LinesOff.away().contains(LinesOff.BEAMS)) c.beam(l.x(), y, l.z(), 220, l.kind() == LocatorBar.Kind.SPOT ? 1 : 2, own, 0.8f);
        if (tracer.get() && l.kind() != LocatorBar.Kind.WAY) c.tracer(l.x(), y + 1, l.z(), 1.25f, own, 0.7f);
    }

    /** Players the locator bar gives away that the server doesn't show, the nearest first. */
    public List<LocatorBar.Located> located() {
        return isEnabled() ? located : List.of();
    }

    // ------------------------------------------------------------ working it out

    private void find() {
        long now = System.currentTimeMillis();
        String dimension = UnityClient.get().session.dimension();
        List<Hint> hints = new ArrayList<>();
        for (Clue c : UnityClient.get().underground.clues()) {
            if (!c.kind().live || !c.dimension().equals(dimension) || now - c.time() > age.get() * 60_000) continue;
            double strength = c.strength(now);
            if (strength > 0.1) hints.add(new Hint(c.x() + 0.5, c.y(), c.z() + 0.5, strength, c.kind().label, null));
        }
        if (outside.get()) for (Clue c : UnityClient.get().underground.outside()) {
            if (!c.kind().live) continue;
            if (now - c.time() > age.get() * 60_000) continue;
            double strength = c.strength(now);
            if (strength > 0.1) hints.add(new Hint(c.x() + 0.5, c.y(), c.z() + 0.5, strength, c.kind().label, null));
        }
        if (vanished.get()) for (Last l : gone.values()) {
            // They may also have teleported away, and on the surface that's the more likely reason.
            double strength = (l.below ? 0.6 : 0.35) * Math.exp(-(now - l.time) / 1000.0 / FADES);
            if (strength > 0.1) hints.add(new Hint(l.x, l.y, l.z, strength, l.name + " vanished here", l.name));
        }
        met.removeIf(m -> now - m.time > STAYS);
        // Whoever is in plain sight there needn't be guessed at any more.
        hints.removeIf(h -> here.values().stream().anyMatch(l -> Math.hypot(l.x - h.x(), l.z - h.z()) < 24));
        hints.removeIf(h -> located.stream().anyMatch(l -> l.kind() != LocatorBar.Kind.WAY && Math.hypot(l.x() - h.x(), l.z() - h.z()) < 24));
        areas = Area.find(hints, least.get() / 100, MOST);
        for (Area a : areas) {
            if (told.stream().anyMatch(t -> t.area.near(a) && now - t.time < AGAIN)) continue;
            told.removeIf(t -> t.area.near(a));
            told.add(new Told(a, now));
            tell(a);
        }
    }

    /** Whoever keeps the chunks around you loaded, however well they hide. */
    private void reach() {
        if (!mobs.get()) {
            reaches = List.of();
            return;
        }
        long now = System.currentTimeMillis();
        List<Reach> found = new ArrayList<>(old.find(mc, located));
        found.removeIf(r -> r.signs() < SIGNS || r.sure() < least.get() / 100);
        // Something nearer to the point is known there.
        found.removeIf(r -> areas.stream().anyMatch(a -> r.holds(a.cx(), a.cz())));
        reaches = List.copyOf(found);
        for (Reach r : reaches) {
            if (said.stream().anyMatch(s -> s.reach.near(r) && now - s.time < AGAIN)) continue;
            said.removeIf(s -> s.reach.near(r));
            said.add(new Said(r, now));
            String at = middle(r.cx()) + " " + middle(r.cz());
            UnityClient.get().events.post(new Events.Found(Events.Found.Kind.AREA, "Somebody is around here", "Somewhere within " + size(r) + " around " + at + ", " + percent(r) + ": " + chunks(r), middle(r.cx()), mc.player.getBlockY(), middle(r.cz())));
            if (chat.get()) CommandManager.say("Player Finder: somebody or a chunk loader is within " + size(r) + " around ", at, " (" + percent(r) + ": " + chunks(r) + ")");
            if (notify.get()) UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "Somebody is around here", "Within " + size(r) + " around " + at + ", " + percent(r), color.argb(), 0);
        }
    }

    private static int middle(int chunk) {
        return chunk * 16 + 8;
    }

    private static String percent(Reach r) {
        return Math.round(r.sure() * 100) + "% sure";
    }

    private static String size(Reach r) {
        return (r.maxX() - r.minX() + 1) + "\u00d7" + (r.maxZ() - r.minZ() + 1) + " chunks";
    }

    private static String chunks(Reach r) {
        return r.signs() + " chunks here were loaded before you came";
    }

    private void tell(Area a) {
        String at = a.middleX() + " " + a.middleZ();
        UnityClient.get().events.post(new Events.Found(Events.Found.Kind.AREA, title(a), "Within the 3x3 chunks around " + at + ", " + percent(a) + ": " + a.words(), a.middleX(), a.y(), a.middleZ()));
        if (chat.get()) CommandManager.say("Player Finder: " + (a.who() == null ? "somebody is" : a.who() + " is") + " most likely within the 3x3 chunks around ", at, " (" + percent(a) + ": " + a.words() + ")");
        if (notify.get()) UnityClient.get().notifications.post(NotificationManager.Type.WARNING, title(a), "3x3 chunks around " + at + ", " + percent(a), color.argb(), 0);
    }

    private static String title(Area a) {
        return a.who() == null ? "Somebody around here" : a.who() + " around here";
    }

    private static String percent(Area a) {
        return Math.round(a.sure() * 100) + "% sure";
    }

    // ------------------------------------------------------------ drawing

    private static boolean about(double x, double z) {
        return Math.hypot(x - mc.player.getX(), z - mc.player.getZ()) < DRAWN;
    }

    private static double height(Area a) {
        return ground(a.cx(), a.cz());
    }

    private static double ground(int cx, int cz) {
        return mc.level.getChunkSource().hasChunk(cx, cz) ? mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, middle(cx), middle(cz)) + 0.6 : mc.player.getY();
    }

    private void draw(WorldCanvas c) {
        if (areas.isEmpty() && met.isEmpty() && located.isEmpty() && reaches.isEmpty()) return;
        c.throughWalls(true);
        for (Reach r : reaches) if (about(middle(r.cx()), middle(r.cz()))) reach(c, r);
        for (LocatorBar.Located l : located) located(c, l);
        float beat = 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() % 2400 / 2400.0 * Math.PI * 2);
        for (Area a : areas) {
            if (!about(a.middleX(), a.middleZ()) || met.stream().anyMatch(m -> m.area.near(a))) continue;
            area(c, a, 0.75f + 0.25f * beat);
            if (tracer.get()) c.tracer(a.middleX(), height(a), a.middleZ(), 1.25f, color.argb(), 0.7f);
        }
        // Somebody did turn up: it shines for a while.
        for (Met m : met) area(c, m.area, 1.6f);
    }

    /** Only an outline and its middle: it's a wide area, and nobody is in most of it. */
    private void reach(WorldCanvas c, Reach r) {
        double x0 = r.minX() * 16, z0 = r.minZ() * 16, x1 = r.maxX() * 16 + 16, z1 = r.maxZ() * 16 + 16, y = ground(r.cx(), r.cz());
        int own = color.argb();
        sheet(c, x0, z0, x1, z1, y, Theme.fade(own, 0.05f));
        frame(c, x0, z0, x1, z1, y, 2, Theme.fade(own, 0.8f));
        if (beam.get() && !LinesOff.away().contains(LinesOff.BEAMS)) c.beam(middle(r.cx()), y, middle(r.cz()), 220, 2, own, 0.6f);
        if (tracer.get()) c.tracer(middle(r.cx()), y, middle(r.cz()), 1.25f, own, 0.6f);
    }

    private void area(WorldCanvas c, Area a, float bright) {
        double x0 = (a.cx() - 1) * 16, z0 = (a.cz() - 1) * 16, x1 = x0 + 48, z1 = z0 + 48, y = height(a), mx = a.cx() * 16, mz = a.cz() * 16;
        int own = color.argb(), faint = Theme.fade(own, 0.1f * bright), inner = Theme.fade(own, Math.min(0.6f, 0.26f * bright)), edge = Theme.fade(own, Math.min(1, 0.4f * bright)), strong = Theme.fade(own, Math.min(1, bright));
        sheet(c, x0, z0, x1, z1, y, faint);
        sheet(c, mx, mz, mx + 16, mz + 16, y, inner);
        frame(c, x0, z0, x1, z1, y, 1.25f, edge);
        frame(c, mx, mz, mx + 16, mz + 16, y, 2.5f, strong);
        // Bright corners, and a dash where the chunks meet the edge.
        for (int i = 0; i < 4; i++) {
            double x = (i & 1) == 0 ? x0 : x1, z = (i & 2) == 0 ? z0 : z1, sx = (i & 1) == 0 ? 1 : -1, sz = (i & 2) == 0 ? 1 : -1;
            c.line(x, y, z, x + sx * 5, y, z, 3, strong);
            c.line(x, y, z, x, y, z + sz * 5, 3, strong);
        }
        for (int i = 16; i <= 32; i += 16) {
            c.line(x0 + i, y, z0 - 2, x0 + i, y, z0 + 2, 2.5f, strong);
            c.line(x0 + i, y, z1 - 2, x0 + i, y, z1 + 2, 2.5f, strong);
            c.line(x0 - 2, y, z0 + i, x0 + 2, y, z0 + i, 2.5f, strong);
            c.line(x1 - 2, y, z0 + i, x1 + 2, y, z0 + i, 2.5f, strong);
        }
        if (beam.get() && !LinesOff.away().contains(LinesOff.BEAMS)) {
            c.beam(a.middleX(), y, a.middleZ(), 220, 3, own, Math.min(1, bright));
            // And down to where it was noticed.
            if (a.y() < y - 2) c.line(a.middleX(), y, a.middleZ(), a.middleX(), a.y(), a.middleZ(), 1.5f, Theme.fade(own, 0.8f), Theme.fade(own, 0.25f));
        }
    }

    private static void sheet(WorldCanvas c, double x0, double z0, double x1, double z1, double y, int color) {
        c.quad(x0, y, z0, color, x1, y, z0, color, x1, y, z1, color, x0, y, z1, color);
    }

    private static void frame(WorldCanvas c, double x0, double z0, double x1, double z1, double y, float width, int color) {
        c.line(x0, y, z0, x1, y, z0, width, color);
        c.line(x1, y, z0, x1, y, z1, width, color);
        c.line(x1, y, z1, x0, y, z1, width, color);
        c.line(x0, y, z1, x0, y, z0, width, color);
    }

    // ------------------------------------------------------------ asked by others

    /** Where somebody most likely is, the surest first. */
    public List<Area> areas() {
        return isEnabled() ? areas : List.of();
    }

    /** Where somebody can be who had chunks loaded before you came, the surest first. */
    public List<Reach> reaches() {
        return isEnabled() ? reaches : List.of();
    }

    /** What's known from the numbers of mobs, in words. */
    public String counted() {
        return old.toString();
    }

    private void clear() {
        reaches = List.of();
        said.clear();
        here.clear();
        gone.clear();
        told.clear();
        met.clear();
        areas = List.of();
        located = List.of();
        named.clear();
        furthest = SHOWN;
        was = null;
    }

    @Override
    protected void onDisable() {
        old.clear();
        clear();
    }

    @Override
    public String status() {
        return !located.isEmpty() ? located.size() + " located" : !areas.isEmpty() ? percent(areas.getFirst()) : reaches.isEmpty() ? null : percent(reaches.getFirst());
    }
}
