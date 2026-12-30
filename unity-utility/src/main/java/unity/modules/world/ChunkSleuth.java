package unity.modules.world;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import unity.core.EventManager;
import unity.core.NotificationManager;
import unity.UnityClient;
import unity.events.Events;
import unity.gui.clickgui.UnityScreen;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.*;
import unity.setting.*;
import unity.utils.*;
import unity.world.WorldIntel;
import unity.world.analysis.*;
import unity.world.growth.Plant;
import unity.world.predictions.SusChunks;

@ModuleInfo(id = "chunk-sleuth", name = "Sus Chunk", category = Category.WORLD, icon = "scan-search", description = "Turns chunks red where a base may be: by blocks the server lists even when it hides them, by plants and amethyst that only grow while somebody lives near, and by deepslate somebody turned.", since = "1.4", enabled = true)
public final class ChunkSleuth extends Module {
    public enum Shape { SHEET, GROUND }

    public enum Height { AUTO, FIXED }

    public enum Look { RED, GLOWING }

    public enum Lie { GROUND, LEVEL }

    private final BoolSetting heat = add(new BoolSetting("Heatmap in the world", "Colours the chunks that stand out.", true));
    private final ModeSetting<Look> style = add(Setting.when(heat::get, new ModeSetting<>("Look", "Red is one flat square for each chunk. Glowing is the old look: sheets of light that melt together, coloured by score.", Look.RED)));
    private final ColorSetting red = add(Setting.when(this::red, new ColorSetting("Square colour", "Colour and opacity of the squares.", 0x9EFF0000)));
    private final NumberSetting sensitivity = add(Setting.when(this::red, new NumberSetting("Sensitivity", "Higher turns more chunks red on weaker signs, lower only the sure ones.", 5, 1, 10, 1, "")));
    private final BoolSetting adapt = add(Setting.when(this::red, new BoolSetting("Smart adjustment", "Where most of the land would turn red, only the chunks that say the most do.", true)));
    private final BoolSetting middle = add(Setting.when(this::red, new BoolSetting("Only the middle", "Everything around a base grows. Where that gives away the spot where somebody must have stayed, only that spot turns red.", true)));
    private final NumberSetting reach = add(Setting.when(this::red, new NumberSetting("Simulation distance", "How many chunks around a player things grow. 0 goes by what the server says.", 0, 0, 32, 1, "")));
    private final BoolSetting entities = add(Setting.when(this::red, new BoolSetting("Block entities", "Chests, hoppers, shulker boxes and the rest of what only players place, also where the server lists it and hides the block.", true)));
    private final BoolSetting sideways = add(Setting.when(this::red, new BoolSetting("Rotated deepslate", "Deepslate on its side. The ground never has any, so somebody placed it.", true)));
    private final BoolSetting foreign = add(Setting.when(this::red, new BoolSetting("Foreign rock", "Dirt, stone and the like deep in the deepslate, where none of it forms. Also comes through where the server hides the base itself.", true)));
    private final BoolSetting amethyst = add(Setting.when(this::red, new BoolSetting("Amethyst", "Crystals that took a long time to grow.", true)));
    private final BoolSetting caveVines = add(Setting.when(this::red, new BoolSetting("Cave vines", "Also weeping and twisting vines in the Nether.", true)));
    private final BoolSetting kelp = add(Setting.when(this::red, new BoolSetting("Kelp", "Kelp that has finished growing.", true)));
    private final BoolSetting vines = add(Setting.when(this::red, new BoolSetting("Vines", "Vines longer than any tree comes with.", true)));
    private final BoolSetting bamboo = add(Setting.when(this::red, new BoolSetting("Bamboo", "Bamboo and berry bushes that somebody cut or planted. Wild ones are finished from the start.", true)));
    private final BoolSetting cocoa = add(Setting.when(this::red, new BoolSetting("Cocoa", "Cocoa pods that ripened.", true)));
    private final BoolSetting cane = add(Setting.when(this::red, new BoolSetting("Cane and cactus", "Sugar cane and cactus that kept growing.", true)));
    private final BoolSetting nests = add(Setting.when(this::red, new BoolSetting("Bee nests", "Wild nests full of honey. That only takes a few minutes, so people who passed by leave them, too.", false)));
    private final BoolSetting dug = add(Setting.when(this::red, new BoolSetting("Tunnels and holes", "Tunnels, stairs, square rooms and filled-in holes well under the ground, away from structures. Only the ones that can't be a cave.", true)));
    private final BoolSetting others = add(Setting.when(this::red, new BoolSetting("Everything else", "Also what's less certain, near the surface, or only changed.", false)));
    private final NumberSetting rate = add(new NumberSetting("Scan rate", "Chunks copied for analysis per tick. The analysis itself runs in the background.", 2, 1, 8, 1, ""));
    private final NumberSetting rescan = add(new NumberSetting("Rescan every", "Chunks that change are looked at again after this long.", 20, 5, 300, 5, " s"));
    private final NumberSetting stored = add(new NumberSetting("Remember chunks", "Snapshots kept on disk per dimension, to notice changes on your next visit.", 4000, 0, 20000, 500, ""));
    private final NumberSetting growth = add(new NumberSetting("Random tick speed", "How fast plants grow on this server: its randomTickSpeed. 3 is normal. Turns growth into the time a chunk was kept loaded.", 3, 1, 100, 1, ""));
    private final NumberSetting depth = add(new NumberSetting("Block changes below", "Only blocks that change below this height count. Set it to where your server starts hiding the ground.", 0, -64, 320, 1, ""));
    private final ModeSetting<Shape> shape = add(Setting.when(this::glows, new ModeSetting<>("Shape", "Sheet is a flat pane of light with hilltops rising through it, Ground follows the land.", Shape.SHEET)));
    private final BoolSetting bases = add(Setting.when(() -> !red(), new BoolSetting("Mark bases", "Boxes around chests, furnaces and other things players place, through walls, with a line up to the sheet.", true)));
    private final BoolSetting lines = add(Setting.when(this::red, new BoolSetting("Boxes and lines", "Also boxes around what players placed there, with a line up to the square.", false)));
    private final BoolSetting names = add(Setting.when(this::red, new BoolSetting("Names", "Also what was found, over bases and spots where somebody stayed.", false)));
    private final BoolSetting boxes = add(new BoolSetting("Mark evidence", "Outlines what was found, near you.", false));
    private final NumberSetting threshold = add(Setting.when(this::glows, new NumberSetting("Highlight from", "The lowest score that's highlighted.", 35, 5, 100, 5, "")));
    private final NumberSetting range = add(Setting.when(heat::get, new NumberSetting("Range", "How far away chunks are coloured. What the server hasn't sent can't be.", 256, 48, 512, 16, " m")));
    private final ModeSetting<Lie> lie = add(Setting.when(this::red, new ModeSetting<>("Where they lie", "Ground lays each square on its land. Level puts them all at one height, right through hills and over valleys.", Lie.GROUND)));
    private final NumberSetting deep = add(Setting.when(() -> red() && lie.get() == Lie.GROUND, new NumberSetting("How deep", "How far down in the land they lie. 0 is right on the ground.", 0, 0, 100, 1, " blocks")));
    private final NumberSetting flat = add(Setting.when(() -> red() && lie.get() == Lie.LEVEL, new NumberSetting("Square height", "The height of all of them. 63 is the top of the sea.", 63, -64, 320, 1, "")));
    private final ModeSetting<Height> height = add(Setting.when(() -> glows() && shape.get() == Shape.SHEET, new ModeSetting<>("Height", "Auto lays them just above their land, Fixed puts them all at one height.", Height.AUTO)));
    private final NumberSetting level = add(Setting.when(() -> glows() && shape.get() == Shape.SHEET && height.get() == Height.FIXED, new NumberSetting("Sheet height", "The height of all of them.", 64, -64, 320, 1, "")));
    private final BoolSetting open = add(Setting.when(this::red, new BoolSetting("Seen through the ground", "Off, blocks in front hide them.", true)));
    private final ColorSetting color = add(Setting.when(this::glows, new ColorSetting("Colour", "Of the chunks that stand out. Its opacity is that of the sheets.", 0x78A03CFF)));
    private final ColorSetting strong = add(Setting.when(this::glows, new ColorSetting("Strong colour", "What it turns into as the score goes up.", 0xFFFF2BD6)));
    private final NumberSetting rim = add(Setting.when(this::glows, new NumberSetting("Edge glow", "How bright the outline shines. 0 leaves it out.", 100, 0, 100, 5, "%")));
    private final NumberSetting through = add(Setting.when(this::glows, new NumberSetting("Through blocks", "How much of it still shows behind blocks.", 0, 0, 100, 5, "%")));
    private final BoolSetting shimmer = add(Setting.when(() -> glows() && shape.get() == Shape.SHEET, new BoolSetting("Shimmer", "A soft band of light that keeps crossing the sheets.", true)));
    private final BoolSetting scan = add(Setting.when(this::glows, new BoolSetting("Show the scan", "Each chunk flashes as it's looked at, and a wave runs out when an area is done.", true)));
    private final BoolSetting visited = add(Setting.when(this::glows, new BoolSetting("Mark visited", "Chunks you've walked into turn green, so you know where you've been. Until you leave the world.", true)));
    private final BoolSetting labels = add(Setting.when(this::glows, new BoolSetting("Labels", "What was found, above bases and spots where somebody stayed, unless World Finds or Look Down name it already.", true)));
    private final BoolSetting tracers = add(Setting.when(this::glows, new BoolSetting("Tracers", "Lines from the crosshair to each sheet.", false)));
    private final BoolSetting done = add(new BoolSetting("Say when done", "After arriving somewhere new, once every chunk around you has been looked at.", true));
    private final BoolSetting notify = add(new BoolSetting("Notify", "Says when a chunk scores high.", false));

