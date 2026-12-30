package unity.modules.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BuddingAmethystBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import unity.UnityClient;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.WorldCanvas;
import unity.rendering.WorldLabels;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;
import unity.world.analysis.ChunkReport;
import unity.utils.ChunkSweep;
import unity.world.growth.Exposure;

/**
 * Marks geodes whose crystals have grown. A new geode has a full crystal on a tenth of its sides at most. The others
 * take hours, and only while a player is near, so a geode full of them says that somebody lives or waits close by.
 */
@ModuleInfo(id = "amethyst-finder", name = "Amethyst Finder", category = Category.WORLD, icon = "gem", since = "2.3", enabled = true, description = "Marks amethyst that has grown. It only grows while somebody is near, and takes hours, so a base may be close.")
public final class AmethystFinder extends Module {
    /** Budding blocks this close together are one geode, and so many of its sides have to be open to say anything. */
    private static final int TOGETHER = 6, SIDES = 5;
    private static final int MOST = 24, NAMED = 6, CRYSTALS = 400, FULL = 4;

    private final NumberSetting distance = add(new NumberSetting("Distance", "How far away they're marked. What the server hasn't sent can't be.", 192, 32, 512, 16, " m"));
    private final NumberSetting least = add(new NumberSetting("Grown", "How many of its sides need a full crystal. New ones have a tenth at most, and 60% takes about three hours.", 60, 20, 100, 5, "%"));
    private final BoolSetting young = add(new BoolSetting("Young geodes", "Also outline geodes below the growth threshold. Only mature ones send alerts.", false));
    private final BoolSetting crystals = add(new BoolSetting("Each crystal", "A small box around every full crystal nearby.", true));
    private final BoolSetting labels = add(new BoolSetting("Labels", "How much of it has grown and how far away it is.", true));
    private final ColorSetting color = add(new ColorSetting("Colour", "Of the marks.", 0xFFC79BFF));
    private final NumberSetting near = add(Setting.when(crystals::get, new NumberSetting("Crystals up to", "Further away only the geode itself is marked.", 64, 16, 128, 8, " m")));
    private final BoolSetting notify = add(new BoolSetting("Notify", "Says when one turns up.", true));

    /** An open side of a budding block: the cell beside it, and how far the crystal in it is, 0 for none to 4 for a full one. */
    private record Side(BlockPos bud, BlockPos at, int stage) {}

    /** @param sides open sides of its budding blocks @param full the cells of full crystals */
    public record Geode(AABB box, int sides, List<BlockPos> full) {
        public int grown() {
            return 100 * full.size() / sides;
        }

        Vec3 middle() {
            return box.getCenter();
        }
    }

    private final ChunkSweep<Side> sweep = new ChunkSweep<>(this::look);
    private final Set<Long> told = new HashSet<>();
    private List<Geode> geodes = List.of();
    private int clock;

    public AmethystFinder() {
        on(Events.WorldChange.class, e -> {
            sweep.clear();
            geodes = List.of();
            told.clear();
        });
        on(Events.Tick.class, e -> {
            sweep.tick(distance.i());
            if (++clock % 20 == 0) gather();
        });
        on(Events.WorldRender.class, e -> draw(e.canvas()));
        on(Events.HudRender.class, e -> {
            if (labels.get()) for (Geode g : geodes.subList(0, Math.min(NAMED, geodes.size()))) {
                Vec3 at = g.middle();
                e.labels().add("amethyst " + Math.round(at.x) + " " + Math.round(at.z), at.x, g.box.maxY + 1.2, at.z, (g.grown() >= least.get() ? "Grown amethyst " : "Amethyst ") + g.full.size() + "/" + g.sides, loaded(g), color.argb(), WorldLabels.Mark.DIAMOND, 0.9f, 1);
            }
        });
    }

    /** Empty while a chunk beside is missing: its sides there can't be told, and it's looked at again soon. */
    private List<Side> look(LevelChunk chunk) {
        List<Side> out = new ArrayList<>();
        for (int s = 0; s < chunk.getSections().length; s++) {
            LevelChunkSection section = chunk.getSection(s);
            if (section.hasOnlyAir() || !section.maybeHas(b -> b.is(Blocks.BUDDING_AMETHYST))) continue;
            int bottom = chunk.getSectionYFromSectionIndex(s) * 16;
            for (int i = 0; i < 4096; i++) {
                if (!section.getBlockState(i & 15, i >> 8, i >> 4 & 15).is(Blocks.BUDDING_AMETHYST)) continue;
                BlockPos bud = new BlockPos(chunk.getPos().getMinBlockX() + (i & 15), bottom + (i >> 8), chunk.getPos().getMinBlockZ() + (i >> 4 & 15));
                for (Direction d : Direction.values()) {
                    BlockPos at = bud.relative(d);
                    if (!mc.level.getChunkSource().hasChunk(at.getX() >> 4, at.getZ() >> 4)) continue;
                    BlockState state = mc.level.getBlockState(at);
                    int stage = stage(state.getBlock());
                    if (stage > 0 ? state.getValue(AmethystClusterBlock.FACING) == d : BuddingAmethystBlock.canClusterGrowAtState(state)) out.add(new Side(bud, at, stage));
                }
            }
        }
        return out;
    }

