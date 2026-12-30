package unity.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.config.JsonStore;
import unity.core.EventManager;
import unity.core.Session;
import unity.events.Events;
import unity.world.analysis.Blueprints;
import unity.world.analysis.ChunkAnalyzer;
import unity.world.analysis.ChunkComparison;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Classification;
import unity.world.analysis.Masking;
import unity.world.analysis.NameLog;
import unity.world.analysis.Nature;
import unity.world.analysis.OreLog;
import unity.world.analysis.RegionAnalyzer;
import unity.world.analysis.RoomFinder;
import unity.world.analysis.Structures;
import unity.world.chunks.BlockVolume;
import unity.world.chunks.ChunkCapture;
import unity.world.chunks.SnapshotCodec;
import unity.world.chunks.SnapshotStore;
import unity.world.underground.ChunkExtras;
import unity.world.growth.Exposure;
import unity.world.growth.Growth;
import unity.world.growth.GrowthClock;
import unity.world.growth.GrowthReader;
import unity.world.growth.GrowthStore;
import unity.world.mapping.ChunkMap;
import unity.world.mapping.ExploredLog;
import unity.world.seed.SeedDiff;

/**
 * The world-intelligence engine behind ChunkSleuth, OreWatch, CaveMapper and the anomaly detector.
 *
 * <p>Flow: a loaded chunk is queued; each tick a few are copied on the client thread; a worker unpacks
 * the copy, compares it with the snapshot from the last visit, analyses it and publishes a
 * {@link ChunkReport} and {@link ChunkMap}; the IO thread stores the new snapshot. Only chunks the
 * server has sent are ever looked at.
 *
 * <p>Nothing runs unless a module that uses it is on (see {@link #user}).
 */
public final class WorldIntel {
    /** A line of the saved analysis history. */
    public record HistoryEntry(long time, String dimension, int x, int z, Classification classification, int score, String headline) {}

    /** What the settings of ChunkSleuth ask for. */
    public interface Tuning {
        int chunksPerTick();

        int rescanSeconds();

        int storedChunks();

        /** The server's random tick speed: how fast things grow there. 3 is normal. */
        double growthSpeed();
    }

    /** Something that wants more from each chunk than its blocks, without copying it a second time. */
    public interface Companion {
        /** Whether it wants to know about new light. */
        boolean active();

        /** Chests and the like the server listed in a chunk without sending their blocks. Client thread, also while it's not active. */
        List<ChunkExtras.Orphan> listed(LevelChunk chunk);

        /** Whether something in a chunk was put down to players that a structure close by might account for. */
        boolean puzzled(int x, int z);

        /** On the client thread, as the chunk is copied. May return null. */
        Object capture(LevelChunk chunk);

        /**
         * On a worker, with what {@link #capture} returned.
         *
         * @param sent whether the server has sent the whole chunk since the last look, or this is the first
         */
        void analysed(Object captured, BlockVolume volume, ChunkReport report, Masking masking, boolean sent);
    }

    private static final int MAX_REPORTS = 6000, MAX_HISTORY = 3000, MAX_BEFORE = 800, SETTLE_TICKS = 10, PATIENCE = 200;
    /** From the first block the server shows of what it held back to the next look. The rest of them follow closely. */
    private static final int REVEAL_TICKS = 20;
    /** Chunks in one go that count as a new area rather than a few steps. */
    private static final int AREA = 100;
    /** Within so many blocks you're still at the same place. */
    private static final double PLACE = 48;
    /** Blocks that differ in a chunk before it's another place rather than a changed one, and chunks it takes to know. */
    private static final int BULK = 400, SAMPLE = 24;

    /** State for one dimension of one world; replaced whole when either changes, so late workers can't mix worlds. */
    private static final class Realm {
        final String place, dimension;
        final Path folder;
        final SnapshotStore store;
        final Map<Long, ChunkReport> reports = new ConcurrentHashMap<>();
        final Map<Long, ChunkMap> maps = new ConcurrentHashMap<>();
        /** Differences from the last visit, worked out once per session. Keys without a value had nothing to compare. */
        final Map<Long, ChunkReport.Changes> changes = new ConcurrentHashMap<>();
        final Set<Long> compared = ConcurrentHashMap.newKeySet();
        /** Changed chunks as they were on the last visit: what the analysis says about them, and their map. */
        final Map<Long, ChunkReport> earlier = new ConcurrentHashMap<>();
        final Map<Long, ChunkMap> before = new ConcurrentHashMap<>();
        /** How chunks differ from what the seed makes, once a module has worked that out. */
        final Map<Long, SeedDiff.Result> land = new ConcurrentHashMap<>();
        final ExploredLog explored;
        final OreLog ores;
        final GrowthStore growth;
        final CompletableFuture<Void> grown = new CompletableFuture<>();
        /** When each loaded chunk arrived, and what its growth said at the first look after that. Client thread, and workers. */
        final Map<Long, Long> arrived = new ConcurrentHashMap<>();
        final Map<Long, Exposure> exposures = new ConcurrentHashMap<>();
        final Set<Long> looked = ConcurrentHashMap.newKeySet();
        /**
         * Layers held back when a chunk was sent, for those that had any. Stays until the chunk is sent again:
         * single changes show a part of it, and never say when that's everything.
         */
        final Map<Long, Integer> held = new ConcurrentHashMap<>();
        /** Blocks the lists of the sections name without having them. */
        final NameLog names = new NameLog();
        final Set<Long> named = ConcurrentHashMap.newKeySet();
        /** Chunks that were sent since the last look at them. Client thread. */
        final Set<Long> again = new HashSet<>();
        final long entered = System.currentTimeMillis();
        final Masking.Ground ground;
        /** How many chunks showed on their own that buried blocks are swapped up to each section, and in 0 how many showed it at all. */
        private final AtomicIntegerArray swapped;
        /** What {@link #usual} said when the chunks were last gone through for it. Client thread. */
        int told;

