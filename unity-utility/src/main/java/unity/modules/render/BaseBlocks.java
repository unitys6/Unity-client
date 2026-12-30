package unity.modules.render;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.WorldCanvas;
import unity.rendering.WorldLabels;
import unity.setting.*;
import unity.utils.Real;
import unity.utils.ChunkWatch;
import unity.world.WorldIntel;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Structures;
import unity.world.bases.BaseGroups;
import unity.world.bases.BaseGroups.Group;
import unity.world.bases.BaseGroups.Item;
import unity.world.bases.BaseKind;
import unity.world.bases.Outline;
import unity.world.underground.ChunkExtras;

/**
 * Shows whole bases through walls: every block people build a base with, lines to them and a box around it all. What
 * belongs to a village, a trial chamber or another structure doesn't make a base. Only knows the chunks the server has
 * sent, and marks what it listed without sending the block with edges alone.
 */
@ModuleInfo(id = "base-blocks", name = "Base Blocks", category = Category.RENDER, icon = "house", since = "2.1", enabled = true, description = "Lights up every block of a base through walls, all kinds by itself: chests, hoppers, furnaces, redstone, work blocks, beds, beacons… with a line to each and a box around the whole base.")
public final class BaseBlocks extends Module {
    public enum Paint { TWO, ONE, KIND }

    private static final List<String> KINDS = java.util.Arrays.stream(BaseKind.values()).map(k -> k.label).toList();
    private static final int PER_CHUNK = 4000, MOST_BASES = 12;
    /** How far from one of its vaults or spawners a chamber still goes, in blocks, and how high up it can be. */
    private static final int CHAMBER = 72, CEILING = 40;

    private final MultiSetting kinds = add(new MultiSetting("Blocks", "Which blocks of a base light up. Building blocks are its walls and floors: planks, bricks, glass and so on.", KINDS, without(BaseKind.BUILT)));
    private final BlocksSetting more = add(new BlocksSetting("Also these", "More blocks that make a base for you.", List.of()));
    private final NumberSetting least = add(new NumberSetting("Smallest base", "So many of these blocks close together are a base. Three of different kinds always are. 1 shows single chests too.", 6, 1, 50, 1, ""));
    private final BoolSetting natural = add(new BoolSetting("Structures too", "Also villages, trial chambers, mineshafts and the like.", false));
    private final NumberSetting distance = add(new NumberSetting("Distance", "How far away bases are shown. What the server hasn't sent can't be.", 256, 16, 512, 16, " m"));
    private final ModeSetting<Paint> paint = add(new ModeSetting<>("Colours", "Two: storage in one, everything else in the other. One: all in the same. Kind: storage, machines, redstone and the rest each in their own.", Paint.TWO));
    private final ColorSetting color = add(Setting.when(() -> paint.get() != Paint.KIND, new ColorSetting("Colour", "Of storage, or of everything.", 0xFF35D6F5)));
    private final ColorSetting second = add(Setting.when(() -> paint.get() == Paint.TWO, new ColorSetting("Second colour", "Of everything that isn't storage.", 0xFFE8F6FF)));
    private final NumberSetting width = add(new NumberSetting("Line width", "In pixels on a 1080p screen.", 1.5, 1, 5, 0.5, " px"));
    private final NumberSetting fill = add(new NumberSetting("Fill", "How solid the blocks look. 0 leaves only their edges.", 16, 0, 80, 2, "%"));
    private final BoolSetting around = add(new BoolSetting("Box around it", "A glass box around the whole base.", true));
    private final ColorSetting glass = add(Setting.when(around::get, new ColorSetting("Box colour", "Of the box around the base.", 0xFFF1F5FC)));
    private final BoolSetting tracers = add(new BoolSetting("Tracers", "A thin line to each block. Lines Off puts them away with one key.", true));
    private final NumberSetting lines = add(Setting.when(tracers::get, new NumberSetting("Most tracers", "Only this many of the nearest get a line.", 300, 10, 1500, 10, "")));
    private final NumberSetting most = add(new NumberSetting("Most blocks", "Only this many are drawn, the nearest bases first. Fewer is faster.", 4000, 200, 20000, 200, ""));
    private final BoolSetting label = add(new BoolSetting("Label", "What the base has, and what lies around in it.", true));

