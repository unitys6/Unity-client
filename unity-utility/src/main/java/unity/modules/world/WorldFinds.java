package unity.modules.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import unity.UnityClient;
import unity.core.CommandManager;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.gui.clickgui.UnityScreen;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.modules.render.BaseBlocks;
import unity.rendering.WorldCanvas;
import unity.rendering.WorldLabels;
import unity.setting.*;
import unity.world.analysis.*;
import unity.world.growth.Exposure;

@ModuleInfo(id = "world-finds", name = "World Finds", category = Category.WORLD, icon = "scan-eye", description = "Shows what stands out right where it is: dug tunnels and shafts, base blocks, grown geodes, and chunks somebody kept loaded.")
public final class WorldFinds extends Module {
    private static final String PLACES = "Suspicious places", DUG = "Dug tunnels and shafts", BASE = "Base blocks", LOADED = "Chunks kept loaded", GEODES = "Full-grown geodes";
    /** Fields of chunks that were kept loaded that get a name. */
    private static final int PEAKS = 4;
    private static final int GREEN = 0xFF3DD68C, GEODE = 0xFFC79BFF;
    /** More boxes than this would only cost frames. */
    private static final int MOST_BOXES = 160, MOST_BLOCKS = 300;
    /** Lines to more places than this only cross each other. */
    private static final int TRACED = 3;

    private final MultiSetting show = add(new MultiSetting("Show", "What gets a mark in the world.", List.of(PLACES, DUG, BASE, LOADED, GEODES), Set.of(PLACES, DUG, BASE, LOADED, GEODES)));
    private final NumberSetting range = add(new NumberSetting("Range", "How far away things are marked.", 192, 32, 512, 16, " m"));
    private final NumberSetting score = add(new NumberSetting("Lowest score", "Suspicious places that score less are left out.", 40, 5, 95, 5, ""));
    private final NumberSetting shortest = add(Setting.when(() -> show.has(DUG), new NumberSetting("Shortest tunnel", "Tunnels, staircases and shafts shorter than this are left out.", 7, 7, 40, 1, " m")));
    private final NumberSetting minutes = add(Setting.when(() -> show.has(LOADED), new NumberSetting("Loaded for at least", "Chunks that were kept loaded for less are left out.", 20, 10, 600, 10, " min")));
    private final BoolSetting labels = add(new BoolSetting("Labels", "A name and the distance above each place.", true));
    private final BoolSetting details = add(Setting.when(labels::get, new BoolSetting("Details", "Also what was found there.", true)));
    private final NumberSetting size = add(Setting.when(labels::get, new NumberSetting("Label size", "How large names are written.", 1, 0.6, 2, 0.1, "x")));
    private final NumberSetting most = add(new NumberSetting("Most at once", "Only this many places are marked, the nearest first.", 24, 4, 80, 4, ""));
    private final ColorSetting color = add(Setting.when(() -> show.has(DUG), new ColorSetting("Tunnel colour", "Of the boxes around what was dug.", 0xFF55DCF5)));
    private final NumberSetting fill = add(Setting.when(() -> show.has(DUG), new NumberSetting("Tunnel fill", "How solid the boxes look. 0 leaves only their edges.", 22, 0, 80, 2, "%")));
    private final BoolSetting walls = add(new BoolSetting("Through walls", "Also shows boxes that are behind blocks.", true));
    private final BoolSetting tracers = add(new BoolSetting("Tracers", "Lines from you to the nearest suspicious places.", true));
    private final BoolSetting beams = add(new BoolSetting("Beams", "A column of light up from each base.", true));
    private final BoolSetting notify = add(new BoolSetting("Notify", "Says when a new place turns up.", true));
    private final BoolSetting chat = add(new BoolSetting("Chat lines", "Writes each new place in your own chat, where a click copies the coordinates. Nobody else sees them.", true));

