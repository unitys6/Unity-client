package unity.modules.world;

import java.util.*;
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
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import unity.utils.ChunkSweep;
import unity.utils.Real;
import unity.world.analysis.ChunkReport;
import unity.world.mapping.LightMesh;
import unity.world.underground.LitSpace;
import unity.world.underground.UndergroundAnalyzer;
import unity.world.underground.UndergroundIntel;

/**
 * The light the server sent underground: where it starts, at a block that glows or at one it didn't send, and
 * the caves it fills. Light only gets through open space, so their shape shows even where their blocks don't.
 */
@ModuleInfo(id = "light-debug", name = "Light Debug", category = Category.WORLD, icon = "zap", since = "1.6", description = "Shows the light under the ground: the lit caves in their real shape, and the torch or lamp it comes from, also when the server left those blocks out.")
public final class LightDebug extends Module {
    private static final int MOST = 400, DAY = 0xFFBFD8FF;
    /** A hidden light that says less than this about a player is most likely lava or lichen. */
    private static final float TELLING = 0.5f;
    private final NumberSetting distance = add(new NumberSetting("Distance", "How far around you it's shown. How deep it lies doesn't matter.", 96, 16, 256, 16, " m"));
    private final NumberSetting ceiling = add(new NumberSetting("Maximum Y", "Highest lamp or light peak to mark. Cave shading stays separate.", 320, -64, 320, 1, ""));
    private final NumberSetting least = add(new NumberSetting("Least light", "Weaker light is left out.", 10, 1, 15, 1, ""));
    private final BoolSetting nature = add(new BoolSetting("Also nature's", "Fainter boxes on lava, glow lichen and the like, and on lights in trial chambers, mineshafts and ancient cities.", true));
    private final BoolSetting caves = add(new BoolSetting("Caves", "The caves that light reaches, seen through the ground. Gold where the light is somebody's, blue-green where it's lava and the like.", true));
    private final NumberSetting strength = add(Setting.when(caves::get, new NumberSetting("Cave strength", "How clearly the caves show.", 100, 10, 100, 5, "%")));
    private final ColorSetting ownColor = add(Setting.when(caves::get, new ColorSetting("Somebody's cave colour", "Of caves, rooms and tunnels with somebody's torches or lamps.", 0xFFFFA51F)));
    private final ColorSetting caveColor = add(Setting.when(caves::get, new ColorSetting("Cave colour", "Of caves that nature lights.", 0xFF2FD9D0)));
    private final BoolSetting maps = add(new BoolSetting("On the maps", "Draws the lit caves on the Cave Map, the Radar's caves and the Underground Map too.", true));
    private final ColorSetting color = add(new ColorSetting("Colour", "Of lights whose block was sent.", 0xFFFFE08A));
    private final ColorSetting lost = add(new ColorSetting("Hidden colour", "Of lights without their block.", 0xFFFF8FC7));
    private final ChunkSweep<Light> sweep = new ChunkSweep<>(this::look);
    private final LightCaves shapes = new LightCaves();
    private List<Light> shown = List.of();
    private int clock;
    /** When light data was last seen anywhere. */
    private int lit;

    /** @param natural it can be the world's own: lava and the like, or a structure close by */
    public record Light(BlockPos pos, int level, boolean hidden, boolean natural) {}

    public LightDebug() {
        on(Events.WorldChange.class, e -> {
            sweep.clear();
            shapes.clear();
            shown = List.of();
        });
        on(Events.Tick.class, e -> {
            sweep.tick(distance.i());
            if (++clock % 10 != 0) return;
            if (caves.get() || maps.get()) {
                List<int[]> lamps = sweep.all().stream().filter(l -> !l.natural).sorted(Comparator.comparing(Light::pos)).map(l -> new int[] {l.pos.getX(), l.pos.getY(), l.pos.getZ()}).toList();
                shapes.update(mc.gameRenderer.getMainCamera().position(), distance.i(), lamps, nature.get(), new LightMesh.Colors(ownColor.argb(), caveColor.argb(), DAY));
            } else shapes.clear();
            Vec3 at = mc.player.position();
            shown = sweep.all().stream().filter(l -> l.pos.getY() <= ceiling.i() && Math.hypot(l.pos.getX() + 0.5 - at.x, l.pos.getZ() + 0.5 - at.z) < distance.get()).sorted(Comparator.comparing(Light::natural).thenComparingDouble(l -> l.pos.distToCenterSqr(at))).limit(MOST).toList();
        });
        on(Events.WorldRender.class, e -> {
            var c = e.canvas();
            if (caves.get()) shapes.draw(c.camera(), strength.f() / 100);
            c.throughWalls(true);
            for (Light l : shown) {
                AABB box = new AABB(l.pos).inflate(0.02);
                int own = l.hidden ? lost.argb() : color.argb();
                if (l.natural) own = Theme.fade(own, 0.4f);
                else c.fill(box, Theme.fade(own, l.level / 50f), Theme.fade(own, l.level / 100f));
                if (l.hidden) c.corners(box, 0.35f, 1.75f, own);
                else c.edges(box, 1.5f, own);
            }
        });
    }

