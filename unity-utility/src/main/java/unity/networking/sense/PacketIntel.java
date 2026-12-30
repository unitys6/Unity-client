package unity.networking.sense;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import unity.UnityClient;
import unity.core.EventManager;
import unity.events.Events;
import unity.world.analysis.Nature;
import unity.world.chunks.ChunkCapture;

/**
 * PacketSense's memory: what the server and the client told each other, when, about which chunk and which
 * entity, and how long the game took over it. It listens and nothing else: no packet is held back, changed,
 * made up or answered here.
 */
public final class PacketIntel {
    public interface Tuning {
        boolean on();

        boolean wants(PacketKind kind);

        /** Whether what the client sends is recorded as well. */
        boolean sent();

        /** How many packets to remember. */
        int keep();

        /** Milliseconds a single packet may hold up the game before it's worth a mention, or 0 to never say so. */
        int slow();

        void slow(Moment moment);
    }

    /** Something out of the ordinary, for the activity timeline. */
    public record Moment(long time, Sort sort, String text) {
        public enum Sort {
            DIMENSION("New dimension", "globe", PacketKind.Group.YOU.color), MOVED("Moved by the server", "locate-fixed", PacketKind.Group.YOU.color),
            SILENCE("Silence", "unplug", 0xFFF2555A), SLOW("Held up the game", "hourglass", 0xFFF5B83D), SPIKE("Ping spike", "timer", 0xFFF5B83D);

            public final String label, icon;
            public final int color;

            Sort(String label, String icon, int color) {
                this.label = label;
                this.icon = icon;
                this.color = color;
            }
        }
    }

    private record Pending(Packet<?> packet, long id, long nanos, PacketKind kind, int entity, boolean self, int x, int z) {}

    private record Unsized(Packet<?> packet, long id) {}

    private static final int WAITING = 6000, MOMENTS = 200;
    /** Nothing at all for this long, in seconds, is a silence. Servers send something every tick or so. */
    private static final double QUIET = 1.5;
    /** From how far away a player can change a block, in metres, with some room for lag. */
    private static final double REACH = 7.5;

    public final PacketLog log = new PacketLog(20_000);
    public final PacketRates rates = new PacketRates();
    public final ChunkTraffic traffic = new ChunkTraffic();
    private final PacketReading reading = new PacketReading(), sending = new PacketReading();
    /** Received, but not dealt with yet. */
    private final Deque<Pending> pending = new ArrayDeque<>();
    /** Bytes of packets that were just taken apart, and of ours that are about to be. Networks only: singleplayer passes them on as they are. */
    private final Map<Packet<?>, Integer> sizes = new IdentityHashMap<>();
    /** A queue, not a map: some packets are one and the same object every time. */
    private final Deque<Unsized> unsized = new ArrayDeque<>();
    /** When the player's block actions were sent, by number. */
    private final long[] asked = new long[256];
    private final int[] askedFor = new int[256];
    /** Where the player did something to a block lately: time, x, y, z. */
    private final long[][] own = new long[16][];
    private int ownAt;
    private final List<Moment> moments = new ArrayList<>();
    private Tuning tuning;
    private volatile boolean active, measured;
    private volatile int ping = -1;
    private Pending current;
    private long started, quietSince;
    private boolean quiet;
    private int clock, usual = -1;

    public void start(EventManager events) {
        events.on(Events.PacketIn.class, e -> {
            if (active) received(e.packet(), e.nanos());
        });
        events.on(Events.PacketOut.class, e -> {
            if (active) sent(e.packet(), e.nanos());
        });
        events.on(Events.WorldChange.class, e -> {
            traffic.clear();
            quiet = false;
            if (e.level() == null) {
                synchronized (pending) {
                    pending.clear();
                }
                ping = usual = -1;
                measured = false;
            } else {
                measured = overNetwork();
                if (active) here();
            }
        });
        events.on(Events.ChunkLoad.class, e -> {
            if (active && e.chunk().getLevel() == UnityClient.mc().level) traffic.loaded(e.chunk().getPos().x, e.chunk().getPos().z, System.currentTimeMillis());
        });
        events.on(Events.ChunkUnload.class, e -> {
            if (active && e.chunk().getLevel() == UnityClient.mc().level) traffic.unloaded(e.chunk().getPos().x, e.chunk().getPos().z, System.currentTimeMillis());
        });
        events.on(Events.BlockChange.class, e -> {
            if (active) changed(e);
        });
        events.on(Events.Tick.class, e -> tick());
    }

    public void tuning(Tuning tuning) {
        this.tuning = tuning;
    }

    public boolean active() {
        return active;
    }

    private static boolean overNetwork() {
        var net = UnityClient.mc().getConnection();
        return net != null && !net.getConnection().isMemoryConnection();
    }

    /** Whether packets come over a network, so that their size is known. */
    public boolean measured() {
        return measured;
    }

    /** What was out of the ordinary, oldest first. */
    public List<Moment> moments() {
        return moments;
    }

    public void clear() {
        log.clear();
        rates.clear();
        traffic.clear();
        moments.clear();
        if (active) here();
    }