        /** Up to which layer this server swaps buried blocks, or 0 while that isn't clear. */
        int usual() {
            int usual = 0;
            // A hill full of coal can look the part, so a few chunks among many don't settle it.
            for (int s = 1; s < swapped.length(); s++) if (swapped.get(s) >= Math.max(3, swapped.get(0) / 10)) usual = s * 16;
            return usual;
        }

        /** How many chunks were sent as shapes only up to each section, and in 0 how many altogether. */
        private final AtomicIntegerArray covered = new AtomicIntegerArray(130);

        /** Up to which layer this server sends nothing but shapes, or 0 while that isn't clear. */
        int covered() {
            int up = 0;
            for (int s = 1; s < covered.length(); s++) if (covered.get(s) >= Math.max(5, covered.get(0) / 4)) up = s * 16;
            return up;
        }

        /** What's real in a chunk that was just sent, going by the others here where it can't be told from this one alone. */
        Masking masking(BlockVolume volume) {
            Masking m = Masking.of(volume, ground, usual());
            if (m.own > 0) {
                swapped.incrementAndGet(0);
                swapped.incrementAndGet(Math.min(swapped.length() - 1, m.own / 16));
            }
            if (m.summary.cover() > 0) {
                covered.incrementAndGet(0);
                covered.incrementAndGet(Math.min(covered.length() - 1, m.summary.cover() / 16));
            }
            return m;
        }

        /** Chunks on file with their real blocks, though the server may send nothing but their shape by now. */
        final Set<Long> real = ConcurrentHashMap.newKeySet();
        /** Structures known by a piece of their shape in a chunk, where the server sends nothing else. */
        final Map<Long, Set<Structures>> shaped = new ConcurrentHashMap<>();
        final RoomFinder rooms = new RoomFinder(WorldIntel::blueprints);

        /** Structures that reach into a chunk from those around it, as far as they've been looked at. */
        Set<Structures> around(int x, int z) {
            Set<Structures> near = Structures.around((dx, dz) -> {
                long key = ChunkReport.key(x + dx, z + dz);
                ChunkReport r = reports.get(key);
                Set<Structures> shape = shaped.get(key);
                if (shape == null) return r == null ? null : r.signs;
                Set<Structures> both = java.util.EnumSet.copyOf(shape);
                if (r != null) both.addAll(r.signs);
                return both;
            });
            near.addAll(shaped.getOrDefault(ChunkReport.key(x, z), Set.of()));
            if (Structures.placed(dimension, x, z) instanceof Structures s) near.add(s);
            return near;
        }

        /** Chunks that could be compared with the last visit, and those of them that are another place altogether. */
        private final AtomicInteger weighed = new AtomicInteger();
        private final Set<Long> remade = ConcurrentHashMap.newKeySet();
        /** Chunks whose differences weren't mentioned yet. */
        final Set<Long> early = ConcurrentHashMap.newKeySet();
        /** Whether that was true when the chunks were last gone through for it. Client thread. */
        boolean toldRemade;

        void weigh(long key, int total) {
            weighed.incrementAndGet();
            if (total >= BULK) remade.add(key);
        }

        /**
         * Whether the whole area is different from the last visit: the world was reset, or the server sends its ground
         * another way now. Nobody digs up a third of everything in view.
         */
        boolean remade() {
            return remade.size() >= 8 && remade.size() * 3 >= weighed.get();
        }

        /** Differences from the last visit that can be somebody's doing. */
        ChunkReport.Changes changed(long key) {
            ChunkReport.Changes c = changes.get(key);
            if (c == null || c.total() == 0) return c;
            // The first few chunks can't say yet whether a big difference is one of many.
            boolean soon = c.total() >= BULK && weighed.get() < SAMPLE && System.currentTimeMillis() - entered < 20_000;
            if (soon) early.add(key);
            return soon || remade() ? null : c;
        }

        Realm(String place, String dimension, String name, Path folder, Masking.Ground ground, AtomicIntegerArray swapped) {
            this.swapped = swapped;
            this.ground = ground;
            this.place = place;
            this.dimension = dimension;
            this.folder = folder;
            store = new SnapshotStore(folder.resolve(name));
            growth = new GrowthStore(folder.resolve(name + ".growth"));
            ores = new OreLog(folder.resolve(name + ".ores.json"));
            explored = new ExploredLog(folder.resolve(name + ".explored"));
        }
    }

    private final List<BooleanSupplier> users = new ArrayList<>();
    private final List<java.util.function.Consumer<ChunkReport>> watchers = new ArrayList<>();
    private final List<java.util.function.Consumer<List<ChunkReport>>> finished = new ArrayList<>();
    /** First looks since the last time everything was done, and the tick of the latest. */
    private final List<ChunkReport> batch = new ArrayList<>();
    private int latest;
    /** Where you were when the first of them came in. */
    private Vec3 began = Vec3.ZERO;
    private Tuning tuning;
    private Companion companion;
    private Realm realm;
    private boolean active;
    private int clock;
    /** Chunks waiting to be copied, and the tick they're ready. Oldest first. */
    private final Map<Long, Integer> queue = new LinkedHashMap<>();
    /** See {@link Realm#usual}, by place and dimension: coming back, it's known from the first chunk on. */
    private final Map<String, AtomicIntegerArray> swapped = new HashMap<>();
    /** Chunks whose blocks are here and whose light isn't yet, with the tick they were first asked for. */
    private final Map<Long, Integer> dark = new HashMap<>();
    private final Map<Long, Integer> activity = new ConcurrentHashMap<>();
    private final List<HistoryEntry> history = new ArrayList<>();
    private volatile RegionAnalyzer.Result region = RegionAnalyzer.Result.EMPTY;
    private volatile boolean findingsStale;
    private final AtomicInteger version = new AtomicInteger();
    private final AtomicInteger analysed = new AtomicInteger();
    private final AtomicLong analysisNanos = new AtomicLong();
    private int historyVersion;