    private List<Light> look(LevelChunk chunk) {
        List<Light> out = new ArrayList<>();
        boolean blind = true;
        ChunkReport report = UnityClient.get().world.report(chunk.getPos().x, chunk.getPos().z);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        UndergroundAnalyzer.Levels levels = (x, y, z) -> {
            DataLayer there = light(x >> 4, y >> 4, z >> 4);
            // Without the chunk next door there's no telling whether the light comes from there. It's looked at again soon.
            if (there == null) return x >> 4 == chunk.getPos().x && z >> 4 == chunk.getPos().z ? 0 : 16;
            return there.get(x & 15, y & 15, z & 15);
        };
        String dimension = UnityClient.get().session.dimension();
        for (int s = 0; s < chunk.getSections().length; s++) {
            int sy = chunk.getSectionYFromSectionIndex(s);
            DataLayer data = light(chunk.getPos().x, sy, chunk.getPos().z);
            // Some servers send the blocks without their light. A torch is a torch all the same.
            blocks(chunk, report, s, sy, data, out);
            if (data == null || data.isEmpty()) continue;
            blind = false;
            for (int i = 0; i < 4096; i++) {
                int x = i & 15, y = i >> 8, z = i >> 4 & 15, n = data.get(x, y, z);
                if (n < least.i()) continue;
                p.set(chunk.getPos().getMinBlockX() + x, sy * 16 + y, chunk.getPos().getMinBlockZ() + z);
                if (p.getY() >= chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z)) continue;
                var state = chunk.getBlockState(p);
                boolean hidden = state.getLightEmission() == 0;
                if (!hidden && !state.is(Blocks.LAVA)) continue;
                // Of a lake of lava one block is enough. Lamps side by side each count.
                if ((hidden || state.is(Blocks.LAVA)) && (!peak(data, x, y, z, n) || brighter(levels, p, n))) continue;
                boolean natural = report != null && report.lit(p.getY()) || (hidden ? UndergroundAnalyzer.telling(dimension, levels, p.getX(), p.getY(), p.getZ()) < TELLING : natural(state.getBlock()));
                if (natural && !nature.get()) continue;
                add(out, new Light(p.immutable(), n, hidden, natural));
            }
        }
        if (!blind) lit = clock;
        return out;
    }

    /** A cave full of lichen must not leave out the lamps further up: nature's lights only get half the room. */
    private static void add(List<Light> out, Light light) {
        if (out.size() < (light.natural ? MOST / 2 : MOST)) out.add(light);
    }

    /** The lamps, torches and the like of a section whose blocks were sent. Lava is left to its light: a lake of it is one place. */
    private void blocks(LevelChunk chunk, ChunkReport report, int index, int sy, DataLayer data, List<Light> out) {
        LevelChunkSection section = chunk.getSection(index);
        if (section.hasOnlyAir() || !section.maybeHas(state -> state.getLightEmission() >= least.i())) return;
        for (int i = 0; i < 4096; i++) {
            int x = i & 15, y = i >> 8, z = i >> 4 & 15;
            BlockState state = section.getBlockState(x, y, z);
            int bright = state.getLightEmission();
            if (bright < least.i() || state.is(Blocks.LAVA) && data != null && !data.isEmpty()) continue;
            BlockPos p = new BlockPos(chunk.getPos().getMinBlockX() + x, sy * 16 + y, chunk.getPos().getMinBlockZ() + z);
            // Glowstone a server makes up to hide its ores gives no light, and touches nothing open.
            if (data != null && !data.isEmpty() ? data.get(x, y, z) == 0 : report == null || !Real.block(chunk, report, p, state)) continue;
            if (p.getY() >= chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z)) continue;
            boolean natural = natural(state.getBlock()) || report != null && report.lit(p.getY());
            if (!natural || nature.get()) add(out, new Light(p, bright, false, natural));
        }
    }

    /** Whether the server doesn't seem to send any light down there, as far as was looked. */
    private boolean dark() {
        return clock > 200 && clock - lit > 200;
    }

    /** The light from blocks in a section, or null as long as it isn't known. In ground that was held back that's what the server sent, not what Minecraft made of it. */
    private DataLayer light(int cx, int sy, int cz) {
        if (!UnityClient.get().underground.lightSent(cx, sy, cz)) return null;
        LitSpace sent = UnityClient.get().underground.light(cx, cz);
        if (sent != null && sy * 16 <= sent.top && sy * 16 >= sent.minY) {
            byte[] levels = sent.lamps(sy - (sent.minY >> 4));
            return levels == null ? null : levels.length == 0 ? new DataLayer() : new DataLayer(levels);
        }
        // Asked for a single place, Minecraft calls it dark wherever a section came without blocks. The data is there all the same.
        return mc.level.getLightEngine().getLayerListener(LightLayer.BLOCK).getDataLayerData(SectionPos.of(cx, sy, cz));
    }

    /** Whether nothing around is brighter. Of several equally bright ones in a row, only the first is a peak. */
    private static boolean peak(DataLayer d, int x, int y, int z, int n) {
        return (x == 0 || d.get(x - 1, y, z) < n) && (x == 15 || d.get(x + 1, y, z) <= n) && (y == 0 || d.get(x, y - 1, z) < n) && (y == 15 || d.get(x, y + 1, z) <= n) && (z == 0 || d.get(x, y, z - 1) < n) && (z == 15 || d.get(x, y, z + 1) <= n);
    }

    /** The light at the edge of a section can come from the one next to it. */
    private static boolean brighter(UndergroundAnalyzer.Levels levels, BlockPos p, int n) {
        for (var d : net.minecraft.core.Direction.values()) {
            int there = levels.at(p.getX() + d.getStepX(), p.getY() + d.getStepY(), p.getZ() + d.getStepZ());
            if (there > n || there == n && d.getAxisDirection() == net.minecraft.core.Direction.AxisDirection.NEGATIVE) return true;
        }
        return false;
    }

    private static boolean natural(Block b) {
        return b == Blocks.LAVA || b == Blocks.END_GATEWAY || b == Blocks.END_PORTAL || b == Blocks.GLOW_LICHEN || b == Blocks.CAVE_VINES || b == Blocks.CAVE_VINES_PLANT || b == Blocks.MAGMA_BLOCK || b == Blocks.FIRE || b == Blocks.SOUL_FIRE || b == Blocks.SEA_PICKLE || b == Blocks.GLOWSTONE && mc.level.dimension() == net.minecraft.world.level.Level.NETHER
            || b == Blocks.SHROOMLIGHT || b == Blocks.SCULK_CATALYST || b == Blocks.SCULK_SENSOR || b == Blocks.BROWN_MUSHROOM || b == Blocks.AMETHYST_CLUSTER || b == Blocks.LARGE_AMETHYST_BUD || b == Blocks.MEDIUM_AMETHYST_BUD || b == Blocks.SMALL_AMETHYST_BUD;
    }

    /** Has the light kept for every chunk while something here shows it. */
    public void connect(UndergroundIntel underground) {
        underground.lightUser(() -> isEnabled() && (caves.get() || maps.get()));
    }

    /** Whether the maps show the lit caves as well. */
    public boolean mapped() {
        return isEnabled() && maps.get();
    }

    /** The cells of a chunk that somebody's light reaches, counted from the bottom of the world; or null. */
    public BitSet somebodys(int cx, int cz) {
        return shapes.somebodys(cx, cz);
    }

    /** Blocks of lit cave: all of them, those lit by somebody's light, those that weren't sent. Then faces, and the last rebuild's milliseconds. */
    public double[] caves() {
        return shapes.measures();
    }

    /** What's shown now, the nearest first. */
    public List<Light> shown() {
        return shown;
    }

    @Override
    protected void onDisable() {
        sweep.clear();
        shapes.clear();
        shown = List.of();
    }

    @Override
    public String status() {
        return (shown.isEmpty() ? "none in range" : String.valueOf(shown.size())) + (dark() ? ", no light data sent" : "");
    }
}