    /** Blocks of one kind in a base, as one shape. */
    private record Shapes(int color, boolean hidden, Outline outline) {}

    /** A base as it's drawn. The corner its shapes are measured from is the low one of its box. */
    private record Shown(Group group, List<Shapes> shapes) {}

    /** @param kind null for a vault or a trial spawner: those only tell where a chamber is */
    private record Seen(int x, int y, int z, String name, BaseKind kind, boolean hidden) {
        boolean chamber() {
            return kind == null;
        }

        static boolean chamber(String type) {
            return type.equals("vault") || type.equals("trial_spawner");
        }
    }

    private final ChunkWatch<Seen> watch = new ChunkWatch<>(this::look, false);
    private final Map<Block, Object> known = new IdentityHashMap<>();
    private final AtomicBoolean busy = new AtomicBoolean();
    private Set<String> chosen = Set.of(), extra = Set.of();
    private List<Shown> shown = List.of();
    private List<Item> traced = List.of();
    private Set<Long> places = Set.of();
    private Map<Group, String> labels = Map.of();
    private int clock, looked = -1, asked;

    public BaseBlocks() {
        on(Events.WorldChange.class, e -> clear());
        on(Events.ChunkLoad.class, watch::on);
        on(Events.ChunkUnload.class, watch::on);
        on(Events.BlockChange.class, watch::on);
        on(Events.Tick.class, e -> {
            if (!chosen.equals(kinds.get()) || !extra.equals(more.get())) choose();
            watch.tick();
            clock++;
            // What a structure accounts for can change without any block doing so: its other chunks come later.
            if (clock % 10 == 0 && (looked != watch.version() || clock - asked >= 60)) gather();
            if (clock % 10 == 0) trace();
            if (clock % 20 == 0) labels = label.get() ? describe() : Map.of();
        });
        on(Events.WorldRender.class, e -> draw(e.canvas()));
        on(Events.HudRender.class, e -> {
            for (Map.Entry<Group, String> l : labels.entrySet()) {
                int[] b = l.getKey().box();
                e.labels().add("base blocks " + (b[0] >> 4) + " " + (b[2] >> 4), (b[0] + b[3] + 1) / 2.0, b[4] + 2, (b[2] + b[5] + 1) / 2.0, l.getKey().items().size() + " base blocks", l.getValue(), color.argb(), WorldLabels.Mark.DOT, 1, 1);
            }
        });
    }

    /** Called once every module exists: which structure stands where comes from the chunk reports. */
    public void connect(WorldIntel world) {
        world.user(this::isEnabled);
    }

    private static Set<String> without(BaseKind one) {
        Set<String> all = new HashSet<>(KINDS);
        all.remove(one.label);
        return all;
    }

    // ------------------------------------------------------------ finding

    private void choose() {
        chosen = kinds.get();
        extra = more.get();
        known.clear();
        watch.restart();
        looked = -1;
    }

    /** The kind a block goes under, or null when it isn't looked for. */
    private BaseKind kind(Block block) {
        Object kind = known.computeIfAbsent(block, b -> {
            var id = BuiltInRegistries.BLOCK.getKey(b);
            BaseKind k = id.getNamespace().equals("minecraft") ? BaseKind.of(id.getPath()) : null;
            if (extra.contains(id.toString())) return k == null || !k.tells ? BaseKind.VALUABLES : k;
            return k != null && chosen.contains(k.label) ? k : Boolean.FALSE;
        });
        return kind instanceof BaseKind k ? k : null;
    }