    /** How long a chunk must have been kept loaded, by sensitivity. */
    private static final int[] MINUTES = {240, 120, 60, 40, 20, 15, 10, 7, 5, 3};

    private final SusSheets sheets = new SusSheets();
    /** Chunks the player has been in. */
    private final Set<Long> seen = new HashSet<>();
    private int clock;
    /** The chunks that stand out with something players place in them, the nearest first. */
    private List<ChunkReport> places = List.of();
    private static final int MOST = 400;

    private final RedSquares squares = new RedSquares();
    private final AtomicBoolean busy = new AtomicBoolean();
    /** Every chunk that's red, however far off, and what that was worked out from. */
    private Map<Long, SusChunks.Mark> marks = Map.of();
    private SusChunks.Want asked;
    private int version = -1, wait;

    public ChunkSleuth() {
        add(new ActionSetting("Results", "Map, scores, charts and history.", "Open", () -> UnityScreen.open("sleuth")));
        on(Events.WorldChange.class, e -> forget());
        on(Events.Tick.class, e -> {
            if (glows() && visited.get()) seen.add(ChunkReport.key(mc.player.chunkPosition().x, mc.player.chunkPosition().z));
            unity.world.analysis.Depth.line = depth.i();
            if (++clock % 10 == 0) gather();
        });
        on(Events.WorldRender.class, e -> {
            WorldCanvas c = e.canvas();
            if (!sheets.idle()) sheets.draw(c, look(), 1);
            if (!squares.idle()) squares.draw(c, red.argb(), seen());
            if (tracers.get() && glows()) tracers(c);
            if (marked()) bases(c);
            if (!boxes.get()) return;
            int px = mc.player.chunkPosition().x, pz = mc.player.chunkPosition().z;
            for (int x = px - 3; x <= px + 3; x++) {
                for (int z = pz - 3; z <= pz + 3; z++) {
                    ChunkReport r = UnityClient.get().world.report(x, z);
                    if (r != null && standsOut(r)) evidence(c, r);
                }
            }
        });
        on(Events.HudRender.class, e -> {
            if (red() ? names.get() : labels.get() && heat.get()) label(e.labels());
        });
    }

