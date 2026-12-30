package unity.test;

import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import unity.UnityClient;
import unity.players.PlayerRecord;
import unity.setting.NumberSetting;
import unity.modules.world.ChunkSleuth;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Dig;
import unity.world.analysis.Site;
import unity.world.predictions.Prediction;
import unity.world.predictions.SusChunks;

/** What somebody left behind, on real terrain: places to look at, and the time chunks were kept loaded. */
@SuppressWarnings("UnstableApiUsage")
final class FindsSuite {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("unity-test");
    /** A stretch of kelp in this world, and chunks around it that are kept loaded: x0, z0, x1, z1. */
    private static final int[] KEPT = {1700 >> 4, -200 >> 4, 1800 >> 4, -100 >> 4};
    /** A hundred times the usual pace: a real test of the clock without waiting an hour. */
    private static final int FAST = 300, TICKS = 600;
    private static final double TRUTH = TICKS / 20.0 * FAST / 3;

    /** How many chunks around a player this server lets things grow. Small, so that a whole stay fits the test. */
    private static final int REACH = 5;

    private FindsSuite() {}

    static void run(Driver d) {
        try (TestSingleplayerContext world = Worlds.normal(d, "4242")) {
            world.getClientWorld().waitForChunksRender(4800);
            world.getServer().runCommand("gamerule spawn_mobs false");
            world.getServer().runCommand("gamemode spectator Player0");
            d.enable("chunk-sleuth", "world-finds", "fullbright");
            d.check("tells how long chunks were kept loaded, and never too much", () -> kept(d, world));
            d.check("tells that somebody was here since the last visit", () -> since(d, world));
            d.check("joins tunnels, finds bases and says so once", () -> places(d, world));
            d.check("works out where somebody stayed", () -> stay(d, world));
            d.check("guesses where somebody went, and checks itself when they're back", () -> gone(d, world));
        }
    }

    private static void visit(Driver d, TestSingleplayerContext world, int x, int y, int z) {
        world.getServer().runCommand("tp Player0 " + x + " " + y + " " + z + " -90 20");
        d.until("the chunks to arrive", 2400, () -> UnityClient.mc().player.blockPosition().closerThan(new net.minecraft.core.BlockPos(x, y, z), 3)
            && unity().world.reports().stream().filter(r -> Math.hypot(r.x * 16 - x, r.z * 16 - z) < 140).count() > 80 && unity().world.waiting() == 0);
        d.game.waitTicks(30);
    }

    private static boolean kept(ChunkReport r) {
        return r.x >= KEPT[0] && r.x <= KEPT[2] && r.z >= KEPT[1] && r.z <= KEPT[3];
    }

    private static void fast(Driver d, TestSingleplayerContext world) {
        // Every stage of growth needs its chunk ticking for real; the server may be slower than it should.
        long from = world.getServer().computeOnServer(s -> s.overworld().getGameTime());
        world.getServer().runCommand("gamerule random_tick_speed " + FAST);
        d.until("time to pass", TICKS * 4, () -> UnityClient.mc().getSingleplayerServer().overworld().getGameTime() >= from + TICKS);
        world.getServer().runCommand("gamerule random_tick_speed 3");
    }