    /** Null, to be asked again, until it's known whether the server mixes made-up blocks into the ground here. */
    private List<Seen> look(LevelChunk chunk) {
        ChunkReport report = UnityClient.get().world.report(chunk.getPos().x, chunk.getPos().z);
        if (report == null) return null;
        List<Seen> out = new ArrayList<>();
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        for (int s = 0; s < chunk.getSections().length && out.size() < PER_CHUNK; s++) {
            LevelChunkSection section = chunk.getSection(s);
            if (section.hasOnlyAir() || !section.maybeHas(b -> kind(b.getBlock()) != null)) continue;
            int bottom = chunk.getSectionYFromSectionIndex(s) * 16;
            for (int i = 0; i < 4096; i++) {
                BlockState state = section.getBlockState(i & 15, i >> 8, i >> 4 & 15);
                BaseKind kind = kind(state.getBlock());
                if (kind != null && Real.block(chunk, report, new BlockPos(x0 + (i & 15), bottom + (i >> 8), z0 + (i >> 4 & 15)), state)) out.add(new Seen(x0 + (i & 15), bottom + (i >> 8), z0 + (i >> 4 & 15), BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath(), kind, false));
            }
        }
        chunk.getBlockEntities().forEach((at, b) -> {
            String type = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(b.getType()).getPath();
            if (Seen.chamber(type)) out.add(new Seen(at.getX(), at.getY(), at.getZ(), type, null, false));
        });
        for (ChunkExtras.Orphan o : UnityClient.get().underground.orphans(chunk)) {
            BaseKind kind = BaseKind.listed(o.type());
            if (Seen.chamber(o.type())) out.add(new Seen(o.x(), o.y(), o.z(), o.type(), null, true));
            else if (kind != null && chosen.contains(kind.label)) out.add(new Seen(o.x(), o.y(), o.z(), o.type(), kind, true));
        }
        return out;
    }

    private void gather() {
        if (!busy.compareAndSet(false, true)) return;
        looked = watch.version();
        asked = clock;
        List<Seen> all = watch.all();
        Map<Long, ChunkReport> reports = new HashMap<>();
        // What stands around it by now: the report may be from before the rest of the structure came.
        Map<Long, Set<Structures>> near = new HashMap<>();
        for (Seen s : all) {
            long key = ChunkReport.key(s.x >> 4, s.z >> 4);
            if (reports.containsKey(key)) continue;
            reports.put(key, UnityClient.get().world.report(s.x >> 4, s.z >> 4));
            near.put(key, UnityClient.get().world.structures(s.x >> 4, s.z >> 4));
        }
        Vec3 at = mc.player.position();
        double reach = distance.get();
        int smallest = least.i(), limit = most.i();
        int[] paints = paints();
        boolean theirs = natural.get();
        Object level = mc.level;
        UnityClient.get().workers.analysis(() -> {
            try {
                List<Shown> next = bases(all, reports, near, at, reach, smallest, limit, paints, theirs);
                mc.execute(() -> {
                    if (mc.level != level || !isEnabled()) return;
                    shown = next;
                    Set<Long> cells = new HashSet<>();
                    for (Shown s : next) for (Item i : s.group.items()) cells.add(BlockPos.asLong(i.x(), i.y(), i.z()));
                    places = cells;
                    trace();
                });
            } finally {
                busy.set(false);
            }
        });
    }

