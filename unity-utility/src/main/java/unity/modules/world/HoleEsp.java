package unity.modules.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.WorldCanvas;
import unity.rendering.WorldLabels;
import unity.setting.*;
import unity.UnityClient;
import unity.utils.ChunkWatch;
import unity.world.WorldIntel;
import unity.world.analysis.BlockTraits;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.FillFinder;
import unity.world.analysis.HoleFinder;
import unity.world.analysis.Masking;
import unity.world.analysis.HoleFinder.Hole;
import unity.world.analysis.Structures;

/** Marks holes that go straight down, also those somebody has put a lid on. */
@ModuleInfo(id = "hole-esp", name = "Hole ESP", category = Category.WORLD, icon = "arrow-down", since = "1.8", enabled = true, description = "Boxes around holes that go straight down, through walls, covered ones too, and around holes somebody filled in again with cobble or anything else that doesn't belong there.")
public final class HoleEsp extends Module {
    private static final String OPEN = "Open", COVERED = "Covered", FLOODED = "Flooded";
    private static final int MOST = 150, SETTLED = 2500;
    private static final Map<Block, Byte> KINDS = new IdentityHashMap<>();
    private static final Map<Block, Optional<FillFinder.Kind>> FILLS = new IdentityHashMap<>();

    private final MultiSetting show = add(new MultiSetting("Show", "Covered ones have a block on top. Flooded ones are mostly water or lava, such as a water lift.", List.of(OPEN, COVERED, FLOODED), Set.of(OPEN, COVERED, FLOODED)));
    private final NumberSetting least = add(new NumberSetting("Least depth", "Shallower ones are left out.", 8, HoleFinder.LEAST, 64, 1, " m"));
    private final NumberSetting widest = add(new NumberSetting("Widest", "How wide a hole may be either way.", 3, 1, HoleFinder.WIDEST, 1, " m"));
    private final NumberSetting distance = add(new NumberSetting("Distance", "How far away they're marked. What the server hasn't sent can't be.", 128, 16, 512, 16, " m"));
    private final BoolSetting built = add(new BoolSetting("Skip structures", "Leaves out holes in the walls of trial chambers, temples and the like.", true));
    private final BoolSetting filled = add(new BoolSetting("Filled in", "Posts of cobble, dirt, planks or the like in the rock: somebody dug down there and closed the hole again. A base may be at the end of it.", true));
    private final NumberSetting filledLeast = add(Setting.when(filled::get, new NumberSetting("Filled depth", "Shorter ones are left out.", 6, FillFinder.LEAST, 64, 1, " m")));
    private final ColorSetting color = add(new ColorSetting("Colour", "Of open ones.", 0xFF4FD8C4));
    private final ColorSetting lid = add(Setting.when(() -> show.has(COVERED), new ColorSetting("Covered colour", "Of those with a block on top.", 0xFFFF7AB8)));
    private final ColorSetting plug = add(Setting.when(filled::get, new ColorSetting("Filled colour", "Of those that were filled in.", 0xFFFFA62B)));
    private final BoolSetting filledNames = add(Setting.when(filled::get, new BoolSetting("Name filled ones", "What they're filled with and how deep they go, on the nearest ones.", true)));
    private final NumberSetting width = add(new NumberSetting("Line width", "In pixels on a 1080p screen.", 1.5, 1, 5, 0.5, " px"));
    private final NumberSetting fill = add(new NumberSetting("Fill", "How solid they look. 0 leaves only their edges.", 25, 0, 80, 5, "%"));
    private final BoolSetting names = add(new BoolSetting("Names", "The size, the depth and the distance of the nearest ones.", false));
    private final BoolSetting tracer = add(new BoolSetting("Tracer", "A line to the nearest one.", false));

    /** All in the world, both ends included. @param wall the block beside its top @param filling what it was filled in with, or null */
    public record Found(int x0, int y0, int z0, int x1, int y1, int z1, String size, int depth, boolean covered, boolean flooded, String wall, String filling) {
        AABB box() {
            return new AABB(x0, y0, z0, x1 + 1, y1 + 1, z1 + 1);
        }

