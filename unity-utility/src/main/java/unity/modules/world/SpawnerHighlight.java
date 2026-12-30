package unity.modules.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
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
import unity.setting.*;
import unity.world.underground.ChunkExtras;

/**
 * Marks every spawner in the chunks the server has sent. Some servers send the data of a spawner and hide its block;
 * those are marked too, and say so.
 */
@ModuleInfo(id = "spawner-highlight", name = "Spawner Highlight", category = Category.WORLD, icon = "flame", since = "1.5", enabled = true, description = "Boxes around monster spawners in the chunks you've received, through walls, with the mob each one makes.")
public final class SpawnerHighlight extends Module {
    private static final String SPAWNERS = "Spawners", TRIAL = "Trial spawners", HIDDEN = "Hidden spawners";
    /** Spawners of one kind this close together share a name. */
    private static final int TOGETHER = 12, MOST = 200, SPREAD = 20;

    private final MultiSetting show = add(new MultiSetting("Show", "Hidden ones are those the server listed without sending their block.", List.of(SPAWNERS, TRIAL, HIDDEN), Set.of(SPAWNERS, TRIAL, HIDDEN)));
    private final NumberSetting distance = add(new NumberSetting("Distance", "How far away they're marked. What the server hasn't sent can't be.", 192, 16, 512, 16, " m"));
    private final ColorSetting color = add(new ColorSetting("Colour", "Of ordinary spawners.", 0xFFFF6B4A));
    private final ColorSetting trial = add(Setting.when(() -> show.has(TRIAL), new ColorSetting("Trial colour", "Of the ones in trial chambers.", 0xFFFFC857)));
    private final NumberSetting width = add(new NumberSetting("Line width", "In pixels on a 1080p screen.", 2, 1, 5, 0.5, " px"));
    private final NumberSetting fill = add(new NumberSetting("Fill", "How solid the boxes look. 0 leaves only their edges.", 25, 0, 80, 5, "%"));
    private final BoolSetting names = add(new BoolSetting("Names", "The mob and the distance. Spawners standing together share one.", true));
    private final BoolSetting tracer = add(new BoolSetting("Tracer", "A line to the nearest one.", false));
    private final BoolSetting notify = add(new BoolSetting("Notify", "Says when a new one turns up. Trial spawners are left out.", false));

    /** @param mob what it makes, or null when the server didn't say */
    public record Found(BlockPos pos, String mob, boolean trial, boolean hidden) {
        String title() {
            return (mob == null ? "" : mob + " ") + (trial ? mob == null ? "Trial spawner" : "trial spawner" : mob == null ? "Spawner" : "spawner");
        }
    }

    private record Name(Found of, int count) {}

    /** The nearest first. */
    private List<Found> found = List.of();
    private List<Name> named = List.of();
    private final Set<BlockPos> told = new HashSet<>();
    /** What the last look at each chunk turned up. A few chunks are looked at each tick, all of them within a second. */
    private final java.util.Map<Long, List<Found>> chunks = new java.util.HashMap<>();
    private int clock, next;

    public SpawnerHighlight() {
        on(Events.WorldChange.class, e -> {
            clear();
            told.clear();
        });
        on(Events.Tick.class, e -> {
            scan();
            if (clock++ % 10 == 0) gather();
        });
        on(Events.WorldRender.class, e -> draw(e.canvas()));
        on(Events.HudRender.class, e -> {
            if (names.get()) for (Name n : named) {
                BlockPos p = n.of.pos;
                e.labels().add(p, p.getX() + 0.5, p.getY() + 1.4, p.getZ() + 0.5, n.of.title() + (n.count > 1 ? " \u00d7" + n.count : ""), n.of.hidden ? "y " + p.getY() + ", hidden by the server" : "y " + p.getY(), color(n.of), WorldLabels.Mark.DOT, 1, 1);
            }
        });
    }

    private void clear() {
        found = List.of();
        named = List.of();
        chunks.clear();
    }

    private void scan() {
        int reach = distance.i() / 16 + 1, side = reach * 2 + 1, all = side * side;
        for (int i = 0; i < (all + SPREAD - 1) / SPREAD; i++) {
            next = (next + 1) % all;
            int x = mc.player.chunkPosition().x - reach + next % side, z = mc.player.chunkPosition().z - reach + next / side;
            LevelChunk chunk = mc.level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
            List<Found> here = chunk == null ? List.of() : look(chunk);
            if (here.isEmpty()) chunks.remove(ChunkPos.asLong(x, z));
            else chunks.put(ChunkPos.asLong(x, z), here);
        }
    }

    private List<Found> look(LevelChunk chunk) {
        List<Found> out = all(chunk);
        out.removeIf(f -> !show.has(f.hidden ? HIDDEN : f.trial ? TRIAL : SPAWNERS));
        return out;
    }

