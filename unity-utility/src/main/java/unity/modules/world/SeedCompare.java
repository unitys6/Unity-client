package unity.modules.world;

import java.util.*;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.core.CommandManager;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.*;
import unity.modules.Module;
import unity.modules.exploration.SeedFinder;
import unity.rendering.WorldCanvas;
import unity.rendering.WorldLabels;
import unity.setting.*;
import unity.world.WorldIntel;
import unity.world.chunks.BlockVolume;
import unity.world.chunks.ChunkCapture;
import unity.world.seed.Lands;
import unity.world.seed.OreLayer;
import unity.world.seed.SeedDiff;
import unity.world.seed.Shell;

/**
 * Makes every chunk that arrives a second time, from the world's seed, and lays the two side by side: what the seed
 * doesn't have was dug or built, however long ago. The other modules go by it as well, so what came with the land is
 * no longer mistaken for somebody's work.
 */
@ModuleInfo(id = "seed-compare", name = "Seed Compare", category = Category.WORLD, icon = "git-compare", since = "1.8", enabled = true, description = "Makes every chunk again from the world's seed and shows what's different: everything that was ever dug or built, however old. Needs the seed, from Seed Finder or typed there. For worlds with the normal settings of this version.")
public final class SeedCompare extends Module {
    private static final String DUG = "Dug", BUILT = "Built";
    /** So many chunks in a row say whether it's the right seed, and how many of them may be other land before it isn't. */
    private static final int SAMPLE = 24, WRONG = 18, SURE = 6;
    private static final int PLACES = 80, FACES = 2500, LATER = 60, KNOWN = 6000;

    private final ModeSetting<Lands.OreProfile> generation = add(new ModeSetting<>("World Generation Version",
        "Current uses 1.21.11. Legacy estimates 1.20.1 ore placement on current terrain.", Lands.OreProfile.CURRENT));
    private Lands.OreProfile profile = Lands.OreProfile.CURRENT;
    private final MultiSetting show = add(new MultiSetting("Show", "Dug: ground that's gone. Built: blocks the seed doesn't have.", List.of(DUG, BUILT), Set.of(DUG, BUILT)));
    private final BoolSetting under = add(new BoolSetting("Only underground", "On the surface explosions, animals and trees change things too.", true));
    private final NumberSetting least = add(new NumberSetting("Least blocks", "Smaller changes are left out. A single block says little: monsters and lava make those.", 6, 1, 100, 1, ""));
    private final NumberSetting distance = add(new NumberSetting("Distance", "How far away they're shown.", 160, 16, 512, 16, " m"));
    private final BoolSetting axes = add(new BoolSetting("Turned rock", "Mark nearby sideways deepslate that the seed puts upright. Needs matching terrain.", false));
    private final Map<Long, List<BlockPos>> sideways = new HashMap<>();
    private final NumberSetting work = add(new NumberSetting("Work", "How much of one processor core it may take while there are chunks left. It never holds up the game itself.", 70, 10, 100, 10, "%"));
    private final BoolSetting notify = add(new BoolSetting("Notify", "A message when something large comes up.", true));
    private final NumberSetting large = add(new NumberSetting("Worth a message", "Blocks that are different in one place. The Base Book and Discord alerts go by it too.", 40, 5, 500, 5, ""));
    private final ColorSetting dug = add(new ColorSetting("Dug colour", "Of ground that's gone.", 0xFF35D0FF));
    private final ColorSetting built = add(new ColorSetting("Built colour", "Of what was put there.", 0xFFFF9F43));
    private final NumberSetting fill = add(new NumberSetting("Fill", "How solid they look. 0 leaves only their edges.", 25, 0, 80, 5, "%"));
    private final BoolSetting names = add(new BoolSetting("Names", "What's different, for the nearest ones.", false));

    /** Changes that touch each other, also across chunks. The box has both ends in it. */
    public record Place(int x, int y, int z, int[] box, int gone, int built, Map<String, Integer> made, List<Long> chunks) {
        public int size() {
            return gone + built;
        }

        public String words() {
            return new SeedDiff.Spot(0, 0, 0, 0, 0, 0, gone, built, true, made, new int[0]).words();
        }
    }