    /** Whether chunks turn plain red. */
    private boolean red() {
        return heat.get() && style.get() == Look.RED;
    }

    private boolean glows() {
        return heat.get() && style.get() == Look.GLOWING;
    }

    /** Whether what players placed has its boxes here. */
    private boolean marked() {
        return red() ? lines.get() : bases.get();
    }

    /** Whether a red square says already that something is there. */
    public boolean covers(int x, int z) {
        return isEnabled() && red() && marks.containsKey(ChunkReport.key(x, z));
    }

    /** How much shows through blocks. From below, the rock would hide every one of them. */
    private float through() {
        return below() ? Math.max(0.6f, through.f() / 100) : through.f() / 100;
    }

    /** The same for the red squares, which land and hills are in front of. */
    private float seen() {
        return open.get() ? 1 : below() ? 0.6f : 0;
    }

    /** The clues that are switched on. */
    private SusChunks.Want want() {
        Set<Plant> plants = java.util.EnumSet.noneOf(Plant.class);
        if (amethyst.get()) plants.add(Plant.AMETHYST);
        if (caveVines.get()) plants.addAll(List.of(Plant.CAVE_VINES, Plant.WEEPING_VINES, Plant.TWISTING_VINES));
        if (kelp.get()) plants.add(Plant.KELP);
        if (vines.get()) plants.add(Plant.VINES);
        if (bamboo.get()) plants.add(Plant.BAMBOO);
        if (cocoa.get()) plants.add(Plant.COCOA);
        if (cane.get()) plants.addAll(List.of(Plant.CANE, Plant.CACTUS));
        if (nests.get()) plants.add(Plant.HONEY);
        int s = sensitivity.i(), said = mc.level.getServerSimulationDistance();
        return new SusChunks.Want(plants, entities.get(), sideways.get(), foreign.get(), dug.get(), others.get(), MINUTES[s - 1] * 60, 60 - 5 * s, adapt.get(), middle.get(), reach.i() > 0 ? reach.i() : said > 0 ? said : 10);
    }