    private static void kept(Driver d, TestSingleplayerContext world) {
        world.getServer().runCommand("forceload add " + KEPT[0] * 16 + " " + KEPT[1] * 16 + " " + KEPT[2] * 16 + " " + KEPT[3] * 16);
        d.game.waitTicks(80);
        fast(d, world);
        visit(d, world, 1750, 90, -150);
        List<ChunkReport> all = d.ask(() -> List.copyOf(unity().world.reports()));
        int inside = 0, useful = 0, over = 0, outside = 0, wrong = 0;
        double best = 0;
        for (ChunkReport r : all) {
            if (Math.hypot(r.x * 16 - 1750, r.z * 16 + 150) > 300 || !r.exposure.known()) continue;
            double claim = r.exposure.atLeast();
            if (kept(r)) {
                inside++;
                best = Math.max(best, claim);
                if (claim >= 900) useful++;
                if (claim > TRUTH * 1.1) over++;
            } else {
                outside++;
                if (claim > 600) wrong++;
            }
        }
        LOG.info("MEASURE kept loaded {} min: {} of {} chunks with plants claim 15 min or more, the best {} min, {} too much. Never loaded: {} of {} claim 10 min or more", Math.round(TRUTH / 60), useful, inside, Math.round(best / 60), over, wrong, outside);
        d.shot("kept-loaded");
        that(inside >= 5, "only " + inside + " chunks with plants in the kept area");
        that(best >= 1200, "the best claim is " + best / 60 + " min of " + TRUTH / 60);
        that(over == 0, over + " chunks claim more than the truth");
        that(wrong <= outside * 0.03, wrong + " of " + outside + " chunks nobody had loaded claim over 10 min");
    }

    private static void since(Driver d, TestSingleplayerContext world) {
        // Kelp that hasn't had its time yet: what grew to its full height can't tell anything more.
        int x = 760, z = -250;
        visit(d, world, x, 90, z);
        visit(d, world, 100, 90, 100);
        world.getServer().runCommand("forceload add " + (x - 80) + " " + (z - 80) + " " + (x + 80) + " " + (z + 80));
        d.game.waitTicks(80);
        fast(d, world);
        visit(d, world, x, 90, z);
        List<ChunkReport> back = d.ask(() -> unity().world.reports().stream().filter(r -> Math.abs(r.x * 16 + 8 - x) < 80 && Math.abs(r.z * 16 + 8 - z) < 80 && r.exposure.since() != null).toList());
        double best = back.stream().mapToDouble(r -> r.exposure.since().atLeast()).max().orElse(0);
        LOG.info("MEASURE away while {} min passed: {} chunks compared, the best claim {} min", Math.round(TRUTH / 60), back.size(), Math.round(best / 60));
        that(back.size() >= 5, "only " + back.size() + " chunks compared with the last visit");
        that(best >= 600, "the best claim is " + best / 60 + " min of " + TRUTH / 60);
        that(best <= TRUTH * 1.15, "claims " + best / 60 + " min of " + TRUTH / 60);
    }

