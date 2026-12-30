package unity.test;

import static unity.test.Driver.that;
import static unity.test.Driver.same;
import static unity.test.Driver.unity;

import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import unity.UnityClient;
import unity.setting.NumberSetting;
import unity.world.underground.Availability;
import unity.world.underground.Clue;
import unity.world.underground.UndergroundReport;
import unity.world.underground.Verdict;

/** DeepScan below ground, against a server that holds sections back. */
@SuppressWarnings("UnstableApiUsage")
final class UndergroundSuite {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("unity-test");

    private UndergroundSuite() {}

    static void run(Driver d) {
        // On from the start, they would have the ground looked at before DeepScan asks.
        d.disable("new-chunks", "netherite-finder", "underground-map", "player-finder", "base-blocks");
        try (TestSingleplayerContext world = Worlds.normal(d, "4242")) {
            world.getClientWorld().waitForChunksRender(4800);
            world.getServer().runCommand("gamerule spawn_mobs false");
            d.check("looks at the nearest chunks first, and says which are waiting", () -> {
                d.enable("deep-scan");
                d.game.waitTicks(2);
                ChunkPos here = d.ask(() -> UnityClient.mc().player.chunkPosition());
                same(Availability.PENDING, d.ask(() -> unity().underground.availability(here.x + 3, here.z, 0)), "a chunk that's waiting");
                d.until("the chunk the player is in", 200, () -> !unity().underground.pending(here.x, here.z));
                that(d.ask(() -> unity().world.waiting()) > 40, "the player's chunk came late: " + d.ask(() -> unity().world.waiting()) + " left");
            });
            // They're on for everybody, and read the same lists as DeepScan.
            d.enable("player-finder", "base-blocks");
            d.set("chunk-sleuth", "Rescan every", (NumberSetting n) -> n.set(n.min));
            ChunkPos home = d.ask(() -> UnityClient.mc().player.chunkPosition());
            d.check("knows every section of the loaded chunks, and of no others", () -> sections(d, home));
            d.check("finds nothing hidden in untouched ground", () -> quiet(d, Integer.MIN_VALUE));
            d.check("a chunk out of reach is never called empty", () -> {
                same(Availability.MISSING, d.ask(() -> unity().underground.availability(home.x + 60, home.z, 0)), "availability");
                Verdict v = d.ask(() -> unity().underground.judge(home.x + 60, home.z, -64, 15));
                same(Verdict.Level.INSUFFICIENT, v.level(), "level");
                that(v.summary().startsWith("None of this area"), v.summary());
            });
            ChunkPos secret = new ChunkPos(home.x + 2, home.z);
            BlockPos room = secret.getBlockAt(8, -28, 8);
            d.check("tells a section sent blank from a cave", () -> withheld(d, world, secret, room));
            d.check("light and a chest list give the hidden room away", () -> {
                List<Clue> clues = d.ask(() -> unity().underground.clues(secret.x, secret.z));
                that(clues.stream().anyMatch(c -> c.kind() == Clue.Kind.LIGHT && near(c, room.offset(2, 0, 0), 0)), "no torch light at " + room.offset(2, 0, 0) + ": " + clues);
                that(clues.stream().anyMatch(c -> c.kind() == Clue.Kind.HIDDEN && near(c, room, 0)), "no chest: " + clues);
                Verdict v = d.ask(() -> unity().underground.judge(secret.x, secret.z, -64, 15));
                same(Verdict.Level.POSSIBLE, v.level(), "level");
                LOG.info("Hidden room: {}% {}", Math.round(v.confidence() * 100), v.reasons());
            });
            d.check("mining, chests and sounds nobody in view made are clues", () -> signals(d, world, secret, room));
            d.check("what a player in view does isn't a clue", () -> attributed(d, world, home));
            d.check("the page shows it, and its depth range can be dragged", () -> page(d, secret));
            d.check("chunks left behind become memory, and clues are saved", () -> memory(d, world, secret));
        }
    }

    private static boolean near(Clue c, BlockPos p, int by) {
        return Math.abs(c.x() - p.getX()) <= by && Math.abs(c.y() - p.getY()) <= by && Math.abs(c.z() - p.getZ()) <= by;
    }

