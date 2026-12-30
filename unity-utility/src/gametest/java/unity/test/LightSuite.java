package unity.test;

import static unity.test.Driver.*;

import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import unity.UnityClient;
import unity.modules.world.LightDebug;
import unity.setting.BoolSetting;
import unity.setting.NumberSetting;
import unity.world.underground.LitSpace;

/** Light Debug's caves: their shape from the light alone, checked against what the server really has there. */
@SuppressWarnings("UnstableApiUsage")
final class LightSuite {
    private static final int Z = 7000, FAR_Z = 7800;
    /** Where the bases are, once they've been built. */
    private static int X, FAR;
    /** Two rooms and the tunnel between them, just small enough for their torches to reach every corner. From the corner of the base: {x0, y0, z0, x1, y1, z1}. */
    private static final int[][] ROOMS = {{0, -30, 0, 10, -27, 10}, {11, -30, 4, 33, -28, 6}, {34, -32, 0, 44, -29, 10}};
    private static final int[][] TORCHES = {{5, -30, 5}, {16, -30, 5}, {28, -30, 5}, {39, -32, 5}};

    private LightSuite() {}

    private static LightDebug module() {
        return unity().modules.get(LightDebug.class);
    }

    static void run(Driver d) {
        try (TestSingleplayerContext world = Worlds.normal(d, "4242")) {
            world.getServer().runCommand("time set noon");
            world.getServer().runCommand("gamemode spectator Player0");
            d.disable("chunk-sleuth", "new-chunks", "netherite-finder", "underground-map", "hole-esp", "arrows", "player-finder", "base-blocks", "storage-esp");
            d.check("a hidden base shows in its shape, by its light alone", () -> hidden(d, world));
            d.check("nature's light isn't taken for somebody's", () -> mistaken(d, world));
            d.check("nothing is made up where the ground isn't sent", () -> truth(d, world));
            d.check("the maps show it too", () -> maps(d, world));
            d.check("nature's light can be left out", () -> nature(d));
            d.check("lit caves cost little", () -> cost(d));
            d.check("where the light is hidden as well, nothing is claimed", () -> dark(d, world));
            d.check("caves on ground that was sent", () -> sent(d, world));
            d.check("leaves nothing behind once it's off", () -> {
                d.disable("light-debug");
                d.game.waitTicks(10);
                String on = d.ask(() -> unity().modules.all().stream().filter(unity.modules.Module::isEnabled).map(m -> m.id).toList().toString());
                that(!d.ask(() -> unity().underground.active() || unity().world.active()), "the analysis goes on, with " + on);
                that(d.ask(() -> unity().underground.light(FAR >> 4, FAR_Z >> 4)) == null, "the light is still kept");
                same(0.0, measured(d)[3], "faces still on the graphics card");
            });
        } finally {
            Hiding.mode = Hiding.Mode.NOTHING;
        }
    }

    /** Full size only for the picture: without a graphics card it would slow everything else down. */
    private static void shot(Driver d, String name) {
        d.game.getInput().resizeWindow(1920, 1080);
        d.game.waitTicks(20);
        d.shot(name);
        d.game.getInput().resizeWindow(854, 480);
        d.game.waitTicks(5);
    }

    /** Goes to a base and looks at the sky until its chunks are here: a slow picture makes Minecraft ask for fewer. Then looks down. */
    private static void arrive(Driver d, TestSingleplayerContext world, int x, int z) {
        String to = "tp Player0 " + (x + 23) + " 90 " + (z - 8) + " 0 ";
        world.getServer().runCommand(to + "-90");
        int[] ticks = {0};
        d.until("the chunks", 4800, () -> {
            int here = 0, all = 0;
            for (int cx = x - 34 >> 4; cx <= x + 80 >> 4; cx++) for (int cz = z - 48 >> 4; cz <= z + 48 >> 4; cz++) {
                all++;
                if (unity().underground.light(cx, cz) != null) here++;
            }
            if (ticks[0]++ % 200 == 0) LOG.info("{} of {} chunks known, {} waiting", here, all, unity().world.waiting());
            return here == all && unity().world.waiting() == 0;
        });
        world.getServer().runCommand(to + "70");
        d.game.waitTicks(40);
    }

    private static double[] measured(Driver d) {
        return d.ask(() -> module().caves());
    }