    /** What's in range, gathered a few times a second. */
    private List<Site> sites = List.of();
    private List<Dig> digs = List.of();
    private List<ChunkReport> loaded = List.of(), peaks = List.of(), geodes = List.of(), beamed = List.of();
    /** The blocks that get a box, the nearest first. */
    private List<ChunkReport.Spot> blocks = List.of();
    private final List<int[]> told = new ArrayList<>();
    /** When each thing was first found, in ticks. */
    private final java.util.Map<String, Integer> first = new java.util.HashMap<>();
    private static final int SETTLE = 100;
    private int clock;

    public WorldFinds() {
        add(new ActionSetting("Everything found", "The full list, with explanations.", "Open", () -> UnityScreen.open("anomalies")));
        on(Events.WorldChange.class, e -> {
            told.clear();
            first.clear();
            clear();
        });
        on(Events.Tick.class, e -> {
            if (++clock % 10 == 0) gather();
        });
        on(Events.WorldRender.class, e -> draw(e.canvas()));
        on(Events.HudRender.class, e -> {
            if (labels.get()) label(e.labels());
        });
    }

    private void clear() {
        sites = List.of();
        digs = List.of();
        loaded = peaks = geodes = beamed = List.of();
        blocks = List.of();
    }

    /** Whether tunnels are drawn here, so the anomaly detector needn't. */
    public boolean showsDigs() {
        return isEnabled() && show.has(DUG);
    }

    /** Whether suspicious places have a name here already. */
    public boolean namesPlaces() {
        return isEnabled() && show.has(PLACES) && labels.get();
    }

    /** Whether base blocks are marked here. */
    public boolean showsBases() {
        return isEnabled() && show.has(BASE);
    }

    /** What was dug or stands out only counts once it's still there after a while: caves arrive in pieces. */
    private boolean settled(String id) {
        if (first.size() > 20_000) first.clear();
        return clock - first.computeIfAbsent(id, k -> clock) >= SETTLE;
    }

    private void gather() {
        var world = UnityClient.get().world;
        RegionAnalyzer.Result found = world.region();
        double max = range.get() * range.get(), px = mc.player.getX(), py = mc.player.getY(), pz = mc.player.getZ();
        sites = !show.has(PLACES) ? List.of() : found.sites().stream().filter(s -> settled(s.kind() + s.id()) && s.score() >= score.get() && square(s.x() - px, s.y() - py, s.z() - pz) < max)
            .sorted(Comparator.comparingDouble(s -> square(s.x() - px, s.y() - py, s.z() - pz))).limit(most.i()).toList();
        digs = !show.has(DUG) ? List.of() : found.digs().stream().filter(d -> settled(d.type() + java.util.Arrays.toString(d.box())) && (!d.lined() || d.length() >= shortest.get()) && square(gap(px, d.box(), 0), gap(py, d.box(), 1), gap(pz, d.box(), 2)) < max)
            .sorted(Comparator.comparingDouble(d -> square(gap(px, d.box(), 0), gap(py, d.box(), 1), gap(pz, d.box(), 2)))).limit(MOST_BOXES).toList();
        // Red chunks say that already.
        ChunkSleuth sleuth = UnityClient.get().modules.get(ChunkSleuth.class);
        boolean red = sleuth.showsGrowth();
        sites = sites.stream().filter(s -> !sleuth.covers(s.x() >> 4, s.z() >> 4)).toList();
        List<ChunkReport> hot = new ArrayList<>(), full = new ArrayList<>(), based = new ArrayList<>();
        int reach = range.i() / 16 + 1, cx = mc.player.chunkPosition().x, cz = mc.player.chunkPosition().z;
        for (int x = cx - reach; x <= cx + reach; x++) {
            for (int z = cz - reach; z <= cz + reach; z++) {
                ChunkReport r = world.report(x, z);
                if (r == null || square(x * 16 + 8 - px, 0, z * 16 + 8 - pz) > max) continue;
                if (show.has(LOADED) && !red && r.exposure.atLeast() >= minutes.get() * 60) hot.add(r);
                if (show.has(GEODES) && !UnityClient.get().modules.get(AmethystFinder.class).isEnabled() && r.exposure.grownGeode() && r.exposure.geode() != null) full.add(r);
                if (show.has(BASE) && !r.spots.isEmpty()) based.add(r);
            }
        }
        loaded = hot;
        // One label for a whole field of them, where the time is longest.
        peaks = hot.stream().filter(r -> hot.stream().noneMatch(o -> o != r && Math.abs(o.x - r.x) <= 5 && Math.abs(o.z - r.z) <= 5
            && (o.exposure.atLeast() > r.exposure.atLeast() || o.exposure.atLeast() == r.exposure.atLeast() && (o.x < r.x || o.x == r.x && o.z < r.z))))
            .sorted(Comparator.comparingDouble(r -> square(r.x * 16 + 8 - px, 0, r.z * 16 + 8 - pz))).limit(PEAKS).toList();
        geodes = full;
        // The chunk with the most in it speaks for all of a base.
        based.sort(Comparator.comparingInt((ChunkReport r) -> -r.spots.size()).thenComparingLong(ChunkReport::key));
        List<ChunkReport> tall = new ArrayList<>();
        for (ChunkReport r : based) if (tall.stream().noneMatch(o -> Math.abs(o.x - r.x) <= 4 && Math.abs(o.z - r.z) <= 4)) tall.add(r);
        beamed = tall.stream().filter(r -> !sleuth.covers(r.x, r.z)).toList();
        blocks = based.stream().flatMap(r -> r.spots.stream()).sorted(Comparator.comparingDouble(s -> square(s.x() - px, s.y() - py, s.z() - pz))).limit(MOST_BLOCKS).toList();
        // Again and again: what turned up a moment ago has yet to prove itself.
        if (clock % 40 == 0) {
            tell(found.sites());
        }
    }