    private static void settled(Driver d) {
        d.game.waitTicks(30);
        d.until("the analysis", 600, () -> unity().world.waiting() == 0 && !unity().world.reports().isEmpty());
        d.game.waitTicks(5);
    }

    private static List<UndergroundReport> all(Driver d) {
        return d.ask(() -> unity().world.reports().stream().map(r -> unity().underground.report(r.x, r.z)).filter(java.util.Objects::nonNull).toList());
    }

    private static void sections(Driver d, ChunkPos home) {
        settled(d);
        List<UndergroundReport> all = all(d);
        that(all.size() > 60, "only " + all.size());
        int lit = 0, heights = 0, blank = 0, sections = 0;
        for (UndergroundReport r : all) {
            same(24, r.sections().size(), "sections");
            lit += (int) r.sections().stream().filter(s -> s.blockLight() >= 0).count();
            for (var s : r.sections()) if (s.minY() < r.surface()) that(s.blockLight() >= 0 && s.skyLight(), "no light at " + r.x() + ", " + r.z() + ", y " + s.minY());
            blank += (int) r.sections().stream().filter(s -> s.availability() == Availability.BLANK).count();
            sections += r.sections().size();
            if (r.heights()) heights++;
            same(0, r.mismatches(), "height map mismatches in " + r.x() + ", " + r.z());
            same(0, r.floorHoles(), "holes in the bedrock of " + r.x() + ", " + r.z());
        }
        LOG.info("{} chunks, {} of {} sections blank, {} with light, {} height maps", all.size(), blank, sections, lit, heights);
        same(all.size(), heights, "height maps");
        same(0, blank, "sections called blank");
        that(d.ask(() -> unity().underground.presence(home.x, home.z)) != null, "no record of the home chunk loading");
        var cover = d.ask(() -> unity().underground.coverage(home.x, home.z, -64, 15));
        same(5, cover.known(), "known sections");
    }

    private static void quiet(Driver d, int fromX) {
        List<Clue> found = d.ask(() -> unity().world.reports().stream().filter(r -> r.x > fromX).flatMap(r -> unity().underground.clues(r.x, r.z).stream()).toList());
        List<String> odd = all(d).stream().filter(r -> r.x() > fromX).flatMap(r -> r.evidence().stream().filter(e -> e.title().contains("deep") || e.title().contains("bedrock") || e.title().contains("Heights")).map(e -> r.x() + ", " + r.z() + " " + e.title() + ": " + e.detail())).toList();
        LOG.info("Untouched ground: {} clues {}, {} findings {}", found.size(), found, odd.size(), odd);
        that(found.size() <= 3 && odd.size() <= 2, found.size() + " clues and " + odd.size() + " findings in untouched ground: " + found + odd);
        List<Verdict> sure = d.ask(() -> unity().world.reports().stream().filter(r -> r.x > fromX).map(r -> unity().underground.judge(r.x, r.z, -64, 15)).filter(v -> v.level() != Verdict.Level.INSUFFICIENT).toList());
        LOG.info("Untouched ground: {} chunks judged possible {}", sure.size(), sure);
        that(sure.size() <= all(d).stream().filter(r -> r.x() > fromX).count() * 0.05, sure.size() + " untouched chunks look like activity: " + sure);
    }

