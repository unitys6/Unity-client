package unity.modules.exploration;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.modules.world.LightDebug;
import unity.players.Source;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.setting.*;
import unity.utils.MapMarks;
import unity.world.WorldIntel;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Classification;
import unity.world.mapping.ChunkMap;
import unity.world.mapping.MapPainter;
import unity.world.underground.Availability;
import unity.world.underground.Clue;
import unity.world.underground.Inference;
import unity.world.underground.LitSpace;
import unity.world.underground.Section;
import unity.world.underground.UndergroundAnalyzer;
import unity.world.underground.UndergroundIntel;
import unity.world.underground.UndergroundReport;
import unity.world.underground.Verdict;

/**
 * The Underground page's view from above as a box on the HUD. What it shows is gathered a few times a second;
 * in between only the drawing follows the player.
 */
@ModuleInfo(id = "underground-map", name = "Underground Map", category = Category.EXPLORATION, icon = "layers", since = "1.6", enabled = true, description = "The Underground page's map as a small box on your screen: what the server sent below ground, and what it gave away there.")
public final class UndergroundMap extends HudModule {
    private static final String CLUES = "Hidden blocks and lights", LIVE = "Things happening", SUS = "Sus chunks", PLAYERS = "Players";
    private static final int EVERY = 6;

    private final NumberSetting size = add(new NumberSetting("Size", "Of the map, across.", 104, 60, 300, 4, ""));
    private final NumberSetting radius = add(new NumberSetting("Radius", "Chunks from you to the edge.", 8, 3, 16, 1, ""));
    private final MultiSetting show = add(new MultiSetting("Show", "Things happening are blocks being mined, used or heard underground.", List.of(CLUES, LIVE, SUS, PLAYERS), Set.of(CLUES, LIVE, SUS, PLAYERS)));
    private final MultiSetting finds = add(new MultiSetting("Finds", "Every block entity the server listed below the ground, lamps, what was dug, and bases. Hollow means its block wasn't sent.", MapMarks.ALL, Set.copyOf(MapMarks.ALL)));
    private final BoolSetting natural = add(new BoolSetting("Nature's own", "Also marks what belongs to trial chambers, ancient cities and the like.", false));
    private final BoolSetting rotate = add(new BoolSetting("Turn with view", "Off keeps north at the top.", false));

    private enum Kind { MISSING, SOLID, BLANK }

    /** @param sus the outline's colour, or 0 */
    private record Cell(int x, int z, Kind kind, int fill, int sus) {}

    private record Dot(double x, double z, int color, boolean seen) {}

    /** How brightly the caves of a chunk are lit, 0 to 15 for each four by four blocks, and 16 more where it's likely somebody's light. */
    private record Glow(LitSpace light, BitSet somebodys, int bottom, int top, byte[] tiles) {}

    private List<Cell> cells = List.of();
    private List<Dot> dots = List.of();
    private Map<Long, Glow> glows = Map.of();
    private int clock, clues;
    /** The turn of the map for the frame that's being drawn, and what a block measures. */
    private double cos, sin;
    private float per, half;
    private Vec3 me = Vec3.ZERO;

    public UndergroundMap() {
        super(0, 0.3f);
        on(Events.WorldChange.class, e -> clear());
        on(Events.Tick.class, e -> {
            if (clock++ % EVERY == 0) gather();
        });
    }

    /** Has the ground analysed while this is on, whether or not DeepScan is. */
    public void connect(UndergroundIntel underground, WorldIntel world, MapMarks marks) {
        underground.user(this::isEnabled);
        world.user(() -> isEnabled() && !finds.get().isEmpty());
        marks.user(() -> isEnabled() && !finds.get().isEmpty(), () -> (int) (radius.i() * 16 * (rotate.get() ? 1.42 : 1)));
    }

    private void clear() {
        cells = List.of();
        dots = List.of();
        glows = Map.of();
        clues = 0;
    }

