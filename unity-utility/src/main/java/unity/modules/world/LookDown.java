package unity.modules.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.events.Events;
import unity.gui.clickgui.UnityScreen;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.modules.exploration.DeepScan;
import unity.rendering.Canvas;
import unity.rendering.WorldCanvas;
import unity.rendering.WorldLabels;
import unity.rendering.fonts.Face;
import unity.setting.ActionSetting;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.ModeSetting;
import unity.setting.MultiSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;
import unity.utils.Format;
import unity.world.WorldIntel;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Dig;
import unity.world.analysis.Evidence;
import unity.world.analysis.Structures;
import unity.world.growth.Exposure;
import unity.world.underground.Availability;
import unity.world.underground.Clue;
import unity.world.underground.UndergroundAnalyzer;
import unity.world.underground.Section;
import unity.world.underground.UndergroundIntel;
import unity.world.underground.UndergroundReport;

/**
 * What the World Intel and Underground pages know, shown in the ground itself while you look down. Works
 * from wherever the camera is, so it goes well with Freecam. It only shows what the server has sent.
 */
@ModuleInfo(id = "look-down", name = "Look Down", category = Category.WORLD, icon = "layers", shelved = true, description = "Look at the ground and see what's under it: caves, sus chunks, lights, tunnels and base blocks, with a card about the chunk you look at.", since = "1.3")
public final class LookDown extends HudModule {
    public enum When { LOOKING_DOWN, ALWAYS }

    private static final String CAVES = "Caves", SUS = "Sus chunks", LIGHTS = "Lights", DUG = "Dug tunnels", BASE = "Base blocks";
    private static final List<String> ALL = List.of(CAVES, SUS, LIGHTS, DUG, BASE);
    private static final int LAMP = 0xFFFFB454, HIDDEN = Clue.Kind.LIGHT.color, DIG = 0xFF55DCF5, CARD = 148;
    /** A light without a block is only named when it's at least this telling: most weak ones are lava or berries. */
    private static final float TELLING = 0.5f;
    private static final int MOST = 60, MOST_CHUNKS = 40;

    /** @param name what it is, or null when the server sent the light but not the block */
    private record Light(int x, int y, int z, String name, float sure, int count, boolean named) {
        boolean near(Light o) {
            return Math.abs(x - o.x) <= 8 && Math.abs(y - o.y) <= 8 && Math.abs(z - o.z) <= 8;
        }
    }

    private record Line(int color, String text, String side) {}

    private static final List<Line> EXAMPLE = List.of(new Line(0xFFF5B83D, "Possibly modified", ""), new Line(DIG, "Staircase", "y 12"), new Line(HIDDEN, "Light without a block", "y 5"), new Line(0xFF9FD8FF, "Caves", "6%"));

    private final MultiSetting show = add(new MultiSetting("Show", "What you see through the ground.", ALL, Set.copyOf(ALL)));
    private final ModeSetting<When> when = add(new ModeSetting<>("When", "Only while you look down, or all the time.", When.LOOKING_DOWN));
    private final NumberSetting angle = add(Setting.when(() -> when.get() == When.LOOKING_DOWN, new NumberSetting("Angle", "How far down you have to look. 90 is straight down.", 30, 5, 80, 5, "\u00b0")));
    private final NumberSetting range = add(new NumberSetting("Range", "How far around you.", 96, 32, 192, 16, " m"));
    private final NumberSetting depth = add(Setting.when(() -> show.has(CAVES), new NumberSetting("Cave depth", "How far below you caves are drawn.", 96, 16, 384, 16, " m")));
    private final ColorSetting caveColor = add(Setting.when(() -> show.has(CAVES), new ColorSetting("Cave colour", "Of caves close below you. They get darker with the depth.", 0xFF6CC4FF)));
    private final NumberSetting caveStrength = add(Setting.when(() -> show.has(CAVES), new NumberSetting("Cave strength", "How clearly caves show through the ground.", 90, 10, 100, 5, "%")));
    private final NumberSetting dim = add(Setting.when(() -> show.has(CAVES), new NumberSetting("Dim the ground", "Darkens the view a little, so caves stand out on snow and sand too.", 45, 0, 85, 5, "%")));
    private final NumberSetting score = add(Setting.when(() -> show.has(SUS), new NumberSetting("Sus from", "Chunks that score at least this much are marked.", 35, 5, 95, 5, "")));
    private final BoolSetting names = add(new BoolSetting("Names", "Says what the marks are.", true));
    private final BoolSetting card = add(new BoolSetting("Chunk card", "What's known about the chunk you look at. Move it in the HUD Editor.", true));

