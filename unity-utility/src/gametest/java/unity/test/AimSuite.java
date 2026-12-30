package unity.test;

import static unity.test.Driver.LOG;
import static unity.test.Driver.that;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import unity.modules.render.Trajectories;
import unity.utils.Flight;

/** Whether things really fly where Trajectories says they will. */
@SuppressWarnings("UnstableApiUsage")
final class AimSuite {
    private AimSuite() {}

    static void run(Driver d) {
        if (!Driver.wants("aim:")) return;
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            for (String c : new String[] {"gamemode creative Player0", "gamerule minecraft:spawn_mobs false", "kill @e[type=!player]"}) world.getServer().runCommand(c);
            d.enable("trajectories");
            d.check("aim: a pearl goes where it says", () -> {
                fly(d, world, "ender_pearl", 0, -30, 0, 0.03);
                fly(d, world, "ender_pearl", 130, -8, 0, 0.03);
                fly(d, world, "ender_pearl", -70, 25, 0, 0.03);
            });
            d.check("aim: also while running", () -> running(d, world));
            d.check("aim: snowballs, eggs, potions, bottles and wind charges", () -> {
                for (String item : new String[] {"snowball", "egg", "splash_potion", "experience_bottle"}) fly(d, world, item, 40, -12, 0, 0.03);
                fly(d, world, "wind_charge", 40, 4, 0, 0.03);
            });
            d.check("aim: bows, drawn a little and all the way", () -> {
                fly(d, world, "bow", 0, -10, 9, 0.03);
                fly(d, world, "bow", 0, -10, 25, 0.03);
            });
            d.check("aim: a trident", () -> fly(d, world, "trident", 20, -15, 16, 0.03));
            d.check("aim: a crossbow with Multishot", () -> crossbow(d, world));
            d.check("aim: says when it will hit somebody", () -> target(d, world));
            d.check("aim: other people's pearls in the air", () -> others(d, world));
            d.check("aim: nothing when nothing's thrown", () -> {
                hold(d, world, "bow", 0, 0);
                that(paths(d).isEmpty(), "a bow that isn't drawn has a path");
                hold(d, world, "diamond_sword", 0, 0);
                that(paths(d).isEmpty(), "a sword has a path");
            });
            d.disable("trajectories");
        }
    }

    private static List<Flight.Path> paths(Driver d) {
        return d.ask(() -> List.copyOf(Driver.unity().modules.get(Trajectories.class).paths()));
    }

    private static void hold(Driver d, TestSingleplayerContext world, String item, float yaw, float pitch) {
        for (String c : new String[] {"kill @e[type=!player]", "tp Player0 0.5 -60 0.5 " + yaw + " " + pitch, "clear Player0", "item replace entity Player0 weapon.mainhand with " + item, "item replace entity Player0 weapon.offhand with arrow 64"}) world.getServer().runCommand(c);
        d.game.waitTicks(24);
    }

    /** Where everything the player threw is, by its number. */
    private static Map<Integer, Vec3> flying(TestSingleplayerContext world) {
        return world.getServer().computeOnServer(s -> {
            Map<Integer, Vec3> out = new HashMap<>();
            for (var e : s.overworld().getAllEntities()) if (e instanceof Projectile p && p.getOwner() instanceof ServerPlayer) out.put(p.getId(), p.position());
            return out;
        });
    }

    /** @param drawn how long the button is held, 0 for things that are thrown at once */
    private static void fly(Driver d, TestSingleplayerContext world, String item, float yaw, float pitch, int drawn, double slack) {
        hold(d, world, item, yaw, pitch);
        if (drawn > 0) {
            d.game.getInput().holdMouse(1);
            d.game.waitTicks(drawn);
        }
        List<Flight.Path> said = paths(d);
        that(said.size() == 1, item + " has " + said.size() + " paths");
        if (item.equals("ender_pearl") && yaw == 0) d.shot("aim-pearl");
        if (drawn == 25) d.shot("aim-bow");
        if (drawn > 0) d.game.getInput().releaseMouse(1);
        else d.game.getInput().pressMouse(1);
        follow(d, world, item, said, slack);
    }

    /** Compares what's thrown with the path it should take, tick by tick. */
    private static void follow(Driver d, TestSingleplayerContext world, String item, List<Flight.Path> said, double slack) {
        Map<Integer, List<Vec3>> flown = new HashMap<>();
        for (int i = 0; i < 200; i++) {
            d.game.waitTick();
            Map<Integer, Vec3> now = flying(world);
            now.forEach((id, at) -> {
                List<Vec3> so = flown.computeIfAbsent(id, k -> new ArrayList<>());
                if (so.isEmpty() || so.getLast().distanceTo(at) > 1e-4) so.add(at);
            });
            if (!flown.isEmpty() && now.isEmpty()) break;
            // Arrows stay where they land.
            if (i > 20 && now.entrySet().stream().allMatch(e -> flown.get(e.getKey()).size() < 2 || resting(flown.get(e.getKey()), e.getValue())) && i > said.getFirst().ticks() + 10) break;
        }
        that(flown.size() == said.size(), flown.size() + " of " + said.size() + " flew");
        double worst = 0, end = 0;
        for (List<Vec3> real : flown.values()) {
            // With several, the one that starts out the same way.
            Flight.Path path = said.stream().min(java.util.Comparator.comparingDouble(p -> off(p, real))).orElseThrow();
            for (Vec3 at : real) {
                double off = off(path, at), gone = at.distanceTo(path.points().getFirst());
                worst = Math.max(worst, off);
                that(off < 0.2 + gone * slack, item + " is " + off + " m off after " + gone + " m");
            }
            end = Math.max(end, real.getLast().distanceTo(path.points().get(Math.min(path.points().size() - 1, real.size()))));
            that(Math.abs(real.size() - path.ticks()) <= 2, item + " flew for " + real.size() + " ticks, not " + path.ticks());
        }
        LOG.info("RESULT {}: {} m far in {} ticks, never more than {} m off the line", item, Math.round(said.getFirst().last().distanceTo(said.getFirst().points().getFirst())), said.getFirst().ticks(), String.format("%.2f", worst));
    }

    private static boolean resting(List<Vec3> so, Vec3 now) {
        return so.getLast().distanceTo(now) < 1e-4;
    }

    private static double off(Flight.Path path, List<Vec3> real) {
        return real.stream().limit(6).mapToDouble(v -> off(path, v)).max().orElse(9);
    }

    /** How far a point is from the line. An arrow scatters a little and may come down some metres further on, but still along it. */
    private static double off(Flight.Path path, Vec3 at) {
        double best = Double.MAX_VALUE;
        for (int i = 1; i < path.points().size(); i++) {
            Vec3 a = path.points().get(i - 1), ab = path.points().get(i).subtract(a);
            double most = i + 1 < path.points().size() ? 1 : 1 + 6 / Math.max(0.1, ab.length()), t = ab.lengthSqr() == 0 ? 0 : Math.max(0, Math.min(most, at.subtract(a).dot(ab) / ab.lengthSqr()));
            best = Math.min(best, a.add(ab.scale(t)).distanceTo(at));
        }
        return best;
    }

    private static void running(Driver d, TestSingleplayerContext world) {
        hold(d, world, "ender_pearl", 0, -25);
        d.game.getInput().holdKey(o -> o.keyUp);
        d.game.getInput().holdKey(o -> o.keySprint);
        d.game.waitTicks(20);
        Flight.Path said = paths(d).getFirst();
        d.game.getInput().pressMouse(1);
        d.game.getInput().releaseKey(o -> o.keyUp);
        d.game.getInput().releaseKey(o -> o.keySprint);
        // Without your own speed it would land some metres short.
        follow(d, world, "ender_pearl", List.of(said), 0.045);
    }

    private static void crossbow(Driver d, TestSingleplayerContext world) {
        hold(d, world, "crossbow[enchantments={multishot:1}]", 0, -12);
        that(paths(d).isEmpty(), "an empty crossbow has a path");
        d.game.getInput().holdMouse(1);
        d.game.waitTicks(32);
        d.game.getInput().releaseMouse(1);
        d.game.waitTicks(8);
        List<Flight.Path> said = paths(d);
        that(said.size() == 3, "a loaded one has " + said.size() + " paths");
        d.shot("aim-crossbow");
        d.game.getInput().pressMouse(1);
        follow(d, world, "crossbow", said, 0.03);
    }

    private static void target(Driver d, TestSingleplayerContext world) {
        hold(d, world, "snowball", 0, 0);
        world.getServer().runCommand("summon zombie 0.5 -60 8.5 {NoAI:1b,Silent:1b}");
        d.game.waitTicks(10);
        Flight.Path said = paths(d).getFirst();
        that(said.end() instanceof EntityHitResult hit && hit.getEntity().getType() == EntityType.ZOMBIE, "doesn't see the zombie: " + said.end());
        d.shot("aim-target");
    }

    private static void others(Driver d, TestSingleplayerContext world) {
        hold(d, world, "air", 0, -20);
        ServerPlayer vega = Worlds.join(world.getServer(), "Vega");
        world.getServer().runOnServer(s -> {
            vega.teleportTo(s.overworld(), 6, -60, 12, java.util.Set.of(), 90, -40, true);
            ThrownEnderpearl pearl = new ThrownEnderpearl(s.overworld(), vega, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ENDER_PEARL));
            pearl.shootFromRotation(vega, -40, 90, 0, 1.5f, 0);
            s.overworld().addFreshEntity(pearl);
        });
        Vec3 said = null, last = null;
        for (int i = 0; i < 120; i++) {
            d.game.waitTick();
            List<Flight.Path> now = paths(d);
            if (i == 14) {
                that(now.size() == 1, now.size() + " paths for one pearl");
                said = now.getFirst().last();
                d.shot("aim-others");
            }
            Vec3 at = world.getServer().computeOnServer(s -> {
                for (var e : s.overworld().getAllEntities()) if (e instanceof ThrownEnderpearl p) return p.position();
                return null;
            });
            if (at == null && i > 20) break;
            if (at != null) last = at;
        }
        LOG.info("RESULT somebody's pearl: said {}, last seen at {}", said, last);
        // The last place it's seen in is up to a tick before the landing.
        that(said != null && last != null && said.distanceTo(last) < 2.5, "it came down elsewhere");
        // The client hears of the landing a moment later.
        d.game.waitTicks(4);
        that(d.ask(() -> Minecraft.getInstance().level != null) && paths(d).isEmpty(), "the path stays after the landing");
        world.getServer().runOnServer(s -> s.getPlayerList().remove(vega));
    }
}
