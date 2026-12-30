package unity.test;

import static unity.test.Driver.that;
import static unity.test.Driver.same;
import static unity.test.Driver.unity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import unity.UnityClient;
import unity.modules.Module;
import unity.players.PlayerRecord;
import unity.players.Source;
import unity.setting.BoolSetting;
import unity.setting.NumberSetting;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Classification;
import unity.world.analysis.Evidence;
import unity.world.waypoints.Waypoint;

/** World analysis, mapping, players, waypoints and gameplay modules on real generated terrain. */
@SuppressWarnings("UnstableApiUsage")
final class WorldSuite {
    private static final String[] ENGINE = {"chunk-sleuth", "ore-watch", "cave-mapper", "terrain-anomalies", "deep-scan"};

    private WorldSuite() {}

    static void run(Driver d) {
        try (TestSingleplayerContext world = Worlds.normal(d, "4242")) {
            world.getClientWorld().waitForChunksRender(4800);
            d.enable(ENGINE);
            d.check("analyses the loaded chunks, and only those", () -> analyses(d));
            d.check("leaves untouched terrain alone", () -> quiet(d));
            d.check("counts exactly the ores that are there", () -> ores(d, world));
            d.check("finds a tunnel and a room dug by hand", () -> digging(d, world));
            d.check("waypoints save, show and convert between dimensions", () -> waypoints(d, world));
            players(d, world);
            gameplay(d, world);
            d.check("stays quick", () -> speed(d));
            d.check("leaves untouched terrain alone elsewhere too", () -> elsewhere(d, world));
            d.check("remembers chunks and spots changes made while away", () -> away(d, world));
        }
        d.check("saves and closes everything", () -> {
            d.game.waitTicks(10);
            that(d.ask(() -> unity().world.reports().isEmpty() && unity().waypoints.all().isEmpty() && unity().players.all().isEmpty()), "something of the old world is still loaded");
            d.until("the workers to finish", 100, () -> unity().workers.backlog() == 0);
        });
    }

    private static void settled(Driver d) {
        d.game.waitTicks(15);
        d.until("the analysis", 600, () -> unity().world.waiting() == 0 && !unity().world.reports().isEmpty());
        d.game.waitTicks(25);
    }

    private static void analyses(Driver d) {
        settled(d);
        d.tell(() -> {
            var level = UnityClient.mc().level;
            for (ChunkReport r : unity().world.reports()) {
                that(level.getChunkSource().getChunk(r.x, r.z, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false) != null, "a report for a chunk that was never loaded: " + r.x + ", " + r.z);
                that(!r.explanation.isBlank(), "no explanation");
            }
            that(unity().world.reports().size() > 60, "only " + unity().world.reports().size() + " reports");
            that(unity().world.map(0, 0) != null || unity().world.map(UnityClient.mc().player.chunkPosition().x, UnityClient.mc().player.chunkPosition().z) != null, "no map");
        });
    }

    private static void quiet(Driver d) {
        List<ChunkReport> odd = d.ask(() -> unity().world.reports().stream().filter(r -> r.classification != Classification.NORMAL && r.classification != Classification.UNUSUAL && !r.has(Evidence.Kind.STRUCTURE))
            .sorted(Comparator.comparingInt(r -> -r.score)).toList());
        int all = d.ask(() -> unity().world.reports().size());
        StringBuilder why = new StringBuilder();
        for (ChunkReport r : odd) why.append("\n  ").append(r.x).append(", ").append(r.z).append(" ").append(r.score).append(" ").append(r.classification).append(": ").append(r.evidence.stream().map(e -> e.title() + " (" + e.detail() + ")").toList());
        org.slf4j.LoggerFactory.getLogger("unity-test").info("{} of {} untouched chunks flagged{}", odd.size(), all, why);
        that(odd.size() <= all * 0.05, odd.size() + " of " + all + " untouched chunks were flagged:" + why);
    }