        double far(Vec3 from) {
            return Math.sqrt(box().distanceToSqr(from));
        }

        public String title() {
            return filling != null ? "Filled-in hole \u00b7 " + filling : size + (flooded ? " flooded" : "") + (covered ? " hole, covered" : " hole");
        }
    }

    private final ChunkWatch<Found> watch = new ChunkWatch<>(this::look, true);
    private List<Found> found = List.of();
    private int clock;

    public HoleEsp() {
        on(Events.WorldChange.class, e -> {
            watch.clear();
            found = List.of();
        });
        on(Events.ChunkLoad.class, watch::on);
        on(Events.ChunkUnload.class, watch::on);
        on(Events.BlockChange.class, watch::on);
        on(Events.Tick.class, e -> {
            watch.tick();
            if (clock++ % 10 == 0) gather();
        });
        on(Events.WorldRender.class, e -> draw(e.canvas()));
        on(Events.HudRender.class, e -> {
            int n = 0;
            for (Found f : found) {
                if (!(f.filling != null ? filledNames : names).get()) continue;
                if (n++ == 6) break;
                e.labels().add("hole/" + f.x0 + "/" + f.y0 + "/" + f.z0, (f.x0 + f.x1 + 1) / 2.0, f.y1 + 1.4, (f.z0 + f.z1 + 1) / 2.0, f.title(), (f.filling != null ? f.size + ", " : "") + f.depth + " deep, y " + f.y0 + " to " + f.y1, color(f), WorldLabels.Mark.DOT, 1);
            }
        });
    }

    /** Called once every module exists: what structures stand here comes from the chunk reports. */
    public void connect(WorldIntel world) {
        world.user(this::isEnabled);
    }

    private static byte kind(Block block) {
        return KINDS.computeIfAbsent(block, b -> {
            if (b == Blocks.CAVE_AIR) return HoleFinder.CAVE;
            // Stalks close together leave gaps, not holes.
            if (b == Blocks.BAMBOO) return HoleFinder.UNKNOWN;
            return switch (BlockTraits.of(BuiltInRegistries.BLOCK.getKey(b).toString()).space()) {
                case OPEN -> HoleFinder.OPEN;
                case FLUID -> HoleFinder.FLUID;
                case SOLID -> HoleFinder.SOLID;
            };
        });
    }

    /** Null, to be asked again later, until everything around has arrived and the server has had time to send it once more with the real ground in it. */
    private List<Found> look(LevelChunk chunk) {
        ChunkReport report = UnityClient.get().world.report(chunk.getPos().x, chunk.getPos().z);
        if (report == null || System.currentTimeMillis() - report.time < SETTLED) return null;
        Masking.Summary masked = report.masked;
        LevelChunk[] around = new LevelChunk[9];
        for (int i = 0; i < 9; i++) around[i] = i == 4 ? chunk : mc.level.getChunkSource().getChunk(chunk.getPos().x + i % 3 - 1, chunk.getPos().z + i / 3 - 1, ChunkStatus.FULL, false);
        for (LevelChunk beside : around) if (beside == null) return null;
        int bottom = mc.level.getMinY(), wx = chunk.getPos().getMinBlockX(), wz = chunk.getPos().getMinBlockZ();
        HoleFinder.Cells cells = (x, y, z) -> {
            LevelChunk in = around[((z >> 4) + 1) * 3 + (x >> 4) + 1];
            // Ground that was held back comes as air, and some servers mix made-up air into the rock. Neither is a hole.
            if (masked.hides(y + bottom) || masked.air() && masked.fakes(y + bottom)) return HoleFinder.UNKNOWN;
            LevelChunkSection s = in.getSections()[y >> 4];
            return s.hasOnlyAir() ? HoleFinder.OPEN : kind(s.getBlockState(x & 15, y & 15, z & 15).getBlock());
        };
        List<Found> out = new ArrayList<>();
        for (Hole h : HoleFinder.find(cells, chunk.getHeight())) {
            Block wall = mc.level.getBlockState(new BlockPos(wx + h.x0() - 1, h.y1() + bottom, wz + h.z0())).getBlock();
            out.add(new Found(wx + h.x0(), h.y0() + bottom, wz + h.z0(), wx + h.x1(), h.y1() + bottom, wz + h.z1(), h.size(), h.depth(), h.covered(), h.flooded(), BuiltInRegistries.BLOCK.getKey(wall).getPath(), null));
        }
        fills(around, report, bottom, wx, wz, chunk.getHeight(), out);
        return out;
    }

