package unity.modules.render;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.events.Events;
import unity.gui.animations.Anim;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.modules.exploration.BaseHunter;
import unity.modules.exploration.ElytraFinder;
import unity.modules.exploration.PlayerFinder;
import unity.players.LocatorBar;
import unity.rendering.Canvas;
import unity.rendering.CurvedArrow;
import unity.rendering.Projector;
import unity.rendering.fonts.Face;
import unity.setting.*;
import unity.utils.Entities;
import unity.utils.Format;
import unity.world.WorldIntel;
import unity.world.analysis.Site;

/**
 * Curved arrows that grow out of the crosshair and point at players and at what the finders found: bases, elytras and End
 * ships. Never at spawners or storage. Where something is behind you, its arrow says which way to turn.
 */
@ModuleInfo(id = "arrows", name = "Arrows", category = Category.RENDER, icon = "navigation", since = "1.8", enabled = true, description = "Curved, glowing arrows around the crosshair that point at players, bases, elytras and End ships, also when they're behind you.")
public final class Arrows extends Module {
    private static final String PLAYERS = "Players", FRIENDS = "Friends", BASES = "Bases", ELYTRAS = "Elytras", SHIPS = "End ships";
    /** A site has to be this sure to be called a base here, and two finds this near to each other are one. */
    private static final int SURE = 50, SAME = 48;
    /** Arrows of a kind closer together than this, in radians, are one. */
    private static final double TOGETHER = 0.16;

    private final MultiSetting to = add(new MultiSetting("Point to", "Bases, elytras and End ships are what World Finds, Base Hunter and Elytra Finder turned up.", List.of(PLAYERS, FRIENDS, BASES, ELYTRAS, SHIPS), Set.of(PLAYERS, FRIENDS, BASES, ELYTRAS, SHIPS)));
    private final NumberSetting most = add(new NumberSetting("Most arrows", "The nearest get one, players first.", 6, 1, 16, 1, ""));
    private final NumberSetting players = add(new NumberSetting("Player distance", "How far away players get one. The server only sends those nearby.", 256, 8, 512, 8, " m"));
    private final NumberSetting finds = add(new NumberSetting("Find distance", "How far away everything else gets one.", 2000, 50, 20_000, 50, " m"));
    private final NumberSetting reach = add(new NumberSetting("Reach", "How far from the crosshair they go. Shorter when what they point at is nearer than that.", 115, 50, 230, 5, ""));
    private final NumberSetting gap = add(new NumberSetting("Gap", "How far from the crosshair they start.", 16, 4, 60, 2, ""));
    private final NumberSetting size = add(new NumberSetting("Size", "How thick they are.", 100, 50, 200, 10, "%"));
    private final NumberSetting bend = add(new NumberSetting("Curve", "0 is a straight arrow.", 100, 0, 200, 10, "%"));
    private final NumberSetting glow = add(new NumberSetting("Glow", "The light around them.", 100, 0, 100, 10, "%"));
    private final BoolSetting pulse = add(new BoolSetting("Pulse", "A light that runs along them.", true));
    private final BoolSetting names = add(new BoolSetting("Names", "What it is and how far away, at the tip.", true));
    private final ColorSetting player = add(new ColorSetting("Player colour", "Those with a colour of their own keep it.", 0xFFFF4358));
    private final ColorSetting base = add(new ColorSetting("Base colour", "Of arrows to bases.", 0xFFFFB02E));
    private final ColorSetting elytra = add(new ColorSetting("Elytra colour", "Of arrows to elytras.", 0xFFB07CFF));
    private final ColorSetting ship = add(new ColorSetting("Ship colour", "Of arrows to End ships.", 0xFF4DC3FF));

    /** @param entity what it follows, or null for a place that stays where it is */
    public record Target(Object key, String kind, String name, Entity entity, double x, double y, double z, int color) {
        Vec3 at(float partial) {
            return entity == null ? new Vec3(x, y, z) : entity.getPosition(partial).add(0, entity.getBbHeight() * 0.55, 0);
        }
    }

    /** One arrow on the screen, between frames. */
    private static final class Shown {
        Target target;
        /** How much of it is there, where it points and how far it goes. */
        float there, angle = Float.NaN, tip;
        int more;
        boolean wanted;
    }

    private final CurvedArrow arrow = new CurvedArrow();
    private final Map<Object, Shown> shown = new HashMap<>();
    private List<Target> targets = List.of();
    private float time;
    private int clock;

