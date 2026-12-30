package unity.test;

import static unity.test.Driver.same;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import unity.world.underground.Availability;
import unity.world.underground.Verdict;

/** Bases below a line, on a server that leaves out everything from that line down in every chunk it sends. */
@SuppressWarnings("UnstableApiUsage")
final class HiddenSuite {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("unity-test");

    /** One kind of base, and where it lies seen from the player's chunk. */
    private enum Base {
        TORCHES("torch-lit base with chests, y -20", -3, -2, -20),
        LANTERNS("lantern-lit base with chests and furnaces, y -40", 3, -2, -40),
        DARK("dark storage room, chests only, y -30", -3, 2, -30),
        DEEP("torch-lit base at y -58", 3, 2, -58),
        TUNNEL("empty tunnel, y -25", 0, -3, -25),
        SHAFT("bare room at y -20 with a shaft up to y 45", 0, 3, -20);

        final String text;
        final int dx, dz, y;

        Base(String text, int dx, int dz, int y) {
            this.text = text;
            this.dx = dx;
            this.dz = dz;
            this.y = y;
        }

        ChunkPos in(ChunkPos middle) {
            return new ChunkPos(middle.x + dx, middle.z + dz);
        }
    }

    private HiddenSuite() {}

    /** Lava runs, fire burns out and endermen carry things about in the Nether, and none of that is a player. */
    private static void nether(Driver d) {
        try (TestSingleplayerContext world = Worlds.normal(d, "20261227", true)) {
            world.getClientWorld().waitForChunksRender(4800);
            world.getServer().runCommand("gamemode spectator Player0");
            d.enable("deep-scan");
            d.enable("player-finder");
            java.util.Set<String> wrong = new java.util.TreeSet<>();
            for (int[] at : new int[][] {{6, 101, 5}, {1500, 60, -900}, {-2600, 50, 2100}}) {
                world.getServer().runCommand("execute in minecraft:the_nether run tp Player0 " + at[0] + " " + at[1] + " " + at[2]);
                d.until("the nether", 400, () -> unity.UnityClient.get().session.dimension().equals("minecraft:the_nether"));
                d.game.waitTicks(700);
                Map<String, Integer> said = new java.util.TreeMap<>();
                List<String> areas = new ArrayList<>();
                d.tell(() -> {
                    for (var c : unity.UnityClient.get().underground.clues()) if (c.kind().live) said.merge("under " + c.kind() + " " + c.detail(), c.count(), Integer::sum);
                    for (var c : unity.UnityClient.get().underground.outside()) said.merge("outside " + c.kind() + " " + c.detail(), c.count(), Integer::sum);
                    for (var a : unity.UnityClient.get().modules.get(unity.modules.exploration.PlayerFinder.class).areas()) areas.add(a.middleX() + " " + a.middleZ() + " " + Math.round(a.sure() * 100) + "% " + a.words());
                });
                LOG.info("MEASURE quiet nether at {} {}: areas {}, clues {}", at[0], at[2], areas, said);
                wrong.addAll(areas);
            }
            Driver.that(wrong.isEmpty(), "somebody where nobody is: " + wrong);
        }
    }

    static void run(Driver d) {
        d.check("nobody in a quiet nether", () -> nether(d));
        try (TestSingleplayerContext world = Worlds.normal(d, "4242")) {
            world.getClientWorld().waitForChunksRender(4800);
            world.getServer().runCommand("gamerule spawn_mobs false");
            world.getServer().runCommand("gamemode spectator Player0");
            d.enable("deep-scan");
            Map<Hiding.Mode, Map<Base, Verdict>> results = new EnumMap<>(Hiding.Mode.class);
            for (Hiding.Mode mode : Hiding.Mode.values()) {
                if (mode == Hiding.Mode.NOTHING || mode.ordinal() > Hiding.Mode.EVERYTHING.ordinal()) continue;
                d.check("bases below y " + Hiding.TOP + ", server hides " + mode.name().toLowerCase().replace('_', ' '), () -> results.put(mode, visit(d, world, mode)));
            }
            d.check("digging inside a base that's hidden completely", () -> digging(d, world, middle(Hiding.Mode.EVERYTHING)));
            Hiding.mode = Hiding.Mode.NOTHING;
        }
    }

    private static ChunkPos middle(Hiding.Mode mode) {
        return new ChunkPos(150 * mode.ordinal(), 40);
    }

