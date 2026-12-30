package unity.utils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import unity.UnityClient;
import unity.core.EventManager;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.world.BlockEntityDebug;
import unity.rendering.Canvas;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Dig;
import unity.world.analysis.Evidence;
import unity.world.analysis.RegionAnalyzer;
import unity.world.analysis.Site;

/**
 * What the maps on the HUD have in common: every block entity the server listed around you, lamps, what somebody dug, and
 * bases. Gathered once for all of them, a few chunks each tick, and only while one of them wants it.
 */
public final class MapMarks {
    public static final String STORAGE = "Storage", SPAWNERS = "Spawners", OTHER = "Other block entities", LAMPS = "Lamps", DUG = "Tunnels and rooms", BASES = "Bases";
    public static final List<String> ALL = List.of(STORAGE, SPAWNERS, OTHER, LAMPS, DUG, BASES);
    /** Marks of a kind nearer to each other than this many blocks are one, so a storage room is no blot. */
    private static final int CELL = 3, MOST = 900, EVERY = 10;
    private static final int LAMP = 0xFFFFD766, DIG = 0xFFC79BFF, FILLED = 0xFFFFA62B, BASE = 0xFFFFB02E;

    /**
     * @param kind    one of {@link #ALL}
     * @param many    how many it stands for
     * @param hidden  whether the server listed it without sending its block
     * @param natural whether a structure accounts for it
     * @param box     for what was dug, else null
     */
    public record Mark(String kind, double x, double y, double z, int color, int many, boolean hidden, boolean natural, int[] box) {}

    private record User(BooleanSupplier wants, IntSupplier reach) {}

    private record Cell(int x, int z, int color, boolean hidden) {}

    private final List<User> users = new ArrayList<>();
    private final ChunkSweep<BlockEntityDebug.Entry> sweep = new ChunkSweep<>(BlockEntityDebug::look);
    private List<Mark> marks = List.of();
    private int clock;

    public void start(EventManager events) {
        events.on(Events.WorldChange.class, e -> clear());
        events.on(Events.Tick.class, e -> {
            int reach = 0;
            for (User u : users) if (u.wants.getAsBoolean()) reach = Math.max(reach, u.reach.getAsInt());
            if (reach == 0) {
                if (!marks.isEmpty()) clear();
                return;
            }
            sweep.tick(Math.min(reach, 256));
            if (clock++ % EVERY == 0) marks = gather(reach);
        });
    }

    /** @param reach how many blocks from you it shows */
    public void user(BooleanSupplier wants, IntSupplier reach) {
        users.add(new User(wants, reach));
    }

    private void clear() {
        sweep.clear();
        marks = List.of();
    }

    private List<Mark> gather(int reach) {
        var client = UnityClient.get();
        var me = UnityClient.mc().player.position();
        List<Mark> out = new ArrayList<>();
        for (Site s : client.world.region().sites()) if (s.kind() == Site.Kind.BASE && near(me.x, me.z, s.x(), s.z(), reach)) out.add(new Mark(BASES, s.x() + 0.5, s.y(), s.z() + 0.5, BASE, 1, false, false, null));
        for (Dig d : client.world.region().digs()) {
            int[] b = d.box();
            if (near(me.x, me.z, (b[0] + b[3]) / 2, (b[2] + b[5]) / 2, reach) && !client.notBases.here(b[0], b[2])) out.add(new Mark(DUG, (b[0] + b[3] + 1) / 2.0, b[1], (b[2] + b[5] + 1) / 2.0, DIG, 1, false, false, b));
        }
        for (RegionAnalyzer.Finding f : client.world.findings()) {
            int[] b = f.box();
            if (f.kind() == Evidence.Kind.FILLED && near(me.x, me.z, f.centreX(), f.centreZ(), reach) && !client.notBases.here(b[0], b[2])) out.add(new Mark(DUG, (b[0] + b[3] + 1) / 2.0, b[1], (b[2] + b[5] + 1) / 2.0, FILLED, 1, false, false, b));
        }
        Map<Cell, Mark> cells = new HashMap<>();
        for (BlockEntityDebug.Entry e : sweep.all()) {
            boolean spawner = e.type().contains("spawner");
            String kind = spawner ? SPAWNERS : BlockEntityDebug.storage(e.type()) ? STORAGE : OTHER;
            add(cells, new Mark(kind, e.pos().getX() + 0.5, e.pos().getY(), e.pos().getZ() + 0.5, BlockEntityDebug.color(e.type()), 1, e.hidden(), e.chamber() || !e.of().isEmpty(), null));
        }
        for (ChunkReport r : client.world.reports()) {
            if (r.lights.isEmpty() || !near(me.x, me.z, r.x * 16 + 8, r.z * 16 + 8, reach)) continue;
            for (ChunkReport.Spot s : r.lights) add(cells, new Mark(LAMPS, s.x() + 0.5, s.y(), s.z() + 0.5, LAMP, 1, false, false, null));
        }
        for (Mark m : cells.values()) {
            if (out.size() >= MOST) break;
            out.add(m);
        }
        return out;
    }

    private static boolean near(double x, double z, double ox, double oz, int reach) {
        return Math.abs(x - ox) <= reach + 16 && Math.abs(z - oz) <= reach + 16;
    }

    private static void add(Map<Cell, Mark> into, Mark m) {
        into.merge(new Cell((int) Math.floor(m.x / CELL), (int) Math.floor(m.z / CELL), m.color, m.hidden), m, (a, b) -> new Mark(a.kind, a.x, a.y, a.z, a.color, a.many + 1, a.hidden, a.natural && b.natural, null));
    }

    public List<Mark> all() {
        return marks;
    }

    /** Draws one with its middle at a point. What the server only listed is hollow, what a structure accounts for is faint. */
    public static void draw(Canvas c, Mark m, float x, float y) {
        int color = m.natural ? Theme.fade(m.color, 0.45f) : m.color;
        if (m.kind.equals(BASES)) {
            c.circle(x, y, 5, Theme.alpha(Theme.background(), 0xD0));
            c.icon("house", x, y, 6.5f, color);
            return;
        }
        if (m.kind.equals(LAMPS)) {
            c.circle(x, y, 2.4f, Theme.fade(color, 0.25f));
            c.circle(x, y, 1, color);
            return;
        }
        float s = Math.min(2.6f, 1.5f + 0.25f * (m.many - 1));
        if (m.kind.equals(SPAWNERS)) {
            c.diamond(x, y, s + 1.6f, Theme.alpha(Theme.background(), 0xD0));
            c.diamond(x, y, s + 0.8f, color);
            return;
        }
        c.rect(x - s - 0.6f, y - s - 0.6f, s * 2 + 1.2f, s * 2 + 1.2f, 0.9f, Theme.alpha(Theme.background(), 0xC0));
        if (m.hidden) c.stroke(x - s, y - s, s * 2, s * 2, 0.6f, 0.9f, color);
        else c.rect(x - s, y - s, s * 2, s * 2, 0.6f, color);
    }

    /** What was dug, as its outline from above. The corners come in screen coordinates, clockwise. */
    public static void draw(Canvas c, Mark m, float[] xy) {
        c.poly(Theme.fade(m.color, 0.5f), xy);
        for (int i = 0; i < 4; i++) c.line(xy[i * 2], xy[i * 2 + 1], xy[(i * 2 + 2) % 8], xy[(i * 2 + 3) % 8], 0.9f, m.color);
    }
}
