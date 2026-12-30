package unity.world.underground;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import unity.UnityClient;
import unity.config.JsonStore;
import unity.core.EventManager;
import unity.events.Events;
import unity.players.PlayerIntel;
import unity.players.PlayerRecord;
import unity.players.Source;
import unity.world.WorldIntel;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Evidence;
import unity.world.analysis.Masking;
import unity.world.chunks.BlockVolume;

/**
 * DeepScan's view below ground: which chunk sections the server has sent, what's in them, and what hints at
 * players there. It rides along with {@link WorldIntel}, which copies and unpacks every chunk once, and adds
 * light, heights and the {@link Signals} the server sends in passing.
 *
 * <p>Players only ever come from {@link PlayerIntel}. In sections that weren't sent there's nothing to see,
 * and {@link #judge} says exactly that.
 */
public final class UndergroundIntel implements WorldIntel.Companion {
    /** What DeepScan's settings ask for. */
    public interface Tuning {
        boolean on();

        /** Told about every clue as it comes in. */
        void noticed(Clue clue);
    }

    /** When a chunk came and went this session. Times are 0 when it hasn't happened. */
    public record Presence(boolean loaded, int loads, long loadedAt, long unloadedAt) {}

    /** One line of the loading log. */
    public record Passage(long time, int x, int z, boolean loaded) {}

    private static final class Realm {
        final ClientLevel level;
        final String dimension;
        final Map<Long, UndergroundReport> reports = new ConcurrentHashMap<>();
        /** Only kept while somebody wants it, and for the chunks seen last. */
        final Map<Long, LitSpace> lights = Collections.synchronizedMap(new LinkedHashMap<>(64, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Long, LitSpace> eldest) {
                return size() > MAX_LIGHTS;
            }
        });
        final Map<Long, Presence> presence = new HashMap<>();
        /** The furthest a player was while the server showed them, in blocks. */
        double seen;
        final Set<Long> asked = new HashSet<>(), told = ConcurrentHashMap.newKeySet();

