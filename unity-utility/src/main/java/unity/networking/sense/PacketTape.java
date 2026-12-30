package unity.networking.sense;

import java.io.DataOutputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import unity.UnityClient;

/**
 * Writes down what the server sends for a few minutes, as a file to look into later: what arrived when, and the land as it was sent.
 * It only listens; nothing is sent, held back or changed. What's about people stays out of it: chat, names, skins, signs, the
 * server's address and whatever plugins write. Coordinates are in it.
 *
 * <p>Packets are handed over by the network thread as they are and written on a thread of its own.
 */
public final class PacketTape {
    /** Changes with the layout of the files. */
    static final int FORMAT = 1;
    /** Packets waiting to be written. More than that means the disk is stuck, and then they're counted and left out. */
    private static final int WAITING = 20_000;

    private record Item(long nanos, Packet<?> packet, String note) {}

    private static final Item END = new Item(0, null, null);

    private final Path file;
    private final long started = System.nanoTime(), limit;
    private final LinkedBlockingQueue<Item> waiting = new LinkedBlockingQueue<>(WAITING);
    private final AtomicLong taken = new AtomicLong(), lost = new AtomicLong();
    private final Map<String, Integer> counts = new TreeMap<>();
    private final Consumer<Path> done;
    private volatile long written;
    private volatile boolean closing;