    public Arrows() {
        on(Events.WorldChange.class, e -> {
            targets = List.of();
            shown.clear();
        });
        on(Events.Tick.class, e -> {
            if (clock++ % 5 == 0) targets = gather();
        });
        on(Events.HudRender.class, e -> draw(e.canvas(), e.width(), e.height(), e.delta().getGameTimeDeltaPartialTick(false), e.delta().getRealtimeDeltaTicks() / 20));
    }

    /** Called once every module exists: bases are worked out while they're wanted. */
    public void connect(WorldIntel world) {
        world.user(() -> isEnabled() && to.has(BASES));
    }

    // ------------------------------------------------------------ what to point at

    private List<Target> gather() {
        Vec3 me = mc.player.position();
        List<Target> people = new ArrayList<>(), rest = new ArrayList<>();
        for (Player p : mc.level.players()) {
            if (p == mc.player || p == mc.getCameraEntity() || !p.isAlive() || p.isSpectator() || p.distanceToSqr(me) > players.get() * players.get()) continue;
            String kind = Entities.kind(p).equals(Entities.FRIENDS) ? FRIENDS : PLAYERS;
            if (to.has(kind)) people.add(new Target(p.getUUID(), kind, p.getGameProfile().name(), p, 0, 0, 0, Entities.color(p, player)));
        }
        for (LocatorBar.Located l : UnityClient.get().modules.get(PlayerFinder.class).located()) {
            String kind = UnityClient.get().players.friend(l.id()) ? FRIENDS : PLAYERS;
            if (l.known() && to.has(kind) && l.away(mc.player) <= players.get()) people.add(new Target(l.id(), kind, l.name(), null, l.x(), Double.isNaN(l.y()) ? me.y : l.y() + 1, l.z(), player.argb()));
        }
        people.sort(Comparator.comparingDouble(t -> t.at(1).distanceToSqr(me)));
        if (to.has(BASES)) {
            BaseHunter.Found hunted = UnityClient.get().modules.get(BaseHunter.class).found();
            if (hunted != null) place(rest, BASES, "Base", hunted.x(), hunted.y(), hunted.z(), base.argb());
            for (Site s : UnityClient.get().world.region().sites()) if (s.kind() == Site.Kind.BASE && s.score() >= SURE) place(rest, BASES, "Base", s.x(), s.y(), s.z(), base.argb());
        }
        ElytraFinder finder = UnityClient.get().modules.get(ElytraFinder.class);
        if (finder.isEnabled()) for (ElytraFinder.Place p : finder.places()) {
            if (p.state() == ElytraFinder.State.ELYTRA && to.has(ELYTRAS)) place(rest, ELYTRAS, "Elytra", p.at().getX(), p.at().getY(), p.at().getZ(), elytra.argb());
            if (p.state() == ElytraFinder.State.SHIP && to.has(SHIPS)) place(rest, SHIPS, "End ship", p.at().getX(), p.at().getY(), p.at().getZ(), ship.argb());
        }
        rest.removeIf(t -> Math.hypot(t.x - me.x, t.z - me.z) > finds.get());
        rest.sort(Comparator.comparingDouble(t -> Math.hypot(t.x - me.x, t.z - me.z)));
        people.addAll(rest);
        return people.size() > most.i() ? List.copyOf(people.subList(0, most.i())) : people;
    }

    private static void place(List<Target> out, String kind, String name, int x, int y, int z, int color) {
        for (Target t : out) if (t.kind.equals(kind) && Math.abs(t.x - x) < SAME && Math.abs(t.z - z) < SAME) return;
        out.add(new Target(kind + "/" + (x >> 4) + "/" + (z >> 4), kind, name, null, x + 0.5, y + 0.5, z + 0.5, color));
    }

    // ------------------------------------------------------------ drawing