    /**
     * Digs the base, lights it, and waits until the server has worked its light out. On a slow machine Minecraft's
     * light can stay stuck in a chunk that was only just made; then it's built at another place.
     *
     * @return the x it's at
     */
    private static int base(Driver d, TestSingleplayerContext world, int from, int z) {
        var server = world.getServer();
        for (int go = 0; go < 6; go++) {
            int x = from + go * 160;
            server.runCommand("forceload add " + (x - 16) + " " + (z - 16) + " " + (x + 63) + " " + (z + 31));
            server(d, world, "the ground of the base", s -> {
                for (int cx = x - 16 >> 4; cx <= x + 63 >> 4; cx++) for (int cz = z - 16 >> 4; cz <= z + 31 >> 4; cz++) if (s.overworld().getChunkSource().getChunkNow(cx, cz) == null) return false;
                return true;
            });
            // Natural caves close by would light up along with it.
            server.runCommand("fill " + (x - 2) + " -34 " + (z - 2) + " " + (x + 48) + " -25 " + (z + 14) + " minecraft:deepslate");
            for (int[] r : ROOMS) server.runCommand("fill " + (x + r[0]) + " " + r[1] + " " + (z + r[2]) + " " + (x + r[3]) + " " + r[4] + " " + (z + r[5]) + " minecraft:air");
            for (int[] t : TORCHES) server.runCommand("setblock " + (x + t[0]) + " " + t[1] + " " + (z + t[2]) + " minecraft:torch");
            for (int i = 0; i < 15; i++) {
                d.game.waitTicks(10);
                if (server.computeOnServer(s -> java.util.Arrays.stream(TORCHES).allMatch(t -> glow(s, x, z, t) == 14))) return x;
            }
            String now = server.computeOnServer(s -> java.util.Arrays.stream(TORCHES).map(t -> glow(s, x, z, t)).toList().toString());
            LOG.info("The torches at {} only shine {}", x, now);
        }
        that(false, "the torches stay dark");
        return 0;
    }

    private static int glow(net.minecraft.server.MinecraftServer s, int x, int z, int[] torch) {
        return s.overworld().getBrightness(net.minecraft.world.level.LightLayer.BLOCK, new BlockPos(x + torch[0], torch[1], z + torch[2]));
    }

    private static void server(Driver d, TestSingleplayerContext world, String what, java.util.function.Predicate<net.minecraft.server.MinecraftServer> done) {
        for (int i = 0; i < 120; i++) {
            if (world.getServer().computeOnServer(done::test)) return;
            d.game.waitTicks(10);
        }
        that(false, "gave up waiting for " + what);
    }

    private static int size() {
        int n = 0;
        for (int[] r : ROOMS) n += (r[3] - r[0] + 1) * (r[4] - r[1] + 1) * (r[5] - r[2] + 1);
        return n;
    }

    private static void hidden(Driver d, TestSingleplayerContext world) {
        X = base(d, world, 7000, Z);
        Hiding.mode = Hiding.Mode.BLOCKS;
        d.enable("light-debug");
        arrive(d, world, X, Z);
        d.until("the shape of the base", 600, () -> module().caves()[1] >= size());
        double[] m = measured(d);
        LOG.info("RESULT light caves: {} blocks lit, {} by somebody, {} of them never sent, {} faces, {} ms on a worker; the base has {}", (int) m[0], (int) m[1], (int) m[2], (int) m[3], String.format("%.1f", m[4]), size());
        for (int[] t : TORCHES) that(d.ask(() -> module().shown()).stream().anyMatch(l -> l.hidden() && !l.natural() && l.pos().equals(new BlockPos(X + t[0], t[1], Z + t[2]))), "a torch isn't somebody's: " + (X + t[0]) + " " + t[1] + " " + (Z + t[2]));
        // Every block of the base: all of it lit, and all of it put down to somebody.
        int missing = d.ask(() -> {
            int out = 0;
            for (int[] r : ROOMS) for (int x = X + r[0]; x <= X + r[3]; x++) for (int y = r[1]; y <= r[4]; y++) for (int z = Z + r[2]; z <= Z + r[5]; z++) {
                LitSpace light = unity().underground.light(x >> 4, z >> 4);
                var own = module().somebodys(x >> 4, z >> 4);
                if (light == null || own == null || light.level(x & 15, y + 64, z & 15) == 0 || !own.get(y + 64 << 8 | (z & 15) << 4 | x & 15)) out++;
            }
            return out;
        });
        same(0, missing, "blocks of the base that don't show");
        shot(d, "light-hidden");
    }

    /** What's taken for somebody's light and isn't the base, with what it really is. */
    private static void mistaken(Driver d, TestSingleplayerContext world) {
        List<LightDebug.Light> gold = d.ask(() -> module().shown().stream().filter(l -> !l.natural() && java.util.Arrays.stream(TORCHES).noneMatch(t -> l.pos().equals(new BlockPos(X + t[0], t[1], Z + t[2])))).toList());
        String real = world.getServer().computeOnServer(s -> gold.stream().map(l -> "\n" + l.pos().toShortString() + (l.hidden() ? " hidden " : " sent ") + s.overworld().getBlockState(l.pos()) + " light " + l.level() + " beside " + java.util.Arrays.stream(net.minecraft.core.Direction.values()).map(w -> w + " " + s.overworld().getBlockState(l.pos().relative(w)).getBlock().getName().getString() + " " + s.overworld().getBrightness(net.minecraft.world.level.LightLayer.BLOCK, l.pos().relative(w))).toList()).toList().toString());
        LOG.info("RESULT light taken for somebody's: {} besides the torches: {}", gold.size(), real);
        world.getServer().runCommand("tp Player0 " + (X - 14) + " 4 " + (Z - 16) + " -50 38");
        d.game.waitTicks(40);
        shot(d, "light-hidden-close");
        that(gold.isEmpty(), "nature's light taken for somebody's: " + real);
    }

