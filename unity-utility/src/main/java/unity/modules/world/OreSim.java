package unity.modules.world;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import unity.UnityClient;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.BoolSetting;
import unity.setting.NumberSetting;
import unity.world.seed.OreLayer;
import unity.world.seed.OreLayer.Kind;

/** Uses the existing seed worker. Only nearby loaded chunks are queried on the client thread. */
@ModuleInfo(id="ore-sim", name="Ore Sim", category=Category.WORLD, icon="gem", since="2.6.1",
    description="Predicts original ore locations from a full world seed. Enable Seed Compare first. Blocks may have changed.")
public final class OreSim extends Module {
    private final NumberSetting range = add(new NumberSetting("Range", "Maximum distance to predicted blocks.", 32, 8, 64, 4, " m"));
    private final BoolSetting[] selected = new BoolSetting[Kind.values().length];
    private static final Kind[] KINDS = Kind.values();
    private record Mark(BlockPos pos, Kind kind, double distance) {}
    private final PriorityQueue<Mark> nearby = new PriorityQueue<>(Comparator.comparingDouble(Mark::distance).reversed());
    private int ticks;

    public OreSim() {
        for (Kind k : KINDS) selected[k.ordinal()] = add(new BoolSetting(k.label,
            "Show predicted " + k.label.toLowerCase(Locale.ROOT) + " blocks.", k == Kind.DIAMOND));
        on(Events.WorldChange.class, e -> nearby.clear());
        on(Events.Tick.class, e -> {
            if (++ticks % 10 == 0) update();
        });
        on(Events.WorldRender.class, e -> {
            if (nearby.isEmpty() || !compare().oreReady() || mc.level == null) return;
            var canvas = e.canvas();
            canvas.throughWalls(true);
            for (Mark m : nearby) canvas.edges(new AABB(m.pos).inflate(0.01), 1.5f, m.kind.color);
        });
    }

    private SeedCompare compare() { return UnityClient.get().modules.get(SeedCompare.class); }

    private void update() {
        nearby.clear();
        if (mc.player == null || mc.level == null) return;
        SeedCompare source = compare();
        if (!source.oreReady()) return;
        var at = mc.player.position();
        int r = range.get().intValue();
        int cx = mc.player.getBlockX(), cz = mc.player.getBlockZ();
        for (int x = (cx-r) >> 4; x <= (cx+r) >> 4; x++) {
            for (int z = (cz-r) >> 4; z <= (cz+r) >> 4; z++) {
                OreLayer layer = source.predictions(x, z);
                if (layer == null || !mc.level.hasChunk(x, z)) continue;
                for (int cell : layer.cells()) {
                    int type = cell >>> 24;
                    if (!selected[type].get()) continue;
                    int y = layer.y(cell);
                    if (Math.abs(y + 0.5 - at.y) > r) continue;
                    BlockPos pos = new BlockPos(x * 16 + (cell & 15), y, z * 16 + ((cell >> 4) & 15));
                    double distance = pos.distToCenterSqr(at);
                    if (distance > r*r || (nearby.size() == 128 && distance >= nearby.peek().distance)) continue;
                    if (!mc.level.getBlockState(pos).canOcclude()) continue;
                    if (nearby.size() == 128) nearby.poll();
                    nearby.add(new Mark(pos, KINDS[type], distance));
                }
            }
        }
    }

    @Override protected void onDisable() { nearby.clear(); }
    @Override public String status() {
        if (!compare().isEnabled()) return "Enable Seed Compare";
        return compare().oreReady() ? nearby.size() + " predicted" : "Waiting for matching seed";
    }
}