    private static void fills(LevelChunk[] around, ChunkReport report, int bottom, int wx, int wz, int height, List<Found> out) {
        Masking.Summary masked = report.masked;
        FillFinder.Cells cells = (x, y, z) -> {
            // Where only shapes are sent, everything looks like the same rock.
            if (masked.hides(y + bottom) || masked.covers(y + bottom)) return null;
            LevelChunkSection s = around[((z >> 4) + 1) * 3 + (x >> 4) + 1].getSections()[y >> 4];
            return s.hasOnlyAir() ? null : FILLS.computeIfAbsent(s.getBlockState(x & 15, y & 15, z & 15).getBlock(), b -> Optional.ofNullable(FillFinder.Kind.of(BuiltInRegistries.BLOCK.getKey(b).toString()))).orElse(null);
        };
        if (report.obfuscated) cells = FillFinder.without(cells, FillFinder.strewn(cells, bottom, Math.min(height, masked.faked())));
        for (FillFinder.Fill f : FillFinder.find(cells, bottom, height)) out.add(new Found(wx + f.x0(), f.y0() + bottom, wz + f.z0(), wx + f.x1(), f.y1() + bottom, wz + f.z1(), f.size(), f.depth(), false, false, "", f.words()));
    }

    private void gather() {
        Vec3 at = mc.player.position();
        found = watch.all().stream().filter(f -> f.filling != null ? filled.get() && f.depth >= filledLeast.i() && f.far(at) < distance.get() : f.depth >= least.i() && Math.max(f.x1 - f.x0, f.z1 - f.z0) < widest.i() && show.has(f.flooded ? FLOODED : f.covered ? COVERED : OPEN) && f.far(at) < distance.get() && !(built.get() && part(f)))
            .sorted(Comparator.comparingDouble(f -> f.far(at))).limit(MOST).toList();
    }

    /** Whether a structure brought its walls. */
    private static boolean part(Found f) {
        ChunkReport r = UnityClient.get().world.report(f.x0 >> 4, f.z0 >> 4);
        if (r == null) return false;
        for (Structures s : r.structures) if (s.explains(f.wall)) return true;
        return false;
    }

    private int color(Found f) {
        return f.filling != null ? plug.argb() : f.covered ? lid.argb() : color.argb();
    }

    private void draw(WorldCanvas c) {
        c.throughWalls(true);
        for (Found f : found) {
            int own = color(f);
            AABB box = f.box().deflate(0.02);
            // Strongest at the top, where one goes in.
            c.fill(box, Theme.fade(own, fill.f() / 400), Theme.fade(own, fill.f() / 100));
            c.edges(box, width.f(), own);
        }
        if (!tracer.get() || found.isEmpty()) return;
        Found f = found.getFirst();
        c.tracer((f.x0 + f.x1 + 1) / 2.0, f.y1 + 1, (f.z0 + f.z1 + 1) / 2.0, 1.25f, color(f), 0.8f);
    }

    /** Whether holes that were filled in are marked here. */
    public boolean showsFilled() {
        return isEnabled() && filled.get();
    }

    /** What's marked now, the nearest first. */
    public List<Found> found() {
        return isEnabled() ? found : List.of();
    }

    @Override
    protected void onEnable() {
        watch.restart();
    }

    @Override
    protected void onDisable() {
        watch.clear();
        found = List.of();
    }

    @Override
    public String status() {
        return found.isEmpty() ? null : String.valueOf(found.size());
    }
}