    /** Every lit cell in ground that wasn't sent, {x, y, z, light}, in every chunk around, no higher than {@code top}. */
    private static List<long[]> lit(Driver d, int x, int z, int top) {
        return d.ask(() -> {
            List<long[]> out = new java.util.ArrayList<>();
            for (int cx = x - 64 >> 4; cx <= x + 96 >> 4; cx++) for (int cz = z - 64 >> 4; cz <= z + 64 >> 4; cz++) {
                LitSpace light = unity().underground.light(cx, cz);
                if (light == null) continue;
                for (int y = 0; light.held(y) && y + light.minY <= top; y++) for (int i = 0; i < 256; i++) if (light.level(i & 15, y, i >> 4) > 0) out.add(new long[] {cx * 16L + (i & 15), y + light.minY, cz * 16L + (i >> 4), light.level(i & 15, y, i >> 4)});
            }
            return out;
        });
    }

    /**
     * Every lit cell below the line, against the real blocks. Minecraft's own light can stay stuck inside of rock in a
     * chunk that was only just made. The server sends that as well, so it's asked for its light there, too.
     */
    private static void truth(Driver d, TestSingleplayerContext world) {
        List<long[]> lit = lit(d, X, Z, 400);
        int[] stuck = {0};
        List<String> wrong = world.getServer().computeOnServer(s -> {
            List<String> out = new java.util.ArrayList<>();
            for (long[] p : lit) {
                BlockPos at = new BlockPos((int) p[0], (int) p[1], (int) p[2]);
                var state = s.overworld().getBlockState(at);
                // Lava and water that met since the light was sent: there was no rock then.
                if (state.is(net.minecraft.world.level.block.Blocks.COBBLESTONE)) continue;
                if (!state.isSolidRender() || state.getLightEmission() > 0) continue;
                int real = s.overworld().getBrightness(net.minecraft.world.level.LightLayer.BLOCK, at);
                if (real == p[3]) stuck[0]++;
                else out.add(state.getBlock() + " at " + at.toShortString() + " light " + p[3] + ", really " + real);
            }
            return out;
        });
        LOG.info("RESULT light truth: {} lit blocks below the line, {} of them inside of solid ones, and {} where the server's own light is stuck in one", lit.size(), wrong.size(), stuck[0]);
        that(lit.size() > size(), "only " + lit.size() + " blocks to compare");
        that(wrong.isEmpty(), wrong.size() + " made up: " + wrong.subList(0, Math.min(5, wrong.size())));
    }

    private static void maps(Driver d, TestSingleplayerContext world) {
        world.getServer().runCommand("tp Player0 " + (X + 23) + " 90 " + (Z + 6) + " 0 70");
        d.enable("cave-mapper", "underground-map");
        d.<BoolSetting>set("cave-mapper", "Follow my height", s -> s.set(false));
        d.<NumberSetting>set("cave-mapper", "Layer height", s -> s.set(-40.0));
        d.game.waitTicks(40);
        shot(d, "light-hud");
        d.tell(() -> unity.gui.clickgui.UnityScreen.open("map"));
        d.game.waitTicks(40);
        shot(d, "light-map");
        // The map's own pixels: gold in the base, dark right beside it.
        int[] colors = d.ask(() -> {
            var map = unity().world.map(X + 5 >> 4, Z + 5 >> 4);
            int[] all = unity.world.mapping.MapPainter.paint(map, null, false, unity.world.mapping.MapPainter.Mode.CAVES, -40, 24, 0xFF101030, 0xFFA0C0FF, unity().underground.light(map.x, map.z), module().somebodys(map.x, map.z));
            return new int[] {all[(Z + 5 & 15) << 4 | X + 5 & 15], all[(Z + 12 & 15) << 4 | X + 5 & 15]};
        });
        that((colors[0] >> 16 & 255) > 180 && (colors[0] & 255) < 160, "the room isn't gold: " + Integer.toHexString(colors[0]));
        same(unity.world.mapping.MapPainter.HELD, colors[1], "the rock beside it");
        d.close();
        d.<BoolSetting>set("cave-mapper", "Follow my height", s -> s.reset());
        d.<NumberSetting>set("cave-mapper", "Layer height", s -> s.reset());
        d.disable("cave-mapper", "underground-map");
    }