    /** Every spawner the server sent or listed in a chunk. */
    static List<Found> all(LevelChunk chunk) {
        List<Found> out = new ArrayList<>();
        for (BlockEntity entity : chunk.getBlockEntities().values()) {
            if (entity instanceof SpawnerBlockEntity s) out.add(new Found(s.getBlockPos(), mob(s.getSpawner().getOrCreateDisplayEntity(mc.level, s.getBlockPos())), false, false));
            else if (entity instanceof TrialSpawnerBlockEntity t) out.add(new Found(t.getBlockPos(), mob(t.getTrialSpawner().getStateData().getOrCreateDisplayEntity(t.getTrialSpawner(), mc.level, t.getState())), true, false));
        }
        for (ChunkExtras.Orphan o : UnityClient.get().underground.orphans(chunk)) if (spawner(o)) out.add(new Found(new BlockPos(o.x(), o.y(), o.z()), null, o.type().startsWith("trial"), true));
        return out;
    }

    private void gather() {
        List<Found> out = new ArrayList<>();
        Vec3 at = mc.player.position();
        double max = distance.get() * distance.get();
        // One name says it all where Block Entity Debug sums a chamber up.
        boolean summed = UnityClient.get().modules.get(BlockEntityDebug.class).sumsUp();
        for (Iterator<List<Found>> it = chunks.values().iterator(); it.hasNext(); ) {
            List<Found> here = it.next();
            BlockPos p = here.getFirst().pos;
            if (!mc.level.getChunkSource().hasChunk(p.getX() >> 4, p.getZ() >> 4)) it.remove();
            else for (Found f : here) if (f.pos.distToCenterSqr(at) < max && !(summed && f.trial)) out.add(f);
        }
        out.sort(Comparator.comparingDouble(f -> f.pos.distToCenterSqr(at)));
        found = out.size() > MOST ? List.copyOf(out.subList(0, MOST)) : out;
        named = names(found);
        tell();
    }

    private static String mob(Entity shown) {
        return shown == null ? null : shown.getType().getDescription().getString();
    }

    private static boolean spawner(ChunkExtras.Orphan o) {
        return o.type().equals("mob_spawner") || o.type().equals("trial_spawner");
    }

    /** One name for spawners of a kind that stand together, at the nearest of them. */
    private static List<Name> names(List<Found> all) {
        List<Name> out = new ArrayList<>();
        for (Found f : all) {
            int i = 0;
            while (i < out.size() && !(out.get(i).of.title().equals(f.title()) && out.get(i).of.hidden == f.hidden && out.get(i).of.pos.closerThan(f.pos, TOGETHER))) i++;
            if (i == out.size()) out.add(new Name(f, 1));
            else out.set(i, new Name(out.get(i).of, out.get(i).count + 1));
        }
        return out;
    }

    private void tell() {
        Found first = null;
        int fresh = 0;
        for (Found f : found) {
            if (f.trial || !told.add(f.pos)) continue;
            if (first == null) first = f;
            fresh++;
        }
        if (first == null || !notify.get() || UnityClient.get().modules.get(SpawnerNotifier.class).isEnabled()) return;
        UnityClient.get().notifications.post(NotificationManager.Type.INFO, first.title(), "At " + first.pos.toShortString() + (fresh > 1 ? " and " + (fresh - 1) + " more" : ""), color(first), 0);
    }

    private int color(Found f) {
        return f.trial ? trial.argb() : color.argb();
    }

    private void draw(WorldCanvas c) {
        c.throughWalls(true);
        for (Found f : found) {
            int own = color(f);
            AABB box = new AABB(f.pos).inflate(0.01);
            c.fill(box, Theme.fade(own, fill.f() / 100), Theme.fade(own, fill.f() / 200));
            // Only the corners where nothing but its data was sent.
            if (f.hidden) c.corners(box, 0.35f, width.f(), own);
            else c.edges(box, width.f(), own);
        }
        if (!tracer.get() || found.isEmpty()) return;
        Vec3 to = Vec3.atCenterOf(found.getFirst().pos);
        c.tracer(to.x, to.y, to.z, 1.25f, color(found.getFirst()), 0.8f);
    }

    /** What's marked now, the nearest first. */
    public List<Found> found() {
        return isEnabled() ? found : List.of();
    }

    /** Whether hidden spawners have their mark here already. */
    public boolean marksHidden() {
        return isEnabled() && show.has(HIDDEN);
    }

    @Override
    protected void onDisable() {
        clear();
    }

    @Override
    public String status() {
        return found.isEmpty() ? null : String.valueOf(found.size());
    }
}