    public void start(EventManager events) {
        events.on(Events.WorldChange.class, e -> {
            if (UnityClient.mc().level != null) UnityClient.get().notBases.open();
            enter();
        });
        events.on(Events.Tick.class, e -> tick());
        events.on(Events.ChunkLoad.class, e -> {
            // A chunk that's sent again may already be in line for a look much later on.
            if (active) queue.merge(e.chunk().getPos().toLong(), clock + SETTLE_TICKS, Math::min);
            if (realm != null) {
                long key = ChunkReport.key(e.chunk().getPos().x, e.chunk().getPos().z);
                realm.arrived.put(key, System.currentTimeMillis());
                realm.looked.remove(key);
                realm.again.add(key);
            }
        });
        events.on(Events.ChunkUnload.class, e -> {
            queue.remove(e.chunk().getPos().toLong());
            dark.remove(e.chunk().getPos().toLong());
            if (realm != null) {
                realm.again.remove(ChunkReport.key(e.chunk().getPos().x, e.chunk().getPos().z));
                left(realm, ChunkReport.key(e.chunk().getPos().x, e.chunk().getPos().z), System.currentTimeMillis());
            }
        });
        events.on(Events.LightChange.class, e -> relit(e.x(), e.z()));
        events.on(Events.BlockChange.class, e -> {
            if (!active) return;
            long pos = ChunkPos.asLong(e.pos());
            // The server showing what it held back until now is news about the ground, not something going on there.
            if (reveals(e)) {
                // Water and lava can keep running for ever. They show nothing that's worth a hurry.
                if (BlockVolume.flows(ChunkCapture.id(e.after().getBlock())) || e.after().isAir() && !e.before().getFluidState().isEmpty()) queue.putIfAbsent(pos, clock + tuning.rescanSeconds() * 20);
                else queue.merge(pos, clock + REVEAL_TICKS, Math::min);
                return;
            }
            // Water, lava and falling sand get going by themselves as soon as a chunk is loaded.
            String before = ChunkCapture.id(e.before().getBlock()), after = ChunkCapture.id(e.after().getBlock());
            // On the surface villagers farm, animals graze and doors open.
            if (below(e.pos()) && !hides(e.pos()) && !Nature.change(before, after, false, () -> ChunkCapture.wet(UnityClient.mc().level, e.pos()))) activity.merge(pos, 1, Integer::sum);
            // Looked at again once things have been quiet for a while; busy chunks keep their place in line. A machine
            // that runs all day looks the same every time.
            queue.putIfAbsent(pos, clock + tuning.rescanSeconds() * (Nature.machine(before, after) || e.before().getBlock() == e.after().getBlock() ? 80 : 20));
        });
    }

    /** Whether the server hides or disguises the ground here. Blocks that change there are its anti-x-ray at work, as far as anybody can tell. */
    public boolean hides(net.minecraft.core.BlockPos p) {
        ChunkReport r = report(p.getX() >> 4, p.getZ() >> 4);
        if (r == null) return true;
        return r.obfuscated || r.masked.filler() != Masking.Filler.NONE || ground() == Masking.Ground.FLOORED && realm.usual() > 0 || beheaded(p);
    }