    private static double square(double x, double y, double z) {
        return x * x + y * y + z * z;
    }

    /** How far a box is away along one axis. */
    private static double gap(double from, int[] box, int axis) {
        return Math.max(0, Math.max(box[axis] - from, from - box[axis + 3] - 1));
    }

    private static AABB box(int[] b) {
        return new AABB(b[0], b[1], b[2], b[3] + 1, b[4] + 1, b[5] + 1);
    }

    // ------------------------------------------------------------ in the world

    private void draw(WorldCanvas c) {
        c.throughWalls(walls.get());
        int line = color.argb(), face = Theme.fade(line, fill.f() / 100);
        for (Dig d : digs) {
            // A hair inside the walls, so the faces don't flicker against them.
            AABB b = box(d.box()).deflate(0.01);
            c.fill(b, face, face);
            c.edges(b, 1.5f, line);
        }
        c.throughWalls(true);
        BaseBlocks bases = UnityClient.get().modules.get(BaseBlocks.class);
        for (ChunkReport.Spot b : blocks) if (!bases.shows(b.x(), b.y(), b.z())) c.corners(new AABB(b.x(), b.y(), b.z(), b.x() + 1, b.y() + 1, b.z() + 1).inflate(0.03), 0.3f, 1.75f, Site.Kind.BASE.color);
        if (beams.get()) for (ChunkReport r : beamed) {
            ChunkReport.Spot s = r.spots.getFirst();
            c.beam(s.x() + 0.5, s.y() + 1, s.z() + 0.5, 220, 2.5f, Site.Kind.BASE.color, 1);
        }
        for (ChunkReport r : geodes) {
            int[] g = r.exposure.geode();
            c.corners(new AABB(g[0], g[1], g[2], g[0] + 1, g[1] + 1, g[2] + 1).inflate(3), 0.25f, 1.75f, GEODE);
        }
        for (int i = 0; i < sites.size(); i++) {
            Site s = sites.get(i);
            int own = s.kind().color;
            double x = s.x() + 0.5, y = s.y(), z = s.z() + 0.5;
            c.corners(new AABB(x - 0.75, y - 0.25, z - 0.75, x + 0.75, y + 2.25, z + 0.75), 0.3f, 2, own);
            c.line(x, y + 2.25, z, x, y + 4.4, z, 2, own);
            if (tracers.get() && i < TRACED) c.tracer(x, y + 1, z, 1.25f, own, 0.75f - 0.2f * i);
        }
        c.throughWalls(false);
        // The longer it was loaded, the stronger the light.
        for (ChunkReport r : loaded) c.sheet(r.x * 16, above(r) + 0.6, r.z * 16, 16, Theme.fade(GREEN, Math.min(0.42f, 0.16f + (float) (r.exposure.atLeast() / 3600) * 0.05f)), Theme.fade(GREEN, 0.8f));
    }