    private static void elsewhere(Driver d, TestSingleplayerContext world) {
        int flagged = 0, all = 0, hinted = 0;
        List<Integer> areas = new java.util.concurrent.CopyOnWriteArrayList<>();
        d.tell(() -> unity().world.onFinished(reports -> areas.add(reports.size())));
        StringBuilder why = new StringBuilder(), hints = new StringBuilder();
        world.getServer().runCommand("gamerule fall_damage false");
        for (int[] spot : new int[][] {{6000, 1000}, {-4000, 5000}, {900, -7000}}) {
            world.getServer().runCommand("tp Player0 " + spot[0] + " 220 " + spot[1]);
            d.until("the chunks to arrive", 2400, () -> unity().world.reports().stream().filter(r -> Math.hypot(r.x * 16 - spot[0], r.z * 16 - spot[1]) < 300).count() > 100);
            settled(d);
            List<ChunkReport> here = d.ask(() -> unity().world.reports().stream().filter(r -> Math.hypot(r.x * 16 - spot[0], r.z * 16 - spot[1]) < 300).toList());
            that(here.size() > 40, "only " + here.size() + " chunks at " + spot[0]);
            all += here.size();
            // Not before the last chunk is here, and a busy machine takes its time with those.
            d.until("word that it's done, at " + spot[0], 3000, () -> !areas.isEmpty());
            org.slf4j.LoggerFactory.getLogger("unity-test").info("Said to be done after {} chunks", areas);
            that(areas.stream().allMatch(n -> n >= 100), "said so after a few chunks: " + areas);
            areas.clear();
            for (ChunkReport r : here) {
                var v = d.ask(() -> unity().underground.judge(r.x, r.z, -64, 47));
                if (v.level() == unity.world.underground.Verdict.Level.INSUFFICIENT) continue;
                hinted++;
                hints.append("\n  ").append(r.x).append(", ").append(r.z).append(" ").append(Math.round(v.confidence() * 100)).append("% ").append(v.reasons().stream().map(q -> q.title() + " (" + q.detail() + ")").toList());
            }
            for (ChunkReport r : here) {
                if (r.classification == Classification.NORMAL || r.classification == Classification.UNUSUAL) continue;
                flagged++;
                why.append("\n  ").append(r.x).append(", ").append(r.z).append(" ").append(r.score).append(" ").append(r.classification).append(": ").append(r.evidence.stream().map(e -> e.title() + " (" + e.detail() + ")").toList());
            }
        }
        org.slf4j.LoggerFactory.getLogger("unity-test").info("Elsewhere: {} of {} untouched chunks flagged{}", flagged, all, why);
        org.slf4j.LoggerFactory.getLogger("unity-test").info("Elsewhere: {} of {} untouched chunks hint at players{}", hinted, all, hints);
        that(flagged <= all * 0.05, flagged + " of " + all + " untouched chunks were flagged:" + why);
        that(hinted <= all * 0.05, hinted + " of " + all + " untouched chunks hint at players:" + hints);
    }