    private final CaveLayer caves = new CaveLayer();
    private List<ChunkReport> sus = List.of();
    /** Why each of them stands out, strongest first. */
    private List<List<Evidence>> whys = List.of();
    /** One per cluster comes first and has a name; the others only get a box. */
    private List<Light> lights = List.of();
    /** Chunks that only stand out by a light. */
    private Set<Long> litChunks = Set.of();
    private List<Dig> digs = List.of();
    private List<ChunkReport.Spot> bases = List.of();
    /** The chunk the crosshair is on: {x, z}, or null. */
    private int[] aimed;
    private String title = "Chunk 12, -4", side = "52";
    private List<Line> lines = EXAMPLE;
    private int clock;

    public LookDown() {
        super(0.6405f, 0.2857f);
        add(new ActionSetting("World Intel", "The map, every score and all the reasons.", "Open", () -> UnityScreen.open("sleuth")));
        add(new ActionSetting("Underground", "Every light and clue, chunk by chunk.", "Open", () -> UnityScreen.open("underground")));
        on(Events.WorldChange.class, e -> clear());
        on(Events.Tick.class, e -> tick());
        on(Events.WorldRender.class, e -> draw(e.canvas()));
        on(Events.HudRender.class, e -> {
            if (names.get() && amount() > 0.4f) label(e.labels());
        });
    }

    /** Called once every module exists: the analysis runs while this is on, whatever else is. */
    public void connect(WorldIntel world, UndergroundIntel underground) {
        world.user(this::isEnabled);
        underground.user(this::isEnabled);
    }

    /** How much of it shows, 0 to 1: it fades in as the view goes down. */
    public float amount() {
        if (when.get() == When.ALWAYS) return 1;
        float t = Math.max(0, Math.min(1, (mc.gameRenderer.getMainCamera().xRot() - angle.f()) / 10 + 1));
        return t * t * (3 - 2 * t);
    }

    // ------------------------------------------------------------ gathering

    private void tick() {
        clock++;
        if (amount() <= 0) {
            aimed = null;
            return;
        }
        Vec3 at = mc.gameRenderer.getMainCamera().position();
        if (clock % 2 == 0) aim(at);
        if (clock % 5 == 0) {
            if (show.has(CAVES)) caves.update(at, range.i(), depth.i(), caveColor.argb());
            else caves.clear();
        }
        if (clock % 10 == 0 || sus.isEmpty() && lights.isEmpty() && clock % 5 == 0) gather(at);
    }

