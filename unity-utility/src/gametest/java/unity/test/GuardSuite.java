package unity.test;

import static unity.test.Driver.same;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import unity.UnityClient;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Evidence;
import unity.world.analysis.Masking;
import unity.world.underground.Availability;
import unity.world.underground.ServerView;
import unity.world.underground.Verdict;

/** Underground detection on servers with something against x-ray: what still works, and what may not be claimed. */
@SuppressWarnings("UnstableApiUsage")
final class GuardSuite {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("unity-test");
    private static final int Y = -30;

    /** What's built in each area, and where it lies seen from the player's chunk. */
    private enum Dug {
        BASE(-3, -2), TUNNEL(0, -3), ROOM(3, 2);

        final int dx, dz;

        Dug(int dx, int dz) {
            this.dx = dx;
            this.dz = dz;
        }

        ChunkPos in(ChunkPos middle) {
            return new ChunkPos(middle.x + dx, middle.z + dz);
        }
    }

    private GuardSuite() {}

    /** @param shown the half about ground that's held back and shown later, or the one about swapped blocks */
    static void run(Driver d, boolean shown) {
        try (TestSingleplayerContext world = Worlds.normal(d, "4242")) {
            world.getClientWorld().waitForChunksRender(4800);
            world.getServer().runCommand("gamerule spawn_mobs false");
            world.getServer().runCommand("gamemode spectator Player0");
            d.enable("deep-scan", "chunk-sleuth");
            d.disable("world-finds");
            if (!shown) for (Hiding.Mode mode : new Hiding.Mode[] {Hiding.Mode.NOTHING, Hiding.Mode.ORES_LEFT_OUT, Hiding.Mode.ORES_FAKED, Hiding.Mode.LAYERS_FAKED, Hiding.Mode.AIR_FAKED}) {
                d.check("finds what's dug underground, server: " + words(mode), () -> open(d, world, mode));
            }
            if (shown) d.check("solid rock sent in place of the real ground is called hidden", () -> solid(d, world));
            if (shown) d.check("a player underground is known when the server shows them, though the ground is hidden, and not a moment longer", () -> somebody(d, world));
            if (shown) d.check("a torch lit in hidden ground is noticed by its light alone", () -> torch(d, world));
            if (shown) for (Hiding.Reveal how : Hiding.Reveal.values()) {
                for (Hiding.Mode mode : new Hiding.Mode[] {Hiding.Mode.EVERYTHING, Hiding.Mode.SOLID}) {
                    d.check("finds a base within seconds of it being shown, " + words(mode) + " before, " + how.name().toLowerCase() + " sent", () -> revealed(d, world, mode, how));
                }
            }
            if (shown) d.check("ground shown before the first look at it isn't taken for somebody at work", () -> early(d, world));
            Hiding.mode = Hiding.Mode.NOTHING;
        }
    }

    private static String words(Hiding.Mode mode) {
        return mode.name().toLowerCase().replace('_', ' ');
    }

    private static int area;

    private static ChunkPos arrive(Driver d, TestSingleplayerContext world, Hiding.Mode mode) {
        ChunkPos middle = new ChunkPos(150 * ++area, 40);
        Hiding.mode = mode;
        world.getServer().runOnServer(s -> {
            for (Dug b : Dug.values()) s.overworld().setChunkForced(b.in(middle).x, b.in(middle).z, true);
            for (Dug b : Dug.values()) build(s.overworld(), b, b.in(middle));
        });
        d.game.waitTicks(40);
        visit(d, world, middle);
        return middle;
    }

    private static void visit(Driver d, TestSingleplayerContext world, ChunkPos middle) {
        world.getServer().runCommand("tp Player0 " + middle.getBlockX(8) + " 120 " + middle.getBlockZ(8));
        d.until("the chunks to arrive", 900, () -> unity().world.reports().stream().filter(r -> near(r, middle)).count() >= 90);
        d.game.waitTicks(30);
        d.until("the analysis", 900, () -> unity().world.waiting() == 0);
        d.game.waitTicks(5);
    }

    private static boolean near(ChunkReport r, ChunkPos middle) {
        return Math.abs(r.x - middle.x) <= 5 && Math.abs(r.z - middle.z) <= 5;
    }