    /** Keeps exactly the chunks growing that a player in one place would, and expects that place back. */
    private static void stay(Driver d, TestSingleplayerContext world) {
        ChunkPos middle = Worlds.sea(world.getServer(), REACH, 160);
        int cx = middle.x, cz = middle.z, x = cx * 16 + 8, z = cz * 16 + 8;
        d.tell(() -> UnityClient.mc().options.simulationDistance().set(REACH));
        d.enable("deep-scan");
        int before = d.ask(() -> unity().notifications.posted());
        world.getServer().runCommand("forceload add " + (cx - REACH) * 16 + " " + (cz - REACH) * 16 + " " + (cx + REACH) * 16 + " " + (cz + REACH) * 16);
        d.game.waitTicks(80);
        fast(d, world);
        visit(d, world, x + 20, 100, z - 10);
        that(d.ask(() -> UnityClient.mc().level.getServerSimulationDistance()) == REACH, "the server didn't say its simulation distance");
        d.game.waitTicks(130);
        List<ChunkReport> told = d.ask(() -> unity().world.reports().stream().filter(r -> Math.max(Math.abs(r.x - cx), Math.abs(r.z - cz)) <= REACH && r.exposure.known()).toList());
        LOG.info("MEASURE a stay at chunk {}, {}: {} chunks with plants, {} claim 15 min or more", cx, cz, told.size(), told.stream().filter(r -> r.exposure.atLeast() >= 900).count());
        List<Prediction> stays = d.ask(() -> unity().predictions.all().stream().filter(p -> p.kind() == Prediction.Kind.STAYS && Math.hypot(p.x() - x, p.z() - z) < 400).toList());
        that(!stays.isEmpty(), "no prediction near the place");
        Prediction p = stays.getFirst();
        double off = Math.hypot(p.x() - (cx * 16 + 8), p.z() - (cz * 16 + 8));
        LOG.info("MEASURE somebody's stay: {} guesses, the surest \"{}\" {}, {} m from the truth, {}", stays.size(), p.note(), p.words(), Math.round(off), p.basis().stream().map(b -> b.source() + ": " + b.detail()).toList());
        that(off <= p.radius(), "the place is " + Math.round(off) + " m away from a circle of " + Math.round(p.radius()));
        that(p.radius() <= 100 && p.confidence() >= 0.5, "not much of an answer: " + p.words());
        that(d.ask(() -> unity().notifications.posted()) > before, "didn't say so");
        d.shot("somebody-stayed");
        // Of all the land that grew, only the spot they stayed at is red.
        ChunkSleuth sus = d.ask(() -> unity().modules.get(ChunkSleuth.class));
        d.until("the red chunks", 200, () -> !sus.shown().isEmpty());
        List<SusChunks.Mark> red = d.ask(() -> unity().world.reports().stream().map(sus::mark).filter(java.util.Objects::nonNull).filter(m -> Math.max(Math.abs(m.report().x - cx), Math.abs(m.report().z - cz)) <= REACH + 2).toList());
        double nearest = red.stream().mapToDouble(m -> Math.hypot(m.report().x - cx, m.report().z - cz)).min().orElse(99), furthest = red.stream().mapToDouble(m -> Math.hypot(m.report().x - cx, m.report().z - cz)).max().orElse(99);
        LOG.info("MEASURE red chunks around it: {}, the nearest {} and the furthest {} chunks from where they stayed: {}", red.size(), nearest, furthest, red.stream().map(m -> m.why() + " " + m.words()).distinct().toList());
        that(nearest <= 1.5, "nothing red within a chunk of it, but " + nearest + " away");
        that(red.size() <= 45 && red.stream().anyMatch(m -> m.why() == SusChunks.Why.MIDDLE), red.size() + " red chunks");
        world.getServer().runCommand("tp Player0 " + x + " 150 " + (z - 70) + " 0 55");
        d.game.waitTicks(40);
        d.shot("somebody-stayed-red");
        d.open("predictions");
        d.click("guess/" + p.id());
        d.settle();
        d.shot("predictions");
        d.close();
    }

    private static void gone(Driver d, TestSingleplayerContext world) {
        ServerPlayer other = Worlds.join(world.getServer(), "Vega");
        UUID id = other.getUUID();
        world.getServer().runCommand("gamemode creative Vega");
        world.getServer().runCommand("tp Player0 -1200 120 720 -90 20");
        d.game.waitTicks(20);
        walk(d, world, other, -1190, 720, 40);
        PlayerRecord.Point last = d.ask(() -> unity().players.get(id).last());
        int before = d.ask(() -> unity().notifications.posted());
        world.getServer().runCommand("tp Vega 9000 150 9000");
        d.until("them to leave view", 100, () -> !unity().players.get(id).direct());
        d.game.waitTicks(100);
        that(d.ask(() -> unity().notifications.posted()) > before, "didn't say that they left");
        Prediction p = d.ask(() -> about(id));
        LOG.info("MEASURE gone for 5 s: \"{}\" {}, {} m further on", p.summary(), p.words(), Math.round(p.x() - last.x()));
        that(p.summary().contains("going east at "), p.summary());
        that(p.x() > last.x() + 8 && p.x() < last.x() + 45 && Math.abs(p.z() - last.z()) < 4, "guesses " + p.x() + ", " + p.z() + " after " + last);
        that(Double.isNaN(p.y()) && p.confidence() < 0.81, "claims too much: " + p.words());
        d.shot("left-your-view");
        // Back where they'd be if they had gone on, and later somewhere nobody could guess.
        world.getServer().runCommand("tp Vega " + (last.x() + 26) + " 120 720");
        d.until("the first check", 100, () -> unity().predictions.outcomes().size() == 1);
        walk(d, world, other, -1160, 720, 20);
        world.getServer().runCommand("tp Vega 9000 150 9000");
        d.until("them to leave view again", 100, () -> !unity().players.get(id).direct());
        d.game.waitTicks(80);
        world.getServer().runCommand("tp Vega -1230 120 690");
        d.until("the second check", 100, () -> unity().predictions.outcomes().size() == 2);
        d.tell(() -> {
            var outcomes = List.copyOf(unity().predictions.outcomes());
            that(outcomes.get(1).right() && !outcomes.get(0).right(), "checked wrongly: " + outcomes);
            that(about(id) == null, "still guesses where somebody in view is");
        });
        world.getServer().runOnServer(s -> s.getPlayerList().remove(other));
    }

