package unity.test;

import static unity.test.Driver.*;

import java.util.List;
import java.util.Properties;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unity.UnityClient;
import unity.gui.clickgui.UnityScreen;
import unity.networking.sense.ChunkTraffic;
import unity.networking.sense.Correlation;
import unity.networking.sense.PacketIntel;
import unity.networking.sense.PacketKind;
import unity.networking.sense.PacketLog;
import unity.networking.sense.PacketRates.Measure;

/** PacketSense against a real server over a real connection. */
@SuppressWarnings("UnstableApiUsage")
final class PacketSuite {
    private static final Logger LOG = LoggerFactory.getLogger("unity-test");
    private static final int NONE = PacketLog.NONE;

    private PacketSuite() {}

    private static PacketIntel intel() {
        return unity().packets;
    }

    private static List<PacketLog.Event> events(Driver d, String words, PacketKind... kinds) {
        return d.ask(() -> {
            PacketLog.Filter f = new PacketLog.Filter();
            if (kinds.length > 0) f.kinds.retainAll(List.of(kinds));
            f.text(words);
            return java.util.Arrays.stream(intel().log.find(f, 5000)).mapToObj(intel().log::get).filter(java.util.Objects::nonNull).toList();
        });
    }

    private static void recording(Driver d, TestDedicatedServerContext server, BlockPos spot) throws Exception {
        java.nio.file.Path folder = unity.modules.world.BunnyDebug.folder();
        d.enable("bunny-debug");
        d.game.getInput().pressKey(org.lwjgl.glfw.GLFW.GLFW_KEY_F8);
        d.until("it to record", 40, () -> unity().modules.get(unity.modules.world.BunnyDebug.class).recording());
        server.runCommand("setblock " + (spot.getX() + 1) + " " + (spot.getY() + 6) + " " + spot.getZ() + " barrel[facing=up]");
        server.runCommand("summon cow " + spot.getX() + " " + (spot.getY() + 3) + " " + spot.getZ());
        server.runCommand("playsound block.chest.open block Player0 " + spot.getX() + " " + spot.getY() + " " + spot.getZ());
        server.runCommand("say a secret word");
        // Land that wasn't there before.
        server.runCommand("tp Player0 " + (spot.getX() + 700) + " 150 " + spot.getZ());
        d.game.waitTicks(200);
        that(String.valueOf(d.ask(() -> unity().modules.get(unity.modules.world.BunnyDebug.class).status())).startsWith("REC"), "it doesn't say that it records");
        d.game.getInput().pressKey(org.lwjgl.glfw.GLFW.GLFW_KEY_F8);
        d.until("it to stop", 40, () -> !unity().modules.get(unity.modules.world.BunnyDebug.class).recording());
        d.game.waitTicks(60);
        java.nio.file.Path file;
        try (var all = java.nio.file.Files.list(folder)) {
            List<java.nio.file.Path> files = all.toList();
            same(1, files.size(), "files: " + files);
            file = files.getFirst();
        }
        String about, events;
        int chunks = 0;
        long bytes = 0;
        try (var zip = new java.util.zip.ZipFile(file.toFile())) {
            about = new String(zip.getInputStream(zip.getEntry("about.txt")).readAllBytes());
            events = new String(new java.util.zip.GZIPInputStream(zip.getInputStream(zip.getEntry("events.txt.gz"))).readAllBytes());
            try (var land = new java.io.DataInputStream(new java.io.BufferedInputStream(new java.util.zip.GZIPInputStream(zip.getInputStream(zip.getEntry("land.bin.gz")))))) {
                same(1, land.readInt(), "layout");
                while (land.available() > 0) {
                    land.readInt();
                    land.readInt();
                    int n = land.readInt();
                    land.skipNBytes(n);
                    bytes += n;
                    for (int i = 0; i < 2; i++) land.skipNBytes(land.readInt() * 8L);
                    for (int i = land.readInt(); i > 0; i--) land.skipNBytes(land.readInt());
                    chunks++;
                }
            }
        }
        LOG.info("RESULT recording: {} kB, {} chunks of {} kB, {} lines, {}", java.nio.file.Files.size(file) / 1024, chunks, bytes / 1024, events.lines().count(), about.replace('\n', '|'));
        that(events.contains(" block " + (spot.getX() + 1) + " " + (spot.getY() + 6) + " " + spot.getZ() + " barrel[facing=up,open=false]"), "the barrel isn't in it");
        that(events.lines().anyMatch(l -> l.matches("\\d+ add \\d+ cow .*")), "the cow isn't in it");
        that(events.contains("minecraft:block.chest.open"), "the sound isn't in it");
        that(events.lines().filter(l -> l.matches("\\d+ chunk .*")).count() == chunks && chunks > 50, chunks + " chunks");
        that(events.lines().noneMatch(l -> l.contains(" unread ")), "something couldn't be read: " + events.lines().filter(l -> l.contains(" unread ")).limit(3).toList());
        that(!events.contains("secret") && !events.contains("Player0") && !about.contains("Player0") && !events.contains("localhost") && !events.contains("127.0.0.1"), "there's something about people in it");
        server.runCommand("tp Player0 " + spot.getX() + " " + (spot.getY() + 2) + " " + (spot.getZ() - 3));
        d.game.waitTicks(100);
    }