    private void draw(Canvas c, float width, float height, float partial, float dt) {
        time += dt;
        float cx = width / 2, cy = height / 2, unit = mc.getWindow().getHeight() / height;
        float[] at = new float[3];
        for (Shown s : shown.values()) {
            s.wanted = false;
            s.more = 0;
        }
        List<Shown> now = new ArrayList<>();
        for (Target t : LinesOff.away().contains(LinesOff.ARROWS) ? List.<Target>of() : targets) {
            if (t.entity != null && t.entity.isRemoved()) continue;
            Vec3 p = t.at(partial);
            boolean seen = Projector.project(p.x, p.y, p.z, unit, at) && at[0] > 8 && at[0] < width - 8 && at[1] > 8 && at[1] < height - 8;
            float tip = reach.f(), dx, dy;
            if (seen) {
                dx = at[0] - cx;
                dy = at[1] - cy;
                float far = (float) Math.hypot(dx, dy);
                // You're looking right at it.
                if (far < gap.f() + 30) continue;
                tip = Math.min(tip, far - 9);
                dx /= far;
                dy /= far;
            } else {
                Projector.toward(p.x, p.y, p.z, at);
                dx = at[0];
                dy = at[1];
            }
            double angle = Math.atan2(dy, dx);
            Shown same = null;
            for (Shown o : now) if (o.target.kind.equals(t.kind) && Math.abs(wrap(o.angle - angle)) < TOGETHER) same = o;
            if (same != null) {
                same.more++;
                continue;
            }
            Shown s = shown.computeIfAbsent(t.key, k -> new Shown());
            s.target = t;
            s.wanted = true;
            // A new one comes from where it points, not from where another was.
            if (Float.isNaN(s.angle) || s.there < 0.02f) {
                s.angle = (float) angle;
                s.tip = tip;
            } else {
                s.angle += Anim.approach(0, (float) wrap(angle - s.angle), 26, dt);
                s.tip = Anim.approach(s.tip, tip, 18, dt);
            }
            now.add(s);
        }
        Set<Object> gone = new HashSet<>();
        for (Map.Entry<Object, Shown> e : shown.entrySet()) {
            Shown s = e.getValue();
            s.there = Anim.approach(s.there, s.wanted ? 1 : 0, s.wanted ? 9 : 14, dt);
            if (s.there < 0.01f) {
                if (!s.wanted) gone.add(e.getKey());
                continue;
            }
            paint(c, cx, cy, s);
        }
        gone.forEach(shown::remove);
    }

    private static double wrap(double angle) {
        return Math.atan2(Math.sin(angle), Math.cos(angle));
    }

    private void paint(Canvas c, float cx, float cy, Shown s) {
        float dx = (float) Math.cos(s.angle), dy = (float) Math.sin(s.angle), grown = Anim.smooth(s.there), from = gap.f(), tip = from + (s.tip - from) * (0.35f + 0.65f * grown);
        // Over the top on either side, and straight where it goes up or down.
        float round = bend.f() / 100 * 0.95f * Math.max(-1, Math.min(1, dx * 2.5f));
        float phase = pulse.get() ? (time * 0.75f + (s.target.key.hashCode() & 255) / 255f) % 1.6f - 0.2f : -1;
        c.pushAlpha(grown);
        arrow.draw(c, cx, cy, dx, dy, from, tip, round, size.f() / 100, glow.f() / 100, phase, 0xFF000000 | s.target.color);
        if (names.get()) {
            Vec3 at = s.target.at(1);
            String far = Format.distance(Math.sqrt(mc.player.distanceToSqr(at.x, mc.player.getY(), at.z))), name = s.target.name + (s.more > 0 ? " +" + s.more : "");
            float wide = c.width(Face.SEMIBOLD, 7.5f, name) + 3 + c.width(Face.REGULAR, 7, far);
            // Beside the tip, on the side it points to.
            float x = cx + dx * (tip + 6) + (dx - 1) / 2 * wide, y = cy + dy * (tip + 9);
            text(c, Face.SEMIBOLD, 7.5f, name, x, y, Theme.mix(0xFF000000 | s.target.color, 0xFFFFFFFF, 0.45f));
            text(c, Face.REGULAR, 7, far, x + wide - c.width(Face.REGULAR, 7, far), y, 0xE6FFFFFF);
        }
        c.popAlpha();
    }

    private static void text(Canvas c, Face face, float size, String text, float x, float y, int color) {
        c.textMid(face, size, text, x + 0.5f, y + 0.6f, 0xB0000000);
        c.textMid(face, size, text, x, y, color);
    }

    /** What it points at now, for tests: kind, name, the angle in degrees clockwise from the right, and how much of the arrow is there. */
    public List<String> pointing() {
        return shown.values().stream().filter(s -> s.wanted).map(s -> s.target.kind + " " + s.target.name + " " + Math.round(Math.toDegrees(s.angle)) + " " + Math.round(s.there * 100) + " +" + s.more).sorted().toList();
    }

    @Override
    protected void onDisable() {
        targets = List.of();
        shown.clear();
    }

    @Override
    public String status() {
        return targets.isEmpty() ? null : String.valueOf(targets.size());
    }
}
