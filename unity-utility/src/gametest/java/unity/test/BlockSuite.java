package unity.test;

import static unity.test.Driver.same;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;
import unity.UnityClient;
import unity.modules.exploration.PlayerFinder;
import unity.modules.render.BaseBlocks;
import unity.modules.render.Freecam;
import unity.modules.render.PlayerEsp;
import unity.setting.NumberSetting;
import unity.world.bases.BaseGroups.Group;
import unity.world.predictions.Area;

/** Whole bases lit up, all lines away with one key, where a hidden player is, and the camera that goes round a block. */
@SuppressWarnings("UnstableApiUsage")
final class BlockSuite {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("unity-test");
    /** A storage room deep down: x from 90 to 125, z from 90 to 109, floor at -40. */
    private static final int X = 90, Y = -40, Z = 90;

    private BlockSuite() {}

    static void run(Driver d) {
        try (TestSingleplayerContext world = Worlds.normal(d, "4242")) {
            world.getClientWorld().waitForChunksRender(4800);
            for (String c : List.of("gamerule spawn_mobs false", "gamemode spectator Player0", "time set 6000")) world.getServer().runCommand(c);
            d.check("lights up every block of a base, with a line to each and a box around it", () -> base(d, world));
            d.check("the maps on the HUD show all of it", () -> maps(d, world));
            d.check("Lines Off puts lines away with its key, and brings them back", () -> lines(d));
            d.check("Player ESP boxes players the server shows", () -> boxes(d, world));
            d.check("players: hidden health is worked out from the hits", () -> wounds(d, world));
            d.check("Player Finder names the chunks somebody hidden must be in", () -> finder(d, world));
            d.check("Player Finder notices somebody hidden by the numbers of the mobs around them", () -> numbers(d, world));
            d.check("Freecam goes round the block it looks at", () -> orbit(d, world));
            d.check("villages, trial chambers and the like aren't bases", () -> structures(d, world));
        }
    }

    private static void go(Driver d, TestSingleplayerContext world, int x, int y, int z, int yaw, int pitch) {
        world.getServer().runCommand("tp Player0 " + x + " " + y + " " + z + " " + yaw + " " + pitch);
        d.until("the chunks to arrive", 2400, () -> UnityClient.mc().player.blockPosition().closerThan(new BlockPos(x, y, z), 3)
            && unity().world.reports().stream().filter(r -> Math.hypot(r.x * 16 - x, r.z * 16 - z) < 90).count() > 60 && unity().world.waiting() == 0);
        d.game.waitTicks(20);
    }

    private static List<Group> bases(Driver d) {
        return d.ask(() -> List.copyOf(unity().modules.get(BaseBlocks.class).bases()));
    }