    private static void nature(Driver d) {
        d.until("everything", 600, () -> module().caves()[0] > module().caves()[1]);
        d.<BoolSetting>set("light-debug", "Also nature's", s -> s.set(false));
        d.until("only somebody's", 600, () -> module().caves()[0] == module().caves()[1] && module().caves()[1] >= size());
        d.<BoolSetting>set("light-debug", "Also nature's", s -> s.reset());
        d.<BoolSetting>set("light-debug", "Caves", s -> s.set(false));
        d.<BoolSetting>set("light-debug", "On the maps", s -> s.set(false));
        d.until("no caves", 600, () -> module().caves()[0] == 0 && unity().underground.light(X >> 4, Z >> 4) == null);
        d.<BoolSetting>set("light-debug", "Caves", s -> s.reset());
        d.<BoolSetting>set("light-debug", "On the maps", s -> s.reset());
        d.until("the caves again", 1200, () -> module().caves()[1] >= size());
    }

    private static void cost(Driver d) {
        d.until("the analysis", 1800, () -> unity().world.waiting() == 0);
        d.game.waitTicks(40);
        double with = DownSuite.frames(d);
        d.<BoolSetting>set("light-debug", "Caves", s -> s.set(false));
        d.game.waitTicks(20);
        double without = DownSuite.frames(d);
        d.<BoolSetting>set("light-debug", "Caves", s -> s.reset());
        d.until("the caves again", 1200, () -> module().caves()[1] >= size());
        double again = DownSuite.frames(d);
        LOG.info("RESULT light caves: {} and {} frames a second with them, {} without", String.format("%.1f", with), String.format("%.1f", again), String.format("%.1f", without));
        that(Math.max(with, again) > without * 0.7, "from " + without + " to " + with + " frames a second");
    }

    private static void dark(Driver d, TestSingleplayerContext world) {
        FAR = base(d, world, 7800, FAR_Z);
        Hiding.mode = Hiding.Mode.EVERYTHING;
        List<String> came = new java.util.concurrent.CopyOnWriteArrayList<>();
        d.tell(() -> unity().events.on(unity.events.Events.LightArrived.class, e -> {
            int low = e.block().nextSetBit(0);
            // Counted from the one below the world, whose lowest is -5.
            if (low >= 0 && (low - 5) * 16 <= Hiding.TOP) came.add(e.x() + " " + e.z() + (e.update() ? " later" : " with its blocks") + " from " + (low - 5) * 16);
        }));
        arrive(d, world, FAR, FAR_Z);
        double[] m = measured(d);
        LOG.info("RESULT light caves where light is hidden: {} blocks lit, {} by somebody, {} never sent", (int) m[0], (int) m[1], (int) m[2]);
        LOG.info("RESULT light from below that came all the same: {}", came);
        that(came.isEmpty(), "the server let some through: " + came);
        // A cave right above the line can count as held back too, but its light did come.
        same(0, lit(d, FAR, FAR_Z, Hiding.TOP).size(), "blocks of caves nobody told of");
        List<String> below = d.ask(() -> module().shown().stream().filter(l -> l.pos().getY() <= Hiding.TOP
            // Lava right under the line can be in what was sent.
            && UnityClient.mc().level.getBlockState(l.pos()).getLightEmission() == 0).map(l -> l + " " + unity().world.report(l.pos().getX() >> 4, l.pos().getZ() >> 4).masked + " " + UnityClient.mc().level.getBlockState(l.pos())).toList());
        that(below.isEmpty(), "a light from below the line: " + below);
    }

    private static void sent(Driver d, TestSingleplayerContext world) {
        Hiding.mode = Hiding.Mode.NOTHING;
        world.getServer().runCommand("tp Player0 " + (X + 2400) + " 120 " + Z + " 0 90");
        d.game.waitTicks(100);
        arrive(d, world, X, Z);
        d.until("the shape of the base", 600, () -> module().caves()[1] >= size());
        // The light of the first visit, when the blocks weren't sent, is kept until each chunk has come again.
        d.until("the ground as it is", 2400, () -> module().caves()[2] == 0 && module().caves()[1] >= size() && unity().world.waiting() == 0);
        double[] m = measured(d);
        LOG.info("RESULT light caves on sent ground: {} blocks lit, {} by somebody, {} never sent, {} faces, {} ms on a worker", (int) m[0], (int) m[1], (int) m[2], (int) m[3], String.format("%.1f", m[4]));
        same(0, (int) m[2], "blocks that weren't sent");
        shot(d, "light-sent");
        // In the room itself nothing lies over what's in plain sight.
        world.getServer().runCommand("tp Player0 " + (X + 36) + " -30 " + (Z + 2) + " -45 10");
        d.game.waitTicks(60);
        shot(d, "light-inside");
    }
}