    // ------------------------------------------------------------ on the network thread

    /** From the decoder: how large a packet was before anybody else gets to see it. */
    public void decoded(Packet<?> packet, int bytes) {
        measured = true;
        synchronized (sizes) {
            if (sizes.size() > WAITING) sizes.clear();
            sizes.put(packet, bytes);
        }
    }

    /** From the encoder: how large one of ours turned out. */
    public void encoded(Packet<?> packet, int bytes) {
        rates.sentBytes(System.currentTimeMillis(), bytes);
        long id = -1;
        synchronized (unsized) {
            for (var it = unsized.iterator(); it.hasNext(); ) {
                Unsized next = it.next();
                if (next.packet != packet) continue;
                id = next.id;
                it.remove();
                break;
            }
        }
        if (id >= 0) log.sized(id, bytes);
    }

    private void received(Packet<?> packet, long nanos) {
        if (packet instanceof BundlePacket<?> bundle) {
            for (Packet<?> part : bundle.subPackets()) received(part, nanos);
            return;
        }
        long now = System.currentTimeMillis();
        reading.read(packet);
        if (reading.answers >= 0) reading.trip = answered(reading.answers, nanos);
        Integer bytes;
        synchronized (sizes) {
            bytes = sizes.remove(packet);
        }
        if (reading.trip >= 0) rates.trip(now, reading.trip);
        rates.received(now, reading.kind, bytes == null ? 0 : bytes);
        long id = tuning.wants(reading.kind) ? log.add(now, true, packet.type().id().getPath(), reading, bytes == null ? PacketLog.NONE : bytes, ping < 0 ? PacketLog.NONE : ping) : -1;
        synchronized (pending) {
            if (pending.size() < WAITING) pending.addLast(new Pending(packet, id, nanos, reading.kind, reading.entity, reading.self, reading.x, reading.z));
        }
    }

    // ------------------------------------------------------------ on whichever thread sends

    private void sent(Packet<?> packet, long nanos) {
        int sequence = PacketReading.sequence(packet);
        synchronized (asked) {
            if (sequence >= 0) {
                asked[sequence & 255] = nanos;
                askedFor[sequence & 255] = sequence;
            }
        }
        long now = System.currentTimeMillis();
        BlockPos at = packet instanceof ServerboundPlayerActionPacket p ? p.getPos() : packet instanceof ServerboundUseItemOnPacket p ? p.getHitResult().getBlockPos() : null;
        if (at != null) synchronized (own) {
            own[ownAt++ & 15] = new long[] {now, at.getX(), at.getY(), at.getZ()};
        }
        rates.sent(now);
        if (!tuning.sent()) return;
        synchronized (sending) {
            sending.read(packet);
            if (!tuning.wants(sending.kind)) return;
            long id = log.add(now, false, packet.type().id().getPath(), sending, PacketLog.NONE, ping < 0 ? PacketLog.NONE : ping);
            if (!measured) return;
            synchronized (unsized) {
                if (unsized.size() > 500) unsized.removeFirst();
                unsized.addLast(new Unsized(packet, id));
            }
        }
    }

    private int answered(int sequence, long nanos) {
        synchronized (asked) {
            long at = asked[sequence & 255];
            if (at == 0 || askedFor[sequence & 255] != sequence) return -1;
            asked[sequence & 255] = 0;
            return (int) Math.min(60_000, (nanos - at) / 1_000_000);
        }
    }

    // ------------------------------------------------------------ on the client thread

    /** Right before the game deals with a packet. */
    public void handling(Packet<?> packet) {
        current = null;
        synchronized (pending) {
            // Those before it were dealt with on the network thread and never come by here.
            int before = 0;
            boolean found = false;
            for (Pending p : pending) {
                if (p.packet == packet) {
                    found = true;
                    break;
                }
                if (++before > 400) break;
            }
            if (!found) return;
            for (int i = 0; i < before; i++) pending.removeFirst();
            current = pending.removeFirst();
        }
        // Something that is about to be removed has to be looked up now.
        if (current.kind == PacketKind.REMOVE) place(current);
        started = System.nanoTime();
    }

    /** Right after the game dealt with a packet. */
    public void handled(Packet<?> packet) {
        Pending p = current;
        if (p == null || p.packet != packet) return;
        current = null;
        long now = System.currentTimeMillis();
        int wait = micros(started - p.nanos), took = micros(System.nanoTime() - started);
        rates.handled(now, took);
        if (p.id >= 0) log.handled(p.id, wait, took);
        if (p.kind != PacketKind.REMOVE) place(p);
        if (p.kind == PacketKind.DIMENSION) moment(now, Moment.Sort.DIMENSION, UnityClient.get().session.dimension());
        else if (p.kind == PacketKind.POSITION) moment(now, Moment.Sort.MOVED, "The server put you somewhere");
        int slow = tuning.slow();
        if (slow > 0 && took > slow * 1000 && p.kind != PacketKind.DIMENSION) {
            Moment m = moment(now, Moment.Sort.SLOW, Math.round(took / 1000f) + " ms for " + packet.type().id().getPath().replace('_', ' '));
            if (m != null) tuning.slow(m);
        }
    }