    /** A lit room with a chest at y -28; then the server sends the chunk again with everything below 0 left out. */
    private static void withheld(Driver d, TestSingleplayerContext world, ChunkPos at, BlockPos room) {
        world.getServer().runOnServer(s -> {
            ServerLevel level = s.overworld();
            for (BlockPos p : BlockPos.betweenClosed(room.offset(-4, -1, -4), room.offset(4, 4, 4))) level.setBlock(p, Blocks.DEEPSLATE.defaultBlockState(), 2);
            for (BlockPos p : BlockPos.betweenClosed(room.offset(-3, 0, -3), room.offset(3, 2, 3))) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
            level.setBlock(room, Blocks.CHEST.defaultBlockState(), 2);
            level.setBlock(room.offset(2, 0, 0), Blocks.TORCH.defaultBlockState(), 2);
        });
        d.game.waitTicks(40);
        world.getServer().runOnServer(s -> {
            ServerPlayer me = s.getPlayerList().getPlayers().getFirst();
            LevelChunk chunk = s.overworld().getChunk(at.x, at.z);
            LevelChunkSection[] sections = chunk.getSections(), real = sections.clone();
            for (int i = 0; i < 4; i++) sections[i] = new LevelChunkSection(s.overworld().palettedContainerFactory());
            var packet = new ClientboundLevelChunkWithLightPacket(chunk, s.overworld().getLightEngine(), null, null);
            System.arraycopy(real, 0, sections, 0, 4);
            me.connection.send(packet);
        });
        d.until("the blank sections to be noticed", 600, () -> unity().underground.availability(at.x, at.z, -64) == Availability.BLANK);
        for (int y : new int[] {-64, -48, -32, -16}) same(Availability.BLANK, d.ask(() -> unity().underground.availability(at.x, at.z, y)), "y " + y);
        same(Availability.BLOCKS, d.ask(() -> unity().underground.availability(at.x, at.z, 0)), "y 0");
        that(d.ask(() -> unity().world.report(at.x, at.z).evidence.stream().noneMatch(e -> e.box() != null && e.box()[1] < -16 && e.box()[4] - e.box()[1] > 20)), "the blank part was taken for a dug-out room");
        same(4, d.ask(() -> unity().underground.coverage(at.x, at.z, -64, 15).blank()), "blank sections in range");
    }

    private static void signals(Driver d, TestSingleplayerContext world, ChunkPos at, BlockPos room) {
        // Cracks are only sent within 32 blocks.
        world.getServer().runCommand("gamemode spectator Player0");
        world.getServer().runCommand("tp Player0 " + (room.getX() - 18) + " " + room.getY() + " " + room.getZ());
        d.game.waitTicks(20);
        d.tell(() -> unity().underground.clear());
        int before = d.ask(() -> unity().notifications.posted());
        world.getServer().runOnServer(s -> {
            ServerLevel level = s.overworld();
            // What the server sends when a player it doesn't show digs, opens the chest and closes it.
            for (int i = 0; i < 4; i++) level.destroyBlockProgress(987654, room.offset(0, 0, 4), i * 2);
            level.blockEvent(room, Blocks.CHEST, 1, 1);
            level.playSound(null, room.getX() + 0.5, room.getY() + 0.5, room.getZ() + 0.5, SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 8, 1);
        });
        d.until("the clues", 60, () -> unity().underground.clues(at.x, at.z).stream().map(Clue::kind).distinct().filter(k -> k == Clue.Kind.BREAKING || k == Clue.Kind.SOUND).count() == 2);
        Clue mined = d.ask(() -> unity().underground.clues(at.x, at.z).stream().filter(c -> c.kind() == Clue.Kind.BREAKING).findFirst().orElseThrow());
        that(near(mined, room.offset(0, 0, 4), 1) && mined.count() >= 3, "placed at " + mined);
        Verdict v = d.ask(() -> unity().underground.judge(at.x, at.z, -64, 15));
        same(Verdict.Level.POSSIBLE, v.level(), "level");
        that(v.confidence() > 0.75 && v.confidence() <= 0.9, "confidence " + v.confidence());
        that(d.ask(() -> unity().players.all().isEmpty()), "claims to have seen a player");
        that(d.ask(() -> unity().notifications.posted()) > before, "no alert");
        same(Verdict.Level.INSUFFICIENT, d.ask(() -> unity().underground.judge(at.x, at.z, 32, 47)).level(), "outside the range");
    }