    /** Clear of what stands on the ground, as far as four looks can tell. */
    private static double above(ChunkReport r) {
        int top = r.surface.max() + 1;
        for (int i = 0; i < 4; i++) top = Math.max(top, mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, r.x * 16 + 4 + (i & 1) * 8, r.z * 16 + 4 + (i >> 1) * 8));
        return top;
    }

    private void label(WorldLabels to) {
        for (Site s : sites) {
            String title = s.title() + (s.chunks() > 1 ? " \u00b7 " + s.chunks() + " chunks" : " " + s.score());
            String more = !details.get() ? null : (s.chunks() > 1 ? "score " + s.score() + (s.tags().isEmpty() ? "" : " \u00b7 ") : "") + String.join(" \u00b7 ", s.tags().subList(0, Math.min(2, s.tags().size())));
            to.add(s.id(), s.x() + 0.5, s.y() + 4.4, s.z() + 0.5, title, more, s.kind().color, WorldLabels.Mark.DOT, size.f(), 1);
        }
        for (ChunkReport r : geodes) {
            Exposure e = r.exposure;
            to.add("geode" + r.key(), e.geode()[0] + 0.5, e.geode()[1] + 4.5, e.geode()[2] + 0.5, "Full-grown geode " + e.clusters() + "/" + e.faces(), null, GEODE, WorldLabels.Mark.DOT, size.f());
        }
        for (ChunkReport r : peaks) {
            Exposure e = r.exposure;
            String more = !details.get() ? null : "going by " + e.by().label + (e.own() < 0 ? " \u00b7 some of it may be yours" : "");
            to.add("loaded" + r.key(), r.x * 16 + 8, above(r) + 2, r.z * 16 + 8, "Kept loaded at least " + Exposure.words(e.atLeast()), more, GREEN, WorldLabels.Mark.RING, size.f());
        }
    }

    // ------------------------------------------------------------ messages

    private void tell(List<Site> found) {
        int fresh = 0;
        Site first = null;
        for (Site s : found) {
            if (!settled(s.kind() + s.id()) || s.score() < score.get() || told.stream().anyMatch(t -> Math.abs(t[0] - s.x()) < 64 && Math.abs(t[1] - s.z()) < 64)) continue;
            told.add(new int[] {s.x(), s.z()});
            if (first == null) first = s;
            UnityClient.get().events.post(new Events.Found(s.kind() == Site.Kind.BASE ? Events.Found.Kind.BASE : Events.Found.Kind.PLACE, s.title(), "Score " + s.score() + (s.tags().isEmpty() ? "" : ": " + String.join(", ", s.tags())), s.x(), s.y(), s.z()));
            // A few at a time: arriving somewhere new can turn up dozens.
            if (++fresh <= 4 && chat.get() && show.has(PLACES)) CommandManager.say(s.title() + " at ", s.x() + " " + s.y() + " " + s.z(), " (score " + s.score() + (s.tags().isEmpty() ? "" : ": " + String.join(", ", s.tags())) + ")");
        }
        if (first == null || !notify.get() || !show.has(PLACES)) return;
        UnityClient.get().notifications.post(NotificationManager.Type.WARNING, first.title() + ", score " + first.score(), "At " + first.x() + ", " + first.y() + ", " + first.z() + (fresh > 1 ? " and " + (fresh - 1) + " more" : ""), first.kind().color, 0);
    }

    @Override
    protected void onDisable() {
        clear();
    }

    @Override
    public String status() {
        return sites.isEmpty() ? null : String.valueOf(sites.size());
    }
}
