package unity.test;

import static unity.test.Driver.same;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import java.util.EnumMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import unity.UnityClient;
import unity.modules.world.NewChunks;
import unity.modules.world.PearlFinder;
import unity.world.growth.Freshness;

/** Pearls that wait in a bubble column, and land that was just made. */
@SuppressWarnings("UnstableApiUsage")
final class PearlSuite {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("unity-test");

    private PearlSuite() {}

    static void run(Driver d) {
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            d.check("a pearl in a stasis chamber", () -> pearls(d, world));
        }
        try (TestSingleplayerContext world = Worlds.normal(d, "20261227")) {
            d.check("new chunks and old ones", () -> chunks(d, world));
        }
    }

    private static void pearls(Driver d, TestSingleplayerContext world) {
        // A column of bubbles between walls.
        for (String c : new String[] {"gamemode creative Player0", "tp Player0 0.5 -60 0.5 0 0", "fill 1 -60 11 3 -53 13 glass", "fill 2 -60 12 2 -55 12 water", "setblock 2 -61 12 soul_sand", "fill 2 -54 12 2 -53 12 air"}) world.getServer().runCommand(c);
        // It has messages of its own.
        String sleuth = d.ask(() -> unity().modules.get(unity.modules.world.ChunkSleuth.class).id);
        d.disable(sleuth);
        d.enable("pearl-finder");
        ServerPlayer other = Worlds.join(world.getServer(), "Vega");
        world.getServer().runCommand("tp Vega 6.5 -60 12.5");
        d.game.waitTicks(40);
        int before = d.ask(() -> unity().notifications.posted());
        world.getServer().runOnServer(s -> {
            ServerPlayer me = s.getPlayerList().getPlayerByName("Player0");
            drop(other, 2.5, -54.5, 12.5);
            // Yours, waiting as well.
            drop(me, 2.5, -54.5, 12.5);
        });
        d.until("the pearl", 200, () -> unity().modules.get(PearlFinder.class).found().size() == 1);
        PearlFinder.Pearl pearl = d.ask(() -> unity().modules.get(PearlFinder.class).found().getFirst());
        that("Vega".equals(pearl.owner()) && Math.floor(pearl.x()) == 2 && Math.floor(pearl.z()) == 12, "pearl: " + pearl);
        d.game.waitTicks(60);
        same(1, d.ask(() -> unity().modules.get(PearlFinder.class).found().size()), "pearls marked");
        same(before + 1, d.ask(() -> unity().notifications.posted()), "messages");
        d.settle();
        d.shot("pearl");
        world.getServer().runCommand("kill @e[type=ender_pearl]");
        d.until("it to be forgotten", 100, () -> unity().modules.get(PearlFinder.class).found().isEmpty());
        // One in flight is no stasis chamber.
        world.getServer().runOnServer(s -> {
            ThrownEnderpearl p = new ThrownEnderpearl(s.overworld(), other, new ItemStack(Items.ENDER_PEARL));
            p.setPos(6.5, -50, 14.5);
            p.setDeltaMovement(0.3, 1.2, 0.3);
            s.overworld().addFreshEntity(p);
        });
        for (int i = 0; i < 80; i++) {
            d.game.waitTick();
            that(d.ask(() -> unity().modules.get(PearlFinder.class).found().isEmpty()), "marked a pearl in flight");
        }
        world.getServer().runOnServer(s -> s.getPlayerList().remove(other));
        d.enable(sleuth);
    }

    private static void drop(ServerPlayer owner, double x, double y, double z) {
        ThrownEnderpearl p = new ThrownEnderpearl(owner.level(), owner, new ItemStack(Items.ENDER_PEARL));
        p.setPos(x, y, z);
        p.setDeltaMovement(0, -0.1, 0);
        owner.level().addFreshEntity(p);
    }

    private static void chunks(Driver d, TestSingleplayerContext world) {
        world.getServer().runCommand("gamerule spawn_mobs false");
        world.getServer().runCommand("gamemode spectator Player0");
        d.enable("new-chunks");
        Map<Freshness.State, Integer> first = new EnumMap<>(Freshness.State.class), again = new EnumMap<>(Freshness.State.class);
        int[] places = {4000, 8000};
        for (int x : places) visit(d, world, x, first, "new-chunks");
        world.getServer().runCommand("tp Player0 -9000 120 -9000");
        d.game.waitTicks(60);
        // What the server still has in memory looks as new as it did, so it has to be put away before it's read again.
        int waited = 0;
        for (int left; (left = world.getServer().computeOnServer(s -> kept(s, places))) > 0; waited += 20) {
            that(waited < 4000, left + " chunks are still in the server's memory");
            d.game.waitTicks(20);
        }
        LOG.info("RESULT the server put its chunks away after {} more ticks", waited);
        // Forgets what it saw, as after a new start.
        d.disable("new-chunks");
        d.enable("new-chunks");
        for (int x : places) visit(d, world, x, again, null);
        LOG.info("MEASURE just made: {}; visited again: {}", first, again);
        int all = first.values().stream().mapToInt(Integer::intValue).sum();
        that(first.getOrDefault(Freshness.State.NEW, 0) >= all / 20, "hardly any new chunk noticed: " + first);
        that(first.getOrDefault(Freshness.State.OLD, 0) <= all / 100, "calls new chunks old: " + first);
        that(again.getOrDefault(Freshness.State.NEW, 0) <= all / 100, "calls old chunks new: " + again);
    }

    /** How many of the chunks around these places the server hasn't unloaded yet. */
    private static int kept(net.minecraft.server.MinecraftServer s, int[] places) {
        var source = s.overworld().getChunkSource();
        Map<Long, ?> leaving = Driver.peek(source.chunkMap, net.minecraft.server.level.ChunkMap.class, "pendingUnloads");
        int n = 0;
        for (int x : places) for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            if (source.hasChunk((x >> 4) + dx, (200 >> 4) + dz) || leaving.containsKey(net.minecraft.world.level.ChunkPos.asLong((x >> 4) + dx, (200 >> 4) + dz))) n++;
        }
        return n;
    }

    private static void visit(Driver d, TestSingleplayerContext world, int x, Map<Freshness.State, Integer> into, String shot) {
        world.getServer().runCommand("tp Player0 " + x + " 130 200 0 50");
        int cx = x >> 4, cz = 200 >> 4;
        d.until("the chunks", 2400, () -> {
            for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) if (unity().world.report(cx + dx, cz + dz) == null) return false;
            return true;
        });
        // Long enough for the water to run out. Land left within seconds, before any of it ran, still looks new the next time: nothing in it tells.
        d.game.waitTicks(shot != null ? 500 : 100);
        d.tell(() -> {
            NewChunks module = unity().modules.get(NewChunks.class);
            for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) into.merge(module.state(cx + dx, cz + dz), 1, Integer::sum);
        });
        if (shot != null && x == 4000) d.shot(shot);
        that(UnityClient.ready(), "gone");
    }
}