    private static Map<Base, Verdict> visit(Driver d, TestSingleplayerContext world, Hiding.Mode mode) {
        ChunkPos middle = middle(mode);
        Hiding.mode = mode;
        world.getServer().runOnServer(s -> {
            for (Base b : Base.values()) s.overworld().setChunkForced(b.in(middle).x, b.in(middle).z, true);
            for (Base b : Base.values()) build(s.overworld(), b, b.in(middle));
        });
        // Until the light has spread, so it's all there before the player comes.
        d.game.waitTicks(60);
        world.getServer().runCommand("tp Player0 " + middle.getBlockX(8) + " 120 " + middle.getBlockZ(8));
        d.until("the chunks to arrive", 900, () -> unity().world.reports().stream().filter(r -> Math.abs(r.x - middle.x) <= 5 && Math.abs(r.z - middle.z) <= 5).count() >= 90);
        d.game.waitTicks(30);
        d.until("the analysis", 900, () -> unity().world.waiting() == 0);
        d.game.waitTicks(5);

        for (int y : new int[] {-64, -16}) same(Availability.BLANK, d.ask(() -> unity().underground.availability(middle.x, middle.z, y)), "y " + y);
        Map<Base, Verdict> out = new LinkedHashMap<>();
        for (Base b : Base.values()) {
            ChunkPos at = b.in(middle);
            Verdict v = d.ask(() -> unity().underground.judge(at.x, at.z, -64, 15));
            out.put(b, v);
            LOG.info("RESULT {} | {} | {} {}% | {}", mode, b.text, v.level(), Math.round(v.confidence() * 100), v.reasons().stream().map(r -> r.title() + " " + Math.round(r.strength() * 100) + "% (" + r.detail() + ")").toList());
        }
        List<String> wrong = new ArrayList<>();
        int[] others = {0};
        d.tell(() -> unity().world.reports().forEach(r -> {
            if (Math.abs(r.x - middle.x) > 7 || Math.abs(r.z - middle.z) > 7) return;
            for (Base b : Base.values()) if (b.in(middle).x == r.x && b.in(middle).z == r.z) return;
            others[0]++;
            Verdict v = unity().underground.judge(r.x, r.z, -64, 15);
            if (v.level() != Verdict.Level.INSUFFICIENT) wrong.add(r.x + ", " + r.z + " " + Math.round(v.confidence() * 100) + "% " + v.reasons().stream().map(q -> q.title() + " (" + q.detail() + ")").toList());
        }));
        LOG.info("RESULT {} | {} of {} chunks without a base also hint at players", mode, wrong.size(), others[0]);
        for (String w : wrong.subList(0, Math.min(12, wrong.size()))) LOG.info("   {}", w);
        // What still leaks decides what can be found, and the rest has to be said to be unknown.
        for (Base b : Base.values()) {
            boolean lit = b == Base.TORCHES || b == Base.LANTERNS || b == Base.DEEP, chests = lit || b == Base.DARK;
            boolean findable = b == Base.SHAFT || mode == Hiding.Mode.BLOCKS && chests || mode == Hiding.Mode.BLOCKS_AND_CHESTS && lit;
            Verdict v = out.get(b);
            if (findable) same(Verdict.Level.POSSIBLE, v.level(), b.text);
            if (mode == Hiding.Mode.EVERYTHING && !findable) same(Verdict.Level.INSUFFICIENT, v.level(), b.text);
        }
        that(others[0] > 80 && wrong.size() <= others[0] * 0.1, wrong.size() + " of " + others[0] + " chunks without a base hint at players: " + wrong);
        return out;
    }

    private static void digging(Driver d, TestSingleplayerContext world, ChunkPos middle) {
        ChunkPos at = Base.DARK.in(middle);
        BlockPos room = at.getBlockAt(8, Base.DARK.y, 8);
        world.getServer().runCommand("tp Player0 " + (room.getX() - 20) + " " + room.getY() + " " + room.getZ());
        d.game.waitTicks(20);
        world.getServer().runOnServer(s -> {
            for (int i = 0; i < 4; i++) s.overworld().destroyBlockProgress(987654, room.offset(0, 0, 4), i * 2);
        });
        d.game.waitTicks(20);
        Verdict v = d.ask(() -> unity().underground.judge(at.x, at.z, -64, 15));
        LOG.info("RESULT digging 20 blocks away | {} {}% | {}", v.level(), Math.round(v.confidence() * 100), v.reasons());
        same(Verdict.Level.POSSIBLE, v.level(), "level");
    }

    private static void build(ServerLevel level, Base base, ChunkPos at) {
        BlockPos c = at.getBlockAt(7, base.y, 7);
        if (base == Base.TUNNEL) {
            box(level, at.getBlockAt(0, base.y - 1, 5), at.getBlockAt(15, base.y + 3, 9), Blocks.DEEPSLATE);
            box(level, at.getBlockAt(0, base.y, 7), at.getBlockAt(15, base.y + 1, 7), Blocks.AIR);
            return;
        }
        box(level, c.offset(-5, -1, -5), c.offset(5, 4, 5), Blocks.DEEPSLATE);
        box(level, c.offset(-4, 0, -4), c.offset(4, 3, 4), Blocks.AIR);
        if (base == Base.SHAFT) {
            box(level, c.offset(-1, 4, -1), new BlockPos(c.getX() + 1, 45, c.getZ() + 1), Blocks.STONE);
            // A lid, or whatever lies above falls in.
            box(level, new BlockPos(c.getX() - 1, 46, c.getZ() - 1), new BlockPos(c.getX() + 1, 46, c.getZ() + 1), Blocks.STONE);
            box(level, c.offset(0, 4, 0), new BlockPos(c.getX(), 45, c.getZ()), Blocks.AIR);
            return;
        }
        for (int i = -4; i <= 4; i += 2) level.setBlock(c.offset(i, 0, -4), Blocks.CHEST.defaultBlockState(), 2);
        if (base == Base.TORCHES || base == Base.DEEP) for (int i : new int[] {-3, 3}) level.setBlock(c.offset(i, 0, 2), Blocks.TORCH.defaultBlockState(), 2);
        if (base == Base.LANTERNS) {
            for (int i : new int[] {-3, 3}) level.setBlock(c.offset(i, 0, 2), Blocks.LANTERN.defaultBlockState(), 2);
            for (int i = -2; i <= 2; i++) level.setBlock(c.offset(i, 0, 4), Blocks.FURNACE.defaultBlockState(), 2);
        }
    }

    private static void box(ServerLevel level, BlockPos from, BlockPos to, Block block) {
        for (BlockPos p : BlockPos.betweenClosed(from, to)) level.setBlock(p, block.defaultBlockState(), 2);
    }
}
