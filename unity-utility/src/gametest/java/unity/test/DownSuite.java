package unity.test;

import static unity.test.Driver.same;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unity.UnityClient;
import unity.modules.world.LookDown;

/** Look Down: what's under the ground shows in the ground, and only that. */
@SuppressWarnings("UnstableApiUsage")
final class DownSuite {
    private static final Logger LOG = LoggerFactory.getLogger("unity-test");
    private static final int X = 4000, Z = 4000, FAR = 7024;

    private DownSuite() {}

    private static LookDown module() {
        return unity().modules.get(LookDown.class);
    }

    private static List<String> shown(Driver d) {
        return d.ask(() -> module().shown());
    }

    private static double[] measured(Driver d) {
        return d.ask(() -> module().measured());
    }

    private static void look(Driver d, TestSingleplayerContext world, double x, double y, double z, int pitch) {
        world.getServer().runCommand("tp Player0 " + x + " " + y + " " + z + " 0 " + pitch);
        d.game.waitTicks(12);
    }

    /**
     * Waits for the chunks, looking at the sky: here the server keeps step with the picture, which takes long
     * without a graphics card, and it only makes new chunks when it has time left. Then looks down.
     */
    private static void arrive(Driver d, TestSingleplayerContext world, int x, int z) {
        look(d, world, x + 6.5, 110, z + 6.5, -90);
        settled(d, x, z);
        look(d, world, x + 6.5, 110, z + 6.5, 80);
        d.game.waitTicks(25);
    }

    private static void settled(Driver d, int x, int z) {
        long start = System.nanoTime();
        LOG.info("Minecraft asks for {} chunks a tick, the module is {}", d.ask(() -> Driver.rate(UnityClient.mc())), d.on("look-down") ? "on" : "off");
        int[] ticks = {0};
        d.until("the chunks to arrive", 2400, () -> {
            int have = 0, looked = 0;
            for (int i = -5; i <= 5; i++) for (int k = -5; k <= 5; k++) {
                if (UnityClient.mc().level.getChunkSource().hasChunk((x >> 4) + i, (z >> 4) + k)) have++;
                if (unity().world.report((x >> 4) + i, (z >> 4) + k) != null) looked++;
            }
            if (ticks[0]++ % 100 == 0) LOG.info("tick {}: {} chunks here, {} looked at, {} waiting, asks for {}", ticks[0] - 1, have, looked, unity().world.waiting(), Driver.rate(UnityClient.mc()));
            return looked >= 90;
        });
        LOG.info("Then for {}", d.ask(() -> Driver.rate(UnityClient.mc())));
        LOG.info("The chunks took {} s", Math.round((System.nanoTime() - start) / 1e9));
        d.game.waitTicks(30);
        d.until("the analysis", 900, () -> unity().world.waiting() == 0);
        d.game.waitTicks(25);
    }

    /** A lit room of 9 x 9 with a chest at y -20, and a tunnel at y 12 that leads nowhere near it. */
    private static void base(TestSingleplayerContext world, int x, int z) {
        var server = world.getServer();
        server.runCommand("forceload add " + (x - 32) + " " + (z - 32) + " " + (x + 40) + " " + (z + 40));
        server.runCommand("fill " + x + " -22 " + z + " " + (x + 12) + " -15 " + (z + 12) + " minecraft:deepslate");
        server.runCommand("fill " + (x + 2) + " -20 " + (z + 2) + " " + (x + 10) + " -17 " + (z + 10) + " minecraft:air");
        server.runCommand("setblock " + (x + 4) + " -20 " + (z + 4) + " minecraft:torch");
        server.runCommand("setblock " + (x + 9) + " -20 " + (z + 9) + " minecraft:torch");
        server.runCommand("setblock " + (x + 6) + " -20 " + (z + 9) + " minecraft:ender_chest");
        server.runCommand("fill " + (x - 26) + " 11 " + (z + 24) + " " + (x + 30) + " 14 " + (z + 28) + " minecraft:stone");
        server.runCommand("fill " + (x - 25) + " 12 " + (z + 26) + " " + (x + 29) + " 13 " + (z + 26) + " minecraft:air");
    }

