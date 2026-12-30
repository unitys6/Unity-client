package unity.test;

import static unity.test.Driver.same;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unity.UnityClient;
import unity.modules.exploration.AutoRtp;
import unity.modules.exploration.DigDown;
import unity.modules.exploration.TrailFollower;
import unity.modules.world.NewChunks;
import unity.setting.*;
import unity.travel.Travel;
import unity.world.growth.Freshness;

/** Digging down to things, following a trail, and hunting around the places Auto RTP lands at. */
@SuppressWarnings("UnstableApiUsage")
final class DigSuite {
    private static final Logger LOG = LoggerFactory.getLogger("unity-test");
    private static final String DIG = "dig-down", TRAIL = "trail-follower", RTP = "auto-rtp";
    /** Where the trail begins, in blocks, and how long and wide it is, in chunks. */
    private static final int FROM = 2000, LONG = 64, HALF = 4;
    private static volatile int sent;

    private DigSuite() {}

    static void run(Driver d) {
        if (Driver.wants("dig:")) try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            run(world, "gamemode survival Player0", "difficulty peaceful", "gamerule fall_damage true", "gamerule random_tick_speed 0", "time set noon", "forceload add 0 0 95 95");
            // Rock from the bottom up to y 40, to dig in.
            for (int x = 0; x < 96; x += 32) for (int z = 0; z < 96; z += 32) for (int y = -60; y < 40; y += 25) run(world, "fill " + x + " " + y + " " + z + " " + (x + 31) + " " + (y + 24) + " " + (z + 31) + " " + (y < 0 ? "deepslate" : "stone"));
            d.game.waitTicks(100);
            d.check("dig: to a height, and what you held comes back", () -> height(d, world));
            d.check("dig: walks over a find and digs to it", () -> find(d, world));
            d.check("dig: stops before lava, water, a drop and chests", () -> stops(d, world));
            d.check("dig: stops without a good tool and when hurt", () -> tools(d, world));
            d.check("dig: stops where the server sends nothing", () -> held(d, world));
            d.disable(DIG);
        }
        if (Driver.wants("rtp:")) try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            run(world, "gamemode survival Player0", "difficulty peaceful", "time set noon");
            world.getServer().runOnServer(s -> s.getCommands().getDispatcher().register(Commands.literal("rtp").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                int x = ++sent * 3000;
                p.teleportTo(p.level(), x + 8.5, -60, x + 8.5, Set.of(), 0, 10, true);
                return 1;
            })));
            d.check("rtp: hunts around, then goes on, then finds it", () -> hunt(d, world));
            d.check("rtp: moving yourself ends it", () -> yours(d, world));
            d.disable(RTP);
        }
        if (Driver.wants("trail:")) {
            int before = d.ask(() -> UnityClient.mc().options.renderDistance().get());
            try (TestSingleplayerContext world = Worlds.normal(d, "20261227")) {
                world.getClientWorld().waitForChunksRender(4800);
                d.tell(() -> UnityClient.mc().options.renderDistance().set(8));
                run(world, "gamemode creative Player0", "difficulty peaceful", "time set noon", "gamerule spawn_mobs false");
                d.check("trail: follows a winding one to its end", () -> trail(d, world));
                d.check("trail: says so when there is none", () -> none(d, world));
            } finally {
                d.tell(() -> UnityClient.mc().options.renderDistance().set(before));
                d.disable(TRAIL);
            }
        }
    }

    private static void run(TestSingleplayerContext world, String... commands) {
        for (String c : commands) world.getServer().runCommand(c);
    }

    private static LocalPlayer me() {
        return UnityClient.mc().player;
    }

    private static DigDown dig() {
        return unity().modules.get(DigDown.class);
    }

    // ------------------------------------------------------------ digging

    private static void ready(Driver d, TestSingleplayerContext world, int x, int z, String... kit) {
        d.disable(DIG);
        run(world, "clear Player0", "effect give Player0 instant_health 1 5 true", "effect give Player0 saturation 1 5 true", "tp Player0 " + (x + 0.7) + " 40 " + (z + 0.2) + " 30 0");
        run(world, "item replace entity Player0 hotbar.0 with stone_sword");
        for (int i = 0; i < kit.length; i++) run(world, "item replace entity Player0 hotbar." + (i + 2) + " with " + kit[i]);
        d.tell(() -> me().getInventory().setSelectedSlot(0));
        d.game.waitTicks(30);
    }

    private static void to(Driver d, int y) {
        d.set(DIG, "Dig to", (ModeSetting<DigDown.Where> m) -> m.set(DigDown.Where.HEIGHT));
        d.set(DIG, "Height", (NumberSetting n) -> n.set((double) y));
    }

    /** Runs it until it has stopped. @return what it said */
    private static String dug(Driver d, int ticks) {
        d.enable(DIG);
        d.until("it to stop", ticks, () -> !dig().isEnabled());
        d.game.waitTicks(10);
        String why = d.ask(() -> dig().why());
        LOG.info("RESULT dig: {} at {}, health {}", why, d.ask(() -> me().position()), d.ask(() -> me().getHealth()));
        that(!d.ask(() -> UnityClient.mc().options.keyAttack.isDown()), "still holds the attack key");
        return why;
    }

    private static final String PICK = "diamond_pickaxe[enchantments={efficiency:5}]";

    private static void height(Driver d, TestSingleplayerContext world) {
        ready(d, world, 10, 10, PICK, "diamond_shovel");
        to(d, 5);
        d.enable(DIG);
        d.game.waitTicks(70);
        d.shot("dig-down");
        int at = d.ask(() -> me().tickCount);
        String why = dug(d, 1200);
        LOG.info("MEASURE dig: {} ticks for the rest", d.ask(() -> me().tickCount) - at);
        same(5, d.ask(() -> me().getBlockY()), "height");
        that(why.contains("Down at 5"), why);
        same(20f, d.ask(() -> me().getHealth()), "health");
        same(0, d.ask(() -> me().getInventory().getSelectedSlot()), "slot");
        same(10, d.ask(() -> me().getBlockX()), "x");
        same(10, d.ask(() -> me().getBlockZ()), "z");
        that(world.getServer().computeOnServer(s -> {
            for (int y = 5; y < 40; y++) for (int x = 9; x <= 11; x++) for (int z = 9; z <= 11; z++) if (s.overworld().getBlockState(new net.minecraft.core.BlockPos(x, y, z)).isAir() != (x == 10 && z == 10)) return false;
            return true;
        }), "the hole isn't one block wide");
    }

    private static void find(Driver d, TestSingleplayerContext world) {
        ready(d, world, 20, 20, PICK);
        // A room with what only players place, 40 blocks away and 45 down.
        run(world, "fill 56 -10 50 62 -6 56 stone_bricks hollow", "setblock 59 -9 53 ender_chest", "setblock 58 -9 53 crafting_table", "setblock 60 -9 54 anvil", "setblock 58 -9 55 enchanting_table", "setblock 61 -9 51 barrel");
        d.tell(() -> dig().resetSettings());
        d.game.waitTicks(200);
        d.enable(DIG);
        d.until("it knows where", 1200, () -> dig().status() != null && !dig().status().equals("looking") || !dig().isEnabled());
        d.game.waitTicks(20);
        d.shot("dig-to-a-find");
        String why = dug(d, 2400);
        double off = d.ask(() -> Math.hypot(me().getX() - 59.5, me().getZ() - 53.5));
        that(off < 9 && d.ask(() -> me().getBlockY()) < 6 && d.ask(() -> me().getBlockY()) >= -9, "ended at " + d.ask(() -> me().position()) + ": " + why);
        same(20f, d.ask(() -> me().getHealth()), "health");
        d.shot("dig-there");
    }

    private static void stops(Driver d, TestSingleplayerContext world) {
        String[][] cases = {
            {"setblock 30 20 10 lava", "lava under the next block", "22"},
            {"setblock 31 20 10 lava", "lava beside the next block", "21"},
            {"setblock 30 20 9 water", "water beside the next block", "21"},
            {"setblock 30 20 10 chest", "chest under you", "20"},
            {"fill 30 12 10 30 20 10 air", "drop of 10 blocks", "22"},
            {"fill 30 19 10 30 20 10 air", "Down at 10", "10"},
            {"fill 30 15 10 30 20 10 air|setblock 30 14 10 lava", "lava", "22"},
        };
        for (String[] c : cases) {
            run(world, "fill 28 5 8 32 39 12 stone");
            for (String command : c[0].split("\\|")) run(world, command);
            ready(d, world, 30, 10, PICK);
            to(d, 10);
            String why = dug(d, 900);
            that(why.contains(c[1]), "with " + c[0] + " it said " + why);
            same(c[2], String.valueOf(d.ask(() -> me().getBlockY())), "height with " + c[0]);
            same(20f, d.ask(() -> me().getHealth()), "health with " + c[0]);
        }
    }

    private static void tools(Driver d, TestSingleplayerContext world) {
        run(world, "fill 28 5 8 32 39 12 stone");
        ready(d, world, 30, 10);
        to(d, 10);
        String why = dug(d, 200);
        that(why.contains("no tool"), why);
        ready(d, world, 30, 10, "diamond_pickaxe[damage=1475]");
        why = dug(d, 1200);
        that(why.contains("nearly worn out"), why);
        that(d.ask(() -> me().getBlockY()) > 11, "it wore the pickaxe out");
        ready(d, world, 30, 10, PICK);
        run(world, "fill 28 5 8 32 39 12 stone");
        d.enable(DIG);
        d.until("it digs", 200, () -> me().getY() < 38);
        run(world, "damage Player0 2");
        d.until("it to stop", 20, () -> !dig().isEnabled());
        that(d.ask(() -> dig().why()).contains("hurt"), d.ask(() -> dig().why()));
        // Leaving with a key of your own.
        ready(d, world, 30, 10, PICK);
        run(world, "fill 28 5 8 32 39 12 stone");
        d.game.waitTicks(10);
        d.enable(DIG);
        d.until("it digs", 200, () -> me().getY() < 38);
        d.game.getInput().holdKey(o -> o.keyLeft);
        d.game.waitTicks(4);
        d.game.getInput().releaseKey(o -> o.keyLeft);
        that(!d.on(DIG), "still on after a key of yours");
    }

    private static void held(Driver d, TestSingleplayerContext world) {
        Hiding.mode = Hiding.Mode.EVERYTHING;
        try {
            run(world, "tp Player0 2000 -60 2000");
            d.game.waitTicks(60);
            ready(d, world, 70, 70, PICK);
            d.game.waitTicks(200);
            to(d, -20);
            String why = dug(d, 1500);
            int y = d.ask(() -> me().getBlockY());
            // The server in this test shows a player what's near, so it may well get on; it must not have fallen into anything.
            LOG.info("RESULT dig with everything held back: {} at y {}", why, y);
            that(why.contains("hasn't sent") && y >= Hiding.TOP - 2 || why.contains("Down at"), why + " at " + y);
            same(20f, d.ask(() -> me().getHealth()), "health");
        } finally {
            Hiding.mode = Hiding.Mode.NOTHING;
        }
    }

    // ------------------------------------------------------------ hunting

    private static void home(Driver d, TestSingleplayerContext world) {
        d.disable(RTP);
        d.tell(() -> d.module(RTP).resetSettings());
        d.set(RTP, "Wait between", (NumberSetting n) -> n.set(5.0));
        d.set(RTP, "When it finds one", (ModeSetting<unity.modules.exploration.AutoRtp.Then> m) -> m.set(unity.modules.exploration.AutoRtp.Then.STOP));
        d.set(RTP, "Skip the same place", (BoolSetting b) -> b.set(false));
        d.set(RTP, "Hunt around", (BoolSetting b) -> b.set(true));
        d.set(RTP, "Hunt by", (ModeSetting<Travel.Way> m) -> m.set(Travel.Way.WALK));
        run(world, "tp Player0 0.5 -60 0.5", "effect give Player0 saturation infinite 5 true", "effect give Player0 speed infinite 3 true");
        sent = 0;
        d.game.waitTicks(20);
    }

    private static void hunt(Driver d, TestSingleplayerContext world) {
        home(d, world);
        d.set(RTP, "Hunt radius", (NumberSetting n) -> n.set(200.0));
        // Nothing at the first place. At the second somebody's furnaces, out of sight from where it lands.
        run(world, "forceload add 6160 6000 6180 6020", "fill 6168 -40 6008 6171 -40 6008 furnace");
        d.enable(RTP);
        d.until("the first teleport", 400, () -> sent == 1);
        d.until("it to hunt", 1200, () -> String.valueOf(d.module(RTP).status()).startsWith("hunting"));
        d.until("some stops", 1200, () -> !String.valueOf(d.module(RTP).status()).startsWith("hunting, 0"));
        d.shot("rtp-hunting");
        double[] far = {0};
        d.until("the second teleport", 5000, () -> {
            far[0] = Math.max(far[0], sent == 1 ? Math.hypot(me().getX() - 3008, me().getZ() - 3008) : 0);
            return sent == 2;
        });
        LOG.info("RESULT hunt: got {} blocks from the first place", far[0]);
        that(far[0] > 100 && far[0] < 260, "it got " + far[0] + " blocks away");
        d.until("the furnaces", 4000, () -> unity().modules.get(AutoRtp.class).found() != null);
        same(2, sent, "teleports");
        d.game.waitTicks(20);
        that(!d.ask(() -> Travel.get().travelling()), "it goes on after it was found");
        double left = d.ask(() -> Math.hypot(me().getX() - 6170, me().getZ() - 6008));
        that(left < 160, "stopped " + left + " from it");
        that(d.lastChat().contains("containers side by side"), "chat: " + d.lastChat());
        d.shot("rtp-found");
    }

    private static void yours(Driver d, TestSingleplayerContext world) {
        home(d, world);
        d.enable(RTP);
        d.until("it to hunt", 1600, () -> String.valueOf(d.module(RTP).status()).startsWith("hunting"));
        d.until("it walks", 200, () -> Travel.get().travelling());
        d.game.waitTicks(20);
        d.game.getInput().holdKey(o -> o.keyLeft);
        d.game.waitTicks(6);
        d.game.getInput().releaseKey(o -> o.keyLeft);
        d.game.waitTicks(200);
        same("stopped", d.ask(() -> d.module(RTP).status()), "status");
        same(1, sent, "teleports");
        that(!d.ask(() -> Travel.get().travelling()), "it goes on");
    }

    // ------------------------------------------------------------ the trail

    /** The middle of it, in chunks: it winds. */
    private static double middle(double x) {
        return FROM / 16.0 + 16 * Math.sin((x - FROM / 16.0) / 18);
    }

    private static void trail(Driver d, TestSingleplayerContext world) {
        int first = FROM / 16;
        // Somebody came through here: the chunks along the way are made and left alone for a while.
        long began = System.nanoTime();
        for (int x = first - 12; x < first + LONG; x++) {
            int z = (int) Math.round(middle(x));
            run(world, "forceload add " + x * 16 + " " + (z - HALF) * 16 + " " + x * 16 + " " + (z + HALF) * 16);
            if (x % 10 == 0) d.game.waitTicks(20);
        }
        d.game.waitTicks(600);
        run(world, "forceload remove all");
        // Whoever made it is gone, and with them the land: from here on it's on disk.
        for (int i = 0; i < 60 && world.getServer().computeOnServer(s -> s.overworld().getChunkSource().getLoadedChunksCount()) > 1200; i++) d.game.waitTicks(20);
        int left = world.getServer().computeOnServer(s -> s.overworld().getChunkSource().getLoadedChunksCount());
        LOG.info("MEASURE trail: {} chunks still in memory", left);
        LOG.info("MEASURE trail: laid in {} s", (System.nanoTime() - began) / 1_000_000_000L);
        run(world, "clear Player0", "gamemode survival Player0", "effect give Player0 resistance infinite 5 true", "item replace entity Player0 armor.chest with elytra[unbreakable={}]", "item replace entity Player0 hotbar.4 with firework_rocket[fireworks={flight_duration:1}] 64", "item replace entity Player0 hotbar.5 with firework_rocket[fireworks={flight_duration:1}] 64");
        run(world, "gamerule fall_damage false", "tp Player0 " + FROM + " 200 " + (int) (middle(first) * 16) + " -90 0");
        d.until("the ground there", 1200, () -> UnityClient.mc().level.getChunkSource().hasChunk(first + 3, (int) middle(first)) && me().onGround());
        d.tell(() -> d.module(TRAIL).resetSettings());
        d.set(TRAIL, "Stop at finds", (BoolSetting b) -> b.set(false));
        d.enable(TRAIL);
        TrailFollower t = d.ask(() -> unity().modules.get(TrailFollower.class));
        d.until("it follows", 700, () -> !Double.isNaN(t.course()) || !t.isEnabled());
        that(d.on(TRAIL), "it said " + d.ask(t::why));
        double[] most = {0, 0, 0};
        double[] far = {0, 0};
        List<double[]> flown = new java.util.ArrayList<>();
        for (int i = 0; i < 260 && d.on(TRAIL); i++) {
            d.game.waitTicks(10);
            double[] at = d.ask(() -> new double[] {me().getX() / 16, me().getZ() / 16});
            double off = Math.abs(at[1] - middle(at[0]));
            far[0] = Math.max(far[0], at[0] - first);
            if (at[0] < first + LONG - 4) {
                flown.add(at);
                // The strip that was there before is wider than what was laid: its edges were begun with it.
                if (d.ask(() -> unity().modules.get(NewChunks.class).state(me().chunkPosition().x, me().chunkPosition().z)) == Freshness.State.NEW) far[1]++;
                most[0] = Math.max(most[0], off);
                most[1] += off;
                most[2]++;
            }
            if (i % 10 == 0) LOG.info(String.format(Locale.ROOT, "trail: chunk %.1f %.1f, %.1f off, course %.0f, %s, y %.0f, %s", at[0] - first, at[1] - first, off, d.ask(t::course), d.ask(t::status), d.ask(() -> me().getY()), d.ask(() -> Travel.get().reason())));
            if (i == 50) d.shot("trail");
        }
        double x = d.ask(() -> me().getX() / 16) - first;
        int[] counts = d.ask(() -> {
            NewChunks chunks = unity().modules.get(NewChunks.class);
            int[] n = new int[4];
            for (int cx = first; cx < first + LONG; cx++) for (int cz = first - 40; cz < first + 40; cz++) {
                boolean on = Math.abs(cz - Math.round(middle(cx))) <= HALF;
                Freshness.State s = chunks.state(cx, cz);
                if (s == Freshness.State.OLD) n[on ? 0 : 1]++;
                if (s == Freshness.State.NEW) n[on ? 2 : 3]++;
            }
            for (int cx = first; cx < first + LONG; cx += 3) {
                StringBuilder row = new StringBuilder();
                for (int cz = first - 30; cz < first + 30; cz++) {
                    Freshness.State s = chunks.state(cx, cz);
                    boolean on = Math.abs(cz - Math.round(middle(cx))) <= HALF;
                    row.append(!me().level().getChunkSource().hasChunk(cx, cz) && s == Freshness.State.UNKNOWN ? on ? ':' : ' ' : s == Freshness.State.OLD ? on ? 'O' : 'o' : s == Freshness.State.NEW ? on ? 'N' : 'n' : on ? '?' : '.');
                }
                LOG.info("MEASURE {}", row);
            }
            return n;
        });
        LOG.info("RESULT trail: over new land {} of {} times", far[1], most[2]);
        LOG.info("RESULT trail: ended {} of {} chunks along, at most {} off, {} on average; said: {}. Old on it {}, off it {}; new on it {}, off it {}", x, LONG, most[0], most[1] / Math.max(1, most[2]), d.ask(t::why), counts[0], counts[1], counts[2], counts[3]);
        // The strip that's really there is wider than what was laid, and not on both sides: it counts how far it ever was from old land.
        double astray = d.ask(() -> {
            NewChunks chunks = unity().modules.get(NewChunks.class);
            double worst = 0;
            for (double[] at : flown) {
                double near = 99;
                for (int dx = -12; dx <= 12; dx++) for (int dz = -12; dz <= 12; dz++) {
                    int cx = (int) Math.floor(at[0]) + dx, cz = (int) Math.floor(at[1]) + dz;
                    if (chunks.state(cx, cz) == Freshness.State.OLD) near = Math.min(near, Math.hypot(cx + 0.5 - at[0], cz + 0.5 - at[1]));
                }
                worst = Math.max(worst, near);
            }
            return worst;
        });
        LOG.info("RESULT trail: never more than {} chunks from old land", astray);
        that(far[0] > LONG - 6, "it got " + far[0] + " of " + LONG + " chunks: " + d.ask(t::why));
        that(x > LONG - 24, "it went back as far as " + x);
        that(astray < 4 && most[0] < HALF + 9 && far[1] <= most[2] / 10, "it was " + astray + " chunks from old land, and over new land " + far[1] + " of " + most[2] + " times");
        that(!d.on(TRAIL) && d.ask(t::why).contains("ends here"), "it said " + d.ask(t::why));
    }

    private static void none(Driver d, TestSingleplayerContext world) {
        d.disable(TRAIL);
        run(world, "tp Player0 -6000 201 -6000");
        // It may be the sea.
        d.until("the land there", 1200, () -> me().level().getChunkSource().hasChunk(-6000 >> 4, -6000 >> 4) && me().getX() < -5900);
        run(world, "fill -6004 199 -6004 -5996 199 -5996 stone", "tp Player0 -6000 200 -6000");
        d.until("something to stand on", 200, () -> me().onGround());
        d.enable(TRAIL);
        d.until("it gives up", 900, () -> !d.module(TRAIL).isEnabled());
        String why = d.ask(() -> unity().modules.get(TrailFollower.class).why());
        that(why.contains("no trail") || why.contains("Everything ahead is new"), why);
    }
}