    /**
     * @param file  the zip to make
     * @param limit bytes after which it stops writing
     * @param done  gets the finished file on the writing thread, or null when it couldn't be written
     */
    public PacketTape(Path file, long limit, Consumer<Path> done) {
        this.file = file;
        this.limit = limit;
        this.done = done;
        Thread thread = new Thread(this::run, "Unity packet recorder");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    /** From the network thread. Never waits. */
    public void take(Packet<?> packet, long nanos) {
        if (closing || packet == null) return;
        if (packet instanceof BundlePacket<?> bundle) {
            for (Packet<?> p : bundle.subPackets()) take(p, nanos);
            return;
        }
        if (waiting.offer(new Item(nanos, packet, null))) taken.incrementAndGet();
        else lost.incrementAndGet();
    }

    /** Something the client itself has to say, on a line of its own. */
    public void note(String text) {
        if (!closing) waiting.offer(new Item(System.nanoTime(), null, text));
    }

    public void stop() {
        if (closing) return;
        closing = true;
        Thread.ofVirtual().start(() -> {
            try {
                waiting.put(END);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    public long packets() {
        return taken.get();
    }

    public long seconds() {
        return (System.nanoTime() - started) / 1_000_000_000L;
    }

    /** Whether it has written as much as it may. */
    public boolean full() {
        return written >= limit;
    }

    private void run() {
        Path events = file.resolveSibling(file.getFileName() + ".events.tmp"), land = file.resolveSibling(file.getFileName() + ".land.tmp");
        Path result = null;
        try {
            Files.createDirectories(file.getParent());
            record(events, land);
            zip(events, land);
            result = file;
        } catch (IOException | RuntimeException | InterruptedException error) {
            UnityClient.LOG.error("The packet recording stopped", error);
        } finally {
            closing = true;
            waiting.clear();
            try {
                Files.deleteIfExists(events);
                Files.deleteIfExists(land);
            } catch (IOException error) {
                UnityClient.LOG.warn("Couldn't clear up after the packet recording", error);
            }
            done.accept(result);
        }
    }

    private void record(Path events, Path land) throws IOException, InterruptedException {
        try (BufferedWriter out = new BufferedWriter(new OutputStreamWriter(new GZIPOutputStream(Files.newOutputStream(events)), StandardCharsets.UTF_8));
             DataOutputStream chunks = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(land), 1 << 16)))) {
            chunks.writeInt(FORMAT);
            long checked = 0;
            for (Item item = waiting.take(); item != END; item = waiting.take()) {
                String line;
                try {
                    line = item.packet == null ? item.note : line(item.packet, chunks);
                } catch (RuntimeException error) {
                    // One odd packet doesn't end the recording.
                    line = "unread " + error.getClass().getSimpleName();
                }
                if (item.packet != null) counts.merge(item.packet.type().id().getPath(), 1, Integer::sum);
                if (line == null) continue;
                out.write(Long.toString((item.nanos - started) / 1_000_000));
                out.write(' ');
                out.write(line);
                out.write('\n');
                if (++checked % 256 == 0) written = Files.size(events) + Files.size(land);
            }
        }
    }

    private void zip(Path events, Path land) throws IOException {
        try (ZipOutputStream out = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(file)))) {
            out.putNextEntry(new ZipEntry("about.txt"));
            StringBuilder about = new StringBuilder("UNITY PACKET RECORDING, layout " + FORMAT + "\nMinecraft " + net.minecraft.SharedConstants.getCurrentVersion().name() + ", " + seconds() + " s, " + taken + " packets, " + lost + " left out because the disk was too slow\n\nHow many of each kind arrived:\n");
            counts.forEach((name, n) -> about.append(name).append(' ').append(n).append('\n'));
            out.write(about.toString().getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
            // Both are packed already.
            out.setLevel(0);
            out.putNextEntry(new ZipEntry("events.txt.gz"));
            Files.copy(events, out);
            out.closeEntry();
            out.putNextEntry(new ZipEntry("land.bin.gz"));
            Files.copy(land, out);
            out.closeEntry();
        }
    }

    /** What to write about a packet, or null for those that are only counted. */
    static String line(Packet<?> packet, DataOutputStream land) throws IOException {
        return switch (packet) {
            case ClientboundLevelChunkWithLightPacket p -> chunk(p, land);
            case ClientboundForgetLevelChunkPacket p -> "forget " + p.pos().x + " " + p.pos().z;
            case ClientboundLightUpdatePacket p -> "light " + p.getX() + " " + p.getZ() + " " + lights(p.getLightData());
            case ClientboundBlockUpdatePacket p -> "block " + at(p.getPos()) + " " + name(p.getBlockState());
            case ClientboundSectionBlocksUpdatePacket p -> {
                StringBuilder out = new StringBuilder("blocks");
                p.runUpdates((pos, state) -> out.append(' ').append(at(pos)).append(' ').append(name(state)).append(';'));
                yield out.toString();
            }
            case ClientboundBlockEntityDataPacket p -> "entityblock " + at(p.getPos()) + " " + BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(p.getType()).getPath() + " " + p.getTag().size();
            case ClientboundBlockEventPacket p -> "blockevent " + at(p.getPos()) + " " + name(p.getBlock()) + " " + p.getB0() + " " + p.getB1();
            case ClientboundBlockDestructionPacket p -> "cracks " + at(p.getPos()) + " by " + p.getId() + " " + p.getProgress();
            case ClientboundLevelEventPacket p -> "levelevent " + at(p.getPos()) + " " + p.getType() + " " + p.getData();
            case ClientboundSoundPacket p -> "sound " + at(p.getX(), p.getY(), p.getZ()) + " " + p.getSound().value().location() + " " + p.getSource().getName() + " " + round(p.getVolume()) + " " + round(p.getPitch());
            case ClientboundSoundEntityPacket p -> "sound of " + p.getId() + " " + p.getSound().value().location() + " " + round(p.getVolume());
            case ClientboundLevelParticlesPacket p -> "particles " + at(p.getX(), p.getY(), p.getZ()) + " " + BuiltInRegistries.PARTICLE_TYPE.getKey(p.getParticle().getType()).getPath() + " " + p.getCount();
            case ClientboundExplodePacket p -> "explosion " + at(p.center().x, p.center().y, p.center().z);
            case ClientboundAddEntityPacket p -> "add " + p.getId() + " " + BuiltInRegistries.ENTITY_TYPE.getKey(p.getType()).getPath() + " " + at(p.getX(), p.getY(), p.getZ()) + " " + p.getData();
            case ClientboundRemoveEntitiesPacket p -> "remove " + p.getEntityIds();
            case ClientboundEntityPositionSyncPacket p -> "sync " + p.id() + " " + at(p.values().position().x, p.values().position().y, p.values().position().z);
            case ClientboundTeleportEntityPacket p -> "teleport " + p.id();
            case ClientboundEntityEventPacket p -> "event of " + p.entityId + " " + p.getEventId();
            case ClientboundSetEntityLinkPacket p -> "leash " + p.getSourceId() + " " + p.getDestId();
            case ClientboundSetPassengersPacket p -> "riders of " + p.getVehicle() + " " + p.getPassengers().length;
            case ClientboundTakeItemEntityPacket p -> "taken " + p.getItemId() + " by " + p.getPlayerId();
            case ClientboundSetChunkCacheRadiusPacket p -> "view " + p.getRadius();
            case ClientboundSetSimulationDistancePacket p -> "simulation " + p.simulationDistance();
            case ClientboundSetChunkCacheCenterPacket p -> "center " + p.getX() + " " + p.getZ();
            case ClientboundSetTimePacket p -> "time " + p.gameTime();
            case ClientboundRespawnPacket p -> "respawn " + p.commonPlayerSpawnInfo().dimension().identifier();
            case ClientboundLoginPacket p -> "login " + p.playerId() + " " + p.commonPlayerSpawnInfo().dimension().identifier() + " view " + p.chunkRadius() + " simulation " + p.simulationDistance();
            case ClientboundPlayerPositionPacket p -> "moved you";
            // Only that a plugin said something, and which. What it said may be about people.
            case ClientboundCustomPayloadPacket p -> "plugin " + p.payload().type().id();
            default -> null;
        };
    }

    /** The land goes into the other file as the server sent it; only what's listed beside it is told here. */
    private static String chunk(ClientboundLevelChunkWithLightPacket p, DataOutputStream land) throws IOException {
        var data = p.getChunkData();
        FriendlyByteBuf buffer = data.getReadBuffer();
        byte[] bytes = new byte[buffer.readableBytes()];
        buffer.readBytes(bytes);
        land.writeInt(p.getX());
        land.writeInt(p.getZ());
        land.writeInt(bytes.length);
        land.write(bytes);
        var light = p.getLightData();
        bits(land, light.getBlockYMask());
        bits(land, light.getEmptyBlockYMask());
        land.writeInt(light.getBlockUpdates().size());
        for (byte[] layer : light.getBlockUpdates()) {
            land.writeInt(layer.length);
            land.write(layer);
        }
        StringBuilder out = new StringBuilder("chunk " + p.getX() + " " + p.getZ() + " " + bytes.length + " " + lights(light));
        data.getBlockEntitiesTagsConsumer(p.getX(), p.getZ()).accept((pos, type, tag) -> out.append("; ").append(at(pos)).append(' ').append(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type).getPath()));
        return out.toString();
    }

    private static void bits(DataOutputStream to, BitSet set) throws IOException {
        long[] words = set.toLongArray();
        to.writeInt(words.length);
        for (long w : words) to.writeLong(w);
    }

    private static String lights(ClientboundLightUpdatePacketData d) {
        return "lit " + d.getBlockYMask() + " dark " + d.getEmptyBlockYMask();
    }

    private static String at(BlockPos p) {
        return p.getX() + " " + p.getY() + " " + p.getZ();
    }

    private static String at(double x, double y, double z) {
        return round(x) + " " + round(y) + " " + round(z);
    }

    private static String round(double d) {
        return String.format(Locale.ROOT, "%.2f", d);
    }

    private static String name(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).getPath();
    }

    /** The block with its state, as commands write it. */
    private static String name(BlockState state) {
        String own = name(state.getBlock());
        if (state.getValues().isEmpty()) return own;
        StringBuilder out = new StringBuilder(own).append('[');
        state.getValues().forEach((k, v) -> out.append(out.charAt(out.length() - 1) == '[' ? "" : ",").append(k.getName()).append('=').append(v));
        return out.append(']').toString();
    }
}
