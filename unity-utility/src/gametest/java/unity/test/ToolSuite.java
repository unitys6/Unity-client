package unity.test;

import static unity.test.Driver.same;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import java.util.Properties;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import unity.modules.player.SpawnerProtect;
import unity.modules.world.BlockEntityDebug;
import unity.modules.world.LightDebug;
import unity.modules.world.NetheriteFinder;
import unity.modules.world.SoundDebug;
import unity.modules.world.SpawnerNotifier;
import unity.setting.*;
import unity.world.sound.SoundTrace;

/** Spawners, debris, listed blocks, light, sounds, and somebody coming near. */
@SuppressWarnings("UnstableApiUsage")
final class ToolSuite {
    private ToolSuite() {}

    static void run(Driver d) {
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            d.check("finders", () -> finders(d, world));
            d.check("blocks the server hides", () -> hidden(d, world));
            d.check("names, and one for a whole trial chamber", () -> names(d, world));
            d.check("what signs say, what's in frames, whose chest it is", () -> details(d, world));
            d.check("why a place is marked, the report, and not a base", () -> why(d, world));
            d.check("light where structures are", () -> crowded(d, world));
            d.check("debris that's sent, and debris that isn't", () -> debris(d, world));
            d.check("player detection", () -> somebody(d, world));
            d.check("a player who isn't in the tab list, and a figure that isn't one", () -> unlisted(d, world));
            d.check("players the locator bar gives away: near, in a chunk, far off", () -> located(d, world));
            d.check("every sound, where it was and who made it", () -> sounds(d, world));
        }
        d.check("spawners saved", () -> protect(d, true));
        d.check("no more spawners mined when one is lost", () -> protect(d, false));
    }

    private static void finders(Driver d, TestSingleplayerContext world) {
        for (String c : new String[] {"tp Player0 0 -60 0 0 10", "setblock 4 -60 12 spawner{SpawnData:{entity:{id:\"minecraft:zombie\"}}}", "setblock 5 -60 12 spawner", "setblock -4 -62 12 ancient_debris", "setblock 0 -62 14 sea_lantern", "setblock 1 -60 14 chest"}) world.getServer().runCommand(c);
        d.enable("spawner-notifier", "netherite-finder", "block-entity-debug", "light-debug");
        d.<ModeSetting<BlockEntityDebug.Which>>set("block-entity-debug", "Which", s -> s.set(BlockEntityDebug.Which.ALL));
        d.until("the spawners", 200, () -> unity().modules.get(SpawnerNotifier.class).told() == 2);
        that(d.lastChat().contains("4 -60 12"), "chat: " + d.lastChat());
        d.until("the debris", 200, () -> unity().modules.get(NetheriteFinder.class).found().size() == 1);
        d.until("the listed blocks", 200, () -> unity().modules.get(BlockEntityDebug.class).shown().size() == 3);
        d.until("the light", 200, () -> unity().modules.get(LightDebug.class).shown().size() == 1);
        LightDebug.Light light = d.ask(() -> unity().modules.get(LightDebug.class).shown().getFirst());
        that(light.pos().getX() == 0 && light.pos().getY() == -62 && light.pos().getZ() == 14 && !light.hidden(), "light: " + light);
        d.settle();
        d.shot("tools");
        d.disable("spawner-notifier", "netherite-finder");
    }

    private static void names(Driver d, TestSingleplayerContext world) {
        for (String c : new String[] {"forceload add 2200 2200 2260 2215", "fill 2200 -60 2200 2230 -40 2215 stone", "fill 2231 -60 2200 2260 -40 2215 stone", "setblock 2203 -58 2203 vault", "setblock 2210 -58 2210 trial_spawner", "setblock 2205 -55 2212 barrel", "setblock 2212 -56 2202 decorated_pot", "setblock 2208 -52 2207 hopper",
            "fill 2221 -58 2206 2226 -58 2206 chest", "setblock 2223 -58 2210 ender_chest"}) world.getServer().runCommand(c);
        d.game.waitTicks(20);
        Hiding.mode = Hiding.Mode.BLOCKS;
        world.getServer().runCommand("gamemode spectator Player0");
        world.getServer().runCommand("tp Player0 2215 20 2207 0 90");
        d.enable("block-entity-debug");
        BlockEntityDebug it = d.ask(() -> unity().modules.get(BlockEntityDebug.class));
        try {
            d.<ModeSetting<BlockEntityDebug.Which>>set("block-entity-debug", "Which", s -> s.set(BlockEntityDebug.Which.HIDDEN_ONLY));
            java.util.List<String> wanted = java.util.List.of("Chest x6", "Ender chest", "Trial chamber here");
            for (int i = 0; i < 60 && !d.ask(() -> it.named().stream().map(BlockEntityDebug.Name::text).sorted().toList().equals(wanted)); i++) d.game.waitTicks(10);
            same(wanted, d.ask(() -> it.named().stream().map(BlockEntityDebug.Name::text).sorted().toList()), "names");
            same(7, d.ask(() -> it.shown().size()), "boxes");
            d.settle();
            d.shot("tools-names");
        } finally {
            Hiding.mode = Hiding.Mode.NOTHING;
            d.disable("block-entity-debug");
            d.tell(it::resetSettings);
        }
    }

    private static void details(Driver d, TestSingleplayerContext world) {
        for (String c : new String[] {"tp Player0 2500 -60 2500 0 10", "forceload add 2496 2496 2511 2511"}) world.getServer().runCommand(c);
        d.game.waitTicks(40);
        for (String c : new String[] {"setblock 2498 -60 2506 oak_sign{front_text:{messages:[\"keep out\",\"\",\"my base\",\"\"]}}", "setblock 2502 -60 2506 spawner{SpawnData:{entity:{id:\"minecraft:zombie\"}}}",
            "setblock 2506 -60 2508 stone", "summon item_frame 2506 -60 2507 {Facing:2b,Item:{id:\"minecraft:elytra\",count:1}}", "summon chest_minecart 2500 -60 2510"}) world.getServer().runCommand(c);
        d.enable("block-entity-debug");
        BlockEntityDebug it = d.ask(() -> unity().modules.get(BlockEntityDebug.class));
        try {
            java.util.List<String> wanted = java.util.List.of("Chest minecart", "Item frame: Elytra", "Mob spawner: Zombie", "Sign: \u201ckeep out my base\u201d");
            for (int i = 0; i < 40 && !d.ask(() -> it.named().stream().map(BlockEntityDebug.Name::text).sorted().toList().equals(wanted)); i++) d.game.waitTicks(10);
            same(wanted, d.ask(() -> it.named().stream().map(BlockEntityDebug.Name::text).sorted().toList()), "names");
            d.settle();
            d.shot("tools-details");
        } finally {
            d.disable("block-entity-debug");
            world.getServer().runCommand("kill @e[type=!player]");
        }
    }

    private static void why(Driver d, TestSingleplayerContext world) {
        world.getServer().runCommand("gamemode spectator Player0");
        world.getServer().runCommand("tp Player0 2608 -40 2590 0 35");
        world.getServer().runCommand("forceload add 2600 2600 2620 2620");
        d.game.waitTicks(60);
        for (String c : new String[] {"fill 2603 -60 2603 2612 -56 2612 stone_bricks hollow", "fill 2604 -59 2604 2609 -59 2604 chest", "setblock 2606 -59 2608 crafting_table", "setblock 2609 -59 2609 ender_chest", "setblock 2608 -59 2608 torch"}) world.getServer().runCommand(c);
        d.enable("base-debug");
        unity.modules.world.BaseDebug it = d.ask(() -> unity().modules.get(unity.modules.world.BaseDebug.class));
        try {
            d.until("the place", 1200, () -> it.place() != null && !it.why().isEmpty());
            d.until("the chests looked at", 600, () -> unity().world.report(162, 162) != null && unity().world.report(162, 162).score > 20);
            var place = d.ask(it::place);
            that(Math.abs(place.x() - 2608) <= 24 && Math.abs(place.z() - 2608) <= 24, "explains " + place);
            Driver.LOG.info("MEASURE base debug: {} {}", place, d.ask(it::why));
            d.settle();
            d.shot("tools-base-debug");
            d.<unity.setting.BoolSetting>set("base-debug", "Compact", s -> s.set(true));
            d.<unity.setting.BoolSetting>set("base-debug", "Nearest", s -> s.set(true));
            d.settle();
            that(d.ask(() -> it.place() != null && !it.why().isEmpty()), "lost evidence in compact mode");
            d.shot("base-debug-compact");
            d.<unity.setting.BoolSetting>set("base-debug", "Nearest", s -> s.set(false));
            d.<unity.setting.BoolSetting>set("base-debug", "Compact", s -> s.set(false));
            d.settle();
            java.nio.file.Path folder = unity.utils.BaseReport.folder();
            int before = files(folder);
            d.game.getInput().pressKey(org.lwjgl.glfw.GLFW.GLFW_KEY_F9);
            d.until("the report", 200, () -> files(folder) == before + 1);
            String report = read(folder);
            for (String part : new String[] {"UNITY BASE REPORT", "CHUNK 163 163", "ender_chest", "crafting_table", "block data"}) that(report.contains(part), "the report leaves out " + part);
            that(!report.contains("Player0"), "a player's name is in the report");
            int cx = place.x() >> 4, cz = place.z() >> 4;
            d.game.getInput().pressKey(org.lwjgl.glfw.GLFW.GLFW_KEY_F10);
            d.until("quiet", 600, () -> it.place() == null && unity().world.report(cx, cz) != null && unity().world.report(cx, cz).score == 0 && unity().modules.get(unity.modules.render.BaseBlocks.class).bases().isEmpty());
            d.game.waitTicks(100);
            that(d.ask(() -> it.place() == null), "marked again: " + d.ask(it::place));
            d.tell(() -> unity().modules.get(unity.modules.world.BaseDebug.class).back());
            d.until("the place again", 600, () -> it.place() != null);
        } finally {
            d.disable("base-debug");
        }
    }

    private static int files(java.nio.file.Path folder) {
        String[] all = folder.toFile().list();
        return all == null ? 0 : all.length;
    }

    private static String read(java.nio.file.Path folder) {
        try (var all = java.nio.file.Files.list(folder)) {
            return java.nio.file.Files.readString(all.max(java.util.Comparator.naturalOrder()).orElseThrow());
        } catch (java.io.IOException error) {
            throw new java.io.UncheckedIOException(error);
        }
    }

    /** Two lamps side by side next to a trial chamber's vault: all of it shows, the lamps stay when nature's own is left out. */
    private static void crowded(Driver d, TestSingleplayerContext world) {
        for (String c : new String[] {"forceload add 2100 2100 2115 2115", "fill 2100 -60 2100 2115 -40 2115 stone", "fill 2104 -58 2104 2110 -55 2110 air", "setblock 2106 -58 2107 sea_lantern", "setblock 2107 -58 2107 sea_lantern", "setblock 2110 -58 2110 vault", "gamemode spectator Player0", "tp Player0 2107 20 2107 0 90"}) world.getServer().runCommand(c);
        d.enable("light-debug");
        d.until("the chamber", 400, () -> unity().world.report(2107 >> 4, 2107 >> 4) != null && unity().world.report(2107 >> 4, 2107 >> 4).lit(-58));
        d.until("both lamps", 400, () -> unity().modules.get(LightDebug.class).shown().stream().filter(l -> l.natural() && !l.hidden() && l.pos().getY() == -58 && l.pos().getZ() == 2107).count() == 2);
        d.<BoolSetting>set("light-debug", "Also nature's", s -> s.set(false));
        d.until("none of it", 400, () -> unity().modules.get(LightDebug.class).shown().isEmpty());
        d.<BoolSetting>set("light-debug", "Also nature's", s -> s.reset());
        d.disable("light-debug");
    }

    private static void debris(Driver d, TestSingleplayerContext world) {
        world.getServer().runCommand("gamemode spectator Player0");
        d.enable("netherite-finder");
        NetheriteFinder finder = d.ask(() -> unity().modules.get(NetheriteFinder.class));
        try {
            world.getServer().runCommand("execute in minecraft:the_nether run tp Player0 0 60 0 0 40");
            d.until("the debris of the nether", 1200, () -> finder.found().size() >= 10);
            d.game.waitTicks(200);
            that(!String.valueOf(d.ask(finder::status)).contains("hidden"), "debris that's sent is called hidden");
            int sent = d.ask(() -> finder.found().size());
            d.settle();
            d.shot("tools-debris");
            Hiding.mode = Hiding.Mode.ORES_LEFT_OUT;
            world.getServer().runCommand("execute in minecraft:the_nether run tp Player0 3000 60 0 0 40");
            d.until("the word that it's hidden, status " + d.ask(finder::status), 1800, () -> String.valueOf(finder.status()).contains("hidden"));
            int left = d.ask(() -> finder.found().size());
            that(left < sent / 3, left + " pieces where they're hidden, " + sent + " where they aren't");
        } finally {
            Hiding.mode = Hiding.Mode.NOTHING;
            d.disable("netherite-finder");
            world.getServer().runCommand("execute in minecraft:overworld run tp Player0 0 -60 0");
            d.until("the overworld", 400, () -> unity().session.dimension().equals("minecraft:overworld"));
        }
    }

    /** The torch, the chest and the barrel are listed or lit, and nothing of them was sent. */
    private static void hidden(Driver d, TestSingleplayerContext world) {
        for (String c : new String[] {"forceload add 2000 2000 2015 2015", "fill 2000 -60 2000 2015 -40 2015 stone", "fill 2004 -58 2004 2010 -55 2010 air", "setblock 2007 -58 2007 torch", "setblock 2005 -58 2005 chest", "setblock 2009 -58 2009 barrel"}) world.getServer().runCommand(c);
        d.game.waitTicks(40);
        Hiding.mode = Hiding.Mode.BLOCKS;
        world.getServer().runCommand("gamemode spectator Player0");
        world.getServer().runCommand("tp Player0 2007 20 2007 0 90");
        d.<ModeSetting<BlockEntityDebug.Which>>set("block-entity-debug", "Which", s -> s.set(BlockEntityDebug.Which.HIDDEN_ONLY));
        try {
            d.until("the hidden chests", 400, () -> unity().modules.get(BlockEntityDebug.class).shown().stream().filter(BlockEntityDebug.Entry::hidden).count() == 2);
            d.until("the hidden light", 400, () -> unity().modules.get(LightDebug.class).shown().stream().anyMatch(l -> l.hidden() && l.pos().getX() == 2007 && l.pos().getY() == -58 && l.pos().getZ() == 2007));
            d.settle();
            d.shot("tools-hidden");
        } finally {
            Hiding.mode = Hiding.Mode.NOTHING;
            d.disable("block-entity-debug", "light-debug");
        }
    }

    private static void somebody(Driver d, TestSingleplayerContext world) {
        world.getServer().runCommand("gamemode creative Player0");
        world.getServer().runCommand("tp Player0 500 -60 500 0 0");
        d.enable("player-detection");
        d.game.waitTicks(20);
        int before = d.ask(() -> unity().notifications.posted());
        ServerPlayer other = Worlds.join(world.getServer(), "Vega");
        world.getServer().runCommand("tp Vega 500 -60 520");
        d.until("word of them", 100, () -> unity().notifications.posted() == before + 1);
        world.getServer().runCommand("tp Vega 9000 -60 9000");
        d.game.waitTicks(20);
        d.<TextSetting>set("player-detection", "Ignore names", s -> s.set("Someone, vega"));
        int then = d.ask(() -> unity().notifications.posted());
        world.getServer().runCommand("tp Vega 500 -60 520");
        d.game.waitTicks(40);
        same(then, d.ask(() -> unity().notifications.posted()), "messages about an ignored player");
        d.disable("player-detection");
        world.getServer().runOnServer(s -> s.getPlayerList().remove(other));
    }

    /** Taken off the tab list as soon as they're there. Whoever stands still may be a figure in a shop, whoever walks isn't. */
    /** The messages on the screen about somebody so many metres away. */
    private static int told(int away) {
        return (int) Driver.<java.util.List<?>>peek(unity().notifications, unity.core.NotificationManager.class, "notes").stream().map(n -> Driver.<String>peek(n, n.getClass(), "title") + ": " + Driver.<String>peek(n, n.getClass(), "text")).filter(t -> t.contains(away + " m") || t.contains("Rigel")).count();
    }

    private static void unlisted(Driver d, TestSingleplayerContext world) {
        world.getServer().runCommand("gamemode creative Player0");
        world.getServer().runCommand("tp Player0 500 -60 500 0 0");
        ServerPlayer other = Worlds.join(world.getServer(), "Rigel");
        try {
            world.getServer().runCommand("tp Rigel 500 -60 530");
            d.until("them in view", 100, () -> unity.UnityClient.mc().level.players().size() == 2);
            world.getServer().runOnServer(s -> s.getPlayerList().getPlayers().stream().filter(p -> p != other).forEach(p -> p.connection.send(new net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket(java.util.List.of(other.getUUID())))));
            d.until("them off the tab list", 100, () -> unity.UnityClient.mc().getConnection().getPlayerInfo(other.getUUID()) == null);
            d.<BoolSetting>set("player-detection", "Locator bar", s -> s.set(false));
            d.enable("player-detection");
            d.game.waitTicks(40);
            same(0, d.ask(() -> told(30)), "messages about a figure that only stands there");
            world.getServer().runCommand("tp Rigel 503 -60 530");
            d.game.waitTicks(40);
            Driver.LOG.info("MEASURE unlisted: {} messages, in view {}, taken for a player {}", d.ask(() -> told(30)), d.ask(() -> unity.UnityClient.mc().level.players().stream().map(p -> p.getGameProfile().name() + " " + p.position()).toList()), d.ask(() -> unity.UnityClient.mc().level.players().stream().filter(p -> unity.utils.Strangers.person(p)).count()));
            d.until("word of them once they walk", 100, () -> told(30) == 1);
        } finally {
            d.disable("player-detection");
            d.tell(() -> d.module("player-detection").resetSettings());
            world.getServer().runOnServer(s -> s.getPlayerList().remove(other));
        }
    }

    private static void located(Driver d, TestSingleplayerContext world) {
        var server = world.getServer();
        unity.modules.exploration.PlayerFinder finder = d.ask(() -> unity().modules.get(unity.modules.exploration.PlayerFinder.class));
        for (String c : new String[] {"gamemode creative Player0", "tp Player0 500 -60 500 0 0"}) server.runCommand(c);
        d.enable("player-finder");
        ServerPlayer other = Worlds.join(server, "Deneb");
        try {
            // Beside you, and the server keeps them to itself.
            server.runCommand("tp Deneb 510 -60 540");
            d.until("them in view", 200, () -> unity.UnityClient.mc().level.players().size() == 2);
            d.game.waitTicks(10);
            that(d.ask(() -> finder.located().isEmpty()), "located although they're in view");
            server.runOnServer(s -> s.overworld().getChunkSource().removeEntity(other));
            d.until("their block", 200, () -> finder.located().size() == 1 && finder.located().getFirst().kind() == unity.players.LocatorBar.Kind.SPOT);
            var spot = d.ask(() -> finder.located().getFirst());
            that(spot.name().equals("Deneb") && Math.abs(spot.x() - 510) <= 1 && Math.abs(spot.z() - 540) <= 1 && Math.abs(spot.y() + 60) <= 1, "their block: " + spot);
            that(d.lastChat().contains("Deneb") && d.lastChat().contains("510 -60 540"), "chat: " + d.lastChat());
            d.settle();
            d.shot("tools-located");
            server.runCommand("tp Deneb 500 -60 780");
            d.until("their chunk", 200, () -> finder.located().size() == 1 && finder.located().getFirst().kind() == unity.players.LocatorBar.Kind.CHUNK);
            var chunk = d.ask(() -> finder.located().getFirst());
            that(Math.abs(chunk.x() - 500) <= 16 && Math.abs(chunk.z() - 780) <= 16, "their chunk: " + chunk);
            // Far off there's only a direction, until it's seen from somewhere else as well.
            server.runCommand("tp Deneb 1700 -60 2100");
            d.until("a direction", 200, () -> finder.located().size() == 1 && finder.located().getFirst().kind() == unity.players.LocatorBar.Kind.WAY);
            var way = d.ask(() -> finder.located().getFirst());
            that(!way.known(), "a place from one direction: " + way);
            that(Math.abs(Math.atan2(-(1700 - 500), 2100 - 500) - way.yaw()) < 0.02, "direction " + way.yaw() + " instead of " + Math.atan2(-(1700 - 500), 2100 - 500));
            d.settle();
            d.shot("tools-located-way");
            for (int i = 1; i <= 5; i++) {
                server.runCommand("tp Player0 " + (500 + i * 40) + " -60 " + (500 - i * 30) + " -40 0");
                d.game.waitTicks(20);
            }
            d.until("a place from several directions", 200, () -> finder.located().size() == 1 && finder.located().getFirst().known());
            var place = d.ask(() -> finder.located().getFirst());
            Driver.LOG.info("MEASURE located from directions: {}", place);
            that(Math.hypot(place.x() - 1700, place.z() - 2100) <= Math.max(40, place.off() * 1.5), "off by " + Math.hypot(place.x() - 1700, place.z() - 2100) + ": " + place);
            d.shot("tools-located-far");
        } finally {
            d.disable("player-finder");
            server.runOnServer(s -> s.getPlayerList().remove(other));
        }
        d.until("nobody left", 200, () -> unity().locator.all().isEmpty());
    }

    private static SoundTrace.Place heard(String name) {
        return unity().modules.get(SoundDebug.class).shown().stream().filter(p -> p.last.name().equals(name)).findFirst().orElse(null);
    }

    /** Everything here comes from the server as it would from somebody it doesn't show. */
    private static void sounds(Driver d, TestSingleplayerContext world) {
        for (String c : new String[] {"gamemode creative Player0", "tp Player0 800 -60 800 0 20"}) world.getServer().runCommand(c);
        // Nothing can be placed where the world isn't loaded yet.
        d.until("the world there", 400, () -> unity.UnityClient.mc().level.hasChunk(50, 50) && unity.UnityClient.mc().player.getX() > 700);
        d.game.waitTicks(20);
        for (String c : new String[] {"setblock 800 -60 803 chest", "fill 806 -63 796 812 -62 804 air", "setblock 808 -63 803 chest"}) world.getServer().runCommand(c);
        d.until("the chest there", 100, () -> unity.UnityClient.mc().level.getBlockState(new BlockPos(800, -60, 803)).is(Blocks.CHEST));
        d.disable("player-finder");
        d.enable("sound-debug");
        d.game.waitTicks(20);
        SoundDebug module = d.ask(() -> unity().modules.get(SoundDebug.class));
        // Somebody walks and opens a chest under the ground.
        for (int i = 0; i < 8; i++) {
            int n = i;
            world.getServer().runOnServer(s -> s.overworld().playSound(null, 812 - n * 1.4, -63, 798, SoundEvents.DEEPSLATE_STEP, SoundSource.PLAYERS, 1, 1));
            d.game.waitTicks(6);
        }
        world.getServer().runOnServer(s -> {
            s.overworld().playSound(null, 808.5, -62.5, 803.5, SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 1, 1);
            s.overworld().levelEvent(2001, new BlockPos(806, -62, 795), Block.getId(Blocks.DIAMOND_ORE.defaultBlockState()));
        });
        d.until("the chest", 60, () -> heard("Chest opens") != null);
        SoundTrace.Place chest = d.ask(() -> heard("Chest opens"));
        that(chest.last.by() == SoundTrace.By.SOMEBODY && Math.abs(chest.last.x() - 808.5) < 0.2 && Math.abs(chest.last.y() + 62.5) < 0.2, "chest: " + chest.last);
        d.until("the ore", 60, () -> heard("Diamond Ore broken") != null);
        same("Somebody walking west", d.ask(() -> module.ways().stream().filter(w -> !w.digging).findFirst().map(SoundTrace.Way::title).orElse(null)), "path");
        d.shot("sound-debug");
        // Something that beats like a clock isn't somebody.
        for (int i = 0; i < 8; i++) {
            world.getServer().runOnServer(s -> s.overworld().playSound(null, 812.5, -62.5, 801.5, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1, 1));
            d.game.waitTicks(10);
        }
        that(d.ask(() -> module.shown().stream().anyMatch(p -> p.last.id().equals("block.iron_door.open") && p.count == 8)), "the door isn't counted");
        // A mob in view, and a player in view.
        world.getServer().runCommand("summon cow 803 -60 803 {NoAI:1b,Tags:[\"heard\"]}");
        ServerPlayer vega = Worlds.join(world.getServer(), "Vega");
        world.getServer().runCommand("tp Vega 796 -60 803");
        d.game.waitTicks(20);
        world.getServer().runOnServer(s -> {
            s.overworld().playSound(null, 803, -60, 803, SoundEvents.COW_AMBIENT, SoundSource.NEUTRAL, 1, 1);
            s.overworld().playSound(null, 797, -60, 803, SoundEvents.SHULKER_BOX_OPEN, SoundSource.BLOCKS, 1, 1);
        });
        d.until("the player's", 60, () -> module.shown().stream().anyMatch(p -> p.last.by() == SoundTrace.By.PLAYER && "Vega".equals(p.last.who())));
        d.until("the cow's", 60, () -> module.shown().stream().anyMatch(p -> p.last.by() == SoundTrace.By.MOB && p.last.id().startsWith("entity.cow.")));
        // From far away only the direction is known, and from an entity the server hides not even that.
        world.getServer().runOnServer(s -> {
            s.overworld().globalLevelEvent(1023, new BlockPos(5000, 0, 800), 0);
            s.getPlayerList().getPlayerByName("Player0").connection.send(new net.minecraft.network.protocol.game.ClientboundSoundEntityPacket(net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.PLAYER_HURT), SoundSource.PLAYERS, vega, 1, 1, 0) {
                @Override
                public int getId() {
                    return 987654;
                }
            });
        });
        d.until("the wither", 60, () -> module.shown().stream().anyMatch(p -> p.last.far() && p.last.id().equals("entity.wither.spawn")));
        d.settle();
        d.shot("sound-debug-more");
        // What you do yourself is left out until you ask for it.
        world.getServer().runCommand("tp Player0 800.5 -60 800.5 0 25");
        d.game.waitTicks(10);
        int before = d.ask(() -> (int) module.shown().stream().filter(p -> p.last.by() == SoundTrace.By.YOU).count());
        same(0, before, "your own sounds");
        d.game.getInput().pressMouse(org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        d.until("the chest to open", 60, () -> unity.UnityClient.mc().screen != null);
        d.game.waitTicks(10);
        same(0L, d.ask(() -> module.shown().stream().filter(p -> Math.abs(p.last.x() - 800.5) < 1 && Math.abs(p.last.z() - 803.5) < 1).count()), "your own chest");
        d.<BoolSetting>set("sound-debug", "Your own", s -> s.set(true));
        d.until("your own chest", 60, () -> module.shown().stream().anyMatch(p -> p.last.by() == SoundTrace.By.YOU));
        d.<BoolSetting>set("sound-debug", "Your own", s -> s.reset());
        d.tell(() -> unity.UnityClient.mc().player.closeContainer());
        d.<BoolSetting>set("sound-debug", "Hidden only", s -> s.set(true));
        d.until("only hidden ones", 60, () -> !module.shown().isEmpty() && module.shown().stream().allMatch(p -> p.last.by() == SoundTrace.By.SOMEBODY));
        d.<BoolSetting>set("sound-debug", "Hidden only", s -> s.reset());
        d.disable("sound-debug");
        that(d.ask(() -> module.shown().isEmpty() && module.ways().isEmpty()), "something is left after it was switched off");
        d.enable("player-finder");
        world.getServer().runCommand("kill @e[tag=heard]");
        world.getServer().runOnServer(s -> s.getPlayerList().remove(vega));
    }

    /** @param dropping whether a mined spawner drops as an item */
    private static void protect(Driver d, boolean dropping) {
        Properties properties = new Properties();
        properties.setProperty("online-mode", "false");
        properties.setProperty("level-type", "minecraft\\:flat".replace("\\", ""));
        properties.setProperty("spawn-protection", "0");
        try (TestDedicatedServerContext server = d.game.worldBuilder().createServer(properties)) {
            var connection = server.connect();
            connection.getClientWorld().waitForChunksRender(4800);
            // The client leaves by itself, so there's no connection left to close.
            protect(d, server, dropping);
        }
    }

    private static void protect(Driver d, TestDedicatedServerContext server, boolean dropping) {
        for (String c : new String[] {"gamemode survival Player0", "difficulty peaceful", "tp Player0 0.5 -60 0.5 180 0", "setblock 0 -60 3 spawner", "setblock 2 -60 2 spawner", "setblock -2 -60 0 ender_chest", "give Player0 dirt", "give Player0 diamond_pickaxe"}) server.runCommand(c);
        ServerPlayer me = server.computeOnServer(s -> s.getPlayerList().getPlayerByName("Player0"));
        var level = server.computeOnServer(s -> s.overworld());
        int[] left = {2};
        try {
            d.<ModeSetting<SpawnerProtect.Then>>set("spawner-protect", "Then", s -> s.set(SpawnerProtect.Then.MINE_AND_LEAVE));
            d.enable("spawner-protect");
            d.game.waitTicks(40);
            Worlds.join(server, "Vega");
            server.runCommand("tp Vega 0 -60 30");
            for (int i = 0; i < 900 && d.ask(() -> net.minecraft.client.Minecraft.getInstance().level != null); i++) {
                d.game.waitTick();
                int now = server.computeOnServer(s -> (level.getBlockState(new net.minecraft.core.BlockPos(0, -60, 3)).is(Blocks.SPAWNER) ? 1 : 0) + (level.getBlockState(new net.minecraft.core.BlockPos(2, -60, 2)).is(Blocks.SPAWNER) ? 1 : 0));
                // As on servers where spawners can be owned.
                if (dropping && now < left[0]) server.runOnServer(s -> Block.popResource(level, me.blockPosition(), new ItemStack(Items.SPAWNER)));
                left[0] = now;
            }
            that(d.ask(() -> net.minecraft.client.Minecraft.getInstance().level == null), "still on the server");
            same(dropping ? 0 : 1, left[0], "spawners left standing");
            same(dropping ? 2 : 0, me.getEnderChestInventory().countItem(Items.SPAWNER), "spawners in the ender chest");
            d.game.waitTicks(5);
            that(d.ask(() -> net.minecraft.client.Minecraft.getInstance().screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen), "doesn't say why it left");
            d.shot("protect-" + (dropping ? "saved" : "stopped"));
        } finally {
            d.disable("spawner-protect");
            d.tell(() -> net.minecraft.client.Minecraft.getInstance().setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
        }
    }
}
