package unity.modules.exploration;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.List;
import java.util.Set;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import unity.core.Keybind;
import unity.hud.HudModule;
import unity.modules.world.CaveMapper;
import unity.players.PlayerRecord;
import unity.players.Source;
import unity.world.mapping.MapPainter;
import unity.world.mapping.MapTiles;
import unity.world.predictions.Prediction;
import unity.world.waypoints.Portals;
import unity.world.waypoints.Waypoint;
import unity.UnityClient;
import unity.events.Events;
import unity.gui.clickgui.UnityScreen;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.*;
import unity.rendering.fonts.Face;
import unity.setting.*;
import unity.utils.*;
import unity.utils.MapMarks;
import unity.world.WorldIntel;
import unity.world.analysis.*;

@ModuleInfo(id = "radar", name = "Player Radar", category = Category.EXPLORATION, icon = "satellite-dish", description = "Entities in view and your waypoints around you, on top of the map if you like.")
public final class Radar extends HudModule {
    public enum Shape { CIRCLE, SQUARE }

    public enum Terrain { NONE, SURFACE, CAVES }

    public enum You { ARROW, HEAD }

    private static final int PIXELS = 192;
    /** At this setting the height filter lets everything through. */
    private static final int ANY_HEIGHT = 128;
    private static final String OVERWORLD = "Overworld", NETHER = "Nether", END = "End";
    private final ModeSetting<Shape> shape = add(new ModeSetting<>("Shape", "Of the radar.", Shape.CIRCLE));
    private final ModeSetting<Terrain> terrain = add(new ModeSetting<>("Map", "Draws the terrain underneath. Needs a moment to fill in.", Terrain.SURFACE));
    private final NumberSetting size = add(new NumberSetting("Size", "Across.", 104, 60, 240, 4, ""));
    private final NumberSetting range = add(new NumberSetting("Range", "From the middle to the edge, without zoom.", 64, 16, 256, 8, " m"));
    private final NumberSetting zoom = add(new NumberSetting("Zoom", "Shows less of the surroundings, but larger.", 1, 1, 8, 0.5, "x"));
    private final KeySetting closer = add(new KeySetting("Zoom in key", "One step closer.", Keybind.NONE, () -> zoom(1)));
    private final KeySetting further = add(new KeySetting("Zoom out key", "One step back.", Keybind.NONE, () -> zoom(-1)));
    private final BoolSetting rotate = add(new BoolSetting("Turn with view", "Off keeps north at the top.", true));
    private final ModeSetting<You> you = add(new ModeSetting<>("You", "How you're drawn in the middle.", You.HEAD));
    private final BoolSetting cone = add(new BoolSetting("Field of view", "A faint cone over what's in front of you.", true));
    private final MultiSetting entities = add(Entities.filter(Entities.PLAYERS, Entities.FRIENDS, Entities.HOSTILE));
    private final NumberSetting within = add(new NumberSetting("Height filter", "Only entities at most this far above or below you. At the top value every height counts.", ANY_HEIGHT, 4, ANY_HEIGHT, 4, " m"));
    private final MultiSetting dimensions = add(new MultiSetting("Dimensions", "Whose waypoints, remembered players and predictions are shown. Overworld and Nether places are converted.", List.of(OVERWORLD, NETHER, END), Set.of(OVERWORLD, NETHER, END)));
    private final BoolSetting names = add(new BoolSetting("Player names", "Next to their dots.", false));
    private final BoolSetting facing = add(new BoolSetting("Directions", "Which way players are looking, and arrows for higher or lower.", true));
    private final BoolSetting waypoints = add(new BoolSetting("Waypoints", "Also shows waypoints, at the edge when they're further away.", true));
    private final BoolSetting remembered = add(new BoolSetting("Remembered players", "Hollow dots where DeepScan last saw somebody, for ten minutes.", true));
    private final BoolSetting guesses = add(new BoolSetting("Predictions", "Dashed circles for what DeepScan works out. The circle is how far off it could be.", true));
    private final MultiSetting finds = add(new MultiSetting("Finds", "Every block entity the server listed, lamps, what was dug, and bases. Hollow means its block wasn't sent, faint that it's a structure's own.", MapMarks.ALL, Set.copyOf(MapMarks.ALL)));
    private final ColorSetting color = add(ColorSetting.accent("Player colour", "Players without one of their own.", 0xFF));
    private final ColorSetting friendColor = add(new ColorSetting("Friend colour", "Players on your friends list.", 0xFF5DE8D4));
    private final ColorSetting hostileColor = add(new ColorSetting("Hostile colour", "Monsters.", 0xFFF2555A));
    private final ColorSetting animalColor = add(new ColorSetting("Animal colour", "Animals and villagers.", 0xFF3DD68C));
    private final ColorSetting itemColor = add(new ColorSetting("Item colour", "Dropped items.", 0xFFF5B83D));
    private final ColorSetting otherColor = add(new ColorSetting("Other colour", "Everything else, such as boats and arrows.", 0xFFB9C4D9));
    private MapTiles tiles;
    private DynamicTexture texture;
    private Identifier textureId;
    private long painted;
    /** What {@link #view} is on its way to, so zooming glides. */
    private double shown;