    /** Whether the server says how high the ground is there, and there's nothing at that height: then it wasn't sent. */
    private static boolean beheaded(net.minecraft.core.BlockPos p) {
        ClientLevel level = UnityClient.mc().level;
        if (level == null || !level.getChunkSource().hasChunk(p.getX() >> 4, p.getZ() >> 4)) return false;
        int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ()) - 1;
        return top >= level.getMinY() && p.getY() <= top && level.getBlockState(new net.minecraft.core.BlockPos(p.getX(), top, p.getZ())).isAir();
    }

    /**
     * Whether only the shape of the ground is sent there, with the same rock for every block. Such servers show the
     * real ground bit by bit where it's in sight, and take it back, so what they do elsewhere counts here as well.
     */
    public boolean covers(net.minecraft.core.BlockPos p) {
        ChunkReport r = report(p.getX() >> 4, p.getZ() >> 4);
        if (r != null && r.masked.covers(p.getY())) return true;
        return realm != null && realm.ground == Masking.Ground.FLOORED && p.getY() < UnityClient.mc().level.getMinY() + realm.covered();
    }

    /** Whether a block is well below the ground. Under a roof like that of the Nether, everything is. */
    private static boolean below(net.minecraft.core.BlockPos p) {
        ClientLevel level = UnityClient.mc().level;
        if (!unity.world.analysis.Depth.counts(p.getY(), level.getMinY())) return false;
        return level.dimensionType().hasCeiling() || p.getY() < level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ()) - 4;
    }

    /**
     * A server that has just built or lit something sends the chunk first and its light right after, and a torch lit
     * in hidden ground may show in nothing but its light. Read only once, it would be missed for good.
     */
    public void relit(int x, int z) {
        long pos = ChunkPos.asLong(x, z);
        if (active && companion.active() && UnityClient.mc().level.getChunkSource().hasChunk(x, z)) queue.merge(pos, clock + REVEAL_TICKS, Math::min);
    }

    /** Whether a change only shows what was there all along, going by how the chunk was sent. Client thread. */
    public boolean reveals(Events.BlockChange e) {
        if (realm == null) return false;
        // Sent and not looked at yet, so there's no telling whether what's being replaced was real.
        if (realm.again.contains(ChunkReport.key(e.pos().getX() >> 4, e.pos().getZ() >> 4))) return true;
        ChunkReport r = report(e.pos().getX() >> 4, e.pos().getZ() >> 4);
        return r != null && (e.pos().getY() < r.minY + realm.held.getOrDefault(r.key(), 0) && r.masked.ground() == Masking.Ground.FLOORED || r.masked.reveals(e.pos().getY(), ChunkCapture.id(e.before().getBlock()), ChunkCapture.id(e.after().getBlock())));
    }

    /**
     * Minecraft fills in a chunk's light some frames after its blocks, later still when many arrive at once.
     * Looked at before that, every light in it would be missed for good.
     */
    private boolean lit(ClientLevel level, long pos) {
        int x = ChunkPos.getX(pos), z = ChunkPos.getZ(pos);
        if (level.getLightEngine().lightOnInColumn(net.minecraft.core.SectionPos.getZeroNode(x, z)) || clock - dark.computeIfAbsent(pos, k -> clock) > PATIENCE) {
            dark.remove(pos);
            return true;
        }
        return false;
    }

    /** Registers a module that needs analysis; the engine runs while any of them says so. */
    public void user(BooleanSupplier wanted) {
        users.add(wanted);
    }

    public void tuning(Tuning tuning) {
        this.tuning = tuning;
    }

    public void companion(Companion companion) {
        this.companion = companion;
    }

    /** Called on the client thread with every new report. */
    public void onReport(java.util.function.Consumer<ChunkReport> watcher) {
        watchers.add(watcher);
    }

    /** Called on the client thread when a larger area has been looked at, with all of its reports. */
    public void onFinished(java.util.function.Consumer<List<ChunkReport>> watcher) {
        finished.add(watcher);
    }

    /**
     * An area is done three seconds after the last new chunk, as servers send them in bursts. Second looks
     * don't count: with water flowing and plants growing, there's always one of those to come. A slow server takes longer
     * than that between bursts, so what came so far is kept for as long as you stay.
     */
    private void settle() {
        if (batch.isEmpty() || clock - latest < 60) return;
        for (long key : queue.keySet()) if (!realm.compared.contains(key)) return;
        if (batch.size() < AREA && UnityClient.mc().player != null && UnityClient.mc().player.position().distanceTo(began) < PLACE) return;
        List<ChunkReport> done = List.copyOf(batch);
        batch.clear();
        if (done.size() >= AREA) for (java.util.function.Consumer<List<ChunkReport>> watcher : finished) watcher.accept(done);
    }

    private static void left(Realm at, long key, long now) {
        Long since = at.arrived.remove(key);
        if (at.looked.remove(key)) at.growth.left(key, now, now - (since == null ? at.entered : since));
    }

    /** Closes the books on every chunk still loaded, and writes down how things stood. */
    private void saveGrowth(Realm at) {
        if (at == null) return;
        long now = System.currentTimeMillis();
        for (long key : List.copyOf(at.looked)) left(at, key, now);
        int limit = tuning.storedChunks();
        UnityClient.get().workers.io(() -> {
            at.growth.save(limit);
            at.explored.save();
            at.ores.save();
        });
    }

    private static Masking.Ground ground(ClientLevel level, String dimension) {
        // The server says whether a world is flat, and Minecraft keeps it only in what it derives from it.
        if (level.getLevelData().voidDarknessOnsetRange() == 1) return Masking.Ground.LAYERED;
        return dimension.equals("minecraft:overworld") || dimension.equals("minecraft:the_nether") ? Masking.Ground.FLOORED : Masking.Ground.VOID;
    }

    private void enter() {
        saveGrowth(realm);
        queue.clear();
        dark.clear();
        batch.clear();
        activity.clear();
        region = RegionAnalyzer.Result.EMPTY;
        version.incrementAndGet();
        if (UnityClient.mc().level == null) {
            saveHistory(realm);
            realm = null;
            active = false;
            return;
        }
        String place = UnityClient.get().session.place(), dimension = UnityClient.get().session.dimension();
        if (realm != null && !realm.place.equals(place)) saveHistory(realm);
        boolean samePlace = realm != null && realm.place.equals(place);
        Path folder = UnityClient.get().config.folder.resolve("world").resolve(place);
        String name = WorldNames.file(folder, dimension, ((unity.mixin.BiomeManagerAccessor) UnityClient.mc().level.getBiomeManager()).unity$world());
        Realm next = new Realm(place, dimension, name, folder, ground(UnityClient.mc().level, dimension), swapped.computeIfAbsent(place + "|" + name, k -> new AtomicIntegerArray(130)));
        realm = next;
        active = false;
        int limit = tuning.storedChunks();
        UnityClient.get().workers.io(() -> {
            try {
                next.explored.open();
                next.ores.open();
                next.store.open(limit, next.explored::known);
                next.growth.open();
            } finally {
                // Whatever happened, nobody should wait for it for ever.
                next.grown.complete(null);
            }
            if (samePlace) return;
            List<HistoryEntry> loaded = loadHistory(next.folder);
            UnityClient.mc().execute(() -> {
                if (realm != next) return;
                history.clear();
                history.addAll(loaded);
                historyVersion++;
            });
        });
    }

    private void tick() {
        clock++;
        boolean wanted = false;
        for (BooleanSupplier user : users) wanted |= user.getAsBoolean();
        if (wanted != active) {
            active = wanted;
            if (active) queueLoaded();
            else queue.clear();
        }
        if (!active || realm == null) return;
        ClientLevel level = UnityClient.mc().level;
        // Never let work pile up behind the workers: a teleport can load hundreds of chunks at once.
        int room = Math.min(tuning.chunksPerTick(), 16 - UnityClient.get().workers.backlog());
        Iterator<Map.Entry<Long, Integer>> it = queue.entrySet().iterator();
        List<Long> late = new ArrayList<>();
        while (room > 0 && it.hasNext()) {
            Map.Entry<Long, Integer> next = it.next();
            if (next.getValue() > clock) continue;
            it.remove();
            LevelChunk chunk = level.getChunkSource().getChunk(ChunkPos.getX(next.getKey()), ChunkPos.getZ(next.getKey()), ChunkStatus.FULL, false);
            if (chunk == null) continue;
            if (!lit(level, next.getKey())) {
                late.add(next.getKey());
                continue;
            }
            room--;
            analyse(realm, ChunkCapture.take(chunk), companion.capture(chunk), companion.listed(chunk), activity.getOrDefault(next.getKey(), 0), realm.again.remove(ChunkReport.key(chunk.getPos().x, chunk.getPos().z)));
        }
        for (long pos : late) queue.put(pos, clock + 2);
        settle();
        if (clock % 6000 == 0) {
            Realm at = realm;
            UnityClient.get().workers.io(() -> {
                at.growth.save(tuning.storedChunks());
                at.explored.save();
                at.ores.save();
            });
        }
        if (findingsStale && clock % 20 == 0) {
            findingsStale = false;
            Realm at = realm;
            UnityClient.get().workers.analysis(() -> {
                RegionAnalyzer.Result found = RegionAnalyzer.analyse(at.reports.values(), at.maps::get, at.rooms);
                if (realm != at) return;
                region = found;
                if (found.waiting()) findingsStale = true;
                if (!found.shapes().isEmpty()) UnityClient.mc().execute(() -> shapes(at, found.shapes()));
            });
        }
    }

    public void queueLoaded() {
        queueLoaded(0);
    }

    /** What's real in a chunk, going by the others around here as well. For workers, too. */
    public Masking masking(BlockVolume volume) {
        Realm at = realm;
        return Masking.of(volume, at == null ? Masking.Ground.VOID : at.ground, at == null ? 0 : at.usual());
    }

    /** Tells the analysis how a chunk differs from what the seed makes, and has it look again. Client thread. */
    public void settle(int x, int z, SeedDiff.Result land) {
        if (realm == null) return;
        realm.land.put(ChunkReport.key(x, z), land);
        if (active) queue.merge(ChunkPos.asLong(x, z), clock, Math::min);
    }

    /** Has a chunk looked at once more, if it's here. */
    public void again(int x, int z) {
        if (active && UnityClient.mc().level.getChunkSource().hasChunk(x, z)) queue.merge(ChunkPos.asLong(x, z), clock, Math::min);
    }

    /** How a chunk differs from what the seed makes, or null when nobody has worked that out. */
    public SeedDiff.Result land(int x, int z) {
        return realm == null ? null : realm.land.get(ChunkReport.key(x, z));
    }

    /** Forgets what the seed said, because it was another one. */
    public void unsettle() {
        if (realm == null || realm.land.isEmpty()) return;
        realm.land.clear();
        queueLoaded();
    }

    /** Queues a fresh look at every loaded chunk, nearest first. */
    public void queueLoaded(int delay) {
        ClientLevel level = UnityClient.mc().level;
        if (level == null || UnityClient.mc().player == null || !active) return;
        ChunkPos centre = UnityClient.mc().player.chunkPosition();
        int reach = UnityClient.mc().options.getEffectiveRenderDistance() + 2;
        List<ChunkPos> found = new ArrayList<>();
        for (int x = -reach; x <= reach; x++) {
            for (int z = -reach; z <= reach; z++) {
                ChunkPos pos = new ChunkPos(centre.x + x, centre.z + z);
                if (level.getChunkSource().getChunk(pos.x, pos.z, ChunkStatus.FULL, false) != null) found.add(pos);
            }
        }
        found.sort(java.util.Comparator.comparingInt(p -> p.distanceSquared(centre)));
        // From scratch: a chunk already in line would otherwise keep its old place, however near it is.
        queue.clear();
        for (ChunkPos pos : found) queue.put(pos.toLong(), clock + delay);
    }

    private void analyse(Realm at, ChunkCapture capture, Object extra, List<ChunkExtras.Orphan> listed, int changesSeen, boolean again) {
        UnityClient.get().workers.analysis(() -> {
            long started = System.nanoTime(), now = System.currentTimeMillis(), key = ChunkReport.key(capture.x, capture.z);
            BlockVolume volume = capture.unpack();
            Masking masking = at.masking(volume);
            boolean fresh = at.compared.add(key), stored = at.store.has(capture.x, capture.z), earlier = fresh && stored;
            if (fresh) at.explored.seen(capture.x, capture.z, now);
            // Layers that were held back at first, and have been sent since, haven't been compared yet.
            int hidden = at.held.getOrDefault(key, 0), shown = again && hidden > masking.held ? hidden : 0, line = again ? masking.held : Math.max(hidden, masking.held);
            if (line > 0) at.held.put(key, line);
            else at.held.remove(key);
            if (stored && (fresh || shown > 0)) compare(at, key, capture, volume, masking, fresh ? volume.height : shown);
            look(at, key, capture, now, earlier);
            BlockVolume full = volume;
            Masking seen = masking;
            // Some servers show the blocks only while they're in sight. What was shown once is worth keeping.
            SnapshotCodec.Snapshot old = masking.summary.cover() > 0 && (earlier || at.real.contains(key)) ? at.store.read(capture.x, capture.z) : null;
            Masking then = old == null ? null : Masking.of(old.volume(), at.ground, at.usual());
            BlockVolume both = then == null || then.summary.cover() > 0 || then.held > 0 || then.faked() ? null : volume.recalling(old.volume(), masking.summary.cover(), BULK);
            if (both != null) {
                full = both;
                seen = then.recalled(masking.summary, old.time());
            }
            if (both != null || masking.summary.cover() == 0 && masking.held == 0) at.real.add(key);
            else at.real.remove(key);
            // Only as it came: what's broken here later on stays on the list as well.
            if (at.named.add(key) || again) {
                Set<Long> others = at.names.put(key, capture.named());
                if (!others.isEmpty()) UnityClient.mc().execute(() -> {
                    if (realm == at && active) for (long other : others) again(ChunkReport.keyX(other), ChunkReport.keyZ(other));
                });
            }
            ChunkReport judged = ChunkAnalyzer.analyze(capture.x, capture.z, now, full, at.changed(key), changesSeen, at.exposures.get(key), seen, at.around(capture.x, capture.z), listed, at.land.get(key), at.names.strange(key));
            ChunkReport report = UnityClient.get().notBases.holds(at.dimension, capture.x, capture.z) ? judged.quiet() : judged;
            if (fresh) at.ores.count(report);
            ChunkReport last = at.reports.put(key, report);
            boolean built = !report.signs.isEmpty() && (last == null || !last.signs.containsAll(report.signs));
            at.maps.put(key, new ChunkMap(capture.x, capture.z, volume, ChunkCapture.colors(volume.palette()), false, masking));
            trim(at);
            companion.analysed(extra, volume, report, masking, fresh || again);
            analysisNanos.addAndGet(System.nanoTime() - started);
            analysed.incrementAndGet();
            version.incrementAndGet();
            findingsStale = true;
            // Shown block by block down to the bottom: as good as it gets.
            boolean partial = line > 0 && masking.held > 0;
            BlockVolume whole = full;
            // It stays as old as what's in it.
            long kept = both != null ? old.time() : now;
            UnityClient.get().workers.io(() -> at.store.write(capture.x, capture.z, new SnapshotCodec.Snapshot(kept, partial ? known(at, capture, volume, line) : whole)));
            UnityClient.mc().execute(() -> published(at, report, fresh, built));
        });
    }

    /** A volume whose lowest layers aren't known, with what an earlier visit saw there, or nothing. */
    private static BlockVolume known(Realm at, ChunkCapture capture, BlockVolume volume, int line) {
        SnapshotCodec.Snapshot old = at.store.has(capture.x, capture.z) ? at.store.read(capture.x, capture.z) : null;
        return old == null || Masking.of(old.volume(), at.ground).held >= line ? volume.without(line) : volume.filledFrom(old.volume(), line);
    }

    /** Compares the layers under {@code below} with the last visit. */
    private static void compare(Realm at, long key, ChunkCapture capture, BlockVolume volume, Masking masking, int below) {
        SnapshotCodec.Snapshot old = at.store.read(capture.x, capture.z);
        if (old == null) return;
        Masking then = Masking.of(old.volume(), at.ground, at.usual());
        ChunkReport.Changes difference = ChunkComparison.changes(capture.x, capture.z, old.time(), old.volume(), then, volume, masking, below);
        if (difference == null) return;
        ChunkReport.Changes all = at.changes.merge(key, difference, ChunkReport.Changes::plus);
        at.weigh(key, all.total());
        if (difference.total() == 0 || at.before.size() >= MAX_BEFORE || at.before.containsKey(key)) return;
        at.earlier.put(key, ChunkAnalyzer.analyze(capture.x, capture.z, old.time(), old.volume(), null, 0, null, then, at.around(capture.x, capture.z), List.of()));
        at.before.put(key, new ChunkMap(capture.x, capture.z, old.volume(), ChunkCapture.colors(old.volume().palette()), true, then));
    }

    /**
     * Reads what has grown. The first look after a chunk arrives is the one that counts: from then on it
     * grows because you're there.
     */
    private void look(Realm at, long key, ChunkCapture capture, long now, boolean earlier) {
        Growth growth = GrowthReader.read(capture);
        // What was known from earlier visits has to be there first.
        at.grown.join();
        GrowthStore.Entry before = at.growth.get(key);
        if (at.looked.add(key)) {
            long stayed = now - at.arrived.getOrDefault(key, at.entered);
            double speed = tuning.growthSpeed(), own = (stayed + (before == null ? 0 : before.own())) / 1000.0;
            Exposure e = GrowthClock.read(growth, speed);
            Exposure.Since since = null;
            GrowthClock.Between between = before == null ? null : GrowthClock.between(before.growth(), growth, speed);
            if (between != null) since = new Exposure.Since(before.until(), Math.max(0, between.atLeast() - (before.until() - before.looked() + stayed) / 1000.0), between.steps());
            int[] geode = growth.geode();
            if (geode != null) geode = new int[] {capture.x * 16 + geode[0], capture.minY() + geode[1], capture.z * 16 + geode[2]};
            at.exposures.put(key, new Exposure(Math.max(0, e.atLeast() - own), e.atMost(), e.plants(), e.by(), before != null ? own : earlier ? -1 : 0, e.faces(), e.clusters(), geode, since, e.tended(), Exposure.less(e.each(), own)));
        } else if (before != null && before.growth().equals(growth)) {
            return;
        }
        if (!growth.marks().isEmpty()) at.growth.put(key, new GrowthStore.Entry(capture.x, capture.z, growth, now, before == null ? now : Math.max(now, before.until()), before == null ? 0 : before.own()));
    }

    /** Forgets the chunks furthest in the past once there are too many. */
    private static void trim(Realm at) {
        if (at.reports.size() <= MAX_REPORTS) return;
        long cutoff = at.reports.values().stream().mapToLong(r -> r.time).sorted().skip(MAX_REPORTS / 10).findFirst().orElse(0);
        at.reports.values().removeIf(r -> r.time < cutoff);
        at.maps.keySet().retainAll(at.reports.keySet());
        at.exposures.keySet().retainAll(at.reports.keySet());
        at.land.keySet().retainAll(at.reports.keySet());
    }

    /**
     * A structure reaches into chunks that show nothing of it on their own but a few planks. Those that were looked at
     * before it was found get another look at once, before anybody makes something of them.
     */
    private void explain(Realm at, ChunkReport found) {
        int reach = found.signs.stream().mapToInt(s -> s.reach).max().orElse(0);
        for (int x = found.x - reach; x <= found.x + reach; x++) {
            for (int z = found.z - reach; z <= found.z + reach; z++) {
                ChunkReport r = at.reports.get(ChunkReport.key(x, z));
                if (r == null || r == found || r.around.containsAll(found.signs)) continue;
                int away = Math.max(Math.abs(x - found.x), Math.abs(z - found.z));
                for (Structures s : found.signs) {
                    if (s.reach < away || r.around.contains(s) || !r.puzzling(s) && !companion.puzzled(x, z)) continue;
                    queue.merge(ChunkPos.asLong(x, z), clock, Math::min);
                    break;
                }
            }
        }
    }

    /** The same for structures that only their shape gave away. */
    private void shapes(Realm at, List<Blueprints.Fit> found) {
        if (realm != at) return;
        for (Blueprints.Fit f : found) {
            for (int cx = f.box()[0] >> 4; cx <= f.box()[3] >> 4; cx++) for (int cz = f.box()[2] >> 4; cz <= f.box()[5] >> 4; cz++) {
                if (!at.shaped.computeIfAbsent(ChunkReport.key(cx, cz), k -> ConcurrentHashMap.newKeySet()).add(f.of())) continue;
                for (int x = cx - f.of().reach; x <= cx + f.of().reach; x++) for (int z = cz - f.of().reach; z <= cz + f.of().reach; z++) {
                    ChunkReport r = at.reports.get(ChunkReport.key(x, z));
                    if (r != null && r.masked.cover() > 0 && !r.digs.isEmpty() && !r.around.contains(f.of())) queue.merge(ChunkPos.asLong(x, z), clock, Math::min);
                }
            }
        }
    }

    /** The game's own pieces of what {@link Blueprints} knows, from its own files. For workers. */
    private static Blueprints blueprints() {
        Blueprints all = new Blueprints();
        for (Structures s : Blueprints.KNOWN) {
            UnityClient.mc().getVanillaPackResources().listResources(PackType.SERVER_DATA, "minecraft", "structure/" + (s == Structures.TRIAL_CHAMBER ? "trial_chambers" : "ancient_city"), (id, open) -> {
                try (var in = open.get()) {
                    all.add(s, id.getPath(), in);
                } catch (java.io.IOException | RuntimeException e) {
                    UnityClient.LOG.warn("Couldn't read {}", id, e);
                }
            });
        }
        return all;
    }

    private void published(Realm at, ChunkReport report, boolean fresh, boolean built) {
        if (realm != at) return;
        if (built) explain(at, report);
        for (var watcher : watchers) watcher.accept(report);
        int usual = at.usual();
        if (usual > at.told) {
            // The first chunks were looked at before the others had shown how far up this server goes.
            at.told = usual;
            for (ChunkReport r : at.reports.values()) if (r.masked.faked() < usual && (r.masked.faked() > 0 || r.host <= 4000)) queue.putIfAbsent(ChunkPos.asLong(r.x, r.z), clock + REVEAL_TICKS);
        }
        if (at.remade() != at.toldRemade || !at.early.isEmpty() && at.weighed.get() >= SAMPLE) {
            // Reports from before that was clear, one way or the other.
            for (Map.Entry<Long, ChunkReport.Changes> e : at.changes.entrySet()) {
                if (e.getValue().total() > 0 && (at.remade() != at.toldRemade || at.early.contains(e.getKey()))) queue.putIfAbsent(ChunkPos.asLong(e.getKey().intValue(), (int) (e.getKey() >> 32)), clock);
            }
            at.toldRemade = at.remade();
            at.early.clear();
        }
        if (fresh) {
            if (batch.isEmpty() && UnityClient.mc().player != null) began = UnityClient.mc().player.position();
            batch.add(report);
            latest = clock;
        }
        if (report.classification == Classification.NORMAL || report.classification == Classification.UNUSUAL) return;
        for (int i = history.size() - 1; i >= 0; i--) {
            HistoryEntry e = history.get(i);
            if (e.x != report.x || e.z != report.z || !e.dimension.equals(at.dimension)) continue;
            if (e.classification == report.classification && Math.abs(e.score - report.score) < 10) return;
            break;
        }
        String headline = report.evidence.isEmpty() ? report.classification.label : report.evidence.getFirst().title();
        history.add(new HistoryEntry(report.time, at.dimension, report.x, report.z, report.classification, report.score, headline));
        if (history.size() > MAX_HISTORY) history.removeFirst();
        historyVersion++;
    }

    // ------------------------------------------------------------ history on disk

    private static List<HistoryEntry> loadHistory(Path folder) {
        List<HistoryEntry> out = new ArrayList<>();
        JsonObject json = JsonStore.read(folder.resolve("history.json")).json();
        if (json == null) return out;
        for (JsonElement e : JsonStore.array(json, "entries")) {
            if (!(e instanceof JsonObject o)) continue;
            try {
                out.add(new HistoryEntry((long) JsonStore.number(o, "time", 0), JsonStore.string(o, "dimension", "minecraft:overworld"), (int) JsonStore.number(o, "x", 0),
                    (int) JsonStore.number(o, "z", 0), Classification.valueOf(JsonStore.string(o, "class", "")), (int) JsonStore.number(o, "score", 0), JsonStore.string(o, "headline", "")));
            } catch (IllegalArgumentException unknownClass) {
                // Skip just this entry.
            }
        }
        return out;
    }

    private void saveHistory(Realm at) {
        if (at == null || history.isEmpty()) return;
        List<HistoryEntry> copy = List.copyOf(history);
        UnityClient.get().workers.io(() -> {
            JsonArray entries = new JsonArray();
            for (HistoryEntry e : copy) {
                JsonObject o = new JsonObject();
                o.addProperty("time", e.time);
                o.addProperty("dimension", e.dimension);
                o.addProperty("x", e.x);
                o.addProperty("z", e.z);
                o.addProperty("class", e.classification.name());
                o.addProperty("score", e.score);
                o.addProperty("headline", e.headline);
                entries.add(o);
            }
            JsonObject json = new JsonObject();
            json.add("entries", entries);
            try {
                JsonStore.write(at.folder.resolve("history.json"), json);
            } catch (IOException e) {
                UnityClient.LOG.warn("Couldn't save the analysis history", e);
            }
        });
    }

    public void clearHistory() {
        history.clear();
        historyVersion++;
        Realm at = realm;
        if (at != null) UnityClient.get().workers.io(() -> {
            try {
                java.nio.file.Files.deleteIfExists(at.folder.resolve("history.json"));
            } catch (IOException e) {
                UnityClient.LOG.warn("Couldn't delete the analysis history", e);
            }
        });
    }

    public void close() {
        saveHistory(realm);
        saveGrowth(realm);
    }

    // ------------------------------------------------------------ reading

    public boolean active() {
        return active;
    }

    /** Whether this place is nothing like it was on the last visit, so that differences from then say nothing. */
    public boolean remade() {
        return realm != null && realm.remade();
    }

    /** Goes up whenever a report or map changes. */
    public int version() {
        return version.get();
    }

    public int historyVersion() {
        return historyVersion;
    }

    public Collection<ChunkReport> reports() {
        return realm == null ? List.of() : realm.reports.values();
    }

    /** Structures known to be in a chunk or to reach into it, by what's known now. Its report may be older. */
    public Set<Structures> structures(int cx, int cz) {
        Realm at = realm;
        if (at == null) return Set.of();
        Set<Structures> all = at.around(cx, cz);
        ChunkReport own = at.reports.get(ChunkReport.key(cx, cz));
        if (own != null) {
            all.addAll(own.signs);
            all.addAll(own.around);
            all.addAll(own.structures);
        }
        return all;
    }

    public ChunkReport report(int x, int z) {
        return realm == null ? null : realm.reports.get(ChunkReport.key(x, z));
    }

    /** What the bottom of this world is like. */
    public Masking.Ground ground() {
        return realm == null ? Masking.Ground.VOID : realm.ground;
    }

    public ChunkMap map(int x, int z) {
        return realm == null ? null : realm.maps.get(ChunkReport.key(x, z));
    }

    /** What a chunk that has changed was like on your last visit, or null. */
    public ChunkReport earlier(int x, int z) {
        return realm == null ? null : realm.earlier.get(ChunkReport.key(x, z));
    }

    /** The map of a chunk that has changed, as it was on your last visit, or null. */
    public ChunkMap before(int x, int z) {
        return realm == null ? null : realm.before.get(ChunkReport.key(x, z));
    }

    /** Whether a chunk could be compared with how it was on your last visit. */
    public boolean compared(int x, int z) {
        return realm != null && realm.changes.containsKey(ChunkReport.key(x, z));
    }

    /** Ore counts of this dimension by day, or null outside a world. */
    public OreLog oreLog() {
        return realm == null ? null : realm.ores;
    }

    /** Every chunk of this dimension you've ever seen, or null outside a world. */
    public ExploredLog explored() {
        return realm == null ? null : realm.explored;
    }

    public List<RegionAnalyzer.Finding> findings() {
        return region.findings();
    }

    /** Findings, places and diggings of one and the same look. A new object whenever any of it changes. */
    public RegionAnalyzer.Result region() {
        return region;
    }

    public List<HistoryEntry> history() {
        return history;
    }

    /** Whether an earlier visit left a snapshot of a chunk that isn't on the map yet. */
    public boolean stored(int x, int z) {
        return realm != null && realm.store.has(x, z);
    }

    public Set<Long> storedChunks() {
        return realm == null ? Set.of() : new HashSet<>(realm.store.known());
    }

    /** Loads a remembered chunk's map in the background. */
    public void recall(int x, int z) {
        Realm at = realm;
        if (at == null) return;
        UnityClient.get().workers.io(() -> {
            long key = ChunkReport.key(x, z);
            if (at.maps.containsKey(key)) return;
            SnapshotCodec.Snapshot snapshot = at.store.read(x, z);
            if (snapshot == null) return;
            at.maps.putIfAbsent(key, new ChunkMap(x, z, snapshot.volume(), ChunkCapture.colors(snapshot.volume().palette()), true));
            version.incrementAndGet();
        });
    }

    /** Reads a stored chunk in the background and hands it to {@code then} on a worker, if there is one. */
    public void snapshot(int x, int z, java.util.function.Consumer<SnapshotCodec.Snapshot> then) {
        Realm at = realm;
        if (at == null) return;
        UnityClient.get().workers.io(() -> {
            SnapshotCodec.Snapshot snapshot = at.store.read(x, z);
            if (snapshot != null) UnityClient.get().workers.analysis(() -> then.accept(snapshot));
        });
    }

    /** Chunks being looked at now or about to be. Later second looks don't count. */
    public int waiting() {
        int ready = 0;
        for (int due : queue.values()) if (due <= clock + SETTLE_TICKS) ready++;
        return ready + UnityClient.get().workers.backlog();
    }

    public int analysed() {
        return analysed.get();
    }

    /** Average worker time per chunk, in milliseconds. */
    public double averageMillis() {
        return analysed.get() == 0 ? 0 : analysisNanos.get() / 1e6 / analysed.get();
    }
}