    /** One spot, ready to draw. {@code x, y, z} is the corner of its chunk, at the bottom of the world. */
    private record Shape(SeedDiff.Spot spot, int x, int y, int z, List<Shell.Face> dug, List<Shell.Face> built) {}

    private final Map<Long, List<Shape>> shapes = new HashMap<>();
    /** Where the seed puts ancient debris, by chunk. */
    private final Map<Long, List<BlockPos>> debris = new HashMap<>();
    /** Chunks to compare, and the tick from which on. */
    private final Map<Long, Integer> due = new HashMap<>();
    private final ArrayDeque<Boolean> foreign = new ArrayDeque<>();
    private final List<int[]> told = new ArrayList<>();
    private List<Place> places = List.of();
    private List<Shape> near = List.of();
    private final Map<Long, OreLayer> predictions = new LinkedHashMap<>();

    boolean oreReady() {
        return isEnabled() && whole && seed != null && !wrong && foreign.size() >= SURE
            && foreign.stream().filter(f -> f).count() * 3 <= foreign.size();
    }

    OreLayer predictions(int x, int z) {
        return predictions.get(ChunkPos.asLong(x, z));
    }

    private Long seed;
    private String dimension = "", state = "";
    private boolean whole, busy, wrong, changed;
    private int clock, next, round, done;
    private long spent;

    public SeedCompare() {
        add(new ActionSetting("List", "Writes the largest changes nearby in your own chat.", "Write", this::list));
        on(Events.WorldChange.class, e -> forget());
        on(Events.ChunkLoad.class, e -> due.put(e.chunk().getPos().toLong(), clock));
        on(Events.ChunkUnload.class, e -> {
            long key = e.chunk().getPos().toLong();
            due.remove(key);
            predictions.remove(key);
            sideways.remove(key);
        });
        on(Events.BlockChange.class, e -> {
            // What the server held back at first and shows now hasn't been compared yet.
            if (UnityClient.get().world.reveals(e)) due.merge(ChunkPos.asLong(e.pos()), clock + LATER, Math::max);
        });
        on(Events.Tick.class, e -> tick());
        on(Events.WorldRender.class, e -> draw(e.canvas()));
        on(Events.HudRender.class, e -> {
            if (names.get()) for (Place p : places.subList(0, Math.min(5, places.size()))) {
                e.labels().add("seed/" + p.x + "/" + p.y + "/" + p.z, p.x + 0.5, p.box[4] + 1.6, p.z + 0.5, p.words(), "not from the seed", p.gone >= p.built ? dug.argb() : built.argb(), WorldLabels.Mark.DOT, 1);
            }
        });
    }

    /** Called once every module exists: what the server hides or makes up is worked out for all of them together. */
    public void connect(WorldIntel world) {
        world.user(() -> isEnabled() && seed != null);
    }

    private static SeedFinder finder() {
        return UnityClient.get().modules.get(SeedFinder.class);
    }

    // ------------------------------------------------------------ comparing

    private void tick() {
        clock++;
        if (clock % 20 == 1) settle();
        if (changed && clock % 10 == 0) gather();
        if (seed == null || busy || clock < next || wrong && clock % 200 != 0) return;
        Long at = pick();
        if (at == null) return;
        LevelChunk chunk = mc.level.getChunkSource().getChunk(ChunkPos.getX(at), ChunkPos.getZ(at), ChunkStatus.FULL, false);
        due.remove(at);
        if (chunk == null) return;
        compare(ChunkCapture.take(chunk), round);
    }

