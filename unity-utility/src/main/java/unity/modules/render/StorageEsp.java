package unity.modules.render;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.gui.themes.Theme;
import unity.setting.BoolSetting;
import unity.setting.ModeSetting;
import unity.setting.MultiSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;
import unity.rendering.WorldCanvas;
import unity.utils.ChunkSweep;
import unity.world.WorldIntel;
import unity.world.analysis.Structures;
import unity.world.underground.ChunkExtras;

/**
 * Highlights storage in the chunks the server has sent, through walls. Containers it listed without sending their
 * block are marked too, with corners only. "In view" and "Seen" keep to what a ray from your eye has reached.
 */
@ModuleInfo(id = "storage-esp", name = "Storage ESP", category = Category.RENDER, icon = "package", since = "1.6", enabled = true, description = "Lights up chests and other storage in every chunk you've received, whether or not you've seen it, with lines to the nearest.")
public final class StorageEsp extends Module {
    public enum Show { ALL, IN_VIEW, SEEN }

    /** @param kind an index into {@link #KINDS} @param hidden listed by the server without its block */
    public record Container(BlockPos pos, int kind, boolean hidden) {}

    private static final int RAYS_PER_TICK = 48, MOST = 600;
    /** Chambers are below this. More containers in a chunk, or side by side, than either of these are somebody's. */
    private static final int CEILING = 40, MANY = 24, PACKED = 5;
    private static final List<String> KINDS = List.of("Chests", "Barrels", "Ender chests", "Shulker boxes", "Hoppers", "Dispensers", "Furnaces");

    private final MultiSetting kinds = add(new MultiSetting("Storage", "Which containers to highlight.", KINDS, Set.of("Chests", "Barrels", "Ender chests", "Shulker boxes")));
    private final ModeSetting<Show> show = add(new ModeSetting<>("Light up", "All: everything in the chunks you've received. In view: only while you can see it. Seen: once you have, through walls too.", Show.ALL));
    private final NumberSetting distance = add(new NumberSetting("Range", "How far to look. What the server hasn't sent can't be found.", 128, 8, 256, 8, " m"));
    private final NumberSetting width = add(new NumberSetting("Line width", "In pixels on a 1080p screen.", 1.5, 1, 5, 0.5, " px"));
    private final BoolSetting fill = add(new BoolSetting("Fill", "Tints the block as well.", true));
    private final BoolSetting tracers = add(new BoolSetting("Tracers", "Thin lines to the nearest ones.", true));
    private final NumberSetting lines = add(Setting.when(tracers::get, new NumberSetting("Most tracers", "Only this many of the nearest get a line.", 20, 1, 300, 1, "")));
    private final BoolSetting listed = add(new BoolSetting("Data only", "In All mode, show just containers listed without a matching block.", false));
    private final BoolSetting chambers = add(new BoolSetting("Trial chambers too", "Also what stands in trial chambers by nature. Storage packed together in one always shows.", false));
    private final ChunkSweep<Container> sweep = new ChunkSweep<>(StorageEsp::look);
    /** Chosen containers in range, by place; which of them are drawn depends on "Light up". */
    private final Map<BlockPos, Container> nearby = new HashMap<>();
    private final Set<BlockPos> inView = new HashSet<>(), seen = new HashSet<>();
    /** Where rays go. */
    private final List<BlockPos> order = new ArrayList<>();
    /** What's drawn, the nearest first. */
    private List<Container> shown = List.of();
    private int next, clock;

    public StorageEsp() {
        on(Events.WorldChange.class, e -> clear());
        on(Events.Tick.class, e -> {
            sweep.tick(distance.i());
            if (clock % 10 == 0) collect();
            if (show.get() != Show.ALL) look();
            if (clock++ % 10 == 0 || show.get() == Show.IN_VIEW) choose();
        });
        on(Events.WorldRender.class, e -> draw(e.canvas()));
    }

    /** Called once every module exists: where the chambers are comes from the chunk reports. */
    public void connect(WorldIntel world) {
        world.user(() -> isEnabled() && !chambers.get());
    }

    /** The containers of trial chambers, a few to a chunk and none packed together. */
    private Set<BlockPos> theirs(List<Container> all) {
        Map<Long, List<Container>> chunks = new HashMap<>();
        for (Container c : all) if (c.pos.getY() < CEILING) chunks.computeIfAbsent(ChunkPos.asLong(c.pos), k -> new ArrayList<>()).add(c);
        Set<BlockPos> out = new HashSet<>();
        chunks.forEach((key, here) -> {
            if (here.size() > MANY || !UnityClient.get().world.structures(ChunkPos.getX(key), ChunkPos.getZ(key)).contains(Structures.TRIAL_CHAMBER)) return;
            for (Container c : here) {
                if (c.kind == 2 || c.kind == 3 || c.kind == 6) continue;
                long beside = here.stream().filter(o -> Math.abs(o.pos.getX() - c.pos.getX()) <= 2 && Math.abs(o.pos.getY() - c.pos.getY()) <= 2 && Math.abs(o.pos.getZ() - c.pos.getZ()) <= 2).count();
                if (beside < PACKED) out.add(c.pos);
            }
        });
        return out;
    }