        Realm(ClientLevel level, String dimension) {
            this.level = level;
            this.dimension = dimension;
        }
    }

    /**
     * What {@link #capture} hands to {@link #analysed}, with the world it belongs to.
     *
     * @param lamps light from blocks in the sections the server sent it for, or null when nobody wants to know
     * @param day   the same for daylight
     * @param sentLamps light from blocks as it was sent, for sections that came empty; {@code sentDay} the same for daylight
     */
    private record Extra(Realm realm, ChunkExtras extras, BitSet relit, byte[][] lamps, byte[][] day, BitSet daybreak, byte[][] sentLamps, byte[][] sentDay) {
        /** In ground that was held back what was sent is right, and what Minecraft has made of it since isn't. */
        Extra held(int minY, int top) {
            byte[][] block = merged(extras.blockLight(), sentLamps, minY, top);
            return new Extra(realm, new ChunkExtras(block, extras.skyLight(), extras.heights(), extras.orphans()), relit, merged(lamps, sentLamps, minY, top), merged(day, sentDay, minY, top), daybreak, sentLamps, sentDay);
        }

        private static byte[][] merged(byte[][] now, byte[][] sent, int minY, int top) {
            if (now == null) return null;
            byte[][] out = now.clone();
            for (int i = 0; i < out.length && minY + i * 16 <= top; i++) if (sent[i] != null) out[i] = sent[i];
            return out;
        }
    }


    private static final int MAX_REPORTS = 6000, MAX_LIGHTS = 2000, PASSAGES = 200;
    private static final Map<String, Boolean> GLOWS = new ConcurrentHashMap<>();
    private static final Predicate<String> EMITS = id -> GLOWS.computeIfAbsent(id, UndergroundIntel::glows);

    private final ClueLog clues = new ClueLog();
    private final Signals signals = new Signals(this::notice, this::outside);
    /** Signs of somebody above the ground, the newest last. Only kept for a while and never saved. */
    private final ArrayDeque<Clue> outside = new ArrayDeque<>();
    private final List<Passage> passages = new ArrayList<>();
    private final AtomicInteger version = new AtomicInteger();
    private Map<Long, List<Inference.Seen>> players = Map.of();
    private volatile Realm realm;
    /** Sections whose light the server has sent anew since the last look, by chunk. Client thread. */
    private final Map<Long, BitSet> relit = new HashMap<>();
    /** Kept whether or not anything here is on: there's no asking for it later. Client thread. */
    private final Map<Long, SentLight> arrived = new HashMap<>();
    /** Chunks that were looked at before their light had come. Client thread. */
    private final Set<Long> early = new HashSet<>();
    private volatile boolean active, lighting;
    private Tuning tuning;
    private final List<java.util.function.BooleanSupplier> users = new ArrayList<>(), lightUsers = new ArrayList<>();
    private Path file;
    private int clock;
    private ServerView view;
    private Realm viewed;
    private long viewedAt;

    public void start(EventManager events, WorldIntel world) {
        world.companion(this);
        events.on(Events.WorldChange.class, e -> enter());
        events.on(Events.Tick.class, e -> tick());
        events.on(Events.PacketIn.class, e -> {
            // Chunk lists are kept even while this is off, so switching it on later still knows them.
            if (active || e.packet() instanceof net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket) signals.packet(e.packet());
        });
        events.on(Events.BlockChange.class, e -> {
            if (!active) return;
            Availability here = availability(e.pos().getX() >> 4, e.pos().getZ() >> 4, e.pos().getY());
            if (here == Availability.SWAPPED && world.reveals(e)) return;
            signals.changed(e, here == Availability.BLANK || here == Availability.PENDING || world.reveals(e));
        });
        events.on(Events.LightArrived.class, e -> {
            SentLight here = arrived.computeIfAbsent(ChunkPos.asLong(e.x(), e.z()), k -> new SentLight());
            here.add(UnityClient.mc().level.getChunkSource().getChunk(e.x(), e.z(), ChunkStatus.FULL, false), e);
            if (!e.update()) {
                // Looked at before its light was here: what was read then says nothing.
                if (!early.remove(ChunkPos.asLong(e.x(), e.z()))) return;
                relit.computeIfAbsent(ChunkPos.asLong(e.x(), e.z()), k -> new BitSet()).or(e.block());
                here.anew.or(e.sky());
                world.relit(e.x(), e.z());
                return;
            }
            if (!lighting) return;
            here.anew.or(e.sky());
            // Daylight changes all the time up on the surface. It's news where nothing else is known.
            LitSpace known = light(e.x(), e.z());
            int low = e.sky().nextSetBit(0);
            if (known != null && low >= 0 && known.minY + (low - 1) * 16 <= known.top) world.relit(e.x(), e.z());
        });
        events.on(Events.ChunkLoad.class, e -> {
            signals.loaded(e.chunk());
            relit.remove(e.chunk().getPos().toLong());
            arrived.remove(e.chunk().getPos().toLong());
            early.remove(e.chunk().getPos().toLong());
            passed(e.chunk(), true);
        });
        events.on(Events.ChunkUnload.class, e -> {
            relit.remove(e.chunk().getPos().toLong());
            arrived.remove(e.chunk().getPos().toLong());
            early.remove(e.chunk().getPos().toLong());
            passed(e.chunk(), false);
        });
        events.on(Events.LightChange.class, e -> {
            if (active) relit.computeIfAbsent(ChunkPos.asLong(e.x(), e.z()), k -> new BitSet()).or(e.sections());
        });
    }

    public void tuning(Tuning tuning) {
        this.tuning = tuning;
    }

    /** Registers a module that needs the reports too, whether or not DeepScan is on. */
    public void user(java.util.function.BooleanSupplier wanted) {
        users.add(wanted);
    }

    /** Registers a module that needs {@link #light}, and the reports with it. */
    public void lightUser(java.util.function.BooleanSupplier wanted) {
        users.add(wanted);
        lightUsers.add(wanted);
    }

    private void enter() {
        signals.reset();
        outside.clear();
        relit.clear();
        passages.clear();
        players = Map.of();
        version.incrementAndGet();
        var session = UnityClient.get().session;
        ClientLevel level = UnityClient.mc().level;
        // The first chunks can be here already, and their light with them.
        Predicate<Long> gone = chunk -> level == null || !level.getChunkSource().hasChunk(ChunkPos.getX(chunk), ChunkPos.getZ(chunk));
        arrived.keySet().removeIf(gone);
        early.removeIf(gone);
        Path next = level == null ? null : UnityClient.get().config.folder.resolve("world").resolve(session.place()).resolve("underground.json");
        realm = level == null ? null : new Realm(level, session.dimension());
        // The analysis restarts with a new dimension too.
        active = false;
        // The first chunks can arrive before the change of world is noticed.
        if (level != null && UnityClient.mc().player != null) {
            var centre = UnityClient.mc().player.chunkPosition();
            int reach = UnityClient.mc().options.getEffectiveRenderDistance() + 2;
            for (int x = -reach; x <= reach; x++) for (int z = -reach; z <= reach; z++) {
                if (level.getChunkSource().hasChunk(centre.x + x, centre.z + z)) passed(centre.x + x, centre.z + z, true);
            }
        }
        if (Objects.equals(next, file)) return;
        save(false);
        clues.clear();
        clues.dirty = false;
        file = next;
        if (file != null) clues.load(JsonStore.read(file).json());
    }

    private void passed(LevelChunk chunk, boolean loaded) {
        if (realm != null && chunk.getLevel() == realm.level) passed(chunk.getPos().x, chunk.getPos().z, loaded);
    }

    private void passed(int x, int z, boolean loaded) {
        Realm at = realm;
        long now = System.currentTimeMillis();
        Presence old = at.presence.get(ChunkReport.key(x, z));
        if (old == null) old = new Presence(false, 0, 0, 0);
        at.presence.put(ChunkReport.key(x, z), loaded ? new Presence(true, old.loads + 1, now, old.unloadedAt) : new Presence(false, old.loads, old.loadedAt, now));
        passages.add(new Passage(now, x, z, loaded));
        if (passages.size() > PASSAGES) passages.removeFirst();
        version.incrementAndGet();
    }

    private void tick() {
        ClientLevel level = UnityClient.mc().level;
        boolean wanted = tuning.on();
        for (java.util.function.BooleanSupplier user : users) wanted |= user.getAsBoolean();
        if (wanted != active) {
            active = wanted;
            // Light arrives a moment after the blocks.
            if (active) UnityClient.get().world.queueLoaded(20);
            else signals.reset();
        }
        boolean light = active && lightUsers.stream().anyMatch(java.util.function.BooleanSupplier::getAsBoolean);
        if (light != lighting) {
            lighting = light;
            if (light) UnityClient.get().world.queueLoaded(20);
            else realm.lights.clear();
        }
        if (!active) return;
        clock++;
        signals.tick(level, clock % 20 == 0);
        if (clock % 5 == 0) gather();
        if (clock % 20 == 0) reconcile();
        if (clock % 600 == 0) save(false);
    }

    /** After a long jump Minecraft drops chunks without a word. */
    private void reconcile() {
        List<Long> gone = new ArrayList<>();
        realm.presence.forEach((key, p) -> {
            if (p.loaded && !loaded(key.intValue(), (int) (key >> 32))) gone.add(key);
        });
        for (long key : gone) passed((int) key, (int) (key >> 32), false);
    }

    private void notice(Clue clue) {
        Clue kept = clues.add(clue);
        version.incrementAndGet();
        tuning.noticed(kept);
    }

    private void outside(Clue clue) {
        outside.addLast(clue);
        if (outside.size() > 400) outside.removeFirst();
    }

    /** Blocks placed, cracks, chests opened and sounds above the ground, of the last hour, where no player is in view. */
    public Collection<Clue> outside() {
        long now = System.currentTimeMillis();
        outside.removeIf(c -> now - c.time() > 3_600_000);
        return outside;
    }

    /** Sorts everything known about players into chunks. */
    private void gather() {
        Map<Long, List<Inference.Seen>> next = new HashMap<>();
        long now = System.currentTimeMillis();
        String here = realm.dimension;
        for (PlayerRecord r : UnityClient.get().players.all()) {
            Source source = UnityClient.get().players.source(r);
            if (source == Source.DIRECT && r.position(source, now) instanceof PlayerRecord.Point p && p.dimension().equals(here)) realm.seen = Math.max(realm.seen, Math.sqrt(UnityClient.mc().player.distanceToSqr(p.x(), p.y(), p.z())));
            for (PlayerRecord.Point p : r.trail()) seen(next, r.name, Source.HISTORICAL, p, here);
            seen(next, r.name, source, r.position(source, now), here);
        }
        players = next;
    }

    private static void seen(Map<Long, List<Inference.Seen>> into, String name, Source source, PlayerRecord.Point p, String here) {
        if (p == null || !p.dimension().equals(here)) return;
        long key = ChunkReport.key((int) Math.floor(p.x()) >> 4, (int) Math.floor(p.z()) >> 4);
        into.computeIfAbsent(key, k -> new ArrayList<>()).add(new Inference.Seen(name, source, p.x(), p.y(), p.z(), p.time()));
    }

    /** Whether the server has sent how blocks light up a section, by its height in sections. If not, Minecraft just calls it dark. Client thread. */
    public boolean lightSent(int cx, int sy, int cz) {
        SentLight here = arrived.get(ChunkPos.asLong(cx, cz));
        return here != null && here.block.get(sy - UnityClient.mc().level.getMinSectionY() + 1);
    }

    @Override
    public List<ChunkExtras.Orphan> listed(LevelChunk chunk) {
        return orphans(chunk);
    }

    @Override
    public boolean puzzled(int x, int z) {
        UndergroundReport r = report(x, z);
        return r != null && r.clues().stream().anyMatch(c -> (c.kind() == Clue.Kind.HIDDEN || c.kind() == Clue.Kind.LIGHT) && c.confidence() > UndergroundAnalyzer.NATURAL);
    }

    /** What the server listed in a loaded chunk without sending its block. Known whether or not anything here is on. */
    public List<ChunkExtras.Orphan> orphans(LevelChunk chunk) {
        return signals.orphans(chunk);
    }

    // ------------------------------------------------------------ riding along with the chunk analysis

    @Override
    public Object capture(LevelChunk chunk) {
        Realm at = realm;
        if (!active || at == null) return null;
        int count = chunk.getSectionsCount();
        if (!arrived.containsKey(chunk.getPos().toLong())) early.add(chunk.getPos().toLong());
        SentLight came = arrived.getOrDefault(chunk.getPos().toLong(), new SentLight());
        byte[][] block = new byte[count][], lamps = lighting ? new byte[count][] : null, day = lighting ? new byte[count][] : null;
        boolean[] sky = new boolean[count];
        var light = chunk.getLevel().getLightEngine();
        for (int i = 0; i < count; i++) {
            SectionPos pos = SectionPos.of(chunk.getPos(), chunk.getSectionYFromSectionIndex(i));
            DataLayer data = light.getLayerListener(LightLayer.BLOCK).getDataLayerData(pos);
            block[i] = levels(data);
            DataLayer above = light.getLayerListener(LightLayer.SKY).getDataLayerData(pos);
            sky[i] = above != null;
            if (day == null) continue;
            // Minecraft fills in what never came, with full daylight for one. That's no news from the server.
            lamps[i] = came.block.get(i + 1) ? block[i] : null;
            day[i] = came.sky.get(i + 1) ? levels(above) : null;
        }
        int[] heights = null;
        if (chunk.hasPrimedHeightmap(Heightmap.Types.WORLD_SURFACE)) {
            heights = new int[256];
            for (int i = 0; i < 256; i++) heights[i] = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, i & 15, i >> 4) + 1;
        }
        BitSet fresh = relit.remove(chunk.getPos().toLong());
        BitSet daybreak = new BitSet();
        if (day != null) {
            daybreak.or(came.anew);
            came.anew.clear();
        }
        return new Extra(at, new ChunkExtras(block, sky, heights, signals.orphans(chunk)), fresh == null ? new BitSet() : fresh, lamps, day, daybreak, came.lamps(chunk), came.day(chunk));
    }

    /** Null where there's nothing to know, empty where it's dark throughout. */
    private static byte[] levels(DataLayer data) {
        return data == null ? null : data.isDefinitelyFilledWith(0) || data.isEmpty() ? new byte[0] : data.copy().getData();
    }

    @Override
    public void analysed(Object captured, BlockVolume volume, ChunkReport report, Masking masking, boolean sent) {
        if (!(captured instanceof Extra raw)) return;
        Extra extra = raw.held(volume.minY, masking.summary.top());
        Realm at = extra.realm;
        long key = report.key();
        UndergroundReport made = UndergroundAnalyzer.analyze(report.x, report.z, report.time, at.dimension, volume, masking, extra.extras, report, EMITS);
        UndergroundReport first = sent ? null : at.reports.get(key);
        if (first != null && !first.remembered() && masking.summary.filler() != Masking.Filler.NONE) made = made.withLightOf(first, masking.summary.top(), extra.relit);
        at.reports.put(key, made);
        if (extra.day != null) at.lights.put(key, LitSpace.of(report.x, report.z, volume.minY, extra.lamps, extra.day, masking.summary.top(), sent ? null : at.lights.get(key), extra.relit, extra.daybreak));
        if (at.reports.size() > MAX_REPORTS) {
            long cutoff = at.reports.values().stream().mapToLong(UndergroundReport::time).sorted().skip(MAX_REPORTS / 10).findFirst().orElse(0);
            at.reports.values().removeIf(r -> r.time() < cutoff);
        }
        version.incrementAndGet();
        if (report.changes == null || report.changes.deep() == 0 || !at.told.add(key)) return;
        List<Clue> away = new ArrayList<>();
        for (Section s : made.sections()) {
            if (s.changed() == 0 || s.minY() >= made.surface()) continue;
            int[] box = report.changes.box();
            away.add(new Clue(Clue.Kind.AWAY, report.time, at.dimension, (box[0] + box[3]) / 2, Math.max(box[1], Math.min(box[4], s.minY() + 8)), (box[2] + box[5]) / 2, Math.min(1, 0.4f + s.changed() / 40f), 1,
                s.changed() + (s.changed() == 1 ? " block" : " blocks") + " between y " + s.minY() + " and " + (s.minY() + 15) + " changed since your last visit."));
        }
        if (!away.isEmpty()) UnityClient.mc().execute(() -> {
            if (realm == at) away.forEach(this::notice);
        });
    }

    private static boolean glows(String id) {
        Identifier name = Identifier.tryParse(id);
        return name != null && BuiltInRegistries.BLOCK.getOptional(name).map(b -> b.getStateDefinition().getPossibleStates().stream().anyMatch(s -> s.getLightEmission() > 0)).orElse(true);
    }

    // ------------------------------------------------------------ reading, on the client thread

    public boolean active() {
        return active;
    }

    /** Goes up whenever something here changes. */
    public int version() {
        return version.get();
    }

    public UndergroundReport report(int x, int z) {
        return realm == null ? null : realm.reports.get(ChunkReport.key(x, z));
    }

    /** Where light reaches in a chunk, if a module asked for it with {@link #lightUser}; or null. */
    public LitSpace light(int x, int z) {
        return realm == null ? null : realm.lights.get(ChunkReport.key(x, z));
    }

    public boolean loaded(int x, int z) {
        ClientLevel level = UnityClient.mc().level;
        return level != null && level.getChunkSource().hasChunk(x, z);
    }

    /** What this server lets you see below the ground, or null outside a world. Worked out at most once a second. */
    public ServerView view() {
        Realm at = realm;
        if (at == null || UnityClient.mc().player == null) return null;
        long now = System.currentTimeMillis();
        if (view != null && viewed == at && now - viewedAt < 1000) return view;
        var centre = UnityClient.mc().player.chunkPosition();
        List<ServerView.Chunk> looked = new ArrayList<>();
        int loaded = 0, reach = 0;
        for (Map.Entry<Long, Presence> e : at.presence.entrySet()) {
            if (!e.getValue().loaded) continue;
            int x = e.getKey().intValue(), z = (int) (e.getKey() >> 32), distance = Math.max(Math.abs(x - centre.x), Math.abs(z - centre.z));
            loaded++;
            reach = Math.max(reach, distance);
            ChunkReport r = UnityClient.get().world.report(x, z);
            if (r != null) looked.add(new ServerView.Chunk(distance, r.masked));
        }
        viewed = at;
        viewedAt = now;
        return view = ServerView.of(looked, loaded, reach, at.seen);
    }

    /** When a chunk came and went, or null when it hasn't been here this session. */
    public Presence presence(int x, int z) {
        return realm == null ? null : realm.presence.get(ChunkReport.key(x, z));
    }

    public List<Passage> passages() {
        return passages;
    }

    /** What's known about one section now. A chunk that has gone is remembered at best, whatever its report says. */
    public Availability availability(int cx, int cz, int y) {
        UndergroundReport r = report(cx, cz);
        Section s = r == null ? null : r.at(y);
        if (loaded(cx, cz)) return s == null || r.remembered() ? Availability.PENDING : s.availability();
        return s == null ? Availability.MISSING : Availability.REMEMBERED;
    }

    /** Whether a chunk is loaded but its first analysis isn't done. */
    public boolean pending(int cx, int cz) {
        UndergroundReport r = report(cx, cz);
        return loaded(cx, cz) && (r == null || r.remembered());
    }

    /** Fetches what an earlier visit stored about a chunk that isn't loaded, once. */
    public void recall(int x, int z) {
        Realm at = realm;
        long key = ChunkReport.key(x, z);
        if (at == null || at.reports.containsKey(key) || loaded(x, z) || !UnityClient.get().world.stored(x, z) || !at.asked.add(key)) return;
        Masking.Ground ground = UnityClient.get().world.ground();
        UnityClient.get().world.snapshot(x, z, old -> {
            UndergroundReport made = UndergroundAnalyzer.analyze(x, z, old.time(), at.dimension, old.volume(), Masking.of(old.volume(), ground), null, null, EMITS);
            if (at.reports.putIfAbsent(key, made) == null) version.incrementAndGet();
        });
    }

    public List<Clue> clues() {
        return clues.all();
    }

    /** Clues in a chunk of this dimension: noticed ones, and what the last analysis found. */
    public List<Clue> clues(int cx, int cz) {
        if (realm == null) return List.of();
        List<Clue> out = new ArrayList<>();
        for (Clue c : clues.in(cx, cz)) if (c.dimension().equals(realm.dimension)) out.add(c);
        UndergroundReport r = report(cx, cz);
        if (r != null) out.addAll(r.clues());
        return out;
    }

    public List<Inference.Seen> players(int cx, int cz) {
        return players.getOrDefault(ChunkReport.key(cx, cz), List.of());
    }

    /** What can be said about players in a chunk between two heights, both included. */
    public Verdict judge(int cx, int cz, int bottom, int top) {
        List<Inference.Seen> seen = players(cx, cz).stream().filter(s -> s.y() >= bottom && s.y() < top + 1).toList();
        List<Clue> hints = clues(cx, cz).stream().filter(c -> c.y() >= bottom && c.y() <= top).toList();
        return Inference.judge(System.currentTimeMillis(), seen, hints, terrain(cx, cz, bottom, top), coverage(cx, cz, bottom, top));
    }

    /** What the terrain analysis found that reaches into a range of heights. */
    public List<Evidence> terrain(int cx, int cz, int bottom, int top) {
        UndergroundReport r = report(cx, cz);
        return r == null ? List.of() : r.evidence().stream().filter(e -> e.box() != null && e.box()[1] <= top && e.box()[4] >= bottom).toList();
    }

    public Inference.Coverage coverage(int cx, int cz, int bottom, int top) {
        int known = 0, blank = 0, remembered = 0, missing = 0, pending = 0;
        for (int y = Math.floorDiv(bottom, 16) * 16; y <= top; y += 16) {
            switch (availability(cx, cz, y)) {
                case BLOCKS, AIR, SWAPPED, COVERED -> known++;
                case BLANK -> blank++;
                case REMEMBERED -> remembered++;
                case MISSING -> missing++;
                case PENDING -> pending++;
            }
        }
        return new Inference.Coverage(known, blank, remembered, missing, pending);
    }

    public void clear() {
        clues.clear();
        version.incrementAndGet();
    }

    public void save(boolean wait) {
        if (!clues.dirty || file == null) return;
        clues.dirty = false;
        var json = clues.save();
        Path target = file;
        Runnable job = () -> {
            try {
                JsonStore.write(target, json);
            } catch (IOException e) {
                UnityClient.LOG.error("Couldn't save what was noticed underground", e);
            }
        };
        if (wait) job.run();
        else UnityClient.get().workers.io(job);
    }
}