    private void gather() {
        UndergroundIntel intel = UnityClient.get().underground;
        if (!intel.active()) {
            clear();
            return;
        }
        int[] range = UnityClient.get().modules.get(DeepScan.class).range(mc.level.getMinY(), mc.level.getMaxY());
        List<Cell> out = new ArrayList<>();
        List<Dot> marks = new ArrayList<>();
        Map<Long, Glow> lit = new HashMap<>();
        LightDebug lights = UnityClient.get().modules.get(LightDebug.class);
        long now = System.currentTimeMillis();
        int px = mc.player.chunkPosition().x, pz = mc.player.chunkPosition().z, reach = (int) Math.ceil((radius.i() + 1) * (rotate.get() ? 1.42 : 1)), n = 0;
        for (int cz = pz - reach; cz <= pz + reach; cz++) {
            for (int cx = px - reach; cx <= px + reach; cx++) {
                out.add(cell(intel, cx, cz, range));
                LitSpace light = lights.mapped() ? intel.light(cx, cz) : null;
                if (light != null) lit.put(ChunkReport.key(cx, cz), glow(glows.get(ChunkReport.key(cx, cz)), light, lights.somebodys(cx, cz), range));
                for (Clue c : intel.clues(cx, cz)) {
                    if (c.y() < range[0] || c.y() > range[1] || !wanted(c)) continue;
                    float fresh = (float) Math.min(1, c.strength(now) / c.kind().weight);
                    if (fresh < 0.02f) continue;
                    marks.add(new Dot(c.x() + 0.5, c.z() + 0.5, c.kind().faded(0.35f + 0.65f * fresh), false));
                    n++;
                }
                if (show.has(PLAYERS)) for (Inference.Seen s : intel.players(cx, cz)) {
                    // Those in view are drawn where they are at the moment.
                    if (s.source() != Source.DIRECT && s.y() >= range[0] && s.y() <= range[1]) marks.add(new Dot(s.x(), s.z(), s.source() == Source.HISTORICAL ? Theme.alpha(Verdict.Level.HISTORICAL.color, 0xA0) : s.source().color, true));
                }
            }
        }
        cells = out;
        dots = marks;
        glows = lit;
        clues = n;
    }

    private static Glow glow(Glow old, LitSpace light, BitSet somebodys, int[] range) {
        if (old != null && old.light == light && old.somebodys == somebodys && old.bottom == range[0] && old.top == range[1]) return old;
        byte[] tiles = new byte[16];
        ChunkMap map = UnityClient.get().world.map(light.x, light.z);
        for (int s = 0; map != null && s < light.height() / 16; s++) {
            if (!light.any(s) || light.minY + s * 16 > range[1] || light.minY + s * 16 + 15 < range[0]) continue;
            for (int i = 0; i < 4096; i++) {
                int x = i & 15, z = i >> 4 & 15, y = s * 16 + (i >> 8), t = (z >> 2) * 4 + (x >> 2);
                if (light.minY + y >= map.ground(x, z)) continue;
                int level = light.level(x, y, z);
                if (level > 0 && somebodys != null && somebodys.get(y << 8 | i & 255)) level += 16;
                tiles[t] = (byte) Math.max(tiles[t], level);
            }
        }
        return new Glow(light, somebodys, range[0], range[1], tiles);
    }

    private boolean wanted(Clue c) {
        return switch (c.kind()) {
            case LIGHT, HIDDEN -> show.has(CLUES) && (natural.get() || c.confidence() > UndergroundAnalyzer.NATURAL);
            // Known by chunk only, so there's no place to put it.
            case AWAY, TERRAIN -> false;
            default -> show.has(LIVE);
        };
    }