    /** Whether there's a seed to go by, and whether it's still the same one. */
    private void settle() {
        if (mc.level == null) return;
        SeedFinder finder = finder();
        String id = UnityClient.get().session.dimension(), in = id.substring(id.indexOf(':') + 1);
        Long now = finder.isEnabled() ? finder.seed() : null;
        boolean all = finder.whole();
        if (!Set.of("overworld", "the_nether", "the_end").contains(in) || !id.startsWith("minecraft:")) {
            now = null;
            state = "not here";
        } else if (now == null) state = finder.isEnabled() ? "no seed yet" : "Seed Finder is off";
        else if (!all && in.equals("overworld")) {
            // The hash the server sends isn't that of its seed, so the first digits can't be known, and the land hangs on them.
            now = null;
            state = "seed not complete";
        } else if (in.equals("overworld") && mc.level.getMinY() != -64) {
            now = null;
            state = "other heights";
        }
        if (profile == generation.get() && Objects.equals(now, seed) && all == whole && in.equals(dimension)) return;
        boolean other = seed != null;
        seed = now;
        whole = all;
        profile = generation.get();
        dimension = in;
        round++;
        wrong = false;
        done = 0;
        foreign.clear();
        shapes.clear();
        debris.clear();
        predictions.clear();
        sideways.clear();
        changed = true;
        if (other) UnityClient.get().world.unsettle();
        if (seed == null) return;
        int reach = mc.options.getEffectiveRenderDistance() + 2, cx = mc.player.chunkPosition().x, cz = mc.player.chunkPosition().z;
        for (int x = cx - reach; x <= cx + reach; x++) for (int z = cz - reach; z <= cz + reach; z++) if (mc.level.getChunkSource().hasChunk(x, z)) due.putIfAbsent(ChunkPos.asLong(x, z), clock);
    }

    /** The nearest that's waiting, once the others have shown what this server hides. */
    private Long pick() {
        int cx = mc.player.chunkPosition().x, cz = mc.player.chunkPosition().z, least = Integer.MAX_VALUE;
        Long best = null;
        for (Map.Entry<Long, Integer> e : due.entrySet()) {
            int x = ChunkPos.getX(e.getKey()), z = ChunkPos.getZ(e.getKey()), far = (x - cx) * (x - cx) + (z - cz) * (z - cz);
            if (e.getValue() > clock || far >= least || UnityClient.get().world.report(x, z) == null) continue;
            least = far;
            best = e.getKey();
        }
        return best;
    }

    private void compare(ChunkCapture sent, int mine) {
        busy = true;
        long own = seed;
        String in = dimension;
        boolean all = whole;
        var selected = profile;
        WorldIntel world = UnityClient.get().world;
        UnityClient.get().workers.land(() -> {
            long began = System.nanoTime();
            SeedDiff.Result r = null;
            List<Shape> made = List.of();
            List<BlockPos> ores = List.of();
            OreLayer layer = null;
            List<BlockPos> turns = new ArrayList<>();
            try {
                BlockVolume land = Lands.chunk(own, in, all, sent.x, sent.z, selected), now = sent.unpack();
                var mask = world.masking(now);
                r = SeedDiff.compare(sent.x, sent.z, land, now, mask);
                if (!r.foreign() && in.equals("overworld")) {
                    for (int cell : unity.world.seed.AxisDiff.changed(land, now, mask))
                        turns.add(new BlockPos(sent.x * 16 + (cell & 15), now.minY + (cell >> 8), sent.z * 16 + (cell >> 4 & 15)));
                }
                made = shapes(sent.x, sent.z, now, r);
                if (all && !r.foreign() && !in.equals("the_end")) layer = OreLayer.extract(land);
                if (all && in.equals("the_nether")) ores = debris(sent.x, sent.z, land);
            } catch (RuntimeException error) {
                UnityClient.LOG.warn("Couldn't make chunk {} {} from the seed", sent.x, sent.z, error);
            }
            long took = System.nanoTime() - began;
            SeedDiff.Result result = r;
            List<Shape> out = made;
            List<BlockPos> pieces = ores;
            OreLayer predicted = layer;
            mc.execute(() -> done(mine, sent.x, sent.z, result, out, pieces, predicted, turns, took));
        });
    }

    private static List<Shape> shapes(int cx, int cz, BlockVolume now, SeedDiff.Result r) {
        List<Shape> out = new ArrayList<>();
        for (SeedDiff.Spot s : r.spots()) {
            // Air is what was dug; the rest was put there.
            int[] gone = Arrays.stream(s.cells()).filter(c -> now.palette()[now.cells()[c]].endsWith("air")).toArray(), made = Arrays.stream(s.cells()).filter(c -> !now.palette()[now.cells()[c]].endsWith("air")).toArray();
            out.add(new Shape(s, cx * 16, now.minY, cz * 16, Shell.of(gone, 600), Shell.of(made, 600)));
        }
        return out;
    }