    private void draw(WorldCanvas c) {
        c.throughWalls(show.get() != Show.IN_VIEW);
        BaseBlocks bases = UnityClient.get().modules.get(BaseBlocks.class);
        for (Container at : shown) {
            if (bases.shows(at.pos.getX(), at.pos.getY(), at.pos.getZ())) continue;
            int color = color(at.kind);
            AABB box = new AABB(at.pos).deflate(at.kind == 0 || at.kind == 2 ? 0.05 : -0.003);
            if (fill.get()) c.fill(box, Theme.fade(color, 0.2f), Theme.fade(color, 0.1f));
            // Only the corners where nothing but its data was sent.
            if (at.hidden) c.corners(box, 0.35f, width.f(), color);
            else c.edges(box, width.f(), color);
        }
        if (!tracers.get()) return;
        c.throughWalls(true);
        int drawn = 0;
        for (Container at : shown) {
            // Those in a base have theirs from Base Blocks.
            if (bases.shows(at.pos.getX(), at.pos.getY(), at.pos.getZ())) continue;
            if (++drawn > lines.i()) break;
            Vec3 to = Vec3.atCenterOf(at.pos);
            c.tracer(to.x, to.y, to.z, 1, color(at.kind), 0.9f);
        }
    }

    private void collect() {
        nearby.clear();
        order.clear();
        double max = distance.get() * distance.get();
        Vec3 at = mc.player.position();
        List<Container> all = sweep.all();
        Set<BlockPos> theirs = chambers.get() ? Set.of() : theirs(all);
        for (Container c : all) {
            if (theirs.contains(c.pos) || listed.get() && show.get() == Show.ALL && !c.hidden) continue;
            if (!kinds.has(KINDS.get(c.kind)) || c.pos.distToCenterSqr(at) > max) continue;
            if (!c.hidden && mc.level.getBlockEntity(c.pos) == null) continue;
            nearby.put(c.pos, c);
            if (!c.hidden) order.add(c.pos);
        }
        inView.retainAll(nearby.keySet());
        // What's out of range stays remembered; what was broken while in range is forgotten.
        seen.removeIf(pos -> !nearby.containsKey(pos) && pos.distToCenterSqr(at) <= max && mc.level.isLoaded(pos) && mc.level.getBlockEntity(pos) == null);
    }

    /** Sends some of the rays that settle what's in view. */
    private void look() {
        for (int i = 0; i < Math.min(RAYS_PER_TICK, order.size()); i++) {
            BlockPos pos = order.get(next++ % order.size());
            if (visible(pos)) {
                inView.add(pos);
                seen.add(pos);
            } else {
                inView.remove(pos);
            }
        }
    }

    private void choose() {
        Vec3 at = mc.player.position();
        Set<BlockPos> wanted = show.get() == Show.ALL ? nearby.keySet() : show.get() == Show.SEEN ? seen : inView;
        shown = wanted.stream().map(nearby::get).filter(java.util.Objects::nonNull).sorted(Comparator.comparingDouble(c -> c.pos.distToCenterSqr(at))).limit(MOST).toList();
    }

    private static List<Container> look(LevelChunk chunk) {
        List<Container> out = new ArrayList<>();
        for (BlockEntity entity : chunk.getBlockEntities().values()) {
            int kind = kind(entity);
            if (kind >= 0) out.add(new Container(entity.getBlockPos(), kind, false));
        }
        for (ChunkExtras.Orphan o : UnityClient.get().underground.orphans(chunk)) {
            int kind = kind(o.type());
            if (kind >= 0) out.add(new Container(new BlockPos(o.x(), o.y(), o.z()), kind, true));
        }
        return out;
    }

    private static int kind(BlockEntity entity) {
        return switch (entity) {
            case ChestBlockEntity c -> 0;
            case BarrelBlockEntity b -> 1;
            case EnderChestBlockEntity c -> 2;
            case ShulkerBoxBlockEntity s -> 3;
            case HopperBlockEntity h -> 4;
            case DispenserBlockEntity d -> 5;
            case AbstractFurnaceBlockEntity f -> 6;
            default -> -1;
        };
    }

    private static int kind(String type) {
        return switch (type) {
            case "chest", "trapped_chest" -> 0;
            case "barrel" -> 1;
            case "ender_chest" -> 2;
            case "shulker_box" -> 3;
            case "hopper" -> 4;
            case "dispenser", "dropper" -> 5;
            case "furnace", "blast_furnace", "smoker" -> 6;
            default -> -1;
        };
    }

    private static int color(int kind) {
        return new int[] {0xFFF5B83D, 0xFFC98B4A, 0xFFB49CFF, 0xFFFF8FC7, 0xFF8796AD, 0xFF8796AD, 0xFFF1F5FC}[kind];
    }

    /** Whether any of the block's centre or corners (just inside it) can be reached from the eye. */
    private boolean visible(BlockPos pos) {
        Vec3 eye = mc.player.getEyePosition();
        for (int i = 0; i < 9; i++) {
            Vec3 at = i == 8 ? Vec3.atCenterOf(pos) : new Vec3(pos.getX() + ((i & 1) == 0 ? 0.1 : 0.9), pos.getY() + ((i & 2) == 0 ? 0.1 : 0.9), pos.getZ() + ((i & 4) == 0 ? 0.1 : 0.9));
            HitResult hit = mc.level.clip(new ClipContext(eye, at, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
            if (hit.getType() == HitResult.Type.MISS || hit instanceof net.minecraft.world.phys.BlockHitResult b && b.getBlockPos().equals(pos)) return true;
        }
        return false;
    }

    private void clear() {
        sweep.clear();
        shown = List.of();
        nearby.clear();
        inView.clear();
        seen.clear();
        order.clear();
    }

    /** What's highlighted right now, the nearest first. */
    public List<Container> containers() {
        return shown;
    }

    /** How many containers are highlighted right now. */
    public int shown() {
        return shown.size();
    }

    @Override
    public String status() {
        return String.valueOf(shown());
    }

    @Override
    protected void onDisable() {
        clear();
    }
}