    /** Runs on a worker. */
    private static List<Shown> bases(List<Seen> all, Map<Long, ChunkReport> reports, Map<Long, Set<Structures>> near, Vec3 at, double reach, int least, int limit, int[] paints, boolean natural) {
        Map<Long, List<Seen>> chunks = new HashMap<>();
        List<Seen> chambers = all.stream().filter(Seen::chamber).toList();
        for (Seen s : all) if (!s.chamber()) chunks.computeIfAbsent(ChunkReport.key(s.x >> 4, s.z >> 4), k -> new ArrayList<>()).add(s);
        List<Item> items = new ArrayList<>(all.size());
        for (Map.Entry<Long, List<Seen>> c : chunks.entrySet()) {
            ChunkReport report = reports.get(c.getKey());
            // Until it's known what stands here, a chest may be anything's.
            if (report == null && !natural) continue;
            Map<String, Integer> counts = new HashMap<>();
            for (Seen s : c.getValue()) counts.merge(s.name, 1, Integer::sum);
            Map<String, Boolean> theirs = new HashMap<>();
            for (Seen s : c.getValue()) items.add(new Item(s.x, s.y, s.z, s.name, s.kind, !natural && (theirs.computeIfAbsent(s.name + s.hidden, k -> theirs(near.get(c.getKey()), s, counts.get(s.name))) || inside(chambers, s, counts.get(s.name))), s.hidden));
        }
        List<Group> groups = new ArrayList<>(BaseGroups.of(items, least));
        groups.removeIf(g -> away(g.box(), at) > reach || UnityClient.get().notBases.here((g.box()[0] + g.box()[3]) / 2.0, (g.box()[2] + g.box()[5]) / 2.0));
        groups.sort(Comparator.comparingDouble(g -> away(g.box(), at)));
        List<Shown> out = new ArrayList<>();
        int left = limit;
        for (Group g : groups) {
            if (left <= 0 || out.size() == MOST_BASES) break;
            Group kept = g.items().size() <= left ? g : new Group(g.items().stream().sorted(Comparator.comparingDouble(i -> at.distanceToSqr(i.x(), i.y(), i.z()))).limit(left).toList(), g.box(), g.own());
            left -= kept.items().size();
            out.add(new Shown(kept, shapes(kept, paints)));
        }
        return out;
    }

    /** Whether it's a trial chamber's, going by nothing but the vaults and spawners around it: often they're all the server lets through. */
    private static boolean inside(List<Seen> chambers, Seen s, int count) {
        if (s.y >= CEILING || !(s.hidden ? Structures.TRIAL_CHAMBER.accounts(s.name, count) : Structures.TRIAL_CHAMBER.explains(s.name, count))) return false;
        for (Seen c : chambers) if (Math.abs(c.x - s.x) <= CHAMBER && Math.abs(c.z - s.z) <= CHAMBER && Math.abs(c.y - s.y) <= CHAMBER) return true;
        return false;
    }

    private static boolean theirs(Set<Structures> near, Seen s, int count) {
        for (Structures w : near) if (!(w.surface && s.y < 40) && (s.hidden ? w.accounts(s.name, count) : w.explains(s.name, count))) return true;
        return false;
    }

    /** Blocks of a kind that touch become one shape. */
    private static List<Shapes> shapes(Group g, int[] paints) {
        Map<String, List<int[]>> cells = new LinkedHashMap<>();
        Map<String, Item> first = new HashMap<>();
        for (Item i : g.items()) {
            String key = i.name() + i.hidden();
            first.putIfAbsent(key, i);
            cells.computeIfAbsent(key, k -> new ArrayList<>()).add(new int[] {i.x() - g.box()[0], i.y() - g.box()[1], i.z() - g.box()[2]});
        }
        List<Shapes> out = new ArrayList<>();
        cells.forEach((key, list) -> out.add(new Shapes(paints[first.get(key).kind().ordinal()], first.get(key).hidden(), Outline.of(list))));
        return out;
    }

    /** The colour of each kind. */
    private int[] paints() {
        int[] out = new int[BaseKind.values().length];
        for (BaseKind k : BaseKind.values()) out[k.ordinal()] = switch (paint.get()) {
            case ONE -> color.argb();
            case TWO -> k == BaseKind.STORAGE ? color.argb() : second.argb();
            case KIND -> k.color;
        };
        return out;
    }

    /** How far a box is away from a point. */
    private static double away(int[] b, Vec3 p) {
        double x = Math.max(0, Math.max(b[0] - p.x, p.x - b[3] - 1)), y = Math.max(0, Math.max(b[1] - p.y, p.y - b[4] - 1)), z = Math.max(0, Math.max(b[2] - p.z, p.z - b[5] - 1));
        return Math.sqrt(x * x + y * y + z * z);
    }

