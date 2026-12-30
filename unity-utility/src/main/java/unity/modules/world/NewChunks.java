package unity.modules.world;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import unity.UnityClient;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.WorldCanvas;
import unity.setting.*;
import unity.world.analysis.ChunkReport;
import unity.world.growth.Exposure;
import unity.world.growth.Freshness;

/**
 * Tells new land from land that was there before. The order the server lists a chunk's blocks in says whether it was
 * made since the server started or read from disk. Besides, water and lava start running as a new chunk arrives; in one
 * that was loaded before, they ran out long ago, plants have grown or somebody built something.
 */
@ModuleInfo(id = "new-chunks", name = "New Chunks", category = Category.WORLD, icon = "grid-3x3", since = "1.6", enabled = true, description = "Outlines chunks that look freshly made, where nobody has been. An estimate from the order its blocks are listed in, running water and lava, growth and what's built. One that somebody was in since the server last started can still look new.")
public final class NewChunks extends Module {
    /** Ticks after it came in which running water means that a chunk is new. */
    private static final int EARLY = 600;
    private static final int MOST = 60, KNOWN = 20_000;
    /** Seconds of growth that take somebody staying. */
    private static final double STAYED = 1200;

    private final BoolSetting fresh = add(new BoolSetting("Outline new chunks", "Thin lines on the ground, for the nearest ones.", true));
    private final BoolSetting old = add(new BoolSetting("Outline old chunks", "Also those that were there before.", false));
    private final ColorSetting color = add(new ColorSetting("Outline colour", "Of chunks that look freshly made. Red is for sus chunks.", 0x5AB4D2FF));
    private final ColorSetting oldColor = add(Setting.when(old::get, new ColorSetting("Old colour", "Of chunks that were there before.", 0x903DD68C)));
    private final BoolSetting notify = add(new BoolSetting("Notify", "Says so when you come into an area that's all new.", true));

    private static final class Seen {
        final int came, settled;
        final Freshness.Listing listing;
        int running;

        Seen(int came, int settled, Freshness.Listing listing) {
            this.came = came;
            this.settled = settled;
            this.listing = listing;
        }
    }

    private record Marked(int x, int z, Freshness.State state) {}

    private final Map<Long, Seen> chunks = new HashMap<>();
    private List<Marked> marked = List.of();
    private double toldX = Double.NaN, toldZ;
    private int clock;

    public NewChunks() {
        on(Events.WorldChange.class, e -> forget());
        on(Events.ChunkLoad.class, e -> {
            if (chunks.size() >= KNOWN) chunks.values().removeIf(s -> clock - s.came > EARLY * 4);
            // One that's sent again keeps what was seen of it the first time.
            chunks.computeIfAbsent(e.chunk().getPos().toLong(), k -> new Seen(clock, settled(e.chunk()), listing(e.chunk())));
        });
        on(Events.BlockChange.class, e -> {
            FluidState now = e.after().getFluidState();
            if (now.isEmpty() || now.isSource() || !e.before().isAir()) return;
            Seen seen = chunks.get(ChunkPos.asLong(e.pos()));
            // The server showing what it held back isn't water on its way.
            if (seen != null && clock - seen.came <= EARLY && !UnityClient.get().world.reveals(e)) seen.running++;
        });
        on(Events.Tick.class, e -> {
            if (++clock % 20 == 0) gather();
        });
        on(Events.WorldRender.class, e -> {
            WorldCanvas c = e.canvas();
            c.throughWalls(false);
            for (Marked m : marked) outline(c, m);
        });
    }

    /** What a chunk looks like. {@code UNKNOWN} when nothing in it says one or the other, or it hasn't been here. */
    public Freshness.State state(int x, int z) {
        Seen seen = chunks.get(ChunkPos.asLong(x, z));
        ChunkReport r = UnityClient.get().world.report(x, z);
        if (seen == null && r == null) return Freshness.State.UNKNOWN;
        return Freshness.judge(seen == null ? 0 : seen.running, seen == null ? 0 : seen.settled, seen == null ? Freshness.Listing.NONE : seen.listing, r != null && built(r), r == null ? Exposure.UNKNOWN : r.exposure);
    }

    /** Whether something in a chunk points to players: what only they place, or growth that takes somebody staying. */
    public boolean lived(int x, int z) {
        ChunkReport r = UnityClient.get().world.report(x, z);
        return r != null && (built(r) || r.exposure.atLeast() >= STAYED);
    }

    /** Blocks only players place, or containers packed together. */
    private static boolean built(ChunkReport r) {
        return !r.spots.isEmpty() || r.evidence.stream().anyMatch(e -> e.title().contains("containers side by side"));
    }