    private static List<BlockPos> debris(int cx, int cz, BlockVolume land) {
        int id = Arrays.asList(land.palette()).indexOf("minecraft:ancient_debris");
        if (id < 0) return List.of();
        List<BlockPos> out = new ArrayList<>();
        short[] cells = land.cells();
        for (int i = 0; i < cells.length; i++) if (cells[i] == id) out.add(new BlockPos(cx * 16 + (i & 15), land.minY + (i >> 8), cz * 16 + (i >> 4 & 15)));
        return out;
    }

    /** Where the seed puts ancient debris in the chunks that were compared. Empty until it's plain that it's this world's seed. */
    public List<BlockPos> debris() {
        if (!isEnabled() || seed == null || wrong || foreign.size() < SURE || foreign.stream().filter(f -> f).count() * 3 > foreign.size()) return List.of();
        List<BlockPos> out = new ArrayList<>();
        debris.values().forEach(out::addAll);
        return out;
    }

    private void done(int mine, int x, int z, SeedDiff.Result r, List<Shape> made, List<BlockPos> pieces, OreLayer predicted, List<BlockPos> turns, long took) {
        busy = false;
        spent += took;
        // Pauses that leave the share of a core it was given.
        next = clock + (int) Math.min(20, took / 50e6 * (100 / work.get() - 1));
        if (mine != round || r == null || mc.level == null) return;
        done++;
        foreign.addLast(r.foreign());
        if (foreign.size() > SAMPLE) foreign.removeFirst();
        boolean was = wrong;
        wrong = foreign.size() >= SAMPLE && foreign.stream().filter(f -> f).count() >= WRONG;
        if (wrong && !was) UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "Seed Compare", "The land here isn't what the seed makes: an older version's, or other settings");
        UnityClient.get().world.settle(x, z, r);
        long key = ChunkPos.asLong(x, z);
        if (predicted == null || !mc.level.hasChunk(x, z)) predictions.remove(key);
        else {
            predictions.put(key, predicted);
            if (predictions.size() > 1024) predictions.remove(predictions.keySet().iterator().next());
        }
        if (turns.isEmpty() || !mc.level.hasChunk(x, z)) sideways.remove(key);
        else sideways.put(key, turns);
        if (made.isEmpty()) shapes.remove(key);
        else shapes.put(key, made);
        if (pieces.isEmpty()) debris.remove(key);
        else debris.put(key, pieces);
        if (debris.size() > KNOWN) debris.keySet().removeIf(k -> Math.abs(ChunkPos.getX(k) - x) > 64 || Math.abs(ChunkPos.getZ(k) - z) > 64);
        if (shapes.size() > KNOWN) shapes.keySet().removeIf(k -> Math.abs(ChunkPos.getX(k) - x) > 64 || Math.abs(ChunkPos.getZ(k) - z) > 64);
        changed = true;
    }

    // ------------------------------------------------------------ what came of it

    private boolean wanted(SeedDiff.Spot s) {
        return s.deep() || !under.get();
    }

    private void gather() {
        changed = false;
        if (mc.player == null) return;
        List<Shape> all = new ArrayList<>();
        for (List<Shape> l : shapes.values()) for (Shape s : l) if (wanted(s.spot)) all.add(s);
        // One piece at a time takes in those that touch it.
        List<Place> out = new ArrayList<>();
        Map<Long, List<Shape>> left = new HashMap<>();
        for (Shape s : all) left.computeIfAbsent(ChunkPos.asLong(s.x >> 4, s.z >> 4), k -> new ArrayList<>()).add(s);
        Set<Shape> taken = Collections.newSetFromMap(new IdentityHashMap<>()), kept = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Shape s : all) {
            if (!taken.add(s)) continue;
            List<Shape> group = new ArrayList<>(List.of(s));
            for (int i = 0; i < group.size(); i++) {
                Shape at = group.get(i);
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    for (Shape o : left.getOrDefault(ChunkPos.asLong((at.x >> 4) + dx, (at.z >> 4) + dz), List.of())) if (touch(at.spot, o.spot) && taken.add(o)) group.add(o);
                }
            }
            Place p = place(group);
            if (p.size() < least.i()) continue;
            out.add(p);
            kept.addAll(group);
        }
        Vec3 me = mc.player.position();
        out.sort(Comparator.comparingDouble(p -> Math.hypot(p.x - me.x, p.z - me.z)));
        places = out;
        near = all.stream().filter(kept::contains).toList();
        tell();
    }

    private static boolean touch(SeedDiff.Spot a, SeedDiff.Spot b) {
        return a.x0() <= b.x1() + 1 && b.x0() <= a.x1() + 1 && a.y0() <= b.y1() + 1 && b.y0() <= a.y1() + 1 && a.z0() <= b.z1() + 1 && b.z0() <= a.z1() + 1;
    }

    private static Place place(List<Shape> group) {
        int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        int gone = 0, more = 0;
        Map<String, Integer> made = new HashMap<>();
        Set<Long> chunks = new LinkedHashSet<>();
        Shape best = group.getFirst();
        for (Shape g : group) {
            SeedDiff.Spot s = g.spot;
            int[] own = {s.x0(), s.y0(), s.z0(), s.x1(), s.y1(), s.z1()};
            for (int i = 0; i < 6; i++) box[i] = i < 3 ? Math.min(box[i], own[i]) : Math.max(box[i], own[i]);
            gone += s.gone();
            more += s.built();
            s.made().forEach((n, k) -> made.merge(n, k, Integer::sum));
            chunks.add(ChunkPos.asLong(g.x >> 4, g.z >> 4));
            if (s.built() > best.spot.built() || s.built() == best.spot.built() && s.size() > best.spot.size()) best = g;
        }
        Map<String, Integer> sorted = made.entrySet().stream().sorted(Comparator.comparingInt((Map.Entry<String, Integer> e) -> -e.getValue()).thenComparing(Map.Entry::getKey)).collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a, LinkedHashMap::new));
        // One of its blocks and not its middle, which may be rock.
        int cell = best.spot.cells()[best.spot.cells().length / 2];
        return new Place(best.x + (cell & 15), best.y + (cell >> 8), best.z + (cell >> 4 & 15), box, gone, more, sorted, List.copyOf(chunks));
    }

    private void tell() {
        for (Place p : places) {
            if (p.size() < large.get() || told.stream().anyMatch(t -> Math.abs(t[0] - p.x) < 64 && Math.abs(t[1] - p.z) < 64)) continue;
            told.add(new int[] {p.x, p.z});
            UnityClient.get().events.post(new Events.Found(Events.Found.Kind.CHANGED, "Not from the seed", p.words() + (p.made.isEmpty() ? "" : " (" + kinds(p.made) + ")"), p.x, p.y, p.z));
            if (!notify.get()) continue;
            String at = p.x + " " + p.y + " " + p.z;
            UnityClient.get().notifications.post(NotificationManager.Type.SUCCESS, "Not from the seed", p.words() + " at " + at, p.gone >= p.built ? dug.argb() : built.argb(), 0);
            CommandManager.say("Not from the seed: " + p.words() + " at ", at, p.made.isEmpty() ? "." : " (" + kinds(p.made) + ").");
        }
    }

    private static String kinds(Map<String, Integer> made) {
        return new SeedDiff.Spot(0, 0, 0, 0, 0, 0, 0, 1, true, made, new int[0]).what(4);
    }

    private void list() {
        if (seed == null) {
            CommandManager.say("Seed Compare: " + state + ".");
            return;
        }
        CommandManager.say(done + " chunks compared, " + places.size() + (places.size() == 1 ? " place" : " places") + " that the seed makes another way.");
        places.stream().sorted(Comparator.comparingInt(p -> -p.size())).limit(8).forEach(p -> CommandManager.say(p.words() + " at ", p.x + " " + p.y + " " + p.z, p.made.isEmpty() ? "." : " (" + kinds(p.made) + ")."));
    }

    // ------------------------------------------------------------ drawing

    private void draw(WorldCanvas c) {
        if (axes.get() && !wrong && mc.player != null && mc.level != null) {
            c.throughWalls(true);
            var center = mc.player.chunkPosition();
            for (int x = center.x - 1; x <= center.x + 1; x++) for (int z = center.z - 1; z <= center.z + 1; z++) {
                for (BlockPos pos : sideways.getOrDefault(ChunkPos.asLong(x, z), List.of())) {
                    if (pos.distToCenterSqr(c.eye()) > 256 || !mc.level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) continue;
                    var rock = mc.level.getBlockState(pos);
                    if (rock.is(net.minecraft.world.level.block.Blocks.DEEPSLATE)
                        && rock.getValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS) != net.minecraft.core.Direction.Axis.Y)
                        c.corners(new net.minecraft.world.phys.AABB(pos), 0.26f, 1.6f, 0xff68deeb);
                }
            }
        }
        if (near.isEmpty()) return;
        Vec3 eye = c.eye();
        double reach = distance.get();
        c.throughWalls(true);
        int left = FACES, shown = 0;
        for (Shape s : near) {
            SeedDiff.Spot b = s.spot;
            double dx = Math.max(0, Math.max(b.x0() - eye.x, eye.x - b.x1() - 1)), dy = Math.max(0, Math.max(b.y0() - eye.y, eye.y - b.y1() - 1)), dz = Math.max(0, Math.max(b.z0() - eye.z, eye.z - b.z1() - 1));
            if (dx * dx + dy * dy + dz * dz > reach * reach) continue;
            if (show.has(DUG)) left -= faces(c, s, s.dug, dug.argb());
            if (show.has(BUILT)) left -= faces(c, s, s.built, built.argb());
            if (left <= 0 || ++shown >= PLACES) return;
        }
    }

    private int faces(WorldCanvas c, Shape s, List<Shell.Face> faces, int color) {
        int inside = Theme.fade(color, fill.f() / 100), line = Theme.fade(color, 0.75f);
        for (Shell.Face f : faces) {
            double x0 = s.x + f.x0(), y0 = s.y + f.y0(), z0 = s.z + f.z0(), x1 = s.x + f.x1(), y1 = s.y + f.y1(), z1 = s.z + f.z1();
            // Its corners in order around it, whichever way it lies.
            double bx = x0 == x1 ? x0 : x1, by = y0, bz = x0 == x1 ? z1 : z0, ex = x0, ey = y0 == y1 ? y0 : y1, ez = y0 == y1 ? z1 : z0;
            if (inside >>> 24 != 0) c.quad(x0, y0, z0, inside, bx, by, bz, inside, x1, y1, z1, inside, ex, ey, ez, inside);
            c.line(x0, y0, z0, bx, by, bz, 1.25f, line);
            c.line(bx, by, bz, x1, y1, z1, 1.25f, line);
            c.line(x1, y1, z1, ex, ey, ez, 1.25f, line);
            c.line(ex, ey, ez, x0, y0, z0, 1.25f, line);
        }
        return faces.size();
    }

    // ------------------------------------------------------------ for others

    /** Everything that's different, the nearest first. */
    public List<Place> places() {
        return isEnabled() ? places : List.of();
    }

    /** How many chunks were compared, how many wait, and how long one took on average in milliseconds. */
    public double[] progress() {
        return new double[] {done, due.size(), done == 0 ? 0 : spent / 1e6 / done};
    }

    /** Whether most of the land here isn't what the seed makes. */
    public boolean wrong() {
        return wrong;
    }

    private void forget() {
        round++;
        seed = null;
        dimension = state = "";
        due.clear();
        shapes.clear();
        debris.clear();
        predictions.clear();
        sideways.clear();
        foreign.clear();
        told.clear();
        places = List.of();
        near = List.of();
        wrong = false;
        done = 0;
        spent = 0;
    }

    @Override
    protected void onEnable() {
        forget();
        busy = false;
        if (mc.level != null && !finder().isEnabled()) {
            finder().setEnabled(true);
            UnityClient.get().notifications.post(NotificationManager.Type.INFO, "Seed Finder is on now", "Type the world's seed there, or let it work it out");
        }
    }

    @Override
    protected void onDisable() {
        forget();
        UnityClient.get().workers.land(Lands::rest);
    }

    @Override
    public String status() {
        if (seed == null) return state.isEmpty() ? null : state;
        if (wrong) return "other land";
        return places.size() + (due.size() > 4 ? ", " + due.size() + " left" : "");
    }
}