    /** Works out in the background which chunks are red, whenever there's something new to go by. */
    private void judge() {
        WorldIntel world = UnityClient.get().world;
        SusChunks.Want want = want();
        if (want.equals(asked) && (version == world.version() || --wait > 0) || !busy.compareAndSet(false, true)) return;
        asked = want;
        version = world.version();
        // Twice a second is plenty while land keeps arriving.
        wait = 2;
        var level = mc.level;
        double far = range.get() + (want.reach() + 4) * 16, px = mc.player.getX(), pz = mc.player.getZ();
        List<ChunkReport> near = world.reports().stream().filter(r -> Math.abs(r.x * 16 + 8 - px) < far && Math.abs(r.z * 16 + 8 - pz) < far).toList();
        UnityClient.get().workers.analysis(() -> {
            Map<Long, SusChunks.Mark> found = new LinkedHashMap<>();
            try {
                for (SusChunks.Mark m : SusChunks.pick(near, want)) found.put(m.report().key(), m);
            } finally {
                busy.set(false);
            }
            mc.execute(() -> {
                if (mc.level == level) marks = found;
            });
        });
    }

    private SusSheets.Look look() {
        boolean ground = shape.get() == Shape.GROUND;
        // Thinner while Look Down shows what's under the ground.
        LookDown down = UnityClient.get().modules.get(LookDown.class);
        float clear = down.isEnabled() ? 1 - 0.75f * down.amount() : 1;
        return new SusSheets.Look(color.argb(), strong.argb(), (color.argb() >>> 24) / 255f * clear, rim.f() / 100, through(), ground, !ground && height.get() == Height.FIXED ? level.get() + 0.1 : Double.NaN, shimmer.get());
    }

