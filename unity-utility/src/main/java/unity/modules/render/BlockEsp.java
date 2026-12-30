package unity.modules.render;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.core.Keybind;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.WorldCanvas;
import unity.setting.*;
import unity.utils.ChunkWatch;
import unity.utils.Real;
import unity.world.WorldIntel;
import unity.world.analysis.BlockTraits;
import unity.world.analysis.BlockTraits.Traits;
import unity.world.analysis.ChunkReport;

/**
 * Marks blocks you choose in the chunks the server has sent. A server that hides its ores sends made-up ones inside
 * the rock; there only ore and rock next to something open is marked, which such servers leave as it is.
 */
@ModuleInfo(id = "block-esp", name = "Block ESP", category = Category.RENDER, icon = "blocks", since = "1.8", description = "Boxes around any blocks you pick, through walls, in every chunk you've received. Look at a block and press the key to add it.")
public final class BlockEsp extends Module {
    public enum Paint { OWN, ONE }

    private static final int MOST = 500, PER_CHUNK = 2000;

    private final BlocksSetting blocks = add(new BlocksSetting("Blocks", "What to look for. Click one to take it out.", List.of("minecraft:beacon", "minecraft:enchanting_table", "minecraft:anvil", "minecraft:nether_portal")));
    private final ModeSetting<Paint> paint = add(new ModeSetting<>("Colours", "Own: each block in the colour it has on a map. One: all in the same.", Paint.OWN));
    private final ColorSetting color = add(Setting.when(() -> paint.get() == Paint.ONE, new ColorSetting("Colour", "Of all of them.", 0xFF7DA2FF)));
    private final NumberSetting distance = add(new NumberSetting("Distance", "How far away they're marked. What the server hasn't sent can't be.", 128, 8, 512, 8, " m"));
    private final NumberSetting width = add(new NumberSetting("Line width", "In pixels on a 1080p screen.", 1.5, 1, 5, 0.5, " px"));
    private final NumberSetting fill = add(new NumberSetting("Fill", "How solid the boxes look. 0 leaves only their edges.", 20, 0, 80, 5, "%"));
    private final BoolSetting tracers = add(new BoolSetting("Tracers", "Thin lines to the nearest ones.", false));
    private final NumberSetting lines = add(Setting.when(tracers::get, new NumberSetting("Most tracers", "Only this many of the nearest get a line.", 5, 1, 50, 1, "")));

    public record Found(BlockPos pos, Block block) {}

    private final ChunkWatch<Found> watch = new ChunkWatch<>(this::look, true);
    private final Map<Block, Integer> colors = new HashMap<>();
    private Set<String> chosen = Set.of();
    private Set<Block> wanted = Set.of();
    /** Whether any of them is something a server may swap for something else. */
    private boolean buried, told;
    private List<Found> found = List.of();
    private int all, clock;

    public BlockEsp() {
        add(new KeySetting("Pick key", "Adds the block you look at, or takes it out again.", Keybind.NONE, this::pick));
        on(Events.WorldChange.class, e -> {
            watch.clear();
            found = List.of();
            told = false;
        });
        on(Events.ChunkLoad.class, watch::on);
        on(Events.ChunkUnload.class, watch::on);
        on(Events.BlockChange.class, watch::on);
        on(Events.Tick.class, e -> {
            if (!chosen.equals(blocks.get())) choose();
            watch.tick();
            if (clock++ % 10 == 0) gather();
        });
        on(Events.WorldRender.class, e -> draw(e.canvas()));
    }

    /** Called once every module exists: whether the ores here are real comes from the chunk reports. */
    public void connect(WorldIntel world) {
        world.user(() -> isEnabled() && buried);
    }

    private void choose() {
        chosen = blocks.get();
        Set<Block> next = new HashSet<>();
        buried = false;
        for (String id : chosen) BuiltInRegistries.BLOCK.getOptional(Identifier.parse(id)).ifPresent(next::add);
        for (Block b : next) buried |= swapped(b);
        wanted = next;
        watch.restart();
    }

    private static boolean swapped(Block b) {
        Traits t = BlockTraits.of(BuiltInRegistries.BLOCK.getKey(b).toString());
        return t.ore() != null || t.host() || BuiltInRegistries.BLOCK.getKey(b).getPath().equals("ancient_debris");
    }