    /** New land only has sources: whatever flows took time to get there. */
    private static boolean flowing(BlockState state) {
        FluidState f = state.getFluidState();
        return !f.isEmpty() && !f.isSource();
    }

    /** How much water and lava had already run as a chunk came, counted up to a point. */
    private static int settled(LevelChunk chunk) {
        int n = 0;
        for (LevelChunkSection s : chunk.getSections()) {
            if (s.hasOnlyAir() || !s.maybeHas(NewChunks::flowing)) continue;
            for (int i = 0; i < 4096; i++) if (flowing(s.getBlockState(i & 15, i >> 8, i >> 4 & 15)) && ++n >= 64) return n;
        }
        return n;
    }

    /** Only layers that don't begin with air tell. */
    public static Freshness.Listing listing(LevelChunk chunk) {
        int made = 0, saved = 0;
        BlockState[] first = new BlockState[1];
        for (LevelChunkSection s : chunk.getSections()) {
            // A list that outgrew its room was written anew at that moment, new land or not.
            if (s.hasOnlyAir() || s.getStates().bitsPerEntry() > 4) continue;
            BlockState corner = s.getBlockState(0, 0, 0);
            if (corner.isAir()) continue;
            first[0] = null;
            // Goes through the list from its beginning.
            s.maybeHas(b -> {
                first[0] = b;
                return true;
            });
            if (first[0] == null) continue;
            if (first[0] == corner) saved++;
            else if (first[0].isAir()) made++;
        }
        return new Freshness.Listing(made, saved);
    }

    private void gather() {
        int cx = mc.player.chunkPosition().x, cz = mc.player.chunkPosition().z, reach = 10, isNew = 0, isOld = 0;
        List<Marked> out = new java.util.ArrayList<>();
        for (int x = cx - reach; x <= cx + reach; x++) {
            for (int z = cz - reach; z <= cz + reach; z++) {
                if (!mc.level.getChunkSource().hasChunk(x, z)) continue;
                Freshness.State state = state(x, z);
                boolean close = Math.abs(x - cx) <= 4 && Math.abs(z - cz) <= 4;
                if (close && state == Freshness.State.NEW) isNew++;
                if (close && state == Freshness.State.OLD) isOld++;
                if (state == Freshness.State.NEW && fresh.get() || state == Freshness.State.OLD && old.get()) out.add(new Marked(x, z, state));
            }
        }
        out.sort(Comparator.comparingInt(m -> (m.x - cx) * (m.x - cx) + (m.z - cz) * (m.z - cz)));
        marked = out.size() > MOST ? List.copyOf(out.subList(0, MOST)) : out;
        if (isNew < 6 || isOld > 0) return;
        double x = mc.player.getX(), z = mc.player.getZ();
        if (!Double.isNaN(toldX) && Math.hypot(x - toldX, z - toldZ) < 1000) {
            // Still the same stretch of land, however far it goes on.
            toldX = x;
            toldZ = z;
            return;
        }
        toldX = x;
        toldZ = z;
        if (notify.get()) UnityClient.get().notifications.post(NotificationManager.Type.INFO, "New land", "These chunks look freshly made, so there's little to find");
    }

    private void outline(WorldCanvas c, Marked m) {
        int own = Theme.fade(m.state == Freshness.State.NEW ? color.argb() : oldColor.argb(), 0.7f);
        // The neighbour draws the side they share.
        boolean south = !drawn(m.x, m.z + 1, m.state), east = !drawn(m.x + 1, m.z, m.state);
        for (int i = 0; i < 16; i += 4) {
            line(c, m, i, 0, i + 4, 0, own);
            line(c, m, 0, i, 0, i + 4, own);
            if (south) line(c, m, i, 16, i + 4, 16, own);
            if (east) line(c, m, 16, i, 16, i + 4, own);
        }
    }

    private boolean drawn(int x, int z, Freshness.State state) {
        for (Marked m : marked) if (m.x == x && m.z == z) return m.state == state;
        return false;
    }

    private static void line(WorldCanvas c, Marked m, int ax, int az, int bx, int bz, int color) {
        int x = m.x * 16, z = m.z * 16;
        c.line(x + ax, ground(m, ax, az), z + az, x + bx, ground(m, bx, bz), z + bz, 1.25f, color);
    }

    /** Measured inside the chunk itself: the one next to it may not be here. */
    private static double ground(Marked m, int x, int z) {
        return mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, m.x * 16 + Math.min(x, 15), m.z * 16 + Math.min(z, 15)) + 0.1;
    }

    private void forget() {
        chunks.clear();
        marked = List.of();
        toldX = Double.NaN;
    }

    @Override
    protected void onDisable() {
        forget();
    }
}