    /** A block the server changed: by itself, next to what the player did, near somebody in view, or by nobody to be seen. */
    private void changed(Events.BlockChange e) {
        var mc = UnityClient.mc();
        int x = e.pos().getX() >> 4, z = e.pos().getZ() >> 4;
        String before = ChunkCapture.id(e.before().getBlock()), after = ChunkCapture.id(e.after().getBlock());
        if (before.equals(after)) return;
        if (Nature.change(before, after, false, () -> ChunkCapture.wet(mc.level, e.pos()))) {
            traffic.natural(x, z);
            return;
        }
        long now = System.currentTimeMillis();
        String block = e.after().isAir() ? before : after;
        synchronized (own) {
            for (long[] did : own) {
                if (did == null || now - did[0] > 3000 || Math.abs(did[1] - e.pos().getX()) > 6 || Math.abs(did[2] - e.pos().getY()) > 6 || Math.abs(did[3] - e.pos().getZ()) > 6) continue;
                traffic.changed(x, z, now, block, ChunkTraffic.Who.YOU, null, 0);
                return;
            }
        }
        Player near = null;
        double best = REACH * REACH;
        for (Player p : mc.level.players()) {
            double d = p.getEyePosition().distanceToSqr(e.pos().getCenter());
            if (p == mc.player || d > best) continue;
            best = d;
            near = p;
        }
        if (near == null) traffic.changed(x, z, now, block, ChunkTraffic.Who.NOBODY, null, 0);
        else traffic.changed(x, z, now, block, ChunkTraffic.Who.SEEN, near.getGameProfile().name(), Math.sqrt(best));
    }

    private static int micros(long nanos) {
        return (int) Math.max(0, Math.min(Integer.MAX_VALUE, nanos / 1000));
    }

    /** Fills in where it was and what it was about, as far as only the world knows, and counts it for its chunk. */
    private void place(Pending p) {
        int x = p.x, z = p.z;
        String name = null;
        var mc = UnityClient.mc();
        if (p.self && mc.player != null) {
            x = mc.player.chunkPosition().x;
            z = mc.player.chunkPosition().z;
        } else if (p.entity != PacketLog.NONE && mc.level != null) {
            Entity e = mc.level.getEntity(p.entity);
            if (e != null) {
                x = e.chunkPosition().x;
                z = e.chunkPosition().z;
                name = e instanceof Player player ? player.getGameProfile().name() : BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
            }
        }
        if (x == PacketLog.NONE) return;
        if (p.id >= 0) log.placed(p.id, x, z, name);
        traffic.count(p.kind, x, z, System.currentTimeMillis());
    }

    private void tick() {
        boolean wanted = tuning.on();
        if (wanted != active) {
            active = wanted;
            if (active) here();
            else synchronized (pending) {
                pending.clear();
            }
            synchronized (unsized) {
                unsized.clear();
            }
        }
        if (!active) return;
        if (++clock % 20 == 0) log.resize(tuning.keep());
        long now = System.currentTimeMillis();
        var mc = UnityClient.mc();
        PlayerInfo me = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
        // Zero until the server has measured it.
        int read = me == null || me.getLatency() <= 0 ? -1 : me.getLatency();
        if (read != ping && read >= 0) {
            if (usual >= 0 && read > usual * 2 && read > usual + 80) moment(now, Moment.Sort.SPIKE, read + " ms, usually " + usual + " ms");
            usual = usual < 0 ? read : Math.round(usual * 0.8f + read * 0.2f);
        }
        ping = read;
        if (ping >= 0) rates.ping(now, ping);
        double silent = UnityClient.get().clock.quiet();
        if (silent > QUIET && !quiet) {
            quiet = true;
            quietSince = now - (long) (silent * 1000);
        } else if (quiet && silent < QUIET) {
            quiet = false;
            moment(quietSince, Moment.Sort.SILENCE, "Nothing arrived for " + unity.utils.Format.number((now - quietSince) / 1000.0, 1) + " s");
        }
    }

    /** One of a kind each second is enough. */
    private Moment moment(long time, Moment.Sort sort, String text) {
        for (int i = moments.size() - 1; i >= 0 && time - moments.get(i).time < 1000; i--) if (moments.get(i).sort == sort) return null;
        Moment m = new Moment(time, sort, text);
        moments.add(m);
        if (moments.size() > MOMENTS) moments.removeFirst();
        return m;
    }

    /** Chunks that were here before anybody watched. */
    private void here() {
        var mc = UnityClient.mc();
        if (mc.level == null || mc.player == null) return;
        long now = System.currentTimeMillis();
        int reach = mc.options.getEffectiveRenderDistance() + 2;
        var at = mc.player.chunkPosition();
        for (int z = -reach; z <= reach; z++) for (int x = -reach; x <= reach; x++) if (mc.level.getChunkSource().hasChunk(at.x + x, at.z + z)) traffic.loaded(at.x + x, at.z + z, now);
    }
}