    /** Adds what you look at, or takes it out. */
    private void pick() {
        if (mc.player == null || mc.level == null) return;
        HitResult hit = mc.player.pick(64, 0, false);
        if (!(hit instanceof BlockHitResult at) || hit.getType() == HitResult.Type.MISS) return;
        Block b = mc.level.getBlockState(at.getBlockPos()).getBlock();
        boolean in = blocks.toggle(BuiltInRegistries.BLOCK.getKey(b).toString());
        UnityClient.get().config.markDirty();
        UnityClient.get().notifications.post(NotificationManager.Type.INFO, b.getName().getString(), in ? "Block ESP looks for it now" : "Block ESP doesn't look for it any more");
    }

    private List<Found> look(LevelChunk chunk) {
        boolean open = false;
        ChunkReport report = null;
        if (buried) {
            report = UnityClient.get().world.report(chunk.getPos().x, chunk.getPos().z);
            // Until it's clear whether the ores here are real, nothing is claimed.
            if (report == null) return null;
            open = report.obfuscated;
            if (open && !told) {
                told = true;
                UnityClient.get().notifications.post(NotificationManager.Type.INFO, "This server hides its ores", "Block ESP only marks ore and rock next to something open");
            }
        }
        List<Found> out = new ArrayList<>();
        for (int s = 0; s < chunk.getSections().length && out.size() < PER_CHUNK; s++) {
            LevelChunkSection section = chunk.getSection(s);
            if (section.hasOnlyAir() || !section.maybeHas(b -> wanted.contains(b.getBlock()))) continue;
            int bottom = chunk.getSectionYFromSectionIndex(s) * 16;
            for (int i = 0; i < 4096; i++) {
                BlockState state = section.getBlockState(i & 15, i >> 8, i >> 4 & 15);
                if (!wanted.contains(state.getBlock())) continue;
                BlockPos p = new BlockPos(chunk.getPos().getMinBlockX() + (i & 15), bottom + (i >> 8), chunk.getPos().getMinBlockZ() + (i >> 4 & 15));
                if (!open || !swapped(state.getBlock()) || Real.exposed(mc.level, report, p)) out.add(new Found(p, state.getBlock()));
            }
        }
        return out;
    }

    private void gather() {
        Vec3 at = mc.player.position();
        double max = distance.get() * distance.get();
        List<Found> near = new ArrayList<>(watch.all());
        near.removeIf(f -> f.pos.distToCenterSqr(at) > max);
        near.sort(Comparator.comparingDouble(f -> f.pos.distToCenterSqr(at)));
        all = near.size();
        found = near.size() > MOST ? List.copyOf(near.subList(0, MOST)) : near;
    }

    private int color(Block b) {
        if (paint.get() == Paint.ONE) return color.argb();
        return colors.computeIfAbsent(b, k -> bright(k.defaultMapColor().col));
    }

    /** Dark ones wouldn't be seen in the dark, nor black ones at all. */
    private static int bright(int rgb) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255, most = Math.max(r, Math.max(g, b));
        if (most == 0) return 0xFFB49CFF;
        double k = most < 210 ? 210.0 / most : 1;
        return 0xFF000000 | (int) (r * k) << 16 | (int) (g * k) << 8 | (int) (b * k);
    }

    private void draw(WorldCanvas c) {
        c.throughWalls(true);
        for (Found f : found) {
            int own = color(f.block);
            AABB box = new AABB(f.pos).inflate(0.003);
            if (fill.i() > 0) c.fill(box, Theme.fade(own, fill.f() / 100), Theme.fade(own, fill.f() / 200));
            c.edges(box, width.f(), own);
        }
        if (!tracers.get()) return;
        for (int i = 0; i < Math.min(lines.i(), found.size()); i++) {
            Vec3 to = Vec3.atCenterOf(found.get(i).pos);
            c.tracer(to.x, to.y, to.z, 1, color(found.get(i).block), 0.7f);
        }
    }

    /** What's marked now, the nearest first. */
    public List<Found> found() {
        return isEnabled() ? found : List.of();
    }

    @Override
    protected void onEnable() {
        choose();
    }

    @Override
    protected void onDisable() {
        watch.clear();
        found = List.of();
        all = 0;
    }

    @Override
    public String status() {
        return all == 0 ? null : all > MOST ? MOST + " of " + all : String.valueOf(all);
    }
}