    /** Whether you, or your Freecam, are underground. */
    private static boolean below() {
        if (mc.level == null) return false;
        Vec3 at = mc.gameRenderer.getMainCamera().position();
        return at.y < mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(at.x), (int) Math.floor(at.z)) - 4;
    }

    /** Hands over what has to be on show, twice a second. */
    private void gather() {
        if (!heat.get()) {
            sheets.dismiss();
            squares.dismiss();
            places = List.of();
            return;
        }
        double max = range.get() * range.get(), px = mc.player.getX(), pz = mc.player.getZ();
        if (red()) {
            sheets.dismiss();
            judge();
            List<SusChunks.Mark> all = marks.values().stream().filter(m -> away(m.report(), px, pz) < range.get() && !UnityClient.get().notBases.here(m.report().x * 16 + 8, m.report().z * 16 + 8)).toList();
            places = all.stream().map(SusChunks.Mark::report).filter(r -> !r.spots.isEmpty()).sorted(java.util.Comparator.comparingDouble(r -> away(r, px, pz))).toList();
            squares.want(all, lie.get() == Lie.LEVEL ? flat.get() : Double.NaN, deep.get());
            return;
        }
        squares.dismiss();
        List<ChunkReport> hot = new ArrayList<>();
        for (ChunkReport r : UnityClient.get().world.reports()) {
            double dx = r.x * 16 + 8 - px, dz = r.z * 16 + 8 - pz;
            if (r.score >= threshold.get() && dx * dx + dz * dz < max) hot.add(r);
        }
        places = hot.stream().filter(r -> !r.spots.isEmpty()).sorted(java.util.Comparator.comparingDouble(r -> Math.hypot(r.x * 16 + 8 - px, r.z * 16 + 8 - pz))).toList();
        sheets.want(hot, visited.get() ? seen : Set.of(), look());
    }

    private static double away(ChunkReport r, double px, double pz) {
        return Math.hypot(r.x * 16 + 8 - px, r.z * 16 + 8 - pz);
    }

    private void forget() {
        sheets.clear();
        squares.clear();
        marks = Map.of();
        version = -1;
        seen.clear();
        places = List.of();
    }

    /** A line to each sheet, the nearest strongest. */
    private void tracers(WorldCanvas c) {
        Vec3 eye = c.eye();
        c.throughWalls(true);
        for (SusSheets.Group g : sheets.groups()) {
            float far = (float) Math.sqrt(mc.player.distanceToSqr(g.x(), g.y(), g.z())), light = Math.max(0.25f, 0.85f - far / 400);
            int own = look().of(g.best().score);
            c.tracer(eye, g.x(), g.y(), g.z(), 1.25f, Theme.alpha(own, 30), Theme.alpha(own, Math.round(255 * light)));
        }
    }

    /** What players placed in the chunks that stand out, boxed through walls, and a line from the middle of it up to the sheet. */
    private void bases(WorldCanvas c) {
        LookDown down = UnityClient.get().modules.get(LookDown.class);
        // Those have boxes of their own.
        boolean boxed = UnityClient.get().modules.get(WorldFinds.class).showsBases() || down.isEnabled() && down.amount() > 0.4f;
        SusSheets.Look look = look();
        c.throughWalls(true);
        int left = MOST;
        for (ChunkReport r : places) {
            double top = red() ? squares.level(r.key()) : sheets.level(r.key()), x = 0, y = 0, z = 0;
            int own = red() ? red.argb() | 0xFF000000 : look.of(r.score), n = r.spots.size();
            for (ChunkReport.Spot s : r.spots) {
                x += s.x() + 0.5;
                y += s.y() + 0.5;
                z += s.z() + 0.5;
                if (boxed || --left < 0) continue;
                AABB box = new AABB(s.x(), s.y(), s.z(), s.x() + 1, s.y() + 1, s.z() + 1).inflate(0.02);
                c.fill(box, Theme.alpha(own, 0x38), Theme.alpha(own, 0x38));
                c.edges(box, 1.5f, Theme.alpha(own, 0xE6));
            }
            if (Double.isFinite(top) && Math.abs(top - y / n) > 3) c.line(x / n, y / n, z / n, x / n, top, z / n, 2, Theme.alpha(own, 0xE6), Theme.alpha(own, 0x50));
        }
    }

    /** What to call a chunk, by how much is in it that only players bring. Worded as the guess it is. */
    public static String name(ChunkReport r) {
        if (r.spots.isEmpty()) return "Sus chunk";
        return SiteFinder.base((int) r.spots.stream().map(ChunkReport.Spot::block).distinct().count(), r.spots.size()) ? "Likely base" : "Possible base";
    }

    private void label(WorldLabels to) {
        LookDown down = UnityClient.get().modules.get(LookDown.class);
        if (UnityClient.get().modules.get(WorldFinds.class).namesPlaces() || down.isEnabled() && down.amount() > 0.4f) return;
        if (red()) {
            // Grown chunks are many, and red says it all. A base or a spot where somebody lives has a name.
            // A bunny's face isn't to be covered.
            double over = UnityClient.get().modules.get(BunnyDebug.class).spots().isEmpty() ? 3 : -3;
            for (RedSquares.Group g : squares.groups()) {
                SusChunks.Mark m = g.best();
                if (m.why() == SusChunks.Why.BLOCKS || m.why() == SusChunks.Why.MIDDLE) to.add("sus" + m.report().key(), g.x(), g.top() + over, g.z(), m.why() == SusChunks.Why.BLOCKS ? name(m.report()) : "Somebody's place", m.words(), red.argb() | 0xFF000000, WorldLabels.Mark.DOT, 1);
            }
            return;
        }
        for (SusSheets.Group g : sheets.groups()) {
            String why = g.best().evidence.isEmpty() ? null : g.best().evidence.getFirst().title();
            to.add("sus" + g.best().key(), g.x(), g.y() + 3, g.z(), name(g.best()) + " " + g.best().score + (g.chunks() > 1 ? " \u00b7 " + g.chunks() + " chunks" : ""), why, Theme.alpha(look().of(g.best().score), 255), WorldLabels.Mark.DOT, 1);
        }
    }

    @Override
    protected void onEnable() {
        version = -1;
        if (mc.player != null && scan.get()) sheets.wave(mc.player.position());
    }

    /** The sheets fade away and don't just vanish, so they're drawn a moment longer than the module is on. */
    @Override
    protected void onDisable() {
        sheets.dismiss();
        squares.dismiss();
        if (sheets.idle() && squares.idle() || mc.level == null) return;
        UnityClient.get().events.on(Events.WorldRender.class, new EventManager.Listener<>() {
            @Override
            public void on(Events.WorldRender e) {
                if (!isEnabled()) {
                    sheets.draw(e.canvas(), look(), 1);
                    squares.draw(e.canvas(), red.argb(), seen());
                }
                if (isEnabled() || sheets.idle() && squares.idle()) UnityClient.get().events.off(Events.WorldRender.class, this);
            }
        });
    }

    /** The middle of everything that stands out, for {@link BunnyDebug}. */
    List<BunnyDebug.Spot> bunnies() {
        if (!isEnabled() || !heat.get()) return List.of();
        List<BunnyDebug.Spot> out = new ArrayList<>();
        if (red()) for (RedSquares.Group g : squares.groups()) out.add(new BunnyDebug.Spot(g.x(), g.top(), g.z()));
        else for (SusSheets.Group g : sheets.groups()) out.add(new BunnyDebug.Spot(g.x(), g.y(), g.z()));
        return out;
    }

    /** What's drawn right now, for tests: "sheet x z shown height" for each chunk, "group x z chunks" for each shape, "seen x z". */
    public List<String> shown() {
        return red() ? squares.lines() : sheets.lines();
    }

    /** Why a chunk is red, or null when it isn't. */
    public SusChunks.Mark mark(ChunkReport r) {
        return red() ? marks.get(r.key()) : null;
    }

    /** Whether red chunks say where things grew for long, so nobody else has to. */
    public boolean showsGrowth() {
        return isEnabled() && red() && want().plants().size() > 2;
    }

    /** The chunks whose player-placed blocks are boxed, the nearest first. */
    public List<ChunkReport> places() {
        return marked() && isEnabled() ? places : List.of();
    }

    /** Whether a chunk is pointed out: red, or scoring high enough for a sheet. */
    public boolean standsOut(ChunkReport r) {
        return red() ? marks.containsKey(r.key()) : scores(r);
    }

    /** Whether everything found in a chunk together is worth a look, red or not. */
    public boolean scores(ChunkReport r) {
        return r.score >= threshold.get();
    }

    /** How much a chunk stands out, 0 to 100. */
    public int score(ChunkReport r) {
        SusChunks.Mark m = mark(r);
        return m == null ? r.score : Math.max(r.score, m.sure());
    }

    /** Whether a chunk has its sheet, seen from above when you're at this height. */
    public boolean paints(ChunkReport r, double from) {
        return isEnabled() && heat.get() && (red() ? squares.level(r.key()) : sheets.level(r.key())) < from;
    }

    /** Called once every module exists: the engine asks this module how to run. */
    public void connect(WorldIntel world) {
        world.user(this::isEnabled);
        world.tuning(new WorldIntel.Tuning() {
            @Override
            public int chunksPerTick() {
                return rate.i();
            }

            @Override
            public int rescanSeconds() {
                return rescan.i();
            }

            @Override
            public int storedChunks() {
                return stored.i();
            }

            @Override
            public double growthSpeed() {
                return growth.get();
            }
        });
        world.onFinished(reports -> {
            if (isEnabled() && glows() && scan.get() && mc.player != null) sheets.wave(mc.player.position());
            if (!isEnabled() || !done.get()) return;
            long out = reports.stream().filter(this::standsOut).count();
            UnityClient.get().notifications.post(NotificationManager.Type.SUCCESS, "Chunk analysis completed", reports.size() + " chunks, " + (out == 0 ? "nothing stands out" : out == 1 ? "one stands out" : out + " stand out"));
        });
        world.onReport(r -> {
            if (isEnabled() && glows()) sheets.scanned(r, scan.get());
            if (isEnabled() && notify.get() && r.score >= 70) UnityClient.get().notifications.post(NotificationManager.Type.INFO, r.classification.label + ", score " + r.score, "Chunk " + r.x + ", " + r.z, r.classification.color, 0);
        });
    }

    private static void evidence(WorldCanvas c, ChunkReport r) {
        c.throughWalls(false);
        for (Evidence e : r.evidence) {
            int[] b = e.box();
            if (b != null && e.weight() > 0) c.edges(new AABB(b[0], b[1], b[2], b[3] + 1, b[4] + 1, b[5] + 1), 1.5f, r.classification.color);
        }
    }

    @Override
    public String status() {
        int waiting = UnityClient.get().world.waiting();
        return waiting > 4 ? waiting + " waiting" : null;
    }
}