    private static boolean built(ChunkReport r, ChunkPos middle) {
        for (Dug b : Dug.values()) if (b.in(middle).x == r.x && b.in(middle).z == r.z) return true;
        return false;
    }

    private static ChunkReport report(Driver d, ChunkPos at) {
        return d.ask(() -> unity().world.report(at.x, at.z));
    }

    private static String told(ChunkReport r) {
        return r.score + " " + r.evidence.stream().filter(e -> e.weight() > 0).map(Evidence::title).toList() + ", digs " + r.digs.stream().map(g -> g.type().name()).distinct().toList() + ", base blocks " + r.spots.size();
    }

    /** Scores that say somebody was there, in chunks where nobody was. */
    private static List<String> wrong(Driver d, ChunkPos middle) {
        return d.ask(() -> unity().world.reports().stream().filter(r -> near(r, middle) && !built(r, middle) && r.score >= 35).map(r -> r.x + " " + r.z + ": " + told(r) + ", swapped up to y " + (r.minY + r.masked.faked() - 1) + ", " + r.spots).toList());
    }

    private static void open(Driver d, TestSingleplayerContext world, Hiding.Mode mode) {
        ChunkPos middle = arrive(d, world, mode);
        List<String> problems = new ArrayList<>();
        for (Dug b : Dug.values()) {
            ChunkReport r = report(d, b.in(middle));
            LOG.info("RESULT {} | {} | {}", words(mode), b, told(r));
            if (r.score < 35) problems.add(b + " isn't found: " + told(r));
            if (b == Dug.BASE && r.spots.stream().noneMatch(s -> s.y() == Y && s.block().equals("ender_chest"))) problems.add("the ender chest in the base isn't marked");
            // Four chests in a row, the furnace or table and the ender chest. Nothing else may be called one.
            if (r.spots.size() > (b == Dug.BASE ? 6 : 0) || r.spots.stream().anyMatch(s -> s.y() != Y)) problems.add("base blocks that aren't there: " + r.spots);
        }
        List<String> wrong = wrong(d, middle);
        ServerView view = d.ask(() -> unity().underground.view());
        LOG.info("RESULT {} | \"{}\" {}", words(mode), view.ground().title(), view.reach().title());
        boolean faked = mode != Hiding.Mode.NOTHING && mode != Hiding.Mode.ORES_LEFT_OUT;
        if (!faked) same(mode == Hiding.Mode.NOTHING ? "The real ground is sent" : "Buried ores left out", view.ground().title(), "the server");
        if (view.limited() != faked || faked && !view.ground().title().endsWith("swapped up to y 63")) problems.add("the server is described as \"" + view.ground().title() + "\"");
        LOG.info("RESULT {} | {} of 118 untouched chunks flagged {}", words(mode), wrong.size(), wrong.stream().limit(2).toList());
        // Lava and water that got going lay a few swapped blocks bare: one chunk in a hundred may be off.
        if (wrong.size() > 1) problems.add(wrong.size() + " untouched chunks flagged, such as " + wrong.getFirst());
        if (mode == Hiding.Mode.ORES_FAKED) page(d, "swapped");
        // Away and back: what's faked is faked differently each time, and none of that is a change.
        world.getServer().runCommand("execute in minecraft:the_nether run tp Player0 " + 3000 * area + " 120 0");
        d.until("the nether", 400, () -> unity().session.dimension().equals("minecraft:the_nether"));
        d.until("some of the nether", 400, () -> unity().world.reports().size() >= 60);
        long hidden = d.ask(() -> unity().world.reports().stream().filter(r -> r.masked.filler() != Masking.Filler.NONE).count());
        LOG.info("RESULT nether | {} of {} chunks called hidden", hidden, d.ask(() -> unity().world.reports().size()));
        if (mode == Hiding.Mode.NOTHING && hidden > 0) problems.add(hidden + " chunks of the nether are called hidden");
        world.getServer().runCommand("execute in minecraft:overworld run tp Player0 " + middle.getBlockX(8) + " 120 " + middle.getBlockZ(8));
        d.until("the overworld", 400, () -> unity().session.dimension().equals("minecraft:overworld"));
        visit(d, world, middle);
        wrong = wrong(d, middle);
        long differ = d.ask(() -> unity().world.reports().stream().filter(r -> near(r, middle) && r.changes != null && r.changes.total() > 20).count());
        LOG.info("RESULT {} | second visit: {} untouched chunks flagged, {} said to have changed {}", words(mode), wrong.size(), differ, wrong.stream().limit(2).toList());
        if (wrong.size() > 1 || differ > 1) problems.add("second visit: " + wrong.size() + " untouched chunks flagged, " + differ + " said to have changed" + (wrong.isEmpty() ? "" : ", such as " + wrong.getFirst()));
        that(problems.isEmpty(), String.join("; ", problems));
    }