    static void run(Driver d) {
        try (TestSingleplayerContext world = Worlds.normal(d, "4242")) {
            world.getClientWorld().waitForChunksRender(4800);
            d.game.getInput().resizeWindow(1280, 720);
            var server = world.getServer();
            server.runCommand("gamerule spawn_mobs false");
            server.runCommand("time set noon");
            server.runCommand("gamemode spectator Player0");
            base(world, X, Z);
            d.game.waitTicks(40);
            d.check("runs on its own, without the other modules", () -> {
                LOG.info("Minecraft asks for {} chunks a tick before anything is on", d.ask(() -> Driver.rate(UnityClient.mc())));
                // What looks at the ground and is on in a fresh install.
                d.disable("chunk-sleuth", "new-chunks", "netherite-finder", "underground-map", "hole-esp", "arrows", "player-finder", "base-blocks");
                for (String id : new String[] {"deep-scan", "chunk-sleuth", "cave-mapper", "world-finds", "look-down"}) that(!d.on(id), id + " is on to start with");
                d.enable("look-down");
                arrive(d, world, X, Z);
                that(d.ask(() -> unity().underground.active()), "the underground analysis is off");
                d.shot("look-down");
            });
            d.check("shows the base, its lights and the tunnel under you", () -> {
                List<String> s = shown(d);
                LOG.info("RESULT look down: {}", s);
                that(s.stream().anyMatch(l -> l.startsWith("sus " + (X >> 4) + " " + (Z >> 4) + " ")), "the base's chunk isn't marked: " + s);
                that(s.contains("light " + (X + 4) + " -20 " + (Z + 4) + " Torch 2") || s.contains("light " + (X + 9) + " -20 " + (Z + 9) + " Torch 2"), "no torches: " + s);
                that(s.contains("base ender_chest"), "no ender chest: " + s);
                that(s.contains("dug Tunnel"), "no tunnel: " + s);
                that(s.contains("card Chunk " + (X >> 4) + ", " + (Z >> 4)), "no card for the chunk: " + s);
                that(s.contains("card Torch \u00d72: y -20"), "the card doesn't list the torches: " + s);
            });
            d.check("says the same as the menu", () -> d.tell(() -> {
                var r = unity().world.report(X >> 4, Z >> 4);
                List<String> s = module().shown();
                that(s.contains("sus " + r.x + " " + r.z + " " + r.score), "another score than " + r.score + ": " + s);
                that(s.contains("card " + r.classification.label), "another name than " + r.classification.label + ": " + s);
                that(s.contains("card Caves: " + Math.round(r.caves * 100) + "%"), "another share of caves: " + s);
            }));
            d.check("draws the caves that are there", () -> {
                double[] m = measured(d);
                LOG.info("RESULT caves: {} faces for {} blocks of floor, built in {} ms on a worker", (int) m[0], (int) m[1], String.format("%.1f", m[2]));
                that(m[1] > 1000, "only " + m[1] + " blocks of floor");
                // Every block of floor in one chunk, counted again from the world itself.
                int[] own = d.ask(() -> {
                    var level = UnityClient.mc().level;
                    var map = unity().world.map((X >> 4) + 1, Z >> 4);
                    int is = 0, wrong = 0;
                    BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
                    for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = -63; y < map.ground(x, z); y++) {
                        boolean floor = map.open(x, y + 64, z) && map.open(x, y + 65, z) && !map.open(x, y + 63, z);
                        if (!floor) continue;
                        is++;
                        p.set(X + 16 + x, y, Z + z);
                        if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty() && !level.getBlockState(p).isAir()) wrong++;
                    }
                    return new int[] {is, wrong};
                });
                that(own[1] == 0, own[1] + " of " + own[0] + " floors are inside of blocks");
            });
            d.check("a new room shows up as so many blocks of floor", () -> {
                int before = (int) measured(d)[1];
                // Solid rock, but for a room of 8 x 8: whatever was there is gone, so first the rock alone.
                server.runCommand("fill " + (X + 18) + " 30 " + (Z + 2) + " " + (X + 29) + " 37 " + (Z + 13) + " minecraft:stone");
                fresh(d);
                int rock = (int) measured(d)[1];
                var each = floors(d);
                server.runCommand("fill " + (X + 20) + " 32 " + (Z + 4) + " " + (X + 27) + " 35 " + (Z + 11) + " minecraft:air");
                fresh(d);
                int room = (int) measured(d)[1];
                LOG.info("RESULT floors: {} before, {} with rock, {} with the room", before, rock, room);
                var then = floors(d);
                // Elsewhere water and lava may flow meanwhile, so only this chunk has to add up on its own.
                for (var e : then.entrySet()) if (!e.getValue().equals(each.get(e.getKey()))) LOG.info("RESULT floors in chunk {}: {} before, {} after", e.getKey(), each.get(e.getKey()), e.getValue());
                String here = (X + 20 >> 4) + " " + (Z + 4 >> 4);
                same(64, then.get(here) - each.get(here), "blocks of floor in the new room");
                same(then.values().stream().mapToInt(Integer::intValue).sum(), room, "blocks of floor in the picture, against all chunks one by one");
            });
            d.check("appears as you look down and goes as you look up", () -> {
                look(d, world, X + 6.5, 110, Z + 6.5, 0);
                same(0f, d.ask(() -> module().amount()), "how much shows while looking ahead");
                that(shown(d).stream().noneMatch(l -> l.startsWith("card")), "the card is still there");
                look(d, world, X + 6.5, 110, Z + 6.5, 25);
                float some = d.ask(() -> module().amount());
                that(some > 0.2 && some < 0.8, "at 25 degrees: " + some);
                look(d, world, X + 6.5, 110, Z + 6.5, 60);
                same(1f, d.ask(() -> module().amount()), "how much shows while looking down");
                look(d, world, X + 6.5, 110, Z + 6.5, 0);
                d.<unity.setting.ModeSetting<LookDown.When>>set("look-down", "When", s -> s.set(LookDown.When.ALWAYS));
                same(1f, d.ask(() -> module().amount()), "how much shows all the time");
                d.<unity.setting.ModeSetting<LookDown.When>>set("look-down", "When", s -> s.reset());
            });
            d.check("goes by the camera with Freecam", () -> {
                look(d, world, X + 6.5, 110, Z + 6.5, 80);
                server.runCommand("gamemode creative Player0");
                d.enable("freecam");
                d.game.waitTicks(5);
                d.game.getInput().holdKey(org.lwjgl.glfw.GLFW.GLFW_KEY_W);
                d.game.waitTicks(80);
                d.game.getInput().releaseKey(org.lwjgl.glfw.GLFW.GLFW_KEY_W);
                d.game.waitTicks(12);
                double[] at = d.ask(() -> {
                    var c = UnityClient.mc().gameRenderer.getMainCamera().position();
                    return new double[] {c.x, c.z, UnityClient.mc().player.getZ()};
                });
                that(at[1] - at[2] > 20, "the camera only went from " + at[2] + " to " + at[1]);
                String want = "card Chunk " + ((int) Math.floor(at[0]) >> 4) + ", ";
                List<String> s = shown(d);
                that(s.stream().anyMatch(l -> l.startsWith(want)) && !s.contains("card Chunk " + (X >> 4) + ", " + (Z >> 4)), "the card stayed with the body: " + s);
                d.disable("freecam");
                server.runCommand("gamemode spectator Player0");
            });
            d.check("costs little", () -> cost(d, world));
            d.check("leaves the others their marks", () -> {
                look(d, world, X + 6.5, 110, Z + 6.5, 80);
                d.enable("world-finds");
                d.game.waitTicks(25);
                List<String> s = shown(d);
                that(s.stream().noneMatch(l -> l.startsWith("dug") || l.startsWith("base")), "drawn twice: " + s);
                that(s.stream().anyMatch(l -> l.startsWith("sus")), "the sus chunk is gone: " + s);
                d.disable("world-finds");
            });
            d.check("on a server that hides the deep: finds the light, makes up no caves", () -> {
                base(world, FAR, FAR);
                // On a busy machine the server takes its time over the light, and what it hasn't worked out it can't send.
                BlockPos torch = new BlockPos(FAR + 4, -20, FAR + 4);
                for (int i = 0; i < 60 && server.computeOnServer(g -> g.overworld().getBrightness(net.minecraft.world.level.LightLayer.BLOCK, torch)) != 14; i++) d.game.waitTicks(20);
                Hiding.mode = Hiding.Mode.BLOCKS;
                d.enable("look-down");
                try {
                    arrive(d, world, FAR, FAR);
                    List<String> s = shown(d);
                    LOG.info("RESULT look down, hidden: {}", s);
                    truth(d, server);
                    d.shot("look-down-hidden");
                    that(s.stream().anyMatch(l -> l.matches("light 70\\d\\d -20 70\\d\\d \\? 2")), "the hidden torches: " + s);
                    that(s.stream().anyMatch(l -> l.startsWith("card Light without a block")), "not on the card: " + s);
                    that(s.contains("card Hidden by the server: up to y " + Hiding.TOP), "it doesn't say what's hidden: " + s);
                    double[] full = measured(d);
                    // Nothing more turns up below the line, however deep it may look. From this height the usual
                    // depth of 96 ends just below it; CaveMeshTest covers the line itself.
                    look(d, world, FAR + 6.5, Hiding.TOP + 95.5, FAR + 6.5, 80);
                    that(d.ask(() -> (int) Math.floor(UnityClient.mc().gameRenderer.getMainCamera().position().y - 96)) == Hiding.TOP + 1, "the camera isn't where this needs it");
                    d.game.waitTicks(40);
                    // Lava still runs and chunks still arrive on a busy machine: the two have to match once in a few tries.
                    double[] above = null, all = null;
                    for (int i = 0; i < 6 && (all == null || (int) all[1] != (int) above[1]); i++) {
                        above = measured(d);
                        d.<unity.setting.NumberSetting>set("look-down", "Cave depth", n -> n.set(384.0));
                        d.game.waitTicks(40);
                        all = measured(d);
                        d.<unity.setting.NumberSetting>set("look-down", "Cave depth", n -> n.reset());
                        d.game.waitTicks(40);
                    }
                    LOG.info("RESULT floors on that server: {} from higher up, {} down to just below the line, {} all the way down", (int) full[1], (int) above[1], (int) all[1]);
                    same((int) above[1], (int) all[1], "blocks of floor below what was sent");
                } finally {
                    Hiding.mode = Hiding.Mode.NOTHING;
                }
            });
            d.check("leaves nothing running once it's off", () -> {
                d.disable("look-down");
                d.game.waitTicks(5);
                that(!d.ask(() -> unity().underground.active() || unity().world.active()), "the analysis goes on");
                same(0.0, measured(d)[0], "faces still on the graphics card");
            });
        }
    }

    /** Compares every light found without its block with what the server really has there. */
    private static void truth(Driver d, net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext server) {
        List<unity.world.underground.Clue> clues = d.ask(() -> {
            List<unity.world.underground.Clue> out = new java.util.ArrayList<>();
            for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
                var r = unity().underground.report((FAR >> 4) + x, (FAR >> 4) + z);
                if (r != null) for (var c : r.clues()) if (c.kind() == unity.world.underground.Clue.Kind.LIGHT) out.add(c);
            }
            return out;
        });
        for (var c : clues) {
            String real = server.computeOnServer(g -> g.overworld().getBlockState(new BlockPos(c.x(), c.y(), c.z())).toString());
            String beside = server.computeOnServer(g -> {
                StringBuilder out = new StringBuilder();
                for (var way : net.minecraft.core.Direction.values()) {
                    BlockPos p = new BlockPos(c.x(), c.y(), c.z()).relative(way);
                    out.append(way).append(' ').append(g.overworld().getBlockState(p).getBlock().getDescriptionId().replace("block.minecraft.", "")).append(' ').append(g.overworld().getBrightness(net.minecraft.world.level.LightLayer.BLOCK, p)).append(", ");
                }
                return out.toString();
            });
            String here = d.ask(() -> {
                StringBuilder out = new StringBuilder();
                for (var way : net.minecraft.core.Direction.values()) out.append(UnityClient.mc().level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, new BlockPos(c.x(), c.y(), c.z()).relative(way))).append(' ');
                return out.toString();
            });
            LOG.info("RESULT hidden light {} {} {}: {}% sure, really {}; beside it {} here {}", c.x(), c.y(), c.z(), Math.round(c.confidence() * 100), real, beside, here);
            int shines = server.computeOnServer(g -> g.overworld().getBlockState(new BlockPos(c.x(), c.y(), c.z())).getLightEmission());
            if (c.confidence() >= 0.5f) that(!real.contains("lava") && shines > 0, (shines > 0 ? "natural lava" : "plain rock") + " passed off as a light: " + c);
        }
    }

    /** Blocks of cave floor in every chunk around you, counted one chunk at a time. */
    private static java.util.Map<String, Integer> floors(Driver d) {
        return d.ask(() -> {
            java.util.Map<String, Integer> out = new java.util.TreeMap<>();
            var at = UnityClient.mc().gameRenderer.getMainCamera().position();
            int x = Math.floorDiv((int) at.x, 8) * 8 + 4, y = Math.floorDiv((int) at.y, 4) * 4, z = Math.floorDiv((int) at.z, 8) * 8 + 4;
            for (int i = (x >> 4) - 7; i <= (x >> 4) + 7; i++) for (int k = (z >> 4) - 7; k <= (z >> 4) + 7; k++) {
                double dx = i * 16 + 8 - x, dz = k * 16 + 8 - z;
                var map = unity().world.map(i, k);
                var report = unity().underground.report(i, k);
                if (dx * dx + dz * dz > 108.0 * 108 || map == null || map.historical || report == null || report.remembered() || !unity().underground.loaded(i, k)) continue;
                boolean[] certain = new boolean[report.sections().size()];
                for (int s = 0; s < certain.length; s++) certain[s] = report.sections().get(s).availability().certain();
                out.put(i + " " + k, unity.world.mapping.CaveMesh.build(List.of(new unity.world.mapping.CaveMesh.Column(map, certain)), x, y, z, 96, 96, -1).floors);
            }
            return out;
        });
    }

    /** Waits until the change just made has been analysed and drawn. */
    private static void fresh(Driver d) {
        d.game.waitTicks(5);
        d.tell(() -> unity().world.queueLoaded());
        d.until("the analysis", 900, () -> unity().world.waiting() == 0);
        d.game.waitTicks(30);
    }

    static double frames(Driver d) {
        int[] n = {0};
        boolean[] on = {true};
        d.tell(() -> unity().events.on(unity.events.Events.WorldRender.class, e -> {
            if (on[0]) n[0]++;
        }));
        long start = System.nanoTime();
        d.game.waitTicks(100);
        double out = n[0] / ((System.nanoTime() - start) / 1e9);
        on[0] = false;
        return out;
    }

    private static void cost(Driver d, TestSingleplayerContext world) {
        look(d, world, X + 6.5, 110, Z + 6.5, 80);
        d.game.waitTicks(20);
        double with = frames(d);
        d.disable("look-down");
        d.enable("chunk-sleuth", "deep-scan");
        d.game.waitTicks(10);
        double without = frames(d);
        d.disable("chunk-sleuth", "deep-scan");
        d.enable("look-down");
        settled(d, X, Z);
        LOG.info("MEASURE frames a second without a graphics card: {} looking down with it, {} without", String.format("%.1f", with), String.format("%.1f", without));
        that(with > without * 0.6, "frames drop from " + without + " to " + with);
    }
}