    private static void base(Driver d, TestSingleplayerContext world) {
        go(d, world, 60, 110, 60, -45, 65);
        int x1 = X + 35, z1 = Z + 19;
        for (String c : new String[] {
            "fill " + (X - 3) + " " + (Y - 2) + " " + (Z - 3) + " " + (x1 + 3) + " " + (Y + 8) + " " + (z1 + 3) + " deepslate",
            "fill " + X + " " + Y + " " + Z + " " + x1 + " " + (Y + 5) + " " + z1 + " air",
            // Four rows of barrels three high, hoppers along one wall, a corner to work in, and lamps.
            "fill " + X + " " + Y + " " + (Z + 2) + " " + x1 + " " + (Y + 2) + " " + (Z + 2) + " barrel",
            "fill " + X + " " + Y + " " + (Z + 7) + " " + x1 + " " + (Y + 2) + " " + (Z + 7) + " barrel",
            "fill " + X + " " + Y + " " + (Z + 12) + " " + x1 + " " + (Y + 2) + " " + (Z + 12) + " chest",
            "fill " + X + " " + Y + " " + z1 + " " + (X + 20) + " " + Y + " " + z1 + " hopper",
            "fill " + (x1 - 5) + " " + Y + " " + z1 + " " + x1 + " " + Y + " " + z1 + " furnace",
            "setblock " + x1 + " " + Y + " " + (z1 - 2) + " crafting_table", "setblock " + x1 + " " + Y + " " + (z1 - 3) + " anvil", "setblock " + x1 + " " + Y + " " + (z1 - 4) + " beacon",
            "fill " + X + " " + Y + " " + (Z + 15) + " " + (X + 9) + " " + Y + " " + (Z + 15) + " redstone_lamp"}) world.getServer().runCommand(c);
        for (int i = 0; i < 14; i++) world.getServer().runCommand("summon item " + (X + 2 + i * 2) + " " + (Y + 1) + " " + (Z + 5) + " {Item:{id:\"minecraft:bone\",count:1},PickupDelay:32767}");
        int expected = 36 * 3 * 3 + 21 + 6 + 3 + 10;
        try {
            d.until("the base to light up", 400, () -> unity().modules.get(BaseBlocks.class).bases().stream().anyMatch(g -> g.items().size() >= expected));
        } catch (AssertionError e) {
            throw new AssertionError(e.getMessage() + "; found " + bases(d).stream().map(g -> g.items().size() + ": " + g.words(9)).toList());
        }
        List<Group> all = bases(d);
        same(1, all.size(), "bases");
        same(expected, all.getFirst().items().size(), "blocks");
        that(java.util.Arrays.equals(all.getFirst().box(), new int[] {X, Y, Z + 2, x1, Y + 2, z1}), "the box is " + java.util.Arrays.toString(all.getFirst().box()));
        d.game.waitTicks(40);
        d.shot("base-blocks-from-above");
        d.set("base-blocks", "Colours", (unity.setting.ModeSetting<BaseBlocks.Paint> m) -> m.set(BaseBlocks.Paint.KIND));
        d.game.waitTicks(30);
        d.shot("base-blocks-by-kind");
        d.tell(() -> unity().modules.get(BaseBlocks.class).resetSettings());
        world.getServer().runCommand("tp Player0 " + (X - 14) + " " + (Y + 3) + " " + (Z + 4) + " -70 5");
        d.game.waitTicks(40);
        d.shot("base-blocks-from-the-side");
        // Somebody takes the chests away.
        world.getServer().runCommand("fill " + X + " " + Y + " " + (Z + 12) + " " + x1 + " " + (Y + 2) + " " + (Z + 12) + " air");
        d.until("the chests to go out", 200, () -> bases0(expected - 108));
        go(d, world, 60, 110, 60, -45, 65);
    }

    /** Every block entity of the base, its lamps, the tunnel to it and the base itself, on both maps. */
    private static void maps(Driver d, TestSingleplayerContext world) {
        int x1 = X + 35, z1 = Z + 19;
        for (String c : new String[] {"fill " + X + " " + (Y + 5) + " " + (Z + 9) + " " + x1 + " " + (Y + 5) + " " + (Z + 9) + " lantern[hanging=true]",
            "setblock " + (X + 3) + " " + Y + " " + (Z + 17) + " spawner", "fill " + (X - 60) + " " + Y + " " + (Z + 5) + " " + (X - 1) + " " + (Y + 1) + " " + (Z + 5) + " air"}) world.getServer().runCommand(c);
        world.getServer().runCommand("tp Player0 " + (X + 10) + " 110 " + (Z + 5) + " 180 60");
        boolean radar = d.on("radar"), below = d.on("underground-map");
        d.enable("radar", "underground-map");
        d.until("the marks", 600, () -> many(unity.utils.MapMarks.SPAWNERS) >= 1 && many(unity.utils.MapMarks.STORAGE) >= 216 && many(unity.utils.MapMarks.LAMPS) > 0);
        d.game.waitTicks(60);
        java.util.Map<String, Integer> all = d.ask(() -> {
            java.util.Map<String, Integer> out = new java.util.LinkedHashMap<>();
            for (String k : unity.utils.MapMarks.ALL) out.put(k, many(k));
            return out;
        });
        LOG.info("RESULT maps: {}", all);
        d.shot("maps-hud");
        int listed = all.get(unity.utils.MapMarks.STORAGE) + all.get(unity.utils.MapMarks.OTHER) + all.get(unity.utils.MapMarks.SPAWNERS);
        int there = d.ask(() -> {
            int n = 0;
            for (int cx = X >> 4; cx <= x1 >> 4; cx++) for (int cz = Z >> 4; cz <= z1 >> 4; cz++)
                n += (int) UnityClient.mc().level.getChunk(cx, cz).getBlockEntities().keySet().stream().filter(p -> p.getX() >= X && p.getX() <= x1 && p.getZ() >= Z && p.getZ() <= z1 && p.getY() >= Y && p.getY() <= Y + 5).count();
            return n;
        });
        that(listed >= there, "only " + listed + " of the " + there + " block entities are on the map");
        that(all.get(unity.utils.MapMarks.DUG) > 0, "the tunnel isn't on it");
        that(all.get(unity.utils.MapMarks.BASES) > 0, "the base isn't on it");
        if (!radar) d.disable("radar");
        if (!below) d.disable("underground-map");
        for (String c : new String[] {"fill " + X + " " + (Y + 5) + " " + (Z + 9) + " " + x1 + " " + (Y + 5) + " " + (Z + 9) + " air", "setblock " + (X + 3) + " " + Y + " " + (Z + 17) + " air",
            "fill " + (X - 60) + " " + Y + " " + (Z + 5) + " " + (X - 4) + " " + (Y + 1) + " " + (Z + 5) + " deepslate", "fill " + (X - 3) + " " + Y + " " + (Z + 5) + " " + (X - 1) + " " + (Y + 1) + " " + (Z + 5) + " deepslate"}) world.getServer().runCommand(c);
        go(d, world, 60, 110, 60, -45, 65);
    }