    /** Somebody lights a torch in a dark room. The server keeps the block to itself, as it does with the room. */
    private static void torch(Driver d, TestSingleplayerContext world) {
        ChunkPos middle = arrive(d, world, Hiding.Mode.EVERYTHING), room = Dug.ROOM.in(middle);
        BlockPos at = room.getBlockAt(7, Y, 7);
        String before = d.ask(() -> lights(room));
        that(before.isEmpty(), "a light before there is one: " + before);
        world.getServer().runOnServer(s -> s.overworld().getChunkAt(at).setBlockState(at, Blocks.TORCH.defaultBlockState()));
        d.game.waitTicks(20);
        world.getServer().runOnServer(s -> {
            that(s.overworld().getBrightness(net.minecraft.world.level.LightLayer.BLOCK, at) == 14, "the torch doesn't shine");
            s.getPlayerList().getPlayers().getFirst().connection.send(new net.minecraft.network.protocol.game.ClientboundLightUpdatePacket(room, s.overworld().getLightEngine(), null, null));
        });
        int ticks = 0;
        while (ticks < 700 && d.ask(() -> lights(room)).isEmpty()) {
            d.game.waitTicks(5);
            ticks += 5;
        }
        String after = d.ask(() -> lights(room));
        LOG.info("RESULT torch | noticed after {} ticks: {}", ticks, after);
        that(ticks <= 100 && after.startsWith(at.getX() + " " + at.getY() + " " + at.getZ() + " 0.8"), "after " + ticks + " ticks: " + after + ", the torch is at " + at);
    }

    private static String lights(ChunkPos at) {
        var r = unity().underground.report(at.x, at.z);
        return r == null ? "" : String.join(", ", r.clues().stream().filter(c -> c.kind() == unity.world.underground.Clue.Kind.LIGHT && c.confidence() >= 0.5f).map(c -> c.x() + " " + c.y() + " " + c.z() + " " + c.confidence()).toList());
    }