    private static Prediction about(UUID id) {
        return unity().predictions.all().stream().filter(p -> p.id().equals("gone/" + id)).findFirst().orElse(null);
    }

    /** East at a sprint, a step each tick. */
    private static void walk(Driver d, TestSingleplayerContext world, ServerPlayer who, double x, double z, int ticks) {
        for (int i = 0; i < ticks; i++) {
            double at = x + i * 0.28;
            world.getServer().runOnServer(s -> who.teleportTo(at, 120, z));
            d.game.waitTick();
        }
    }

    private static void places(Driver d, TestSingleplayerContext world) {
        visit(d, world, 92, -48, 100);
        d.set("chunk-sleuth", "Rescan every", (NumberSetting n) -> n.set(n.min));
        int before = d.ask(() -> unity().notifications.posted());
        for (String command : new String[] {"fill 60 -56 90 140 -44 110 deepslate", "fill 84 -50 100 124 -49 100 air", "fill 112 -51 101 114 -49 109 air", "setblock 118 -50 99 chest", "setblock 119 -50 99 crafting_table",
            "fill 128 -52 96 135 -48 104 air", "setblock 130 -52 98 ender_chest", "setblock 131 -52 98 purple_shulker_box", "setblock 132 -52 98 red_shulker_box", "setblock 130 -52 102 beacon"}) world.getServer().runCommand(command);
        d.until("the base to be found", 1200, () -> unity().world.region().sites().stream().anyMatch(s -> s.kind() == Site.Kind.BASE) && unity().world.region().digs().stream().anyMatch(g -> g.length() == 41));
        d.game.waitTicks(160);
        d.tell(() -> {
            var found = unity().world.region();
            Site base = found.sites().stream().filter(s -> s.kind() == Site.Kind.BASE).findFirst().orElseThrow();
            that(Math.abs(base.x() - 131) < 6 && base.y() == -52 && Math.abs(base.z() - 100) < 6, "the base is put at " + base.x() + ", " + base.y() + ", " + base.z());
            that(base.tags().getFirst().contains("shulker box"), base.tags().toString());
            Dig tunnel = found.digs().stream().filter(g -> g.length() == 41).findFirst().orElseThrow();
            that(tunnel.box()[0] == 84 && tunnel.box()[3] == 124 && tunnel.box()[1] == -50, "the tunnel runs from " + tunnel.box()[0] + " to " + tunnel.box()[3]);
            that(found.digs().stream().anyMatch(g -> g.type() == Dig.Type.DRILLED), "no drilled tunnel among " + found.digs().stream().map(Dig::words).toList());
            that(found.digs().stream().anyMatch(g -> g.type() == Dig.Type.ROOM), "no room");
        });
        int said = d.ask(() -> unity().notifications.posted()) - before;
        that(said >= 1 && said <= 2, "said it " + said + " times");
        d.shot("places");
        // Looked at again, but nothing new.
        world.getServer().runCommand("setblock 121 -49 100 cobblestone");
        d.game.waitTicks(200);
        int again = d.ask(() -> unity().notifications.posted()) - before;
        that(again == said, "said it again: " + again);
    }
}