    private void aim(Vec3 from) {
        var forward = mc.gameRenderer.getMainCamera().forwardVector();
        Vec3 to = from.add(new Vec3(forward.x(), forward.y(), forward.z()).scale(range.get() + 64));
        var hit = mc.level.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, mc.player));
        if (hit.getType() == HitResult.Type.MISS) {
            aimed = null;
            return;
        }
        BlockPos pos = hit.getBlockPos();
        aimed = new int[] {pos.getX() >> 4, pos.getZ() >> 4};
        if (card.get()) describe(aimed[0], aimed[1]);
    }

    private void gather(Vec3 at) {
        var client = UnityClient.get();
        List<ChunkReport> hot = new ArrayList<>();
        List<Light> lit = new ArrayList<>();
        List<ChunkReport.Spot> blocks = new ArrayList<>();
        int reach = range.i() / 16 + 1, cx = (int) Math.floor(at.x) >> 4, cz = (int) Math.floor(at.z) >> 4;
        double max = range.get() * range.get();
        boolean base = show.has(BASE) && !client.modules.get(WorldFinds.class).showsBases();
        for (int x = cx - reach; x <= cx + reach; x++) {
            for (int z = cz - reach; z <= cz + reach; z++) {
                double dx = x * 16 + 8 - at.x, dz = z * 16 + 8 - at.z;
                ChunkReport r = dx * dx + dz * dz > max || !client.underground.loaded(x, z) ? null : client.world.report(x, z);
                if (r == null) continue;
                if (show.has(SUS) && r.score >= score.get()) hot.add(r);
                if (base) blocks.addAll(r.spots);
                if (!show.has(LIGHTS)) continue;
                for (ChunkReport.Spot s : r.lights) if (!generated(r, s.block())) lit.add(new Light(s.x(), s.y(), s.z(), lamp(s.block()), 1, 1, false));
                for (Clue c : hidden(x, z)) lit.add(new Light(c.x(), c.y(), c.z(), null, c.confidence(), 1, false));
            }
        }
        hot.sort(Comparator.comparingDouble(r -> flat(r.x * 16 + 8 - at.x, r.z * 16 + 8 - at.z)));
        sus = hot.size() > MOST_CHUNKS ? List.copyOf(hot.subList(0, MOST_CHUNKS)) : hot;
        whys = sus.stream().map(LookDown::strongest).toList();
        lights = clusters(lit, at);
        Set<Long> only = new java.util.HashSet<>();
        for (Light l : lights) if (l.named) only.add(ChunkReport.key(l.x >> 4, l.z >> 4));
        for (ChunkReport r : hot) only.remove(r.key());
        litChunks = only;
        blocks.sort(Comparator.comparingDouble(s -> flat(s.x() - at.x, s.z() - at.z)));
        bases = blocks.size() > MOST ? List.copyOf(blocks.subList(0, MOST)) : blocks;
        digs = !show.has(DUG) || client.modules.get(WorldFinds.class).showsDigs() ? List.of() : client.world.region().digs().stream()
            .filter(d -> flat((d.box()[0] + d.box()[3]) / 2.0 - at.x, (d.box()[2] + d.box()[5]) / 2.0 - at.z) < max)
            .sorted(Comparator.comparingDouble(d -> flat((d.box()[0] + d.box()[3]) / 2.0 - at.x, (d.box()[2] + d.box()[5]) / 2.0 - at.z))).limit(MOST).toList();
    }

    private static double flat(double x, double z) {
        return x * x + z * z;
    }

    /** Lights that arrived without their block, in a chunk that's loaded, and don't belong to a structure. */
    private static List<Clue> hidden(int x, int z) {
        UndergroundReport u = UnityClient.get().underground.report(x, z);
        return u == null ? List.of() : u.clues().stream().filter(c -> c.kind() == Clue.Kind.LIGHT && c.confidence() > UndergroundAnalyzer.NATURAL).toList();
    }

    /** Whether a structure close by brings such lights: the torches of a mineshaft reach into chunks without its cobwebs. */
    private static boolean generated(ChunkReport r, String block) {
        for (int x = r.x - 2; x <= r.x + 2; x++) {
            for (int z = r.z - 2; z <= r.z + 2; z++) {
                ChunkReport near = UnityClient.get().world.report(x, z);
                if (near != null) for (Structures s : near.structures) if (s.explains(block)) return true;
            }
        }
        return false;
    }

    /** "wall_torch" is a torch to anybody. */
    private static String lamp(String block) {
        return Format.block(block.replace("wall_", ""));
    }

    /** Nearest first. One light of each group of the same kind speaks for all of them. */
    private static List<Light> clusters(List<Light> all, Vec3 at) {
        all.sort(Comparator.comparingDouble(l -> flat(l.x - at.x, l.z - at.z)));
        List<Light> heads = new ArrayList<>(), rest = new ArrayList<>();
        for (Light l : all) {
            int i = 0;
            while (i < heads.size() && !(java.util.Objects.equals(heads.get(i).name, l.name) && heads.get(i).near(l))) i++;
            if (i == heads.size()) heads.add(new Light(l.x, l.y, l.z, l.name, l.sure, 1, l.sure >= TELLING));
            else {
                Light h = heads.get(i);
                heads.set(i, new Light(h.x, h.y, h.z, h.name, Math.max(h.sure, l.sure), h.count + 1, h.named || l.sure >= TELLING));
                rest.add(l);
            }
        }
        heads.addAll(rest);
        return heads.size() > MOST ? List.copyOf(heads.subList(0, MOST)) : heads;
    }

    // ------------------------------------------------------------ in the world

    private void draw(WorldCanvas c) {
        float amount = amount();
        if (amount <= 0) return;
        Vec3 at = c.camera();
        if (show.has(CAVES)) {
            c.veil(Theme.fade(0xFF060A14, amount * dim.f() / 100));
            caves.draw(at, amount * caveStrength.f() / 100);
        }
        c.throughWalls(true);
        for (Dig d : digs) {
            AABB b = new AABB(d.box()[0], d.box()[1], d.box()[2], d.box()[3] + 1, d.box()[4] + 1, d.box()[5] + 1).deflate(0.01);
            c.fill(b, Theme.fade(DIG, 0.2f * amount), Theme.fade(DIG, 0.2f * amount));
            c.edges(b, 1.5f, Theme.fade(DIG, amount));
        }
        for (ChunkReport.Spot s : bases) c.corners(new AABB(s.x(), s.y(), s.z(), s.x() + 1, s.y() + 1, s.z() + 1).inflate(0.03), 0.3f, 1.75f, Theme.fade(0xFFF2555A, amount));
        ChunkSleuth sleuth = UnityClient.get().modules.get(ChunkSleuth.class);
        for (ChunkReport r : sus) if (!sleuth.paints(r, at.y)) chunk(c, r.x, r.z, at, Theme.fade(r.classification.color, (0.05f + r.score / 1000f) * amount), Theme.fade(r.classification.color, 0.95f * amount), 2.25f);
        for (int i = 0; i < sus.size(); i++) reasons(c, whys.get(i), sus.get(i).classification.color, at, amount);
        for (long key : litChunks) chunk(c, (int) key, (int) (key >> 32), at, 0, Theme.fade(HIDDEN, 0.8f * amount), 1.75f);
        boolean boxed = UnityClient.get().modules.get(DeepScan.class).marksClues();
        for (Light l : lights) light(c, l, at, amount, boxed);
        if (aimed != null) chunk(c, aimed[0], aimed[1], at, 0, Theme.fade(0xFFFFFFFF, 0.55f * amount), 1.25f);
    }

    /** The height a mark on the ground is drawn at: on the surface, or at your feet when you're below it. */
    private static double ground(int x, int z, Vec3 at) {
        double top = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 0.1;
        return top < at.y ? top : at.y - 1.5;
    }

    /** A chunk's square, laid over the ground in steps of four blocks. */
    private static void chunk(WorldCanvas c, int cx, int cz, Vec3 at, int fill, int edge, float width) {
        int x = cx * 16, z = cz * 16;
        double[][] y = new double[5][5];
        for (int i = 0; i < 5; i++) for (int k = 0; k < 5; k++) y[i][k] = ground(x + Math.min(15, i * 4), z + Math.min(15, k * 4), at);
        for (int i = 0; i < 4; i++) {
            int a = i * 4, b = a + 4;
            if (fill >>> 24 != 0) for (int k = 0; k < 4; k++) c.quad(x + a, y[i][k], z + k * 4, fill, x + b, y[i + 1][k], z + k * 4, fill, x + b, y[i + 1][k + 1], z + k * 4 + 4, fill, x + a, y[i][k + 1], z + k * 4 + 4, fill);
            c.line(x + a, y[i][0], z, x + b, y[i + 1][0], z, width, edge);
            c.line(x + a, y[i][4], z + 16, x + b, y[i + 1][4], z + 16, width, edge);
            c.line(x, y[0][i], z + a, x, y[0][i + 1], z + b, width, edge);
            c.line(x + 16, y[4][i], z + a, x + 16, y[4][i + 1], z + b, width, edge);
        }
    }

    /** Boxes around what made a chunk stand out, and a line up from the strongest of them. */
    private static void reasons(WorldCanvas c, List<Evidence> why, int color, Vec3 at, float amount) {
        boolean first = true;
        for (Evidence e : why) {
            int[] b = e.box();
            if (b == null) continue;
            c.corners(new AABB(b[0], b[1], b[2], b[3] + 1, b[4] + 1, b[5] + 1), 0.2f, 1.75f, Theme.fade(color, amount));
            double x = (b[0] + b[3] + 1) / 2.0, z = (b[2] + b[5] + 1) / 2.0, up = ground((int) Math.floor(x), (int) Math.floor(z), at);
            if (first && b[4] + 1 < up) c.line(x, b[4] + 1, z, x, up, z, 1.5f, Theme.fade(color, 0.8f * amount), Theme.fade(color, 0.25f * amount));
            first = false;
        }
    }

    private static void light(WorldCanvas c, Light l, Vec3 at, float amount, boolean boxed) {
        int color = l.name == null ? HIDDEN : LAMP;
        float strength = amount * (l.sure >= TELLING ? 1 : 0.45f);
        AABB b = new AABB(l.x, l.y, l.z, l.x + 1, l.y + 1, l.z + 1);
        if (l.name != null || !boxed) {
            c.fill(b, Theme.fade(color, 0.3f * strength), Theme.fade(color, 0.12f * strength));
            c.corners(b.inflate(0.02), 0.35f, 1.75f, Theme.fade(color, strength));
        }
        if (!l.named) return;
        // Straight up to the ground, where a ring says: dig here.
        double x = l.x + 0.5, z = l.z + 0.5, up = ground(l.x, l.z, at);
        if (l.y + 1 >= up) return;
        c.line(x, l.y + 1, z, x, up, z, 2, Theme.fade(color, 0.9f * strength), Theme.fade(color, 0.35f * strength));
        c.line(x, l.y + 1, z, x, up, z, 7, Theme.fade(color, 0.22f * strength), Theme.fade(color, 0));
        c.groundRing(x, up, z, 1.1, 1.75f, Theme.fade(color, strength));
    }

    private void label(WorldLabels to) {
        var modules = UnityClient.get().modules;
        Vec3 at = mc.gameRenderer.getMainCamera().position();
        if (!modules.get(WorldFinds.class).namesPlaces()) {
            for (int i = 0; i < Math.min(10, sus.size()); i++) {
                ChunkReport r = sus.get(i);
                List<Evidence> why = whys.get(i);
                to.add("down" + r.key(), r.x * 16 + 8, ground(r.x * 16 + 8, r.z * 16 + 8, at) + 1, r.z * 16 + 8, "Sus chunk " + r.score, why.isEmpty() ? null : why.getFirst().title(), r.classification.color, WorldLabels.Mark.DOT, 1);
            }
        }
        for (Light l : lights) {
            // A light whose block wasn't sent has its ring on the ground, and DeepScan can name it.
            if (!l.named || l.name == null) continue;
            String many = l.count > 1 ? " \u00d7" + l.count : "";
            to.add("light" + BlockPos.asLong(l.x, l.y, l.z), l.x + 0.5, l.y + 1.2, l.z + 0.5, l.name + many, "y " + l.y, LAMP, WorldLabels.Mark.DOT, 0.9f);
        }
    }

    private static List<Evidence> strongest(ChunkReport r) {
        return r.evidence.stream().filter(e -> e.weight() > 0).sorted(Comparator.comparingDouble(e -> -e.weight() * e.confidence())).toList();
    }

    // ------------------------------------------------------------ the card

    /** Says what the menu would say about a chunk, in a few lines. */
    private void describe(int x, int z) {
        var client = UnityClient.get();
        ChunkReport r = client.underground.loaded(x, z) ? client.world.report(x, z) : null;
        UndergroundReport u = client.underground.report(x, z);
        List<Line> out = new ArrayList<>();
        title = "Chunk " + x + ", " + z;
        side = r == null ? "" : String.valueOf(r.score);
        if (r == null || u == null || u.remembered()) {
            out.add(client.underground.loaded(x, z) ? new Line(Availability.PENDING.color, "Being looked at", "") : new Line(Availability.MISSING.color, "Not received", ""));
            lines = out;
            return;
        }
        List<Evidence> why = strongest(r);
        List<ChunkReport.Spot> lamps = r.lights.stream().filter(s -> !generated(r, s.block())).toList();
        List<Clue> dark = hidden(x, z).stream().filter(c -> c.confidence() >= TELLING).toList();
        out.add(new Line(r.classification.color, !why.isEmpty() ? r.classification.label : lamps.isEmpty() && dark.isEmpty() ? "Nothing stands out" : "Only lights stand out", ""));
        for (Evidence e : why.size() > 3 ? why.subList(0, 3) : why) out.add(new Line(r.classification.color, e.title(), e.box() == null ? "" : "y " + e.box()[1]));
        if (!lamps.isEmpty()) {
            // One kind goes by its name; a mix is just lights.
            boolean mixed = lamps.stream().map(s -> lamp(s.block())).distinct().count() > 1;
            out.add(new Line(LAMP, (mixed ? "Lights" : lamp(lamps.getFirst().block())) + (lamps.size() > 1 ? " \u00d7" + lamps.size() : ""), "y " + lamps.getFirst().y()));
        }
        if (!dark.isEmpty()) out.add(new Line(HIDDEN, "Light without a block" + (dark.size() > 1 ? " \u00d7" + dark.size() : ""), "y " + dark.getFirst().y()));
        if (r.exposure.atLeast() >= 600) out.add(new Line(0xFF3DD68C, "Kept loaded", "at least " + Exposure.words(r.exposure.atLeast())));
        int blank = Integer.MIN_VALUE;
        for (Section s : u.sections()) if (s.availability() == Availability.BLANK) blank = Math.max(blank, s.minY() + 15);
        // The exact height, when it's known.
        if (blank != Integer.MIN_VALUE && r.masked.top() >= r.minY) blank = r.masked.top();
        if (blank != Integer.MIN_VALUE) out.add(new Line(Availability.BLANK.color, "Hidden by the server", "up to y " + blank));
        if (r.masked.cover() > 0) out.add(new Line(Availability.COVERED.color, "Only shapes sent", "up to y " + (r.minY + r.masked.cover() - 1)));
        if (r.obfuscated) out.add(new Line(Availability.SWAPPED.color, "Buried blocks swapped", "up to y " + (r.minY + r.masked.faked() - 1)));
        out.add(new Line(0xFF9FD8FF, "Caves", Math.round(r.caves * 100) + "%"));
        lines = out;
    }

    @Override
    protected boolean hasContent() {
        return card.get() && aimed != null && amount() > 0.4f;
    }

    @Override
    protected boolean fadesOut() {
        return true;
    }

    @Override
    protected boolean growsDown() {
        return true;
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        List<Line> now = preview && aimed == null ? EXAMPLE : lines;
        width = CARD;
        height = HEADING + now.size() * 11 + pad();
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        boolean example = preview && aimed == null;
        heading(c, "layers", example ? "Chunk 12, -4" : title, example ? "52" : side);
        float y = HEADING + 5.5f;
        for (Line l : example ? EXAMPLE : lines) {
            c.circle(pad() + 4, y, 1.8f, l.color);
            float right = width - pad() - 1, room = right - pad() - 11;
            if (!l.side.isEmpty()) {
                c.textRight(face(), 7.5f, l.side, right, y, text());
                room -= c.width(face(), 7.5f, l.side) + 5;
            }
            c.textMid(Face.REGULAR, 7.5f, c.fit(Face.REGULAR, 7.5f, l.text, room), pad() + 11, y, label());
            y += 11;
        }
    }

    // ------------------------------------------------------------

    private void clear() {
        caves.clear();
        sus = List.of();
        whys = List.of();
        lights = List.of();
        litChunks = Set.of();
        digs = List.of();
        bases = List.of();
        aimed = null;
    }

    @Override
    protected void onDisable() {
        clear();
    }

    /** What it shows at the moment, in words: "sus 3 -1 72", "light 40 -20 7 Torch 2", "light 3 5 7 ? 1", "card Caves: 6%". */
    public List<String> shown() {
        List<String> out = new ArrayList<>();
        for (ChunkReport r : sus) out.add("sus " + r.x + " " + r.z + " " + r.score);
        for (Light l : lights) if (l.named) out.add("light " + l.x + " " + l.y + " " + l.z + " " + (l.name == null ? "?" : l.name) + " " + l.count);
        for (Dig d : digs) out.add("dug " + d.type().label);
        for (ChunkReport.Spot s : bases) out.add("base " + s.block());
        if (hasContent()) {
            out.add("card " + title);
            for (Line l : lines) out.add("card " + l.text + (l.side.isEmpty() ? "" : ": " + l.side));
        }
        return out;
    }

    /** Faces of cave floor and wall on the graphics card, blocks of floor, and the milliseconds the last rebuild took. */
    public double[] measured() {
        return new double[] {caves.faces(), caves.floors(), caves.millis()};
    }

    @Override
    public String status() {
        return sus.isEmpty() ? null : sus.size() + " sus";
    }
}
