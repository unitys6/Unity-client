package unity.modules.world;

import java.util.*;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.core.*;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.*;
import unity.modules.Module;
import unity.setting.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import unity.rendering.WorldLabels;
import unity.utils.ChunkWatch;
import unity.utils.DebrisAreas;
import unity.utils.Real;
import unity.world.WorldIntel;
import unity.world.analysis.ChunkReport;

/**
 * Marks ancient debris the server really sent. A server that hides its ores leaves debris out of the chunks it sends, or
 * strews made-up pieces through the rock. There only what touches lava or a cave is as it is, and what the server sends
 * block by block: whatever lies within two blocks of where you dig.
 */
@ModuleInfo(id = "netherite-finder", name = "Netherite Finder", category = Category.WORLD, icon = "gem", since = "1.6", enabled = true, description = "Boxes around ancient debris. On servers that hide it, every piece within two blocks of where you dig lights up at once, and the fake ones are left out.")
public final class NetheriteFinder extends Module {
    private static final int AREAS = 40, MOST = 300, LINES = 24, NAMED = 5;
    /** Chunks of untouched Nether have one or two pieces each. In so many of them there'd be a hundred. */
    private static final int ENOUGH = 80, KEPT = 5000;
    private final NumberSetting distance = add(new NumberSetting("Distance", "How far away it's marked.", 96, 16, 256, 16, " m"));
    private final ColorSetting color = add(new ColorSetting("Colour", "Of the boxes.", 0xFFFF9A5C));
    private final ModeSetting<Lines> lines = add(new ModeSetting<>("Lines", "From the crosshair to each vein, or only to the nearest.", Lines.EACH));
    private final BoolSetting labels = add(new BoolSetting("Labels", "How many pieces a vein has and how far away it is, on the nearest ones.", true));

    private final BoolSetting regions = add(new BoolSetting("Areas", "Where the server hides the debris but still lists it for a piece of a chunk, a large box shows where it must be.", true));
    private final BoolSetting seeded = add(new BoolSetting("From the seed", "Marks every piece your world's seed makes, also those the server hides. Type /seed once if you're an operator, or fill it in at Seed Finder. Seed Compare has to be on.", true));
    private final BoolSetting notify = add(new BoolSetting("Notify", "Says so when your digging uncovers some.", true));

    public enum Lines { NONE, NEAREST, EACH }

    /** Pieces that touch, or nearly. */
    public record Vein(List<BlockPos> pieces, AABB box) {
        Vec3 middle() {
            return box.getCenter();
        }
    }

    private List<Vein> veins = List.of();
    private final ChunkWatch<BlockPos> watch = new ChunkWatch<>(this::look, true);
    /** Pieces the server sent by themselves. They stay real when it hides them again in a chunk it sends once more. */
    private final Set<BlockPos> sure = new LinkedHashSet<>();
    private long uncovered;
    private final DebrisAreas lists = new DebrisAreas();
    private List<DebrisAreas.Area> areas = List.of();
    /** Pieces only the seed tells of, and places where it was wrong: somebody was there before. */
    private List<Vein> made = List.of();
    private final Set<BlockPos> gone = new HashSet<>();
    private List<BlockPos> found = List.of();
    private boolean told, silent, said, fresh;
    /** Chunks looked through, and those of them with any debris, buried ones a server made up included. */
    private final Set<Long> looked = new HashSet<>(), some = new HashSet<>();
    private int clock;