    private static void ores(Driver d, TestSingleplayerContext world) {
        ChunkPos here = d.ask(() -> UnityClient.mc().player.chunkPosition());
        int[] real = world.getServer().computeOnServer(s -> {
            int diamond = 0, iron = 0;
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = -64; y < 320; y++) {
                BlockState b = s.overworld().getBlockState(p.set(here.getMinBlockX() + x, y, here.getMinBlockZ() + z));
                String id = BuiltInRegistries.BLOCK.getKey(b.getBlock()).getPath();
                if (id.endsWith("diamond_ore")) diamond++;
                if (id.endsWith("iron_ore")) iron++;
            }
            return new int[] {diamond, iron};
        });
        ChunkReport r = d.ask(() -> unity().world.report(here.x, here.z));
        // Only blocks below the ground count; ore showing on a cliff may be left out.
        that(Math.abs(r.ore("diamond") - real[0]) <= 1 && Math.abs(r.ore("iron") - real[1]) <= 4, "counted " + r.ore("diamond") + " and " + r.ore("iron") + ", really " + real[0] + " and " + real[1]);
    }

    private static void digging(Driver d, TestSingleplayerContext world) {
        ChunkPos c = d.ask(() -> UnityClient.mc().player.chunkPosition());
        int x = c.getMinBlockX(), z = c.getMinBlockZ();
        d.set("chunk-sleuth", "Rescan every", (NumberSetting n) -> n.set(n.min));
        String box = (x - 16) + " %d " + z + " " + (x + 15) + " %d " + (z + 15);
        world.getServer().runCommand("fill " + String.format(box, 5, 13) + " stone");
        world.getServer().runCommand("fill " + (x - 16) + " 8 " + (z + 7) + " " + (x + 15) + " 9 " + (z + 7) + " air");
        world.getServer().runCommand("fill " + (x + 3) + " -30 " + (z + 3) + " " + (x + 12) + " -20 " + (z + 12) + " stone");
        world.getServer().runCommand("fill " + (x + 5) + " -28 " + (z + 5) + " " + (x + 10) + " -25 " + (z + 10) + " air");
        d.until("both to be found", 900, () -> {
            ChunkReport r = unity().world.report(c.x, c.z);
            return r != null && r.has(Evidence.Kind.TUNNEL) && r.has(Evidence.Kind.ROOM);
        });
        d.until("the anomaly list", 400, () -> unity().world.findings().stream().anyMatch(f -> f.kind() == Evidence.Kind.TUNNEL && f.chunks() == 2));
        that(d.ask(() -> unity().world.report(c.x, c.z).activity) > 0, "the live changes weren't counted");
        that(d.ask(() -> !unity().world.history().isEmpty()), "nothing in the history");
    }

    private static void waypoints(Driver d, TestSingleplayerContext world) {
        BlockPos me = d.ask(() -> UnityClient.mc().player.blockPosition());
        d.open("waypoints");
        d.tell(() -> {
            unity().waypoints.add("Base", "Home", me.offset(12, 3, 20), "minecraft:overworld", 0xFF45B6FF);
            unity().waypoints.add("Hub", "Travel", new BlockPos(100, 70, 100), "minecraft:the_nether", 0xFFF5B83D);
            String text = unity().waypoints.exportText();
            int before = unity().waypoints.all().size();
            unity().waypoints.remove(unity().waypoints.find("Hub"));
            that(unity().waypoints.importText(text) >= 1 && unity().waypoints.all().size() == before, "import didn't restore the deleted one, or doubled the other");
            Waypoint hub = unity().waypoints.find("Hub");
            double expected = Math.hypot(800 - me.getX(), 800 - me.getZ());
            double shown = unity.world.waypoints.WaypointManager.distance(hub);
            that(Math.abs(shown - expected) < 60, "distance to a nether waypoint: " + shown + ", expected about " + expected);
            unity().waypoints.save(true);
        });
        d.settle();
        d.click("wp/" + d.ask(() -> unity().waypoints.find("Base").id));
        d.settle();
        d.shot("waypoints");
        d.close();
    }

    private static void players(Driver d, TestSingleplayerContext world) {
        ServerPlayer[] other = new ServerPlayer[1];
        UUID id = UUID.nameUUIDFromBytes("Orion".getBytes());
        d.check("DeepScan observes a player and says where its knowledge comes from", () -> {
            other[0] = Worlds.join(world.getServer(), "Orion");
            BlockPos me = d.ask(() -> UnityClient.mc().player.blockPosition());
            world.getServer().runCommand("gamemode creative Orion");
            world.getServer().runCommand("tp Orion " + (me.getX() + 6) + " " + (me.getY() + 1) + " " + (me.getZ() + 8));
            d.until("a sighting", 100, () -> unity().players.get(id) != null && unity().players.source(unity().players.get(id)) == Source.DIRECT);
            d.enable("logout-spots", "esp", "name-tags", "tracers", "target-hud", "radar");
            d.game.waitTicks(20);
            d.open("players");
            d.click("player/" + id);
            d.settle();
            d.shot("players");
            d.close();
            // Out of tracking range: from here on it's memory, and says so.
            world.getServer().runCommand("tp Orion " + (me.getX() + 2000) + " 150 " + me.getZ());
            d.until("the player to leave view", 100, () -> unity().players.source(unity().players.get(id)) != Source.DIRECT);
            PlayerRecord.Point last = d.ask(() -> unity().players.get(id).last());
            that(Math.abs(last.x() - me.getX()) < 40, "claims to know a position it was never sent: " + last);
            world.getServer().runCommand("tp Orion " + (me.getX() + 6) + " " + (me.getY() + 1) + " " + (me.getZ() + 8));
            d.until("a second sighting", 100, () -> unity().players.source(unity().players.get(id)) == Source.DIRECT);
            same(2, d.ask(() -> unity().players.get(id).sightings), "sightings");
        });
        d.check("friends and Logout Spots", () -> {
            d.chat(".friend add Orion");
            that(d.ask(() -> unity().players.friend(id)), "not a friend");
            int before = d.ask(() -> unity().notifications.posted());
            world.getServer().runOnServer(s -> s.getPlayerList().remove(other[0]));
            d.until("the logout to be noticed", 100, () -> unity().notifications.posted() > before);
            d.game.waitTicks(5);
            d.shot("logout-spot");
        });
    }

    private static void gameplay(Driver d, TestSingleplayerContext world) {
        BlockPos spot = d.ask(() -> UnityClient.mc().player.blockPosition()).atY(150);
        // A platform in the sky, so the terrain doesn't get in the way.
        world.getServer().runCommand("fill " + (spot.getX() - 6) + " 149 " + (spot.getZ() - 6) + " " + (spot.getX() + 6) + " 149 " + (spot.getZ() + 6) + " stone");
        world.getServer().runCommand("gamemode survival Player0");
        world.getServer().runCommand("clear Player0");
        Runnable home = () -> {
            world.getServer().runCommand("tp Player0 " + (spot.getX() + 0.5) + " 150 " + (spot.getZ() + 0.5) + " 0 0");
            d.game.waitTicks(8);
        };
        d.check("Sprint sprints", () -> {
            home.run();
            d.enable("sprint");
            d.game.getInput().holdKey(o -> o.keyUp);
            d.game.waitTicks(6);
            boolean sprinting = d.ask(() -> UnityClient.mc().player.isSprinting());
            d.game.getInput().releaseKey(o -> o.keyUp);
            d.disable("sprint");
            that(sprinting, "didn't sprint");
        });
        d.check("SafeWalk stops at edges, and only while it's on", () -> {
            home.run();
            d.enable("safe-walk");
            d.game.getInput().holdKeyFor(o -> o.keyUp, 60);
            d.game.waitTicks(10);
            double z = d.ask(() -> UnityClient.mc().player.getZ());
            that(d.ask(() -> UnityClient.mc().player.getY()) > 149.9, "fell off");
            that(z > spot.getZ() + 6, "never reached the edge: " + z);
            that(!d.ask(() -> UnityClient.mc().options.keyShift.isDown()), "still sneaks with no key down");
            home.run();
            that(d.ask(() -> !UnityClient.mc().player.isShiftKeyDown()), "sneaks away from the edge");
            d.set("safe-walk", "How", (unity.setting.ModeSetting<unity.modules.movement.SafeWalk.How> m) -> m.set(unity.modules.movement.SafeWalk.How.FULL_SPEED));
            d.game.getInput().holdKeyFor(o -> o.keyUp, 60);
            d.game.waitTicks(5);
            that(d.ask(() -> UnityClient.mc().player.getY()) > 149.9, "fell off at full speed");
            that(d.ask(() -> !UnityClient.mc().player.isShiftKeyDown()), "sneaks at full speed");
            d.disable("safe-walk");
            world.getServer().runCommand("effect give Player0 slow_falling 20 0 true");
            d.game.getInput().holdKeyFor(o -> o.keyUp, 20);
            that(d.ask(() -> UnityClient.mc().player.getY()) < 149.9, "still held at the edge with the module off");
        });
        d.check("InventoryMove walks with the inventory open", () -> {
            home.run();
            d.enable("inventory-move");
            double z = d.ask(() -> UnityClient.mc().player.getZ());
            d.game.getInput().pressKey(o -> o.keyInventory);
            d.game.waitTicks(3);
            that(d.ask(() -> UnityClient.mc().screen != null), "the inventory didn't open");
            d.game.getInput().holdKeyFor(o -> o.keyUp, 12);
            double after = d.ask(() -> UnityClient.mc().player.getZ());
            d.close();
            d.disable("inventory-move");
            that(after > z + 0.8, "moved " + (after - z));
        });
        d.check("AutoTool picks the pickaxe for stone, then switches back", () -> {
            home.run();
            world.getServer().runCommand("item replace entity Player0 hotbar.0 with stick");
            world.getServer().runCommand("item replace entity Player0 hotbar.4 with diamond_pickaxe");
            world.getServer().runCommand("item replace entity Player0 hotbar.5 with diamond_shovel");
            world.getServer().runCommand("setblock " + spot.getX() + " 151 " + (spot.getZ() + 2) + " stone");
            d.game.waitTicks(5);
            d.enable("auto-tool");
            d.game.getInput().holdMouse(0);
            d.game.waitTicks(3);
            int slot = d.ask(() -> UnityClient.mc().player.getInventory().getSelectedSlot());
            d.game.waitTicks(8);
            d.game.getInput().releaseMouse(0);
            d.game.waitTicks(10);
            d.disable("auto-tool");
            same(4, slot, "slot while mining");
            same(0, d.ask(() -> UnityClient.mc().player.getInventory().getSelectedSlot()), "slot afterwards");
        });
        d.check("Storage ESP shows only containers that have been in view", () -> {
            home.run();
            BlockPos seen = spot.offset(2, 1, 4), hidden = spot.offset(-3, 0, 4);
            world.getServer().runCommand("setblock " + seen.getX() + " " + seen.getY() + " " + seen.getZ() + " chest");
            world.getServer().runCommand("fill " + (hidden.getX() - 1) + " " + (hidden.getY() - 1) + " " + (hidden.getZ() - 1) + " " + (hidden.getX() + 1) + " " + (hidden.getY() + 1) + " " + (hidden.getZ() + 1) + " stone");
            world.getServer().runCommand("setblock " + hidden.getX() + " " + hidden.getY() + " " + hidden.getZ() + " chest");
            d.<unity.setting.ModeSetting<unity.modules.render.StorageEsp.Show>>set("storage-esp", "Light up", s -> s.set(unity.modules.render.StorageEsp.Show.SEEN));
            d.enable("storage-esp");
            d.game.waitTicks(60);
            java.util.Set<BlockPos> known = d.ask(() -> new java.util.HashSet<>(Driver.<java.util.Set<BlockPos>>peek(d.module("storage-esp"), unity.modules.render.StorageEsp.class, "seen")));
            that(known.contains(seen), "missed the chest in view: " + known);
            that(!known.contains(hidden), "shows a chest that's walled in");
        });
        d.check("Fullbright and the crosshair change the picture; the gamma setting stays", () -> {
            double gamma = d.ask(() -> UnityClient.mc().options.gamma().get());
            d.enable("fullbright", "crosshair", "china-hat", "chunk-borders", "breadcrumbs", "world-information", "armor-hud", "durability-hud", "totem-counter", "keystrokes", "inventory-manager", "block-inspector", "active-modules");
            world.getServer().runCommand("time set midnight");
            world.getServer().runCommand("item replace entity Player0 armor.chest with diamond_chestplate[damage=300]");
            world.getServer().runCommand("item replace entity Player0 armor.head with netherite_helmet");
            world.getServer().runCommand("item replace entity Player0 weapon.offhand with totem_of_undying");
            world.getServer().runCommand("summon zombie " + (spot.getX() + 1) + " 150 " + (spot.getZ() + 5) + " {NoAI:1b,PersistenceRequired:1b}");
            d.game.waitTicks(30);
            d.game.getInput().resizeWindow(1600, 900);
            d.game.waitTicks(3);
            d.shot("render-modules");
            same(gamma, d.ask(() -> UnityClient.mc().options.gamma().get()), "gamma");
            world.getServer().runCommand("kill @e[type=zombie]");
            world.getServer().runCommand("time set noon");
            d.game.getInput().resizeWindow(854, 480);
        });
        d.check("Death Coordinates saves where you died", () -> {
            home.run();
            d.enable("death-coordinates");
            world.getServer().runCommand("kill Player0");
            d.until("the waypoint", 60, () -> unity().waypoints.all().stream().anyMatch(w -> w.category.equals("Deaths") || w.name.startsWith("Death")));
            Waypoint w = d.ask(() -> unity().waypoints.all().stream().filter(o -> o.name.startsWith("Death")).findFirst().orElseThrow());
            that(Math.abs(w.x - spot.getX()) < 2 && Math.abs(w.y - 150) < 2, "saved " + w.x + ", " + w.y + ", " + w.z);
            d.tell(() -> UnityClient.mc().player.respawn());
            d.until("respawning", 100, () -> UnityClient.mc().player.isAlive());
            d.close();
            world.getServer().runCommand("gamemode creative Player0");
        });
    }

    /** CPU time of Unity's own drawing and ticking, which doesn't depend on the graphics card. */
    private static void speed(Driver d) {
        settled(d);
        double millis = d.ask(() -> unity().world.averageMillis());
        org.slf4j.LoggerFactory.getLogger("unity-test").info("Analysis: {} ms a chunk, on worker threads", millis);
        that(millis < 60, "analysing a chunk takes " + millis + " ms");
        List<String> all = d.ask(() -> unity().modules.all().stream().filter(m -> !m.isEnabled()).map(m -> m.id).toList());
        d.tell(() -> unity().modules.all().forEach(m -> m.setEnabled(true)));
        d.game.waitTicks(40);
        double tick = d.ask(() -> {
            long start = System.nanoTime();
            for (int i = 0; i < 100; i++) unity().events.post(new unity.events.Events.Tick());
            return (System.nanoTime() - start) / 100e6;
        });
        org.slf4j.LoggerFactory.getLogger("unity-test").info("Every module on: {} ms a tick", tick);
        d.tell(() -> all.forEach(id -> d.module(id).setEnabled(false)));
        that(tick < 5, "a tick with everything on takes " + tick + " ms");
    }

    /** Every tab of World Intel, with something in it. */
    private static void pages(Driver d, ChunkPos c) {
        var ui = unity.gui.clickgui.UnityScreen.ui();
        d.game.getInput().resizeWindow(1280, 720);
        d.game.waitTicks(3);
        d.open("sleuth");
        d.settle();
        for (String heat : new String[] {"1", "2", "3", "0"}) {
            d.click("sleuth/heat/" + heat);
            d.game.waitTicks(6);
        }
        d.shot("world-sleuth");
        d.click("detail/pin");
        d.click("world/tabs/1");
        for (int i = 0; i < 4; i++) {
            d.click("caves/show/" + i);
            d.settle();
            d.shot("world-map-" + i);
        }
        d.click("caves/show/1");
        d.settle();
        int floor = d.ask(() -> unity().modules.get(unity.modules.world.CaveMapper.class).floor());
        d.drag(ui, "caves/layer", 0, 60);
        d.game.waitTicks(4);
        int lower = d.ask(() -> unity().modules.get(unity.modules.world.CaveMapper.class).floor());
        that(lower != floor && lower % 4 == 0, "the layer stayed at " + floor);
        d.tell(() -> unity().modules.get(unity.modules.world.CaveMapper.class).follow.set(true));
        d.click("world/tabs/2");
        d.settle();
        d.click("ores/scope/2");
        d.game.waitTicks(4);
        d.drag(ui, "ores/range", 0, 40);
        d.settle();
        d.shot("world-ores");
        d.click("ores/view/1");
        d.settle();
        d.shot("world-ores-map");
        d.click("ores/view/2");
        d.settle();
        d.shot("world-ores-gone");
        d.click("world/tabs/3");
        d.settle();
        d.shot("world-anomalies");
        d.click("world/tabs/4");
        d.click("compare/with/1");
        d.settle();
        d.shot("world-compare");
        d.click("world/tabs/5");
        d.settle();
        d.shot("world-history");
        d.close();
        d.game.getInput().resizeWindow(854, 480);
    }

    private static void away(Driver d, TestSingleplayerContext world) {
        BlockPos me = d.ask(() -> UnityClient.mc().player.blockPosition());
        ChunkPos c = new ChunkPos(me);
        d.set("chunk-sleuth", "Rescan every", (NumberSetting n) -> n.set(n.min));
        world.getServer().runCommand("fill " + c.getMinBlockX() + " 0 " + c.getMinBlockZ() + " " + (c.getMinBlockX() + 1) + " 0 " + (c.getMinBlockZ() + 1) + " diamond_ore");
        d.until("the ore to be counted", 900, () -> unity().world.report(c.x, c.z).ore("diamond", 0, 7) >= 4);
        settled(d);
        that(d.ask(() -> unity().world.stored(c.x, c.z)), "the chunk wasn't stored");
        world.getServer().runCommand("tp Player0 " + (me.getX() + 3000) + " 200 " + me.getZ());
        d.game.waitTicks(40);
        settled(d);
        world.getServer().runCommand("forceload add " + me.getX() + " " + me.getZ());
        d.game.waitTicks(20);
        world.getServer().runCommand("fill " + c.getMinBlockX() + " 0 " + c.getMinBlockZ() + " " + (c.getMinBlockX() + 7) + " 1 " + (c.getMinBlockZ() + 7) + " obsidian");
        that(d.ask(() -> unity().world.report(c.x, c.z) != null), "forgot the chunk");
        // A new session: comparisons are made once per session.
        d.tell(() -> unity().events.post(new unity.events.Events.WorldChange(UnityClient.mc().level)));
        world.getServer().runCommand("tp Player0 " + me.getX() + " " + (me.getY() + 1) + " " + me.getZ());
        d.until("the comparison", 900, () -> unity().world.report(c.x, c.z) != null && unity().world.report(c.x, c.z).changes != null);
        ChunkReport now = d.ask(() -> unity().world.report(c.x, c.z)), then = d.ask(() -> unity().world.earlier(c.x, c.z));
        that(now.changes.total() >= 60, "found " + now.changes.total());
        same(4, now.changes.mined().get("diamond"), "diamonds gone");
        that(then != null && then.ore("diamond", 0, 7) >= 4 && then.time < now.time, "what it was like before: " + then);
        that(d.ask(() -> unity().world.before(c.x, c.z)) != null && d.ask(() -> unity().world.compared(c.x, c.z)), "no map of before");
        int[] changes = d.ask(() -> unity().world.map(c.x, c.z).changes(unity().world.before(c.x, c.z)));
        that(d.ask(() -> unity().world.explored().get(c.x, c.z)) != null && d.ask(() -> unity().world.explored().size()) > 200, "not in the log of explored chunks");
        that(d.ask(() -> unity().world.oreLog().days().getFirst().chunks()) > 200, "the ore log is short");
        that(java.util.Arrays.stream(changes).filter(n -> n != 0).count() < 64, "the ore's place isn't a hole, " + java.util.Arrays.toString(changes));
        pages(d, c);
    }
}