    /** The blocks nearest to you get the lines. */
    private void trace() {
        Vec3 at = mc.player.position();
        if (!tracers.get() || shown.isEmpty()) {
            traced = List.of();
            return;
        }
        List<Item> all = new ArrayList<>();
        for (Shown s : shown) all.addAll(s.group.items());
        if (all.size() > lines.i()) all.sort(Comparator.comparingDouble(i -> at.distanceToSqr(i.x() + 0.5, i.y() + 0.5, i.z() + 0.5)));
        traced = all.size() > lines.i() ? List.copyOf(all.subList(0, lines.i())) : all;
    }

    private Map<Group, String> describe() {
        Map<Group, String> out = new LinkedHashMap<>();
        for (Shown s : shown) {
            int[] b = s.group.box();
            AABB box = new AABB(b[0], b[1], b[2], b[3] + 1, b[4] + 1, b[5] + 1).inflate(2);
            int lying = 0;
            for (Entity e : mc.level.entitiesForRendering()) if (e instanceof ItemEntity && box.contains(e.position())) lying++;
            out.put(s.group, s.group.words(3) + (lying == 0 ? "" : " \u00b7 " + lying + (lying == 1 ? " item" : " items") + " dropped"));
        }
        return out;
    }

    // ------------------------------------------------------------ drawing

    private void draw(WorldCanvas c) {
        c.throughWalls(true);
        float solid = fill.f() / 100;
        for (Shown s : shown) {
            int[] b = s.group.box();
            for (Shapes shape : s.shapes) {
                int[] f = shape.outline.faces(), l = shape.outline.lines();
                int face = Theme.fade(shape.color, solid);
                // Only its data was sent: no body, just edges.
                if (!shape.hidden && solid > 0) for (int i = 0; i < f.length; i += 6) face(c, b, f, i, face);
                for (int i = 0; i < l.length; i += 6) c.line(b[0] + l[i], b[1] + l[i + 1], b[2] + l[i + 2], b[0] + l[i + 3], b[1] + l[i + 4], b[2] + l[i + 5], width.f(), shape.color);
            }
            if (!around.get()) continue;
            AABB box = new AABB(b[0], b[1], b[2], b[3] + 1, b[4] + 1, b[5] + 1);
            c.fill(box.inflate(1), Theme.fade(glass.argb(), 0.07f), Theme.fade(glass.argb(), 0.07f));
            c.edges(box.inflate(1), 1.5f, Theme.fade(glass.argb(), 0.9f));
            c.edges(box.inflate(0.6), 1, Theme.fade(glass.argb(), 0.4f));
        }
        int[] paints = paints();
        for (Item i : traced) c.tracer(i.x() + 0.5, i.y() + 0.5, i.z() + 0.5, 1, paints[i.kind().ordinal()], 0.9f);
    }

    private static void face(WorldCanvas c, int[] b, int[] f, int i, int color) {
        double x0 = b[0] + f[i], y0 = b[1] + f[i + 1], z0 = b[2] + f[i + 2], x1 = b[0] + f[i + 3], y1 = b[1] + f[i + 4], z1 = b[2] + f[i + 5];
        if (y0 == y1) c.quad(x0, y0, z0, color, x1, y0, z0, color, x1, y0, z1, color, x0, y0, z1, color);
        else c.quad(x0, y0, z0, color, x0, y1, z0, color, x1, y1, z1, color, x1, y0, z1, color);
    }

    // ------------------------------------------------------------ asked by others

    /** Whether a block lights up here already, so others needn't draw it once more. */
    public boolean shows(int x, int y, int z) {
        return isEnabled() && !places.isEmpty() && places.contains(BlockPos.asLong(x, y, z));
    }

    /** The bases on show, the nearest first. */
    public Collection<Group> bases() {
        return isEnabled() ? shown.stream().map(Shown::group).toList() : List.of();
    }

    private void clear() {
        watch.clear();
        shown = List.of();
        traced = List.of();
        places = Set.of();
        labels = Map.of();
        looked = -1;
    }

    @Override
    protected void onEnable() {
        choose();
    }

    @Override
    protected void onDisable() {
        clear();
    }

    @Override
    public String status() {
        int n = shown.stream().mapToInt(s -> s.group.items().size()).sum();
        return n == 0 ? null : n + " blocks";
    }
}