    public NetheriteFinder() {
        on(Events.WorldChange.class, e -> {
            forget();
            told = silent = said = false;
            looked.clear();
            some.clear();
        });
        on(Events.ChunkLoad.class, watch::on);
        on(Events.ChunkUnload.class, e -> {
            watch.on(e);
            lists.forget(e.chunk().getPos().x, e.chunk().getPos().z);
        });
        on(Events.BlockChange.class, watch::on);
        on(Events.BlockSent.class, e -> sent(e.pos(), e.state().is(Blocks.ANCIENT_DEBRIS)));
        on(Events.Tick.class, e -> {
            watch.tick();
            if (++clock % 10 != 0 && !fresh) return;
            fresh = false;
            // Judged a batch at a time: another part of the world may be sent another way.
            if (nether() && looked.size() >= ENOUGH) {
                // Most chunks have some. Servers that hide it leave what touches lava as it is, so a few still do.
                silent = some.size() < looked.size() / 4;
                UnityClient.LOG.debug("Debris in {} of {} chunks", some.size(), looked.size());
                if (silent && !said) {
                    said = true;
                    UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "This server hides ancient debris", !made.isEmpty() ? "The boxes come from your world's seed" : !areas.isEmpty() ? "It's inside the large boxes. Type /seed as an operator for each piece" : "Type /seed as an operator, and every piece shows. Or dig at Y 15: what's within two blocks lights up");
                }
                looked.clear();
                some.clear();
            }
            Vec3 at = mc.player.position();
            sure.removeIf(p -> mc.level.getChunkSource().hasChunk(p.getX() >> 4, p.getZ() >> 4) && !mc.level.getBlockState(p).canOcclude());
            found = Stream.concat(sure.stream(), watch.all().stream().filter(p -> !sure.contains(p) && mc.level.getBlockState(p).is(Blocks.ANCIENT_DEBRIS))).filter(p -> p.distToCenterSqr(at) < distance.get() * distance.get())
                .sorted(Comparator.comparingDouble(p -> p.distToCenterSqr(at))).limit(MOST).toList();
            veins = veins(found);
            for (BlockPos p : found) lists.solve(p);
            areas = !regions.get() ? List.of() : lists.all().stream().filter(a -> a.box().distanceToSqr(at) < distance.get() * distance.get()).sorted(Comparator.comparingDouble(a -> a.box().distanceToSqr(at))).limit(AREAS).toList();
            made = !seeded.get() || !nether() ? List.of() : veins(seed(at));
            // Where the seed tells exactly, a large box around it is only in the way.
            if (!made.isEmpty()) areas = areas.stream().filter(a -> made.stream().noneMatch(v -> v.box.intersects(a.box()))).toList();
        });
        on(Events.WorldRender.class, e -> {
            var c = e.canvas();
            c.throughWalls(true);
            int own = color.argb();
            float beat = 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() % 2000 / 2000.0 * Math.PI * 2);
            for (BlockPos p : found) {
                AABB box = new AABB(p).inflate(0.01);
                c.fill(box, Theme.fade(own, 0.34f + 0.1f * beat), Theme.fade(own, 0.2f));
                // A wide faint edge under a thin bright one looks lit.
                c.edges(box, 5, Theme.fade(own, 0.28f));
                c.edges(box, 1.75f, Theme.mix(own, 0xFFFFFFFF, 0.25f));
            }
            for (Vein v : veins) if (v.pieces.size() > 1) c.edges(v.box.inflate(0.12), 1, Theme.fade(own, 0.45f));
            for (Vein v : made) for (BlockPos p : v.pieces) {
                AABB box = new AABB(p).inflate(0.01);
                c.fill(box, Theme.fade(own, 0.2f), Theme.fade(own, 0.12f));
                c.edges(box, 1.5f, own);
            }
            for (DebrisAreas.Area a : areas) {
                c.fill(a.box(), Theme.fade(own, 0.07f), Theme.fade(own, 0.04f));
                c.edges(a.box(), 1.5f, Theme.fade(own, 0.8f));
            }
            if (lines.get() == Lines.NONE) return;
            int n = 0;
            for (Vein v : all()) {
                if (n++ >= (lines.get() == Lines.EACH ? LINES : 1)) break;
                Vec3 to = v.middle();
                c.tracer(to.x, to.y, to.z, 1.25f, own, n == 1 ? 0.9f : 0.5f);
            }
        });
        on(Events.HudRender.class, e -> {
            if (!labels.get()) return;
            for (DebrisAreas.Area a : areas.subList(0, Math.min(NAMED, areas.size()))) {
                Vec3 to = a.box().getCenter();
                e.labels().add("debris area " + a.section().asLong(), to.x, to.y, to.z, "Debris in here", "y " + (int) a.box().minY + " to " + (int) (a.box().maxY - 1), color.argb(), WorldLabels.Mark.RING, 0.9f, 1);
            }
            List<Vein> all = all();
            for (int i = 0; i < Math.min(NAMED, all.size()); i++) {
                Vein v = all.get(i);
                e.labels().add("debris " + v.pieces.getFirst().asLong(), v.middle().x, v.box.maxY + 0.7, v.middle().z, "Ancient debris" + (v.pieces.size() > 1 ? " x" + v.pieces.size() : ""), made.contains(v) ? "from the seed" : "", color.argb(), WorldLabels.Mark.DIAMOND, 0.9f, 1);
            }
        });
    }

    /** Sorted as they came, the nearest first. */
    static List<Vein> veins(List<BlockPos> pieces) {
        List<BlockPos> left = new ArrayList<>(pieces);
        List<Vein> out = new ArrayList<>();
        while (!left.isEmpty()) {
            List<BlockPos> vein = new ArrayList<>(List.of(left.removeFirst()));
            AABB box = new AABB(vein.getFirst());
            for (int i = 0; i < vein.size(); i++) {
                BlockPos at = vein.get(i);
                for (var it = left.iterator(); it.hasNext(); ) {
                    BlockPos p = it.next();
                    if (Math.abs(p.getX() - at.getX()) > 2 || Math.abs(p.getY() - at.getY()) > 2 || Math.abs(p.getZ() - at.getZ()) > 2) continue;
                    vein.add(p);
                    box = box.minmax(new AABB(p));
                    it.remove();
                }
            }
            out.add(new Vein(vein, box));
        }
        return out;
    }

    /** What the server showed and what the seed tells, the nearest first. */
    private List<Vein> all() {
        if (made.isEmpty()) return veins;
        Vec3 at = mc.player.position();
        return Stream.concat(veins.stream(), made.stream()).sorted(Comparator.comparingDouble(v -> v.middle().distanceToSqr(at))).toList();
    }

    /** Pieces from the seed that nobody has seen, as long as there's still closed rock in their place. */
    private List<BlockPos> seed(Vec3 at) {
        Set<BlockPos> seen = new HashSet<>(found);
        double reach = distance.get() * distance.get();
        return UnityClient.get().modules.get(SeedCompare.class).debris().stream().filter(p -> p.distToCenterSqr(at) < reach && !seen.contains(p) && !gone.contains(p))
            .filter(p -> mc.level.getChunkSource().hasChunk(p.getX() >> 4, p.getZ() >> 4) && mc.level.getBlockState(p).canOcclude() && (hides() || areas.stream().anyMatch(a -> a.box().contains(Vec3.atCenterOf(p))) || !shows(p)))
            .sorted(Comparator.comparingDouble(p -> p.distToCenterSqr(at))).limit(MOST).toList();
    }

    /** Whether the server would have shown it there: something open touches the place, and what it sent isn't debris. */
    private boolean shows(BlockPos p) {
        return Real.open(mc.level, p);
    }

    /** The large boxes it must be in. */
    public List<DebrisAreas.Area> areas() {
        return areas;
    }

    /** Pieces that only the seed tells of. */
    public List<BlockPos> made() {
        return made.stream().flatMap(v -> v.pieces.stream()).toList();
    }

    private void forget() {
        watch.clear();
        sure.clear();
        gone.clear();
        lists.clear();
        found = List.of();
        veins = made = List.of();
        areas = List.of();
    }

    /** The veins that are marked, the nearest first. */
    public List<Vein> veins() {
        return veins;
    }

    /** Called once every module exists: whether a chunk's ores are real comes from the chunk reports. */
    public void connect(WorldIntel world) {
        world.onReport(r -> {
            if (isEnabled()) watch.again(r.x, r.z);
        });
    }

    /** One block by itself is always what's really there. */
    private void sent(BlockPos p, boolean debris) {
        if (!debris) {
            if (gone.size() < KEPT * 4) gone.add(p);
            if (sure.remove(p)) fresh = true;
            return;
        }
        gone.remove(p);
        if (sure.size() >= KEPT || !sure.add(p)) return;
        fresh = true;
        // Where it's hidden, this is news. Elsewhere it was marked from afar.
        if (!notify.get() || !hides() || System.currentTimeMillis() - uncovered < 1500) return;
        uncovered = System.currentTimeMillis();
        UnityClient.get().notifications.post(NotificationManager.Type.SUCCESS, "Ancient debris, " + Math.round(Math.sqrt(p.distToCenterSqr(mc.player.position()))) + " m away", "At " + p.getX() + ", " + p.getY() + ", " + p.getZ(), color.argb(), 0);
    }

    /** Whether this server keeps its debris back, as far as is known. */
    public boolean hides() {
        return silent || told || !areas.isEmpty();
    }

    /** Null, to be asked again, until it's clear whether the ores here are real. */
    private List<BlockPos> look(LevelChunk chunk) {
        List<BlockPos> out = new ArrayList<>();
        ChunkReport report = UnityClient.get().world.report(chunk.getPos().x, chunk.getPos().z);
        if (report == null) return nether() ? null : List.of();
        if (report.obfuscated && !told && nether()) {
            told = true;
            UnityClient.get().notifications.post(NotificationManager.Type.INFO, "This server hides ancient debris", "Type /seed once if you're an operator, and every piece shows. Or dig at Y 15: what's within two blocks lights up");
        }
        looked.add(chunk.getPos().toLong());
        for (int s = 0; s < chunk.getSections().length; s++) {
            LevelChunkSection section = chunk.getSection(s);
            int bottom = chunk.getSectionYFromSectionIndex(s) * 16, pieces = 0;
            if (!section.hasOnlyAir() && section.maybeHas(b -> b.is(Blocks.ANCIENT_DEBRIS))) for (int i = 0; i < 4096; i++) {
                if (!section.getBlockState(i & 15, i >> 8, i >> 4 & 15).is(Blocks.ANCIENT_DEBRIS)) continue;
                pieces++;
                some.add(chunk.getPos().toLong());
                BlockPos p = new BlockPos(chunk.getPos().getMinBlockX() + (i & 15), bottom + (i >> 8), chunk.getPos().getMinBlockZ() + (i >> 4 & 15));
                if (!report.obfuscated || !report.masked.fakes(p.getY()) || Real.exposed(mc.level, report, p)) out.add(p);
            }
            if (nether()) lists.look(chunk, s, pieces);
        }
        return out;
    }

    private static boolean nether() {
        return mc.level.dimension() == net.minecraft.world.level.Level.NETHER;
    }

    /** What's marked now, the nearest first. */
    public List<BlockPos> found() {
        return found;
    }

    @Override
    protected void onEnable() {
        watch.restart();
    }

    @Override
    protected void onDisable() {
        forget();
    }

    @Override
    public String status() {
        return made.size() + areas.size() > 0 ? (found.size() + made().size() > 0 ? found.size() + made().size() + (areas.isEmpty() ? "" : " and ") : "") + (areas.isEmpty() ? "" : areas.size() + (areas.size() == 1 ? " area" : " areas")) : !found.isEmpty() ? found.size() + (hides() ? ", most hidden by the server" : "") : mc.level == null ? null : !nether() ? "only in the Nether" : hides() ? "hidden by the server: type /seed, or dig" : null;
    }
}