    private static int stage(Block b) {
        return b == Blocks.SMALL_AMETHYST_BUD ? 1 : b == Blocks.MEDIUM_AMETHYST_BUD ? 2 : b == Blocks.LARGE_AMETHYST_BUD ? 3 : b == Blocks.AMETHYST_CLUSTER ? FULL : 0;
    }

    private void gather() {
        Vec3 me = mc.player.position();
        List<Geode> all = geodes(sweep.all());
        geodes = all.stream().filter(g -> (young.get() || g.grown() >= least.get()) && g.middle().distanceTo(me) < distance.get()).sorted(Comparator.comparingDouble(g -> g.middle().distanceToSqr(me))).limit(MOST).toList();
        if (notify.get()) for (Geode g : geodes) {
            if (g.grown() < least.get()) continue;
            Vec3 at = g.middle();
            if (told.stream().anyMatch(t -> Math.abs(BlockPos.getX(t) - at.x) < 24 && Math.abs(BlockPos.getZ(t) - at.z) < 24)) continue;
            told.add(BlockPos.containing(at).asLong());
            String loaded = loaded(g);
            UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "Grown amethyst at " + (int) Math.floor(at.x) + ", " + (int) Math.floor(at.y) + ", " + (int) Math.floor(at.z),
                g.full.size() + " of " + g.sides + " sides have full crystals" + (loaded.isEmpty() ? "" : ": " + loaded), color.argb(), 0);
        }
    }

    private static List<Geode> geodes(List<Side> sides) {
        List<Side> left = new ArrayList<>(sides);
        List<Geode> out = new ArrayList<>();
        while (!left.isEmpty()) {
            List<Side> one = new ArrayList<>(List.of(left.removeLast()));
            for (int i = 0; i < one.size(); i++) {
                BlockPos a = one.get(i).bud;
                for (var it = left.iterator(); it.hasNext(); ) {
                    Side s = it.next();
                    if (Math.abs(s.bud.getX() - a.getX()) > TOGETHER || Math.abs(s.bud.getY() - a.getY()) > TOGETHER || Math.abs(s.bud.getZ() - a.getZ()) > TOGETHER) continue;
                    one.add(s);
                    it.remove();
                }
            }
            if (one.size() < SIDES) continue;
            AABB box = new AABB(one.getFirst().bud);
            List<BlockPos> full = new ArrayList<>();
            for (Side s : one) {
                box = box.minmax(new AABB(s.bud));
                if (s.stage == FULL) full.add(s.at);
            }
            out.add(new Geode(box, one.size(), full));
        }
        return out;
    }

    /** "kept loaded 3 h or more", when the chunk's own clock can tell, else nothing. */
    private static String loaded(Geode g) {
        ChunkReport r = UnityClient.get().world.report((int) Math.floor(g.middle().x) >> 4, (int) Math.floor(g.middle().z) >> 4);
        return r == null || r.exposure.atLeast() < 1200 ? "" : "kept loaded " + Exposure.words(r.exposure.atLeast()) + " or more";
    }

    private void draw(WorldCanvas c) {
        c.throughWalls(true);
        int own = color.argb(), n = 0;
        for (Geode g : geodes) {
            c.corners(g.box.inflate(0.6), 0.25f, 2, own);
            c.fill(g.box.inflate(0.6), Theme.fade(own, 0.07f), Theme.fade(own, 0.03f));
            if (!crystals.get() || g.middle().distanceTo(mc.player.position()) > near.get()) continue;
            for (BlockPos p : g.full) {
                if (n++ >= CRYSTALS) break;
                AABB box = new AABB(p).deflate(0.2);
                c.fill(box, Theme.fade(own, 0.4f), Theme.fade(own, 0.22f));
                c.edges(box, 1.25f, Theme.mix(own, 0xFFFFFFFF, 0.3f));
            }
        }
    }

    /** What's marked now, the nearest first. */
    public List<Geode> geodes() {
        return geodes;
    }

    @Override
    protected void onDisable() {
        sweep.clear();
        geodes = List.of();
    }

    @Override
    public String status() {
        return geodes.isEmpty() ? null : String.valueOf(geodes.size());
    }
}