    /** Hidden and shown again in one go, before there's a moment to look at the chunk in between. */
    private static void early(Driver d, TestSingleplayerContext world) {
        ChunkPos middle = arrive(d, world, Hiding.Mode.NOTHING);
        d.tell(() -> unity().underground.clear());
        world.getServer().runOnServer(s -> {
            var me = s.getPlayerList().getPlayers().getFirst();
            Hiding.mode = Hiding.Mode.SOLID;
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
                var chunk = s.overworld().getChunk(middle.x + x, middle.z + z);
                me.connection.send(Hiding.packet(s.overworld(), chunk));
                Hiding.reveal(me, chunk, Hiding.Reveal.BLOCKS);
            }
            Hiding.mode = Hiding.Mode.NOTHING;
        });
        d.game.waitTicks(40);
        d.until("the analysis", 900, () -> unity().world.waiting() == 0);
        List<String> wrong = wrong(d, middle);
        long busy = d.ask(() -> unity().world.reports().stream().filter(r -> near(r, middle) && r.activity >= 40).count());
        long clues = d.ask(() -> unity().underground.clues().stream().filter(c -> c.kind() == unity.world.underground.Clue.Kind.CHANGED && c.confidence() > 0.3).count());
        LOG.info("RESULT shown before the first look | base {} | {} untouched chunks flagged, {} false change clues, {} chunks called busy", told(report(d, Dug.BASE.in(middle))), wrong.size(), clues, busy);
        that(report(d, Dug.BASE.in(middle)).score >= 35, "the base is gone");
        that(wrong.isEmpty() && clues == 0 && busy == 0, wrong.size() + " untouched chunks flagged, " + clues + " false clues, " + busy + " chunks called busy");
    }

    private static void page(Driver d, String name) {
        d.game.getInput().resizeWindow(1600, 900);
        d.game.waitTicks(3);
        d.open("underground");
        d.settle();
        d.shot("underground-" + name);
        d.close();
        d.game.getInput().resizeWindow(854, 480);
        d.game.waitTicks(3);
    }

    private static void solid(Driver d, TestSingleplayerContext world) {
        ChunkPos middle = arrive(d, world, Hiding.Mode.SOLID);
        int[] n = new int[2];
        d.tell(() -> unity().world.reports().forEach(r -> {
            if (!near(r, middle)) return;
            for (int y : new int[] {-64, -48, -32, -16}) {
                n[0]++;
                if (unity().underground.availability(r.x, r.z, y) == Availability.BLANK) n[1]++;
            }
        }));
        LOG.info("RESULT solid | {} of {} hidden sections recognised, the base says \"{}\"", n[1], n[0], d.ask(() -> unity().underground.judge(Dug.BASE.in(middle).x, Dug.BASE.in(middle).z, -64, 9).summary()));
        ServerView view = d.ask(() -> unity().underground.view());
        that(view.limited() && view.ground().title().equals("Ground hidden up to y 9") && view.ground().detail().contains("plain rock"), "described as " + view.ground());
        that(n[1] == n[0], "only " + n[1] + " of " + n[0] + " hidden sections are called hidden");
        List<String> wrong = wrong(d, middle);
        that(wrong.isEmpty(), wrong.size() + " untouched chunks flagged: " + wrong);
        page(d, "hidden");
    }

    /** Stands in the solid rock's area: blocks and players are sent apart from each other, and are known apart from each other. */
    private static void somebody(Driver d, TestSingleplayerContext world) {
        ChunkPos middle = new ChunkPos(150 * area, 40), at = Dug.BASE.in(middle);
        ServerPlayer other = Worlds.join(world.getServer(), "Orion");
        world.getServer().runCommand("gamemode spectator Orion");
        world.getServer().runCommand("tp Orion " + at.getBlockX(8) + " " + Y + " " + at.getBlockZ(8));
        d.until("Orion to be seen", 100, () -> unity().underground.judge(at.x, at.z, -64, 9).level() == Verdict.Level.CONFIRMED);
        that(d.ask(() -> unity().underground.availability(at.x, at.z, Y)) == Availability.BLANK, "the ground around Orion isn't called hidden");
        double seen = d.ask(() -> UnityClient.mc().player.distanceTo(UnityClient.mc().level.getPlayerByUUID(other.getUUID())));
        d.game.waitTicks(25);
        LOG.info("RESULT players | Orion is {} blocks away, \"{}\"", Math.round(seen), d.ask(() -> unity().underground.view().players().title()));
        // Too far for the server to show.
        world.getServer().runCommand("tp Orion " + (at.getBlockX(8) + 1500) + " " + Y + " " + at.getBlockZ(8));
        d.until("Orion to go", 100, () -> unity().underground.judge(at.x, at.z, -64, 9).level() == Verdict.Level.HISTORICAL);
        ChunkPos there = new ChunkPos(at.x + 1500 / 16, at.z);
        that(d.ask(() -> unity().underground.judge(there.x, there.z, -64, 9).level()) == Verdict.Level.INSUFFICIENT, "claims to know where Orion went");
        same("Players shown up to " + Math.round(seen) + " m away", d.ask(() -> unity().underground.view().players().title()), "players");
        world.getServer().runOnServer(s -> s.getPlayerList().remove(other));
    }

    private static void revealed(Driver d, TestSingleplayerContext world, Hiding.Mode mode, Hiding.Reveal how) {
        ChunkPos middle = arrive(d, world, mode), at = Dug.BASE.in(middle);
        ChunkReport before = report(d, at);
        that(before.score < 35, "found before it was shown: " + told(before));
        List<String> missed = d.ask(() -> unity().world.reports().stream().filter(r -> near(r, middle) && r.masked.filler() == Masking.Filler.NONE).map(r -> r.x + " " + r.z + " " + r.masked).toList());
        that(missed.isEmpty(), "chunks whose hidden ground passes for real: " + missed);
        d.tell(() -> unity().underground.clear());
        // A few changes while flying in, as there always are: the chunk is waiting for its next look already.
        world.getServer().runCommand("setblock " + at.getBlockX(2) + " 100 " + at.getBlockZ(2) + " glass");
        d.game.waitTicks(10);
        world.getServer().runOnServer(s -> {
            var me = s.getPlayerList().getPlayers().getFirst();
            for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) Hiding.reveal(me, s.overworld().getChunk(middle.x + x, middle.z + z), how);
        });
        d.game.waitTicks(2);
        int ticks = 0;
        while (ticks < 700 && report(d, at).score < 35) {
            d.game.waitTicks(5);
            ticks += 5;
        }
        ChunkReport after = report(d, at);
        d.until("every chunk to be looked at again", 700, () -> unity().world.reports().stream().filter(r -> near(r, middle)).allMatch(r -> unity().underground.availability(r.x, r.z, -40) != Availability.BLANK));
        d.game.waitTicks(30);
        d.until("the analysis", 900, () -> unity().world.waiting() == 0);
        List<String> wrong = wrong(d, middle);
        // Sand that falls in hidden ground can't be told from digging. Such a clue is only ever kept as a faint one.
        long clues = d.ask(() -> unity().underground.clues().stream().filter(c -> c.kind() == unity.world.underground.Clue.Kind.CHANGED && c.confidence() > 0.3).count());
        long busy = d.ask(() -> unity().world.reports().stream().filter(r -> near(r, middle) && r.activity >= 40).count());
        LOG.info("RESULT revealed, {} before, {} | found after {} ticks: {} | {} untouched chunks flagged, {} false change clues, {} chunks called busy {}", words(mode), how, ticks, told(after), wrong.size(), clues, busy, wrong.stream().limit(1).toList());
        that(after.score >= 35 && ticks <= 100, "found after " + ticks + " ticks: " + told(after));
        that(wrong.isEmpty() && clues == 0 && busy == 0, wrong.size() + " untouched chunks flagged, " + clues + " false clues, " + busy + " chunks called busy; " + d.ask(() -> unity().underground.clues().stream().limit(5).map(c -> c.kind() + " " + c.detail()).toList()));
    }

    private static void build(ServerLevel level, Dug what, ChunkPos at) {
        if (what == Dug.TUNNEL) {
            box(level, at.getBlockAt(0, Y - 2, 5), at.getBlockAt(15, Y + 3, 9), Blocks.DEEPSLATE);
            box(level, at.getBlockAt(0, Y, 7), at.getBlockAt(15, Y + 1, 7), Blocks.AIR);
            return;
        }
        BlockPos c = at.getBlockAt(7, Y, 7);
        box(level, c.offset(-6, -2, -6), c.offset(6, 5, 6), Blocks.DEEPSLATE);
        box(level, c.offset(-4, 0, -4), c.offset(4, 3, 4), Blocks.AIR);
        if (what == Dug.ROOM) return;
        level.setBlock(c.offset(-3, 0, -4), Blocks.ENDER_CHEST.defaultBlockState(), 2);
        level.setBlock(c.offset(-1, 0, -4), Blocks.ENCHANTING_TABLE.defaultBlockState(), 2);
        for (int i = 1; i <= 4; i++) level.setBlock(c.offset(i, 0, -4), Blocks.CHEST.defaultBlockState(), 2);
        level.setBlock(c.offset(-4, 0, 0), Blocks.CRAFTING_TABLE.defaultBlockState(), 2);
        level.setBlock(c.offset(-4, 0, 2), Blocks.FURNACE.defaultBlockState(), 2);
        level.setBlock(c.offset(2, 0, 2), Blocks.TORCH.defaultBlockState(), 2);
    }

    private static void box(ServerLevel level, BlockPos from, BlockPos to, Block block) {
        for (BlockPos p : BlockPos.betweenClosed(from, to)) level.setBlock(p, block.defaultBlockState(), 2);
    }
}