    private static void attributed(Driver d, TestSingleplayerContext world, ChunkPos home) {
        world.getServer().runCommand("gamemode creative Player0");
        BlockPos cell = home.getBlockAt(8, -40, 8);
        world.getServer().runCommand(String.format("fill %d %d %d %d %d %d deepslate", cell.getX() - 5, cell.getY() - 2, cell.getZ() - 5, cell.getX() + 5, cell.getY() + 4, cell.getZ() + 5));
        world.getServer().runCommand(String.format("fill %d %d %d %d %d %d air", cell.getX() - 2, cell.getY(), cell.getZ() - 2, cell.getX() + 2, cell.getY() + 2, cell.getZ() + 2));
        world.getServer().runCommand("tp Player0 " + cell.getX() + " " + cell.getY() + " " + cell.getZ());
        d.game.waitTicks(20);
        d.tell(() -> unity().underground.clear());
        ServerPlayer other = Worlds.join(world.getServer(), "Orion");
        world.getServer().runCommand("gamemode creative Orion");
        world.getServer().runCommand("tp Orion " + (cell.getX() + 1) + " " + cell.getY() + " " + (cell.getZ() + 1));
        d.until("Orion to be seen", 100, () -> unity().underground.judge(home.x, home.z, -64, 15).level() == Verdict.Level.CONFIRMED);
        world.getServer().runCommand("setblock " + (cell.getX() + 3) + " " + cell.getY() + " " + cell.getZ() + " crafting_table");
        d.game.waitTicks(10);
        that(d.ask(() -> unity().underground.clues().isEmpty()), "counted as a clue: " + d.ask(() -> unity().underground.clues()));
        world.getServer().runOnServer(s -> s.getPlayerList().remove(other));
        d.until("Orion to become history", 100, () -> unity().underground.judge(home.x, home.z, -64, 15).level() == Verdict.Level.HISTORICAL);
    }

    private static void page(Driver d, ChunkPos secret) {
        d.tell(() -> unity().events.post(new unity.events.Events.Tick()));
        d.game.getInput().resizeWindow(1600, 900);
        d.game.waitTicks(3);
        d.open("underground");
        d.settle();
        d.click("under/side/2");
        d.settle();
        d.shot("underground-above");
        d.click("under/side/0");
        d.settle();
        // The hidden room is two chunks to the east of the middle column.
        d.find(unity.gui.clickgui.UnityScreen.ui(), "under/column/0");
        int middle = d.ask(() -> (int) unity.gui.clickgui.UnityScreen.ui().placed.keySet().stream().filter(k -> k.startsWith("under/column/")).count()) / 2;
        d.click("under/column/" + (middle + 2));
        d.settle();
        d.shot("underground");
        d.click("under/overlay/1");
        d.settle();
        d.shot("underground-light");
        d.click("under/overlay/2");
        d.settle();
        d.shot("underground-confidence");
        d.click("under/overlay/0");
        double before = d.ask(() -> d.module("deep-scan").settings().stream().filter(s -> s.name.equals("Highest height")).map(s -> (Double) s.get()).findFirst().orElseThrow());
        d.drag(unity.gui.clickgui.UnityScreen.ui(), "under/top", 0, -60);
        double after = d.ask(() -> d.module("deep-scan").settings().stream().filter(s -> s.name.equals("Highest height")).map(s -> (Double) s.get()).findFirst().orElseThrow());
        that(after > before && (after + 1) % 16 == 0, "the range went from " + before + " to " + after);
        d.close();
        d.game.getInput().resizeWindow(854, 480);
    }

    private static void memory(Driver d, TestSingleplayerContext world, ChunkPos secret) {
        world.getServer().runCommand("gamemode spectator Player0");
        world.getServer().runCommand("tp Player0 " + secret.getMinBlockX() + " -8 " + (secret.getMinBlockZ() + 8));
        d.game.waitTicks(10);
        world.getServer().runOnServer(s -> s.overworld().destroyBlockProgress(987654, secret.getBlockAt(8, -20, 8), 5));
        d.game.waitTicks(10);
        int clues = d.ask(() -> unity().underground.clues().size());
        that(clues > 0, "nothing to save");
        world.getServer().runCommand("tp Player0 " + (secret.getMinBlockX() + 3000) + " 100 " + secret.getMinBlockZ());
        d.until("the chunk to go", 200, () -> !unity().underground.loaded(secret.x, secret.z));
        same(Availability.REMEMBERED, d.ask(() -> unity().underground.availability(secret.x, secret.z, 0)), "availability");
        same(0, d.ask(() -> unity().underground.coverage(secret.x, secret.z, -64, 15).known()), "sections still called known");
        d.until("the unload to be noted", 60, () -> unity().underground.presence(secret.x, secret.z).unloadedAt() > 0);
        d.tell(() -> unity().underground.save(true));
        java.nio.file.Path file = d.ask(() -> unity().config.folder.resolve("world").resolve(unity().session.place()).resolve("underground.json"));
        that(java.nio.file.Files.exists(file), "no " + file);
        d.tell(() -> unity().underground.clear());
        settled(d);
        // Only the new ground: the old has our own room in it.
        quiet(d, secret.x + 30);
    }
}