    private static int many(String kind) {
        return unity().marks.all().stream().filter(m -> m.kind().equals(kind)).mapToInt(unity.utils.MapMarks.Mark::many).sum();
    }

    private static boolean bases0(int size) {
        var all = unity().modules.get(BaseBlocks.class).bases();
        return all.size() == 1 && all.iterator().next().items().size() == size;
    }

    /** How many pixels are bright cyan, as only the lines and boxes of Base Blocks are. */
    private static int cyan(Driver d, String name) {
        Path file = d.game.takeScreenshot(name);
        try {
            BufferedImage image = ImageIO.read(file.toFile());
            int n = 0;
            // Only around the base: messages and the chat have blue in them as well.
            int w = image.getWidth(), h = image.getHeight();
            for (int y = h * 51 / 100; y < h * 64 / 100; y++) for (int x = w * 42 / 100; x < w * 56 / 100; x++) {
                int p = image.getRGB(x, y), r = p >> 16 & 255, g = p >> 8 & 255, b = p & 255;
                if (b > 150 && g > 130 && r < g - 60) n++;
            }
            return n;
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    private static void lines(Driver d) {
        d.tell(() -> {
            unity().modules.byId("lines-off").bind.key = GLFW.GLFW_KEY_J;
            unity().modules.get(BaseBlocks.class).resetSettings();
        });
        d.set("base-blocks", "Fill", (NumberSetting n) -> n.set(0.0));
        d.game.waitTicks(20);
        int with = cyan(d, "lines-on");
        d.game.getInput().pressKey(GLFW.GLFW_KEY_J);
        d.game.waitTicks(10);
        that(d.on("lines-off"), "the key didn't switch it on");
        int without = cyan(d, "lines-off");
        d.game.getInput().pressKey(GLFW.GLFW_KEY_J);
        d.game.waitTicks(10);
        that(!d.on("lines-off"), "the key didn't switch it off again");
        int again = cyan(d, "lines-on-again");
        LOG.info("MEASURE cyan pixels: {} with lines, {} without, {} with them again", with, without, again);
        that(without < with * 0.75, "lines are still there: " + with + " and " + without);
        that(Math.abs(again - with) < with * 0.1, "they don't come back: " + with + " and " + again);
        d.set("lines-off", "Put away", (unity.setting.MultiSetting m) -> m.set(java.util.Set.copyOf(m.options)));
        d.enable("lines-off");
        d.game.waitTicks(20);
        int nothing = cyan(d, "lines-off-everything");
        LOG.info("MEASURE cyan pixels: {} with everything put away", nothing);
        that(nothing < without * 0.2, "boxes are still there: " + nothing + " of " + without);
        d.disable("lines-off");
        d.tell(() -> {
            unity().modules.byId("lines-off").resetSettings();
            unity().modules.byId("lines-off").bind.reset();
            unity().modules.get(BaseBlocks.class).resetSettings();
        });
    }

    private static void boxes(Driver d, TestSingleplayerContext world) {
        go(d, world, 300, 130, 300, -45, 20);
        world.getServer().runCommand("fill 296 128 296 320 128 320 smooth_stone");
        world.getServer().runCommand("fill 306 129 296 306 134 320 glass");
        ServerPlayer vega = Worlds.join(world.getServer(), "Vega"), orion = Worlds.join(world.getServer(), "Orion");
        for (String c : List.of("gamemode creative Vega", "gamemode creative Orion", "tp Vega 304 129 305 135 0", "tp Orion 308 129 303 90 0", "tp Player0 300 129 300 -45 5")) world.getServer().runCommand(c);
        d.tell(() -> unity().underground.clear());
        d.until("both to be boxed", 100, () -> UnityClient.mc().level.players().stream().filter(p -> unity().modules.get(PlayerEsp.class).draws(p)).count() == 2);
        d.game.waitTicks(30);
        d.shot("player-esp");
        unity.modules.render.PlayerEsp esp = d.ask(() -> unity().modules.get(unity.modules.render.PlayerEsp.class));
        d.until("a full bar", 60, () -> unity.UnityClient.mc().level.players().stream().anyMatch(p -> esp.bar(p.getUUID()) > 0.98f));
        world.getServer().runCommand("effect give Vega absorption 60 1");
        // Somebody whose client never says it has loaded can't be hurt.
        world.getServer().runOnServer(s -> orion.setHealth(7));
        d.until("Orion's bar at a third", 100, () -> Math.abs(esp.bar(orion.getUUID()) - 0.35f) < 0.03f);
        d.game.waitTicks(10);
        d.shot("player-esp-health");
        // A server that makes the health up: the same half a heart from the start.
        ServerPlayer lyra = Worlds.join(world.getServer(), "Lyra");
        world.getServer().runOnServer(s -> lyra.setHealth(1));
        for (String c : List.of("gamemode creative Lyra", "tp Lyra 306 129 304 135 0")) world.getServer().runCommand(c);
        java.util.function.Supplier<unity.players.Vital.Reading> told = () -> d.ask(() -> UnityClient.mc().level.players().stream().filter(p -> p.getUUID().equals(lyra.getUUID())).map(unity.players.Vital::of).findFirst().orElse(null));
        d.until("Lyra in view", 100, () -> UnityClient.mc().level.players().stream().anyMatch(p -> p.getUUID().equals(lyra.getUUID())));
        d.game.waitTicks(20);
        that(told.get().guess() && told.get().text().equals("~20"), "takes a made-up number for real: " + told.get());
        d.shot("player-esp-hidden-health");
        for (String c : List.of("scoreboard objectives add hp dummy \"\u2764\"", "scoreboard objectives setdisplay below_name hp", "scoreboard players set Lyra hp 14")) world.getServer().runCommand(c);
        d.game.waitTicks(20);
        that(told.get().known() && told.get().points() == 14, "doesn't read the hearts below the name: " + told.get());
        d.shot("player-esp-hearts-below-name");
        world.getServer().runCommand("scoreboard objectives remove hp");
        world.getServer().runOnServer(s -> s.getPlayerList().remove(lyra));
        d.game.waitTicks(10);
        that(d.ask(() -> unity().modules.get(PlayerFinder.class).areas().isEmpty()), "guesses at somebody in plain sight");
        world.getServer().runOnServer(s -> {
            s.getPlayerList().remove(vega);
            s.getPlayerList().remove(orion);
        });
        d.game.waitTicks(20);
        that(d.ask(() -> unity().modules.get(PlayerFinder.class).areas().isEmpty()), "somebody who left the server isn't hidden");
    }

    /** A server that shows everybody at full health, always. What the hits really did is compared with what's worked out. */
    private static void wounds(Driver d, TestSingleplayerContext world) {
        go(d, world, 300, 130, 300, 0, 10);
        world.getServer().runCommand("fill 296 128 296 320 128 320 smooth_stone");
        List<Float> log = new java.util.concurrent.CopyOnWriteArrayList<>();
        ServerPlayer lyra = Worlds.join(world.getServer(), "Lyra", log::add);
        for (String c : List.of("gamemode survival Lyra", "gamemode survival Player0", "difficulty normal", "gamerule natural_health_regeneration false", "tp Lyra 300 129 302.5 180 0", "tp Player0 300 129 300 0 30",
                "item replace entity Player0 hotbar.0 with netherite_sword[enchantments={sharpness:5}]", "attribute Lyra knockback_resistance base set 1")) world.getServer().runCommand(c);
        String[] slots = {"head", "chest", "legs", "feet"}, pieces = {"helmet", "chestplate", "leggings", "boots"};
        for (int i = 0; i < 4; i++) world.getServer().runCommand("item replace entity Lyra armor." + slots[i] + " with netherite_" + pieces[i] + "[enchantments={protection:4}]");
        world.getServer().runOnServer(s -> lyra.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket()));
        java.util.function.Supplier<unity.players.Vital.Reading> told = () -> d.ask(() -> UnityClient.mc().level.players().stream().filter(p -> p.getUUID().equals(lyra.getUUID())).map(unity.players.Vital::of).findFirst().orElse(null));
        d.until("Lyra in view", 100, () -> UnityClient.mc().level.players().stream().anyMatch(p -> p.getUUID().equals(lyra.getUUID())));
        d.enable("player-esp");
        d.game.waitTicks(30);
        for (int hit = 1; hit <= 5; hit++) {
            if (hit == 3) world.getServer().runCommand("effect give Player0 strength 60 1");
            if (hit == 4) for (int i = 0; i < 4; i++) world.getServer().runCommand("item replace entity Lyra armor." + slots[i] + " with diamond_" + pieces[i]);
            // Nobody ticks this player, and only then is changed armor counted.
            world.getServer().runOnServer(s -> lyra.doTick());
            d.game.waitTicks(20);
            float before = told.get().points();
            if (hit == 5) {
                // One from a jump, on the way down.
                d.game.getInput().holdKeyFor(GLFW.GLFW_KEY_SPACE, 1);
                d.until("falling", 20, () -> UnityClient.mc().player.fallDistance > 0.1);
            }
            d.game.getInput().pressMouse(0);
            d.game.waitTicks(16);
            float seen = before - told.get().points(), was = log.isEmpty() ? 0 : log.getLast();
            LOG.info("MEASURE hit {}: really {}, worked out {}; now {}", hit, was, seen, told.get());
            that(log.size() == hit, "hit " + hit + " didn't land: " + log);
            // In between a point may have come back by itself.
            if (hit > 1) that(Math.abs(seen - was) < 0.3 || Math.abs(seen + 1 - was) < 0.3, "hit " + hit + " took " + was + ", not " + seen);
            if (hit == 3) d.shot("player-esp-worked-out");
        }
        that(told.get().guess(), "takes the number for real: " + told.get());
        // A crystal beside them, and a totem.
        for (String c : List.of("item replace entity Lyra weapon.offhand with totem_of_undying", "tp Player0 300 129 312 180 0")) world.getServer().runCommand(c);
        world.getServer().runOnServer(s -> s.overworld().explode(null, 302.5, 129, 303.5, 6, net.minecraft.world.level.Level.ExplosionInteraction.NONE));
        d.game.waitTicks(20);
        LOG.info("MEASURE after the crystal: it took {}, now {}", log.getLast(), told.get());
        world.getServer().runOnServer(s -> s.overworld().broadcastEntityEvent(lyra, net.minecraft.world.entity.EntityEvent.PROTECTED_FROM_DEATH));
        d.game.waitTicks(10);
        LOG.info("MEASURE after a totem: {}", told.get());
        that(told.get().gold() == 8 && told.get().points() < 3, "a totem leaves one point and eight golden ones, not " + told.get());
        d.shot("player-esp-totem");
        for (String c : List.of("gamerule natural_health_regeneration true", "gamemode creative Player0", "effect clear Player0", "clear Player0")) world.getServer().runCommand(c);
        world.getServer().runOnServer(s -> s.getPlayerList().remove(lyra));
        d.game.waitTicks(20);
    }

    /** The line of the chat with that in it, once it's there. */
    private static String said(Driver d, String part, int ticks) {
        for (int i = 0; i < ticks; i += 5) {
            for (String l : d.lastChat().split("\n")) if (l.contains(part)) return l;
            d.game.waitTicks(5);
        }
        throw new AssertionError("nobody said \"" + part + "\": " + d.lastChat());
    }

    /** Nobody makes a sound or touches a block here. They're only somewhere under the ground, and nobody is shown. */
    private static void numbers(Driver d, TestSingleplayerContext world) {
        final int x = 3000, z = 3000;
        d.enable("player-finder");
        go(d, world, 1500, 130, 1500, 0, 30);
        // The bar would give them away by itself.
        world.getServer().runCommand("gamerule locator_bar false");
        ServerPlayer mole = Worlds.join(world.getServer(), "Mole");
        world.getServer().runCommand("gamemode spectator Mole");
        world.getServer().runCommand("tp Mole " + x + " -50 " + z);
        // Nothing ticks its connection, which would tell the server where it went.
        world.getServer().runOnServer(s -> s.overworld().getChunkSource().move(mole));
        for (int i = 0; i < 60 && !world.getServer().computeOnServer(s -> s.overworld().areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong((x >> 4) + 4, (z >> 4) + 4)) && s.overworld().areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong((x >> 4) - 4, (z >> 4) - 4))); i++) d.game.waitTicks(20);
        // Animals of their surroundings, as they were when the chunks were loaded for them.
        for (int cx = -4; cx <= 4; cx += 2) for (int cz = -4; cz <= 4; cz += 2) world.getServer().runCommand("execute positioned " + (x + cx * 16) + " 0 " + (z + cz * 16) + " positioned over motion_blocking run summon pig ~ ~1 ~");
        int pigs = world.getServer().computeOnServer(s -> s.overworld().getEntities(net.minecraft.world.entity.EntityType.PIG, new net.minecraft.world.phys.AABB(x - 90, -64, z - 90, x + 90, 320, z + 90), e -> true).size());
        that(pigs >= 20, "only " + pigs + " pigs around them");
        // Meanwhile the server goes on counting, and some of it is seen from far away.
        for (int i = 0; i < 26; i++) {
            for (int k = 0; k < 3; k++) world.getServer().runCommand("summon item 1503 131 1503 {Item:{id:\"stone\"}}");
            d.game.waitTicks(20);
        }
        go(d, world, x + 90, 130, z + 40, 90, 30);
        d.game.waitTicks(100);
        LOG.info("MEASURE mob numbers: {}, {} players in sight", d.ask(() -> unity().modules.get(PlayerFinder.class).counted()), d.ask(() -> UnityClient.mc().level.players().size()));
        d.until("somebody to be noticed", 200, () -> !unity().modules.get(PlayerFinder.class).reaches().isEmpty());
        d.game.waitTicks(60);
        var found = d.ask(() -> unity().modules.get(PlayerFinder.class).reaches());
        var r = found.getFirst();
        LOG.info("MEASURE Player Finder by mob numbers: {} areas, {}x{} chunks around {} {}, {}% sure, {} signs, {} against, really at {} {}", found.size(), r.maxX() - r.minX() + 1, r.maxZ() - r.minZ() + 1, r.cx(), r.cz(), Math.round(r.sure() * 100), r.signs(), r.against(), x >> 4, z >> 4);
        that(found.stream().anyMatch(f -> f.holds(x >> 4, z >> 4)), "they're outside of it: " + found);
        that(d.ask(() -> UnityClient.mc().level.players().size()) == 1, "they're in plain sight");
        that(d.ask(() -> unity().modules.get(PlayerFinder.class).areas().isEmpty()), "there was nothing else to notice");
        d.shot("player-finder-old-mobs");
        // Whoever searches by itself goes by that too.
        d.enable("base-hunter");
        String line = said(d, "Base Hunter: somebody, or a chunk loader, keeps the land loaded", 200);
        var to = java.util.regex.Pattern.compile("around (-?\\d+) (-?\\d+)").matcher(line);
        that(to.find() && Math.hypot(Integer.parseInt(to.group(1)) - x, Integer.parseInt(to.group(2)) - z) < 80, "it goes to: " + line);
        d.disable("base-hunter");
        world.getServer().runOnServer(s -> s.getCommands().getDispatcher().register(net.minecraft.commands.Commands.literal("rtp").executes(c -> {
            ServerPlayer me = c.getSource().getPlayerOrException();
            me.teleportTo(me.level(), x - 90, 130, z - 40, java.util.Set.of(), 0, 60, true);
            return 1;
        })));
        d.<unity.setting.BoolSetting>set("auto-rtp", "Skip the same place", s -> s.set(false));
        d.enable("auto-rtp");
        d.until("Auto RTP to stop for them", 1200, () -> unity().modules.get(unity.modules.exploration.AutoRtp.class).found() != null);
        said(d, "keeps the land here loaded", 20);
        d.disable("auto-rtp");
        d.<unity.setting.BoolSetting>set("auto-rtp", "Skip the same place", s -> s.reset());
        // Where nobody has been, the animals are as new as the land. And when you come back they still are.
        world.getServer().runOnServer(s -> s.getPlayerList().remove(mole));
        go(d, world, 9000, 130, 9000, 0, 30);
        d.game.waitTicks(100);
        that(d.ask(() -> unity().modules.get(PlayerFinder.class).reaches().stream().noneMatch(f -> f.holds(9000 >> 4, 9000 >> 4))), "somebody in new land: " + d.ask(() -> unity().modules.get(PlayerFinder.class).reaches()));
        go(d, world, 6000, 130, 9000, 0, 30);
        d.game.waitTicks(400);
        go(d, world, 9000, 130, 9000, 0, 30);
        d.game.waitTicks(100);
        that(d.ask(() -> unity().modules.get(PlayerFinder.class).reaches().stream().noneMatch(f -> f.holds(9000 >> 4, 9000 >> 4))), "takes your own visit for somebody: " + d.ask(() -> unity().modules.get(PlayerFinder.class).reaches()));
        world.getServer().runCommand("gamerule locator_bar true");
    }

    private static void finder(Driver d, TestSingleplayerContext world) {
        BlockPos secret = new BlockPos(520, -45, 520);
        go(d, world, 500, -40, 505, -45, 20);
        d.tell(() -> unity().underground.clear());
        d.game.waitTicks(15);
        that(d.ask(() -> unity().modules.get(PlayerFinder.class).areas().isEmpty()), "an area from nothing: " + d.ask(() -> unity().modules.get(PlayerFinder.class).areas()));
        ServerPlayer vega = Worlds.join(world.getServer(), "Vega");
        world.getServer().runCommand("gamemode spectator Vega");
        world.getServer().runCommand("tp Vega 5000 150 5000");
        // What a server that hides players still sends while one digs and opens a chest.
        world.getServer().runOnServer(s -> {
            ServerLevel level = s.overworld();
            for (int i = 0; i < 4; i++) level.destroyBlockProgress(987654, secret, i * 2);
            level.blockEvent(secret.offset(3, 0, 2), Blocks.CHEST, 1, 1);
            level.playSound(null, secret.getX() + 3.5, secret.getY() + 0.5, secret.getZ() + 2.5, SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 8, 1);
        });
        d.until("an area", 100, () -> !unity().modules.get(PlayerFinder.class).areas().isEmpty());
        d.game.waitTicks(10);
        List<Area> areas = d.ask(() -> unity().modules.get(PlayerFinder.class).areas());
        same(1, areas.size(), "areas");
        Area a = areas.getFirst();
        LOG.info("MEASURE Player Finder: {} {}, {}% sure, {}", a.middleX(), a.middleZ(), Math.round(a.sure() * 100), a.words());
        that(a.cx() == secret.getX() >> 4 && a.cz() == secret.getZ() >> 4, "it's around chunk " + a.cx() + ", " + a.cz());
        that(a.sure() >= 0.75 && a.sure() <= 0.95, "sure " + a.sure());
        that(a.who() == null, "it can't know who");
        String chat = d.lastChat();
        that(chat.contains("most likely within the 3x3 chunks around " + a.middleX() + " " + a.middleZ()), "said " + chat);
        d.shot("player-finder-below");
        world.getServer().runCommand("tp Player0 470 130 470 -45 50");
        d.game.waitTicks(60);
        d.shot("player-finder-above");
        // They come up right there.
        world.getServer().runCommand("gamemode creative Vega");
        world.getServer().runCommand("tp Vega 522 120 518");
        d.until("it to be proven right", 100, () -> UnityClient.mc().level.players().size() == 2);
        d.game.waitTicks(15);
        that(d.lastChat().contains("Vega showed up in that area"), "said " + d.lastChat());
        d.shot("player-finder-right");
        // Your own noise where a teleport takes you: the sound is there first.
        d.tell(() -> unity().underground.clear());
        d.game.waitTicks(30);
        world.getServer().runOnServer(s -> {
            ServerPlayer me = s.getPlayerList().getPlayerByName("Player0");
            s.overworld().playSound(null, me.getX(), me.getY(), me.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1, 1);
            me.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.PLAYER_TELEPORT), SoundSource.PLAYERS, 700, 130, 700, 1, 1, 5));
        });
        d.game.waitTicks(3);
        world.getServer().runCommand("tp Player0 700 130 700 0 0");
        d.game.waitTicks(60);
        that(d.ask(() -> unity().modules.get(PlayerFinder.class).areas().isEmpty()), "takes your own teleport for somebody: " + d.ask(() -> unity().modules.get(PlayerFinder.class).areas()));
        // Under the ground, and gone in a blink while still online.
        go(d, world, 800, -30, 800, 0, 0);
        d.tell(() -> unity().underground.clear());
        world.getServer().runCommand("gamemode spectator Vega");
        world.getServer().runCommand("gamemode creative Vega");
        world.getServer().runCommand("fill 806 -32 806 810 -28 810 air");
        world.getServer().runCommand("tp Vega 808 -32 808");
        d.until("Vega to be seen", 100, () -> UnityClient.mc().level.players().size() == 2);
        d.game.waitTicks(20);
        world.getServer().runCommand("tp Vega 5000 150 5000");
        d.until("the place they vanished", 100, () -> unity().modules.get(PlayerFinder.class).areas().stream().anyMatch(b -> "Vega".equals(b.who()) && b.holds(808, 808)));
        LOG.info("MEASURE Player Finder about somebody who vanished: {}", d.ask(() -> Math.round(unity().modules.get(PlayerFinder.class).areas().getFirst().sure() * 100) + "%, " + unity().modules.get(PlayerFinder.class).areas().getFirst().words()));
        world.getServer().runOnServer(s -> s.getPlayerList().remove(vega));
        d.until("it to be forgotten once they left the server", 60, () -> unity().modules.get(PlayerFinder.class).areas().isEmpty());
    }

    private static void orbit(Driver d, TestSingleplayerContext world) {
        go(d, world, 300, 130, 300, -45, 20);
        world.getServer().runCommand("fill 306 129 296 306 134 320 air");
        world.getServer().runCommand("setblock 306 131 306 stripped_spruce_log");
        world.getServer().runCommand("gamemode creative Player0");
        // Past the block first.
        world.getServer().runCommand("tp Player0 300.5 129 300.5 -45 -30");
        d.game.waitTicks(20);
        d.enable("freecam");
        d.game.waitTicks(10);
        Freecam cam = unity().modules.get(Freecam.class);
        d.game.getInput().pressKey(GLFW.GLFW_KEY_O);
        d.game.waitTicks(3);
        that(d.ask(() -> cam.orbit() == null), "it goes round the sky");
        d.disable("freecam");
        // Its middle is 0.88 above the eyes and 8.49 away.
        world.getServer().runCommand("tp Player0 300.5 129 300.5 -45 -5.9");
        d.game.waitTicks(20);
        d.enable("freecam");
        d.game.waitTicks(10);
        Vec3 from = d.ask(cam::position);
        d.game.getInput().pressKey(GLFW.GLFW_KEY_O);
        d.game.waitTicks(5);
        that(d.ask(() -> cam.orbit() != null), "it doesn't go round anything");
        same("Orbiting Stripped Spruce Log", d.ask(() -> cam.viewStatus().name()), "the status");
        d.shot("freecam-orbit");
        d.game.waitTicks(40);
        Vec3 at = d.ask(cam::position), middle = new Vec3(306.5, 131.5, 306.5);
        that(at.distanceTo(from) > 2, "it stands still at " + at);
        that(Math.abs(at.distanceTo(middle) - from.distanceTo(middle)) < 0.2, "it's " + at.distanceTo(middle) + " away, from " + from.distanceTo(middle));
        double angle = d.ask(() -> {
            var camera = UnityClient.mc().gameRenderer.getMainCamera();
            return Math.toDegrees(Math.acos(Math.min(1, Vec3.directionFromRotation(camera.xRot(), camera.yRot()).dot(middle.subtract(camera.position()).normalize()))));
        });
        that(angle < 2, "it looks " + angle + " degrees past the block");
        d.shot("freecam-orbit-later");
        d.game.getInput().pressKey(GLFW.GLFW_KEY_O);
        d.game.waitTicks(3);
        that(d.ask(() -> cam.orbit() == null && cam.isEnabled()), "a second press doesn't end it");
        d.disable("freecam");
        world.getServer().runCommand("gamemode spectator Player0");
    }

    private static void structures(Driver d, TestSingleplayerContext world) {
        StringBuilder wrong = new StringBuilder();
        int x = 1600;
        for (String what : List.of("trial_chambers", "village_plains", "ancient_city", "stronghold", "mineshaft", "mansion", "bastion_remnant")) {
            int at = x += 500;
            // Built before anybody comes near, so it arrives as any chunk does.
            world.getServer().runCommand("forceload add " + (at - 104) + " 1496 " + (at + 104) + " 1704");
            for (int i = 0; i < 1200 && !world.getServer().computeOnServer(s -> {
                for (int cx = at - 104 >> 4; cx <= at + 104 >> 4; cx++) for (int cz = 1496 >> 4; cz <= 1704 >> 4; cz++) if (!s.overworld().isPositionEntityTicking(new BlockPos(cx * 16, 0, cz * 16))) return false;
                return true;
            }); i++) d.game.waitTick();
            world.getServer().runCommand("place structure minecraft:" + what + " " + at + " " + (what.equals("trial_chambers") ? -25 : 70) + " 1600");
            d.game.waitTicks(20);
            go(d, world, at, 120, 1600, 0, 60);
            d.game.waitTicks(80);
            List<Group> found = bases(d);
            if (!found.isEmpty()) wrong.append("\n  ").append(what).append(": ").append(found.stream().map(g -> g.own() + " own of " + g.items().size() + " (" + g.words(6) + ") at " + g.box()[0] + " " + g.box()[1] + " " + g.box()[2]).toList());
            d.shot("base-blocks-" + what);
            world.getServer().runCommand("forceload remove all");
            LOG.info("MEASURE Base Blocks at {}: {}; {}", what, found.isEmpty() ? "nothing" : "marked", d.ask(() -> unity().world.reports().stream().filter(r -> Math.abs(r.x * 16 - at) < 100).flatMap(r -> r.structures.stream()).map(s -> s.label).distinct().toList()));
        }
        that(wrong.isEmpty(), "marked as bases:" + wrong);
    }
}