    static void run(Driver d) {
        Properties properties = new Properties();
        properties.setProperty("gamemode", "creative");
        properties.setProperty("spawn-protection", "0");
        try (TestDedicatedServerContext server = d.game.worldBuilder().createServer(properties); TestServerConnection connection = server.connect()) {
            connection.getClientWorld().waitForChunksRender(4800);
            d.game.getInput().resizeWindow(1280, 720);
            server.runCommand("gamerule spawn_mobs false");
            server.runCommand("kill @e[type=!player]");
            BlockPos near = d.ask(() -> UnityClient.mc().player.blockPosition()).offset(5, 0, 5);
            // Everything here is placed within four blocks of it, and has to stay in one chunk.
            BlockPos spot = near.offset(-Math.max(0, (near.getX() & 15) - 11), 0, -Math.max(0, (near.getZ() & 15) - 11));
            int cx = spot.getX() >> 4, cz = spot.getZ() >> 4;
            d.check("records nothing while it's off", () -> {
                d.game.waitTicks(20);
                that(!d.ask(() -> intel().active()), "is running");
                same(0L, d.ask(() -> intel().log.end()), "events");
                same(0, d.ask(() -> intel().traffic.size()), "chunks");
            });
            d.enable("packet-sense");
            d.game.waitTicks(30);
            d.check("measures sizes, waiting and work on a real connection", () -> {
                that(d.ask(() -> intel().measured()), "no sizes");
                set(d, server, spot, "gold_block");
                List<PacketLog.Event> found = events(d, "gold");
                same(1, found.size(), "gold blocks");
                PacketLog.Event e = found.getFirst();
                same(PacketKind.BLOCK, e.kind(), "kind");
                same("block_update", e.type(), "type");
                same("gold_block", e.what(), "what");
                same(cx + ", " + cz, e.x() + ", " + e.z(), "chunk");
                that(e.incoming() && e.size() >= 9 && e.size() < 30, "size " + e.size());
                that(e.waited() >= 0 && e.waited() < 2_000_000 && e.handled() >= 0 && e.handled() < 1_000_000, "waited " + e.waited() + ", took " + e.handled());
                List<PacketLog.Event> sent = events(d, "move player").stream().filter(p -> !p.incoming()).toList();
                LOG.info("Gold block: {}; {} movements sent, first {}", e, sent.size(), sent.isEmpty() ? null : sent.getFirst());
                List<PacketLog.Event> own = events(d, "client tick end");
                // The latest may still be on its way through the encoder.
                long sized = own.stream().filter(p -> !p.incoming() && p.size() > 0 && p.size() < 5).count();
                that(own.size() > 5 && sized >= own.size() - 4, "only " + sized + " of " + own.size() + " packets sent have a size, newest first: " + own.stream().map(p -> p.size() > 0 ? "y" : "-").toList());
            });
            d.check("follows entities from coming to going", () -> {
                server.runCommand("summon cow " + at(spot) + " {Tags:[\"one\"]}");
                d.game.waitTicks(20);
                PacketLog.Event came = events(d, "cow", PacketKind.SPAWN).getFirst();
                same(cx + ", " + cz, came.x() + ", " + came.z(), "where it appeared");
                server.runCommand("tp @e[tag=one] " + at(spot.offset(1, 0, 0)));
                d.game.waitTicks(20);
                List<PacketLog.Event> all = events(d, "#" + came.entity());
                that(all.stream().anyMatch(e -> e.kind() == PacketKind.MOVE && "cow".equals(e.what()) && e.located()), "no movement with a name and a place: " + all);
                that(all.stream().anyMatch(e -> e.kind() == PacketKind.ENTITY), "no details");
                server.runCommand("kill @e[tag=one]");
                d.game.waitTicks(40);
                List<PacketLog.Event> gone = events(d, "#" + came.entity(), PacketKind.REMOVE);
                same(1, gone.size(), "removals");
                same("cow", gone.getFirst().what(), "what was removed");
                that(gone.getFirst().located(), "nowhere");
            });
            d.check("sorts block changes by who could have made them", () -> {
                server.runCommand("fill " + at(spot) + " " + at(spot.offset(2, 2, 2)) + " diamond_block");
                shown(d, spot.offset(2, 2, 2), "diamond_block");
                List<PacketLog.Event> whole = events(d, "section blocks", PacketKind.SECTION);
                that(!whole.isEmpty() && whole.stream().mapToInt(PacketLog.Event::count).sum() >= 27, "section updates " + whole);
                ChunkTraffic.Burst nobody = d.ask(() -> intel().traffic.get(cx, cz).bursts.getLast());
                same(ChunkTraffic.Who.NOBODY, nobody.who, "who");
                that(nobody.blocks().contains("diamond block"), nobody.blocks());
                ServerPlayer vega = Worlds.join(server, "Vega");
                try {
                    server.runCommand("tp Vega " + at(spot.offset(3, 0, 0)));
                    d.until("Vega to come into view", 200, () -> UnityClient.mc().level.players().stream().anyMatch(p -> p != UnityClient.mc().player && p.position().distanceTo(spot.getBottomCenter()) < 4));
                    set(d, server, spot.offset(1, 0, 0), "emerald_block");
                    LOG.info("Who changed what: {}", d.ask(() -> intel().traffic.get(cx, cz).bursts.stream().map(b -> b.who + " " + b.name + " " + b.blocks() + " " + b.distance).toList()));
                    ChunkTraffic.Burst hers = d.ask(() -> intel().traffic.get(cx, cz).bursts.getLast());
                    same(ChunkTraffic.Who.SEEN, hers.who, "who");
                    same("Vega", hers.name, "name");
                    that(hers.distance > 1 && hers.distance < 5, "distance " + hers.distance);
                    int before = d.ask(() -> intel().traffic.get(cx, cz).natural);
                    set(d, server, spot.offset(0, 0, 4), "short_grass");
                    same(before + 1, d.ask(() -> intel().traffic.get(cx, cz).natural), "grass");
                } finally {
                    server.runOnServer(s -> s.getPlayerList().remove(vega));
                    d.game.waitTicks(20);
                }
            });
            d.check("times the server's answers to the player's own actions", () -> {
                BlockPos below = d.ask(() -> UnityClient.mc().player.blockPosition().below());
                d.tell(() -> UnityClient.mc().player.setXRot(90));
                d.game.waitTicks(3);
                d.game.getInput().pressMouse(0);
                d.game.waitTicks(20);
                List<PacketLog.Event> acks = events(d, "block changed ack", PacketKind.LATENCY);
                that(!acks.isEmpty(), "no answer to breaking " + below);
                PacketLog.Event ack = acks.getFirst();
                that(ack.trip() >= 0 && ack.trip() < 3000, "answered after " + ack.trip());
                float[] trips = d.ask(() -> intel().rates.of(Measure.TRIP, System.currentTimeMillis(), 1, 60));
                that(trips[0] >= 0, "not in the charts");
                LOG.info("Answered after {} ms", ack.trip());
            });
            d.check("marks corrections and dimension changes", () -> {
                server.runCommand("tp @a[name=!Vega] ~ ~5 ~");
                d.game.waitTicks(20);
                List<PacketLog.Event> moved = events(d, "", PacketKind.POSITION).stream().filter(PacketLog.Event::incoming).toList();
                that(!moved.isEmpty() && moved.getFirst().located(), "no position sync");
                that(d.ask(() -> intel().moments().stream().anyMatch(m -> m.sort() == PacketIntel.Moment.Sort.MOVED)), "no mark");
                int chunks = d.ask(() -> intel().traffic.size());
                that(chunks > 20, chunks + " chunks known");
                server.runCommand("execute in minecraft:the_nether run tp @a 0 90 0");
                d.until("the other dimension", 400, () -> UnityClient.mc().level != null && UnityClient.mc().level.dimension().identifier().getPath().equals("the_nether"));
                d.until("the chunk arrived in", 600, () -> intel().traffic.get(0, 0) != null && intel().traffic.get(0, 0).here());
                PacketLog.Event e = events(d, "", PacketKind.DIMENSION).getFirst();
                same("the_nether", e.what(), "dimension");
                that(d.ask(() -> intel().moments().stream().anyMatch(m -> m.sort() == PacketIntel.Moment.Sort.DIMENSION)), "no mark");
                server.runCommand("execute in minecraft:overworld run tp @a " + at(spot.above(3)));
                d.until("the way back", 400, () -> UnityClient.mc().level != null && UnityClient.mc().level.dimension().identifier().getPath().equals("overworld"));
                d.game.waitTicks(60);
            });
            d.check("the charts agree with the timeline", () -> {
                long[] both = d.ask(() -> {
                    long now = System.currentTimeMillis(), done = now / 1000 * 1000;
                    int[] n = {0};
                    intel().log.since(done - 20_000, (kind, in, type, time, x, z, entity, size) -> {
                        if (in && time < done) n[0]++;
                    });
                    float sum = 0;
                    for (float v : intel().rates.of(Measure.RECEIVED, now, 20, 1)) sum += v;
                    return new long[] {n[0], Math.round(sum)};
                });
                LOG.info("20 s: {} in the timeline, {} in the charts", both[0], both[1]);
                that(both[0] > 100 && Math.abs(both[0] - both[1]) <= 3, both[0] + " and " + both[1]);
            });
            d.check("puts what was sent next to what's worked out", () -> {
                d.enable("deep-scan", "chunk-sleuth");
                d.game.waitTicks(100);
                set(d, server, spot.offset(0, 1, 0), "beacon");
                server.runCommand("summon pig " + at(spot.offset(3, 0, 3)));
                d.until("the pig", 200, () -> java.util.stream.StreamSupport.stream(UnityClient.mc().level.entitiesForRendering().spliterator(), false).anyMatch(e -> e.getType() == net.minecraft.world.entity.EntityType.PIG));
                d.game.waitTicks(10);
                Correlation k = d.ask(() -> Correlation.of(cx, cz));
                LOG.info("Sent {}", k.sent());
                LOG.info("Guessed {}", k.guessed());
                that(k.sent().stream().anyMatch(l -> l.title().equals("Loaded")), "doesn't say it's loaded");
                that(k.sent().stream().anyMatch(l -> l.title().contains("nobody in view")), "doesn't say nobody was near");
                that(k.sent().stream().anyMatch(l -> l.detail().contains("pig")), "no pig");
                that(k.guessed().stream().anyMatch(l -> l.title().contains("score")), "no score");
                Correlation far = d.ask(() -> Correlation.of(500, 500));
                same("Never received", far.sent().getFirst().title(), "a chunk nobody sent");
                same(0, far.guessed().size(), "guesses about it");
                d.disable("deep-scan", "chunk-sleuth");
            });
            d.check("Bunny Debug records what's sent into a file without anything about people", () -> recording(d, server, spot));
            d.check("the pages answer", () -> pages(d));
            d.check("costs next to nothing", () -> {
                // What listening adds to a packet, as the game's own thread sees it.
                double[] each = d.ask(() -> {
                    var p = new net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket(spot, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                    var in = new unity.events.Events.PacketIn(p, System.nanoTime());
                    for (int i = 0; i < 20_000; i++) one(p, in);
                    long start = System.nanoTime();
                    for (int i = 0; i < 20_000; i++) one(p, in);
                    return new double[] {(System.nanoTime() - start) / 20_000e3};
                });
                LOG.info("MEASURE listening to a packet takes {} us", String.format("%.2f", each[0]));
                that(each[0] < 40, each[0] + " us a packet");
            });
            d.check("forgets when told to", () -> {
                d.tell(() -> intel().clear());
                that(events(d, "gold").isEmpty(), "still there");
                d.disable("packet-sense");
                d.game.waitTicks(3);
                long end = d.ask(() -> intel().log.end());
                d.game.waitTicks(20);
                same(end, d.ask(() -> intel().log.end()), "events after switching off");
            });
            d.close();
        }
    }

    private static void one(net.minecraft.network.protocol.Packet<?> p, unity.events.Events.PacketIn in) {
        unity().events.post(in);
        intel().handling(p);
        intel().handled(p);
    }

    private static void pages(Driver d) {
        var ui = UnityScreen.ui();
        d.open("packets");
        d.game.waitTicks(20);
        d.point(ui, "packets/all");
        d.game.waitTicks(4);
        d.shot("packets-dashboard");
        d.click("packets/range/1");
        d.game.waitTicks(10);
        d.tell(() -> ui.scrollTo("packets/dash", 10_000));
        d.game.waitTicks(4);
        d.point(ui, "packets/heat");
        d.game.waitTicks(4);
        d.shot("packets-dashboard-below");
        d.click("packets/tabs/1");
        d.settle();
        d.shot("packets-timeline");
        d.click("timeline/search");
        d.game.getInput().typeChars("gold");
        d.game.waitTicks(12);
        d.click("timeline/row/0");
        d.settle();
        d.shot("packets-found");
        d.click("timeline/place");
        d.settle();
        d.find(ui, "timeline/chunk");
        d.click("timeline/map");
        d.settle();
        same("traffic", d.ask(() -> unity().layout.page), "page");
        d.shot("packets-chunk");
        d.click("traffic/packets");
        d.settle();
        same("timeline", d.ask(() -> unity().layout.page), "page");
        d.click("timeline/chunk");
        d.game.waitTicks(3);
        d.click(ui, "timeline/kind/DIMENSION", 1);
        d.game.waitTicks(12);
        d.click("timeline/row/0");
        d.settle();
        d.shot("packets-dimension");
        d.drag(ui, "timeline/strip", -200, 0);
        d.game.waitTicks(6);
        d.shot("packets-back");
        d.click("timeline/live");
        d.game.waitTicks(3);
        d.click(ui, "timeline/kind/DIMENSION", 1);
        d.close();
    }

    /** Sets a block and waits until this client has it: under load that can take a while. */
    private static void set(Driver d, TestDedicatedServerContext server, BlockPos p, String block) {
        server.runCommand("setblock " + at(p) + " " + block);
        shown(d, p, block);
    }

    private static void shown(Driver d, BlockPos p, String block) {
        d.until(block + " at " + at(p), 200, () -> net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(UnityClient.mc().level.getBlockState(p).getBlock()).getPath().equals(block));
        d.game.waitTicks(3);
    }

    private static String at(BlockPos p) {
        return p.getX() + " " + p.getY() + " " + p.getZ();
    }
}