    public Radar() {
        super(0.8231f, 0);
        on(Events.WorldChange.class, e -> drop());
    }

    public void connect(WorldIntel world, MapMarks marks) {
        world.user(() -> isEnabled() && (terrain.get() != Terrain.NONE || !finds.get().isEmpty()));
        marks.user(() -> isEnabled() && !finds.get().isEmpty(), () -> (int) (view() * 1.45));
    }

    @Override
    protected boolean ownPanel() {
        return shape.get() == Shape.CIRCLE;
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        width = height = size.f();
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        float r = size.f() / 2, partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        Vec3 me = mc.player.getPosition(partial);
        // Screen up is where you look, or north.
        double turn = rotate.get() ? Math.toRadians(mc.player.getViewYRot(partial)) + Math.PI : 0;
        shown = shown == 0 ? view() : shown + (view() - shown) * (1 - Math.exp(-dt() * 12));
        double cos = Math.cos(turn), sin = Math.sin(turn), per = r / shown;
        boolean round = shape.get() == Shape.CIRCLE;
        if (round) c.circle(r, r, r, Theme.alpha(Theme.background2(), Math.round(backgroundOpacity.f() * 2.55f)));
        if (terrain.get() != Terrain.NONE) terrain(c, me, cos, sin, round);
        int line = Theme.alpha(Theme.border(), 0xB0);
        c.ring(r, r, r * 0.5f, 0.5f, line);
        c.rect(r - 0.25f, 2, 0.5f, size.f() - 4, 0, Theme.fade(line, 0.7f));
        c.rect(2, r - 0.25f, size.f() - 4, 0.5f, 0, Theme.fade(line, 0.7f));
        double look = Math.toRadians(mc.player.getViewYRot(partial)) + Math.PI - turn;
        if (cone.get()) cone(c, r, look, round);
        if (!finds.get().isEmpty()) finds(c, me, cos, sin, per, r, round);
        if (guesses.get()) guesses(c, me, cos, sin, per, r, round);
        if (waypoints.get()) waypoints(c, me, cos, sin, per, r, round);
        if (remembered.get()) remembered(c, me, cos, sin, per, r, round);
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!Entities.shown(e, entities, shown * 1.45) || within.get() < ANY_HEIGHT && Math.abs(e.getY() - me.y) > within.get()) continue;
            Vec3 at = e.getPosition(partial);
            float x = (float) (r + ((at.x - me.x) * cos + (at.z - me.z) * sin) * per), y = (float) (r + (-(at.x - me.x) * sin + (at.z - me.z) * cos) * per);
            if (round ? Math.hypot(x - r, y - r) > r - 3 : x < 3 || y < 3 || x > size.f() - 3 || y > size.f() - 3) continue;
            dot(c, e, at.y - me.y, x, y, turn);
        }
        if (you.get() == You.HEAD) {
            c.rect(r - 4.5f, r - 4.5f, 9, 9, 2, Theme.alpha(Theme.background(), 0xD0));
            c.face(mc.player.getSkin().body().texturePath(), r - 3.75f, r - 3.75f, 7.5f);
        } else {
            arrow(c, r, r, look, 5, Theme.text());
        }
        if (round) c.ring(r, r, r, 1, accent.argb());
        else c.stroke(0, 0, size.f(), size.f(), 4, 1, accent.argb());
        // Where north, east, south and west are, on the rim.
        for (int i = 0; i < 4; i++) {
            double a = i * Math.PI / 2 - turn;
            float dx = (float) Math.sin(a), dy = (float) -Math.cos(a), out = round ? r - 6 : (r - 6) / Math.max(Math.abs(dx), Math.abs(dy)), px = r + dx * out, py = r + dy * out;
            c.circle(px, py, i == 0 ? 5 : 4, Theme.alpha(Theme.background(), i == 0 ? 0xF0 : 0xA0));
            c.textCentered(Face.SEMIBOLD, i == 0 ? 7 : 6, String.valueOf("NESW".charAt(i)), px, py, i == 0 ? accent.argb() : label());
        }
        if (zoom.get() > 1) {
            // A badge on the rim, clear of the letters.
            String text = "\u00d7" + (zoom.get() == Math.rint(zoom.get()) ? String.valueOf(zoom.i()) : unity.utils.Format.number(zoom.get(), 1));
            float w = c.width(Face.SEMIBOLD, 6.5f, text) + 8, bx = round ? r + r * 0.72f : size.f() - w / 2 - 4, by = round ? r + r * 0.72f : size.f() - 9;
            c.rect(bx - w / 2, by - 5.5f, w, 11, 5.5f, Theme.alpha(Theme.background(), 0xF0));
            c.stroke(bx - w / 2, by - 5.5f, w, 11, 5.5f, 0.75f, accent.argb());
            c.textCentered(Face.SEMIBOLD, 6.5f, text, bx, by, Theme.text());
        }
    }

    /** From the middle to the edge, in blocks. */
    private double view() {
        return range.get() / zoom.get();
    }

    private void zoom(int way) {
        zoom.set(way > 0 ? zoom.get() * 1.5 : zoom.get() / 1.5);
        UnityClient.get().config.markDirty();
    }

    private void cone(Canvas c, float r, double look, boolean round) {
        double half = Math.toRadians(Math.min(150, mc.options.fov().get() * 1.4)) / 2;
        final int steps = 6;
        for (int i = 0; i < steps; i++) {
            double a = look - half + half * 2 * i / steps, b = look - half + half * 2 * (i + 1) / steps;
            float ax = (float) Math.sin(a), ay = (float) -Math.cos(a), bx = (float) Math.sin(b), by = (float) -Math.cos(b);
            float ka = round ? r - 1 : (r - 1) / Math.max(Math.abs(ax), Math.abs(ay)), kb = round ? r - 1 : (r - 1) / Math.max(Math.abs(bx), Math.abs(by));
            c.poly(Theme.fade(accent.argb(), 0.13f), r, r, r + ax * ka, r + ay * ka, r + bx * kb, r + by * kb, r, r);
        }
    }

    /** Whether places in a dimension are shown, and can be from here. */
    private boolean wanted(String dimension) {
        String here = UnityClient.get().session.dimension(), name = dimension.equals(Portals.OVERWORLD) ? OVERWORLD : dimension.equals(Portals.NETHER) ? NETHER : dimension.equals("minecraft:the_end") ? END : null;
        return Portals.linked(dimension, here) && (name == null || dimensions.has(name));
    }

    private void remembered(Canvas c, Vec3 me, double cos, double sin, double per, float r, boolean round) {
        String here = UnityClient.get().session.dimension();
        long now = System.currentTimeMillis();
        for (PlayerRecord p : UnityClient.get().players.all()) {
            boolean told = UnityClient.get().players.source(p) == Source.LOCATED;
            PlayerRecord.Point last = told ? p.position(Source.LOCATED, now) : p.last();
            if (p.direct() || last == null || now - last.time() > 10 * 60_000 || !wanted(last.dimension())) continue;
            boolean away = !last.dimension().equals(here);
            if (!away && within.get() < ANY_HEIGHT && Math.abs(last.y() - me.y) > within.get()) continue;
            double dx = Portals.convert((int) last.x(), last.dimension(), here) - me.x, dz = Portals.convert((int) last.z(), last.dimension(), here) - me.z;
            float x = (float) (r + (dx * cos + dz * sin) * per), y = (float) (r + (-dx * sin + dz * cos) * per);
            if (outside(x, y, r, round)) continue;
            int paint = Theme.fade(p.color != 0 ? p.color : p.friend ? friendColor.argb() : color.argb(), 0.85f - 0.55f * (now - last.time()) / 600_000f);
            if (told) c.circle(x, y, 1.3f, paint);
            c.ring(x, y, 2.6f, 1, paint);
            if (names.get()) c.textCentered(Face.SEMIBOLD, 6.5f, p.name, x, y - 7, Theme.fade(Theme.text(), 0.7f));
        }
    }

    private static boolean outside(float x, float y, float r, boolean round) {
        return round ? Math.hypot(x - r, y - r) > r - 3 : x < 3 || y < 3 || x > r * 2 - 3 || y > r * 2 - 3;
    }

    private void guesses(Canvas c, Vec3 me, double cos, double sin, double per, float r, boolean round) {
        if (!wanted(UnityClient.get().session.dimension())) return;
        for (Prediction p : UnityClient.get().predictions.all()) {
            double dx = p.x() - me.x, dz = p.z() - me.z;
            float x = (float) (r + (dx * cos + dz * sin) * per), y = (float) (r + (-dx * sin + dz * cos) * per), wide = (float) (p.radius() * per);
            int paint = Theme.fade(p.kind().color, 0.35f + 0.6f * (float) p.confidence());
            if (!outside(x, y, r, round)) c.circle(x, y, 1.3f, paint);
            c.dashes(x, y, wide, 0.9f, paint, (px, py) -> !outside(px, py, r, round));
        }
    }

    private int paint(Entity e) {
        if (e instanceof Player) {
            var record = UnityClient.get().players.get(e.getUUID());
            if (record != null && record.color != 0) return record.color;
        }
        return switch (Entities.kind(e)) {
            case Entities.PLAYERS -> color.argb();
            case Entities.FRIENDS -> friendColor.argb();
            case Entities.HOSTILE -> hostileColor.argb();
            case Entities.ANIMALS -> animalColor.argb();
            case Entities.ITEMS -> itemColor.argb();
            default -> otherColor.argb();
        };
    }

    private void dot(Canvas c, Entity e, double dy, float x, float y, double turn) {
        int paint = paint(e);
        boolean player = e instanceof Player;
        if (player && facing.get()) {
            double look = Math.toRadians(e.getYRot()) + Math.PI - turn;
            c.line(x, y, x + (float) Math.sin(look) * 6, y - (float) Math.cos(look) * 6, 1, paint);
        }
        c.circle(x, y, player ? 2.9f : 2.1f, Theme.alpha(Theme.background(), 0xC0));
        c.circle(x, y, player ? 2.2f : 1.5f, paint);
        if (facing.get() && Math.abs(dy) > 5) {
            float d = dy > 0 ? -1 : 1;
            c.poly(paint, x + 3.5f, y - d * 0.5f, x + 7, y - d * 0.5f, x + 5.25f, y + d * 2.5f, x + 5.25f, y + d * 2.5f);
        }
        if (player && names.get()) c.textCentered(Face.SEMIBOLD, 6.5f, ((Player) e).getGameProfile().name(), x, y - 7, Theme.text());
    }

    private void finds(Canvas c, Vec3 me, double cos, double sin, double per, float r, boolean round) {
        for (MapMarks.Mark m : UnityClient.get().marks.all()) {
            if (!finds.has(m.kind()) || within.get() < ANY_HEIGHT && Math.abs(m.y() - me.y) > within.get()) continue;
            float x = (float) (r + ((m.x() - me.x) * cos + (m.z() - me.z) * sin) * per), y = (float) (r + (-(m.x() - me.x) * sin + (m.z() - me.z) * cos) * per);
            if (outside(x, y, r, round)) continue;
            if (m.box() == null) {
                MapMarks.draw(c, m, x, y);
                continue;
            }
            int[] b = m.box();
            float[] xy = new float[8];
            boolean out = false;
            for (int i = 0; i < 4; i++) {
                double dx = (i == 0 || i == 3 ? b[0] : b[3] + 1) - me.x, dz = (i < 2 ? b[2] : b[5] + 1) - me.z;
                xy[i * 2] = (float) (r + (dx * cos + dz * sin) * per);
                xy[i * 2 + 1] = (float) (r + (-dx * sin + dz * cos) * per);
                out |= outside(xy[i * 2], xy[i * 2 + 1], r, round);
            }
            if (!out) MapMarks.draw(c, m, xy);
        }
    }

    private void waypoints(Canvas c, Vec3 me, double cos, double sin, double per, float r, boolean round) {
        String here = UnityClient.get().session.dimension();
        for (Waypoint w : UnityClient.get().waypoints.all()) {
            if (!w.visible || !wanted(w.dimension)) continue;
            double dx = Portals.convert(w.x, w.dimension, here) + 0.5 - me.x, dz = Portals.convert(w.z, w.dimension, here) + 0.5 - me.z;
            double x = (dx * cos + dz * sin) * per, y = (-dx * sin + dz * cos) * per, limit = r - 4;
            double over = round ? Math.hypot(x, y) / limit : Math.max(Math.abs(x), Math.abs(y)) / limit;
            if (over > 1) {
                x /= over;
                y /= over;
            }
            float px = (float) (r + x), py = (float) (r + y), s = over > 1 ? 2 : 3;
            c.poly(w.color, px, py - s, px + s, py, px, py + s, px - s, py);
        }
    }

    static void arrow(Canvas c, float x, float y, double angle, float s, int color) {
        float dx = (float) Math.sin(angle), dy = (float) -Math.cos(angle);
        c.poly(color, x + dx * s, y + dy * s, x - dx * s * 0.8f + dy * s * 0.7f, y - dy * s * 0.8f - dx * s * 0.7f, x - dx * s * 0.35f, y - dy * s * 0.35f, x - dx * s * 0.8f - dy * s * 0.7f, y - dy * s * 0.8f + dx * s * 0.7f);
    }

    /** The map under the radar: sampled into a small texture, turned and cut to shape, thirty times a second. */
    private void terrain(Canvas c, Vec3 me, double cos, double sin, boolean round) {
        if (tiles == null) {
            tiles = new MapTiles();
            textureId = UnityClient.id("radar");
            texture = new DynamicTexture(() -> "unityutility radar", PIXELS, PIXELS, true);
            mc.getTextureManager().register(textureId, texture);
        }
        long now = System.nanoTime();
        if (now - painted > 33_000_000L) {
            painted = now;
            CaveMapper caves = UnityClient.get().modules.get(CaveMapper.class);
            boolean below = terrain.get() == Terrain.CAVES;
            tiles.show(below ? MapPainter.Mode.CAVES : MapPainter.Mode.SURFACE, below ? caves.floor() : 0, below ? caves.depth.i() : 0, caves.lights());
            tiles.prepare(me.x, me.z, shown * (rotate.get() && !round ? 1.45 : 1.05));
            NativeImage image = texture.getPixels();
            double step = shown * 2 / PIXELS, half = PIXELS / 2.0 - 0.5, edge = (PIXELS / 2.0 - 1) * (PIXELS / 2.0 - 1);
            for (int py = 0; py < PIXELS; py++) {
                double b = (py - half) * step;
                for (int px = 0; px < PIXELS; px++) {
                    double a = (px - half) * step;
                    boolean out = round && (px - half) * (px - half) + (py - half) * (py - half) > edge;
                    image.setPixel(px, py, out ? 0 : tiles.pixel((int) Math.floor(me.x + a * cos - b * sin), (int) Math.floor(me.z + a * sin + b * cos)));
                }
            }
            texture.upload();
        }
        c.image(textureId, 0, 0, size.f(), size.f(), 0, 0, PIXELS, PIXELS, PIXELS, PIXELS, 0xE6FFFFFF);
    }

    private void drop() {
        if (tiles == null) return;
        tiles.close();
        tiles = null;
        mc.getTextureManager().release(textureId);
        texture = null;
    }

    @Override
    protected void onDisable() {
        drop();
    }
}