    private Cell cell(UndergroundIntel intel, int cx, int cz, int[] range) {
        UndergroundReport r = intel.report(cx, cz);
        Inference.Coverage cover = intel.coverage(cx, cz, range[0], range[1]);
        int sus = 0;
        ChunkReport report = show.has(SUS) ? UnityClient.get().world.report(cx, cz) : null;
        if (report != null && report.classification != Classification.NORMAL && report.classification != Classification.UNUSUAL) sus = report.classification.color;
        if (r == null || cover.missing() == cover.total() || cover.pending() > 0) return new Cell(cx, cz, Kind.MISSING, Theme.alpha(cover.pending() > 0 ? Theme.accent() : Availability.MISSING.color, 0x40), sus);
        double open = 0;
        int sections = 0;
        Availability unlike = null;
        for (Section s : r.sections()) {
            if (s.minY() > range[1] || s.minY() + 15 < range[0]) continue;
            open += s.open();
            sections++;
            if (s.availability() == Availability.SWAPPED || s.availability() == Availability.COVERED) unlike = s.availability();
        }
        int rock = cover.remembered() > 0 ? Theme.mix(Theme.panel(), Theme.text2(), 0.35f) : Theme.mix(Theme.panel(), unlike != null ? unlike.color : Theme.accent(), 0.55f);
        return new Cell(cx, cz, cover.blank() > 0 ? Kind.BLANK : Kind.SOLID, Theme.mix(rock, Theme.background(), (float) Math.min(0.9, open / Math.max(1, sections) * 2.2)), sus);
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        width = size.f() + pad() * 2;
        height = HEADING + size.f() + pad();
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        heading(c, "layers", "Underground", clues == 0 ? "" : String.valueOf(clues));
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true), s = size.f();
        double look = Math.toRadians(mc.player.getViewYRot(partial)) + Math.PI, turn = rotate.get() ? look : 0;
        me = mc.player.getPosition(partial);
        half = s / 2;
        per = half / (radius.f() * 16 + 8);
        cos = Math.cos(turn);
        sin = Math.sin(turn);
        c.push(pad(), HEADING, 1);
        c.clip(0, 0, s, s);
        c.rect(0, 0, s, s, 3, Theme.alpha(Theme.background(), 0xA0));
        for (Cell cell : cells) if (near(cell)) fill(c, cell);
        for (Cell cell : cells) if (near(cell)) lit(c, cell);
        for (Cell cell : cells) if (cell.sus != 0 && near(cell)) outline(c, cell, 1.25f, cell.sus);
        found(c, s);
        for (Dot d : dots) {
            float x = x(d.x, d.z), y = y(d.x, d.z);
            if (x < -3 || y < -3 || x > s + 3 || y > s + 3) continue;
            if (d.seen) c.circle(x, y, 1.6f, d.color);
            else {
                c.rect(x - 2, y - 2, 4, 4, 1, Theme.alpha(Theme.background(), 0xC0));
                c.rect(x - 1.4f, y - 1.4f, 2.8f, 2.8f, 0.7f, d.color);
            }
        }
        if (show.has(PLAYERS)) for (AbstractClientPlayer p : mc.level.players()) {
            if (p == mc.player || p.isSpectator()) continue;
            Vec3 at = p.getPosition(partial);
            float x = x(at.x, at.z), y = y(at.x, at.z);
            if (x < 0 || y < 0 || x > s || y > s) continue;
            c.circle(x, y, 3.6f, Theme.background());
            c.ring(x, y, 3, 1.1f, Source.DIRECT.color);
            c.circle(x, y, 1.4f, Source.DIRECT.color);
        }
        Radar.arrow(c, half, half, look - turn, 5.5f, Theme.background());
        Radar.arrow(c, half, half, look - turn, 4, Theme.text());
        if (rotate.get()) c.textCentered(Face.SEMIBOLD, 6.5f, "N", half - (float) Math.sin(turn) * (half - 6), half - (float) Math.cos(turn) * (half - 6), accent.argb());
        if (cells.isEmpty()) c.textCentered(Face.REGULAR, 7, "Waiting for chunks", half, half + 12, label());
        c.unclip();
        c.stroke(0, 0, s, s, 3, 0.5f, Theme.border());
        c.pop();
    }

    private void found(Canvas c, float s) {
        int[] range = UnityClient.get().modules.get(DeepScan.class).range(mc.level.getMinY(), mc.level.getMaxY());
        for (MapMarks.Mark m : UnityClient.get().marks.all()) {
            if (!finds.has(m.kind()) || m.y() < range[0] || m.y() > range[1] || m.natural() && !natural.get()) continue;
            if (m.box() != null) {
                int[] b = m.box();
                double x0 = b[0], z0 = b[2], x1 = b[3] + 1, z1 = b[5] + 1;
                MapMarks.draw(c, m, new float[] {x(x0, z0), y(x0, z0), x(x1, z0), y(x1, z0), x(x1, z1), y(x1, z1), x(x0, z1), y(x0, z1)});
                continue;
            }
            float x = x(m.x(), m.z()), y = y(m.x(), m.z());
            if (x > -3 && y > -3 && x < s + 3 && y < s + 3) MapMarks.draw(c, m, x, y);
        }
    }

    private float x(double x, double z) {
        return (float) (half + ((x - me.x) * cos + (z - me.z) * sin) * per);
    }

    private float y(double x, double z) {
        return (float) (half + (-(x - me.x) * sin + (z - me.z) * cos) * per);
    }

    /** Whether any of a chunk can be inside the box. */
    private boolean near(Cell cell) {
        double x = cell.x * 16 + 8, z = cell.z * 16 + 8;
        float room = 12 * per;
        return Math.abs(x(x, z) - half) < half + room && Math.abs(y(x, z) - half) < half + room;
    }

    private void fill(Canvas c, Cell cell) {
        double gap = 0.35 / per, x0 = cell.x * 16 + gap, z0 = cell.z * 16 + gap, x1 = cell.x * 16 + 16 - gap, z1 = cell.z * 16 + 16 - gap;
        if (rotate.get()) c.poly(cell.fill, x(x0, z0), y(x0, z0), x(x1, z0), y(x1, z0), x(x1, z1), y(x1, z1), x(x0, z1), y(x0, z1));
        else c.rect(x(x0, z0), y(x0, z0), (float) (x1 - x0) * per, (float) (z1 - z0) * per, 0, cell.fill);
        if (cell.kind != Kind.BLANK) return;
        // The page's hatching, thinned out for the smaller squares.
        int lines = Math.max(1, Math.round(16 * per / 5)), color = Theme.alpha(Availability.BLANK.color, 0x90);
        for (int i = 1; i <= lines; i++) {
            double d = (x1 - x0) * 2 * i / (lines + 1), a = Math.max(0, d - (x1 - x0)), b = Math.min(x1 - x0, d);
            c.line(x(x0 + a, z0 + d - a), y(x0 + a, z0 + d - a), x(x0 + b, z0 + d - b), y(x0 + b, z0 + d - b), 0.5f, color);
        }
    }

    /** The lit caves of a chunk, tiles that are as bright drawn as one. */
    private void lit(Canvas c, Cell cell) {
        Glow glow = glows.get(ChunkReport.key(cell.x, cell.z));
        if (glow == null) return;
        for (int row = 0; row < 4; row++) {
            for (int from = 0, to; from < 4; from = to) {
                int level = glow.tiles[row * 4 + from];
                for (to = from + 1; to < 4 && glow.tiles[row * 4 + to] == level; ) to++;
                if ((level & 15) < 2) continue;
                double x0 = cell.x * 16 + from * 4, x1 = cell.x * 16 + to * 4, z0 = cell.z * 16 + row * 4, z1 = z0 + 4;
                int color = level > 16 ? Theme.alpha(MapPainter.LIT, 0x40 + (level & 15) * 12) : Theme.alpha(MapPainter.GLOW, 0x18 + level * 8);
                if (rotate.get()) c.poly(color, x(x0, z0), y(x0, z0), x(x1, z0), y(x1, z0), x(x1, z1), y(x1, z1), x(x0, z1), y(x0, z1));
                else c.rect(x(x0, z0), y(x0, z0), (float) (x1 - x0) * per, (float) (z1 - z0) * per, 0, color);
            }
        }
    }

    private void outline(Canvas c, Cell cell, float width, int color) {
        int x0 = cell.x * 16, z0 = cell.z * 16, x1 = x0 + 16, z1 = z0 + 16;
        c.line(x(x0, z0), y(x0, z0), x(x1, z0), y(x1, z0), width, color);
        c.line(x(x1, z0), y(x1, z0), x(x1, z1), y(x1, z1), width, color);
        c.line(x(x1, z1), y(x1, z1), x(x0, z1), y(x0, z1), width, color);
        c.line(x(x0, z1), y(x0, z1), x(x0, z0), y(x0, z0), width, color);
    }

    @Override
    protected void onEnable() {
        clock = 0;
    }

    @Override
    protected void onDisable() {
        clear();
    }
}
