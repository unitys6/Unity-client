package unity.test;

import static unity.test.Driver.same;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import java.util.ArrayDeque;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unity.UnityClient;
import unity.events.Events;
import unity.modules.Module;
import unity.modules.movement.AntiAfk;
import unity.modules.world.LightDebug;
import unity.travel.Travel;

/** Being taken somewhere, as a player in survival: round things, over things, through the air and not into the void. */
@SuppressWarnings("UnstableApiUsage")
final class TravelSuite {
    private static final Logger LOG = LoggerFactory.getLogger("unity-test");

    private TravelSuite() {}

    /** What happened on the way, tick by tick. */
    private static final class Trip {
        private final ArrayDeque<String> lines = new ArrayDeque<>();
        private boolean on;
        private int ticks, glided;
        private double top, lowest, fastest, longest;
        private float health;
        private Vec3 last;

        Trip() {
            unity().events.on(Events.Tick.class, e -> tick());
        }

        void begin() {
            lines.clear();
            ticks = glided = 0;
            top = -999;
            lowest = 999;
            fastest = longest = 0;
            health = 99;
            last = null;
            on = true;
        }

        private void tick() {
            if (!on) return;
            LocalPlayer me = UnityClient.mc().player;
            Vec3 at = me.position();
            ticks++;
            if (me.isFallFlying()) glided++;
            top = Math.max(top, at.y);
            lowest = Math.min(lowest, at.y);
            health = Math.min(health, me.getHealth());
            if (last != null) fastest = Math.max(fastest, at.subtract(last).horizontalDistance());
            last = at;
            if (ticks % 5 != 0) return;
            Travel t = Travel.get();
            lines.add(String.format(Locale.ROOT, "%d (%.1f %.1f %.1f) v(%.2f %.2f) look %.0f/%.0f %s%s health %.0f, %s: %s", ticks, at.x, at.y, at.z, me.getDeltaMovement().horizontalDistance(), me.getDeltaMovement().y, me.getYRot(), me.getXRot(),
                me.isFallFlying() ? "gliding" : me.onGround() ? "standing" : "in the air", me.horizontalCollision ? " bumping" : "", me.getHealth(), t.state(), t.reason()));
            if (lines.size() > 700) lines.removeFirst();
        }
    }

    static void run(Driver d) {
        Trip trip = d.ask(Trip::new);
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            run(world, "gamemode survival Player0", "difficulty peaceful", "gamerule fall_damage true");
            d.check("walks round a wall and up stairs", () -> stairs(d, world, trip));
            d.check("not over a gap to the void, but over a bridge", () -> gap(d, world, trip));
            d.check("swims, and climbs a ladder", () -> wet(d, world, trip));
            d.check("your own key takes over, a menu doesn't stop it, typing does", () -> keys(d, world, trip));
            d.check("one module at a time", () -> owners(d, world));
            d.check("flies 300 blocks and lands softly", () -> fly(d, world, trip));
            d.check("lands before the rockets run out", () -> few(d, world, trip));
        }
        try (TestSingleplayerContext world = Worlds.normal(d, "20261227")) {
            world.getClientWorld().waitForChunksRender(4800);
            run(world, "gamemode survival Player0", "difficulty peaceful", "time set day");
            d.check("walks through real land", () -> land(d, world, trip, Travel.Way.WALK, 140));
            d.check("flies over real land", () -> land(d, world, trip, Travel.Way.AUTO, 420));
            d.check("turns back over the void of the end", () -> end(d, world, trip));
            d.check("through the nether", () -> nether(d, world, trip));
        }
    }

    private static void run(TestSingleplayerContext world, String... commands) {
        for (String c : commands) world.getServer().runCommand(c);
    }

    private static Module me() {
        return unity().modules.get(LightDebug.class);
    }

    private static Travel.State state() {
        return Travel.get().state();
    }

    /** Goes somewhere and waits until it's over. */
    private static void go(Driver d, Trip trip, BlockPos to, int within, Travel.Way way, int ticks) {
        d.game.waitTicks(10);
        d.tell(trip::begin);
        that(d.ask(() -> Travel.get().go(me(), to, within, way)), "it doesn't go");
        try {
            d.until("the end of the way", ticks, () -> !Travel.get().travelling());
        } finally {
            d.tell(() -> {
                trip.on = false;
                if (Travel.get().travelling()) trip.lines.forEach(l -> LOG.info("TRIP {}", l));
                LOG.info("MEASURE trip {} ticks, gliding {}, y {} to {}, fastest {}, least health {}: {} ({})", trip.ticks, trip.glided, trip.lowest, trip.top, trip.fastest, trip.health, state(), Travel.get().reason());
            });
        }
    }

    /** The whole trip goes to the log when something about it isn't right. */
    private static void good(Driver d, Trip trip, boolean fine, String otherwise) {
        if (fine) return;
        d.tell(() -> trip.lines.forEach(l -> LOG.info("TRIP {}", l)));
        throw new AssertionError(otherwise + ", " + d.ask(() -> state() + " " + Travel.get().reason() + " at " + UnityClient.mc().player.position()));
    }

    private static void arrived(Driver d, Trip trip, BlockPos to, int within) {
        good(d, trip, d.ask(() -> state() == Travel.State.ARRIVED), "not there");
        good(d, trip, d.ask(() -> Math.sqrt(UnityClient.mc().player.blockPosition().distSqr(to))) <= within + 1.01, "says it's there, but");
        good(d, trip, trip.health > 17.9, "hurt on the way: " + trip.health);
        d.tell(() -> {
            var o = UnityClient.mc().options;
            that(!o.keyUp.isDown() && !o.keyDown.isDown() && !o.keyLeft.isDown() && !o.keyRight.isDown() && !o.keyJump.isDown() && !o.keyShift.isDown() && !o.keyUse.isDown(), "a key is still held");
        });
    }

    private static void heal(TestSingleplayerContext world) {
        run(world, "effect give Player0 instant_health 1 5 true", "effect give Player0 saturation 1 5 true", "clear Player0");
    }

    // ------------------------------------------------------------ on foot

    private static void stairs(Driver d, TestSingleplayerContext world, Trip trip) {
        run(world, "tp Player0 0.5 -60 0.5 -90 0", "fill 8 -60 -9 8 -57 9 stone", "fill 20 -60 -3 26 -58 3 stone", "fill 18 -60 0 19 -60 0 stone", "setblock 19 -59 0 stone",
            "setblock 17 -60 0 oak_stairs[facing=east]", "setblock 18 -59 0 oak_stairs[facing=east]", "setblock 19 -58 0 oak_stairs[facing=east]", "setblock 12 -60 0 fire", "fill 11 -62 -2 13 -62 -2 stone", "fill 11 -61 -2 13 -61 -2 lava");
        BlockPos to = new BlockPos(23, -57, 0);
        go(d, trip, to, 0, Travel.Way.WALK, 600);
        arrived(d, trip, to, 0);
        d.shot("travel-stairs");
        // And down again, over the edge of the platform.
        go(d, trip, new BlockPos(23, -60, 10), 1, Travel.Way.WALK, 400);
        arrived(d, trip, new BlockPos(23, -60, 10), 1);
    }

    private static void gap(Driver d, TestSingleplayerContext world, Trip trip) {
        run(world, "tp Player0 200.5 -50 0.5 -90 0");
        d.game.waitTicks(30);
        run(world, "fill 188 -64 -14 226 -58 14 air", "fill 197 -61 -3 203 -61 3 stone", "fill 208 -61 -3 214 -61 3 stone", "tp Player0 200.5 -60 0.5 -90 0");
        heal(world);
        BlockPos to = new BlockPos(211, -60, 0);
        go(d, trip, to, 0, Travel.Way.WALK, 400);
        good(d, trip, d.ask(() -> state() == Travel.State.STUCK) && trip.lowest > -60.1, "a gap it can't cross");
        LOG.info("MEASURE gap: {}", d.ask(() -> Travel.get().reason()));
        run(world, "fill 204 -61 2 207 -61 2 stone");
        go(d, trip, to, 0, Travel.Way.WALK, 600);
        arrived(d, trip, to, 0);
        good(d, trip, trip.lowest > -60.1, "fell off the bridge");
    }

    private static void wet(Driver d, TestSingleplayerContext world, Trip trip) {
        run(world, "tp Player0 0.5 -60 60.5 -90 0");
        d.game.waitTicks(20);
        run(world, "fill 5 -63 40 14 -61 80 water", "fill 22 -60 40 22 -55 80 stone", "fill 23 -60 40 30 -55 80 stone", "fill 21 -60 60 21 -55 60 ladder[facing=west]", "fill -5 -60 40 -5 -55 80 stone", "fill -5 -60 40 30 -55 40 stone", "fill -5 -60 80 30 -55 80 stone");
        BlockPos to = new BlockPos(26, -54, 60);
        go(d, trip, to, 0, Travel.Way.WALK, 900);
        arrived(d, trip, to, 0);
    }

    private static void keys(Driver d, TestSingleplayerContext world, Trip trip) {
        heal(world);
        run(world, "tp Player0 0.5 -60 -40.5 -90 0");
        d.game.waitTicks(10);
        BlockPos to = new BlockPos(60, -60, -40);
        that(d.ask(() -> Travel.get().go(me(), to, 1, Travel.Way.WALK)), "it doesn't go");
        d.until("walking", 100, () -> state() == Travel.State.MOVING && UnityClient.mc().player.getX() > 4);
        that(d.ask(() -> Travel.get().path().size()) > 5, "nothing to draw");
        d.shot("travel-walking");
        // Behind a menu it goes on. While you type it waits.
        d.open("overview");
        double x = d.ask(() -> UnityClient.mc().player.getX());
        d.game.waitTicks(10);
        that(d.ask(() -> UnityClient.mc().player.getX()) - x > 1, "stops behind the menu: " + d.ask(() -> Travel.get().reason()));
        d.close();
        d.tell(() -> UnityClient.mc().setScreen(new net.minecraft.client.gui.screens.ChatScreen("", false)));
        d.game.waitTicks(15);
        double typing = d.ask(() -> UnityClient.mc().player.getX());
        d.game.waitTicks(10);
        that(Math.abs(d.ask(() -> UnityClient.mc().player.getX()) - typing) < 0.5, "walks on while you type");
        d.close();
        d.until("walking again", 60, () -> UnityClient.mc().player.getX() > typing + 3);
        d.game.getInput().holdKeyFor(o -> o.keyLeft, 5);
        d.game.waitTicks(3);
        same(Travel.State.IDLE, d.ask(TravelSuite::state), "after your own key");
        same("You took over", d.ask(() -> Travel.get().reason()), "reason");
        double after = d.ask(() -> UnityClient.mc().player.getX());
        d.game.waitTicks(20);
        that(Math.abs(d.ask(() -> UnityClient.mc().player.getX()) - after) < 1, "still walking");
    }

    private static void owners(Driver d, TestSingleplayerContext world) {
        BlockPos to = new BlockPos(30, -60, -45), other = new BlockPos(0, -60, -45);
        d.tell(() -> {
            Module second = unity().modules.get(AntiAfk.class);
            that(Travel.get().go(me(), to, 1, Travel.Way.WALK), "it doesn't go");
            that(!Travel.get().go(second, other, 1, Travel.Way.WALK), "two at once");
            Travel.get().stop(second);
            that(Travel.get().travelling() && Travel.get().owner() == me() && Travel.get().target().equals(to), "stopped by another");
            Travel.get().stop(me());
            same(Travel.State.IDLE, state(), "after stopping");
            that(Travel.get().go(second, other, 1, Travel.Way.WALK), "not free again");
            Travel.get().stop(second);
        });
    }

    // ------------------------------------------------------------ in the air

    private static void equip(TestSingleplayerContext world, int rockets) {
        heal(world);
        run(world, "item replace entity Player0 armor.chest with elytra", "item replace entity Player0 hotbar.4 with firework_rocket[fireworks={flight_duration:1}] " + rockets, "item replace entity Player0 hotbar.0 with stone_sword");
    }

    /** The ground around has arrived. Waiting for it to be drawn too takes forever at times. */
    private static void ground(Driver d) {
        d.until("the ground around", 4000, () -> {
            var me = UnityClient.mc().player.chunkPosition();
            for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) if (!UnityClient.mc().level.getChunkSource().hasChunk(me.x + x, me.z + z)) return false;
            return true;
        });
        d.game.waitTicks(10);
    }

    private static int rockets() {
        int n = 0;
        for (int i = 0; i < 9; i++) if (UnityClient.mc().player.getInventory().getItem(i).is(net.minecraft.world.item.Items.FIREWORK_ROCKET)) n += UnityClient.mc().player.getInventory().getItem(i).getCount();
        return n;
    }

    private static void fly(Driver d, TestSingleplayerContext world, Trip trip) {
        run(world, "tp Player0 0.5 -60 200.5 -90 0", "gamerule random_tick_speed 0", "forceload add 150 190 160 215");
        d.game.waitTicks(20);
        // A tower across the way.
        run(world, "fill 150 -60 190 156 0 212 stone");
        equip(world, 32);
        BlockPos to = new BlockPos(300, -60, 230);
        go(d, trip, to, 3, Travel.Way.AUTO, 2400);
        LOG.info("MEASURE flight: {} rockets, elytra worn by {}", 32 - d.ask(TravelSuite::rockets), d.ask(() -> UnityClient.mc().player.getItemBySlot(EquipmentSlot.CHEST).getDamageValue()));
        arrived(d, trip, to, 3);
        good(d, trip, trip.glided > 80, "it didn't fly");
        same(0, d.ask(() -> UnityClient.mc().player.getInventory().getSelectedSlot()), "slot in hand");
    }

    private static void few(Driver d, TestSingleplayerContext world, Trip trip) {
        run(world, "tp Player0 0.5 -60 300.5 -90 0");
        equip(world, 3);
        go(d, trip, new BlockPos(2000, -60, 300), 3, Travel.Way.FLY, 2400);
        good(d, trip, d.ask(() -> state() == Travel.State.STUCK && UnityClient.mc().player.onGround()) && trip.health > 17.9, "not down softly");
        that(d.ask(() -> Travel.get().reason()).contains("rockets"), "says " + d.ask(() -> Travel.get().reason()));
        // Stopping up there brings you down first.
        equip(world, 16);
        d.game.waitTicks(10);
        d.tell(trip::begin);
        that(d.ask(() -> Travel.get().go(me(), new BlockPos(2000, -60, 300), 3, Travel.Way.FLY)), "it doesn't go");
        d.until("flying", 300, () -> UnityClient.mc().player.isFallFlying() && UnityClient.mc().player.getY() > -45);
        d.shot("travel-flying");
        d.tell(() -> Travel.get().stop(me()));
        d.until("down again", 600, () -> state() == Travel.State.IDLE);
        good(d, trip, d.ask(() -> UnityClient.mc().player.onGround()) && trip.health > 17.9, "not down softly");
        // On foot there's nothing to fly with.
        heal(world);
        d.game.waitTicks(5);
        that(d.ask(() -> Travel.get().go(me(), new BlockPos(2000, -60, 300), 3, Travel.Way.FLY)), "it doesn't go");
        d.until("no elytra", 40, () -> state() == Travel.State.STUCK);
        LOG.info("MEASURE without an elytra: {}", d.ask(() -> Travel.get().reason()));
    }

    private static void land(Driver d, TestSingleplayerContext world, Trip trip, Travel.Way way, int far) {
        if (way == Travel.Way.WALK) heal(world);
        else equip(world, 64);
        ground(d);
        int[] to = world.getServer().computeOnServer(s -> {
            var p = s.getPlayerList().getPlayers().getFirst();
            // Somewhere dry.
            for (int turn = 0; turn < 32; turn++) {
                int x = p.getBlockX() + (int) (Math.cos(turn * Math.PI / 16) * far), z = p.getBlockZ() + (int) (Math.sin(turn * Math.PI / 16) * far);
                var chunk = s.overworld().getChunk(x >> 4, z >> 4);
                int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15) + 1;
                if (chunk.getBlockState(new BlockPos(x, y - 1, z)).getFluidState().isEmpty()) return new int[] {x, y, z};
            }
            throw new AssertionError("no land");
        });
        BlockPos target = new BlockPos(to[0], to[1], to[2]);
        go(d, trip, target, 4, way, way == Travel.Way.WALK ? 2400 : 3600);
        arrived(d, trip, target, 4);
        d.shot("travel-land-" + way.name().toLowerCase(Locale.ROOT));
    }

    private static void end(Driver d, TestSingleplayerContext world, Trip trip) {
        equip(world, 10);
        run(world, "execute in minecraft:the_end run tp Player0 60.5 70 0.5 -90 0", "effect give Player0 slow_falling 5 0 true");
        d.until("the end", 200, () -> UnityClient.mc().level.dimension() == net.minecraft.world.level.Level.END && UnityClient.mc().player.onGround());
        ground(d);
        run(world, "kill @e[type=ender_dragon]", "effect clear Player0");
        go(d, trip, new BlockPos(1200, 60, 0), 16, Travel.Way.FLY, 3600);
        good(d, trip, d.ask(() -> state() == Travel.State.STUCK && UnityClient.mc().player.onGround()) && trip.health > 17.9, "not back on solid ground");
        LOG.info("MEASURE end: {} rockets left", d.ask(TravelSuite::rockets));
    }

    private static void nether(Driver d, TestSingleplayerContext world, Trip trip) {
        equip(world, 64);
        int[] at = world.getServer().computeOnServer(s -> {
            var level = s.getLevel(net.minecraft.world.level.Level.NETHER);
            // An open place over solid ground, well away from the start of the world.
            for (int i = 0; i < 400; i++) {
                int x = i % 20 * 24 - 240, z = i / 20 * 24 - 240;
                for (int y = 40; y < 90; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (!level.getBlockState(p.below()).isSolidRender() || level.getBlockState(p.below()).is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)) continue;
                    boolean open = true;
                    for (int up = 0; up < 16 && open; up++) for (int side = -2; side <= 2 && open; side++) open = level.getBlockState(p.offset(side, up, 0)).isAir() && level.getBlockState(p.offset(0, up, side)).isAir();
                    if (open) return new int[] {x, y, z};
                }
            }
            throw new AssertionError("no room in the nether");
        });
        run(world, "execute in minecraft:the_nether run tp Player0 " + (at[0] + 0.5) + " " + at[1] + " " + (at[2] + 0.5));
        d.until("the nether", 200, () -> UnityClient.mc().level.dimension() == net.minecraft.world.level.Level.NETHER && UnityClient.mc().player.onGround());
        ground(d);
        d.game.waitTicks(40);
        // It may not be possible there; what matters is that it ends well.
        go(d, trip, new BlockPos(at[0] + 200, at[1], at[2] + 60), 12, Travel.Way.FLY, 3600);
        good(d, trip, trip.health > 0 && d.ask(() -> UnityClient.mc().player.isAlive() && !UnityClient.mc().player.isInLava()), "it didn't survive the nether");
        LOG.info("MEASURE nether: {} blocks left, least health {}", d.ask(() -> Math.round(Math.sqrt(UnityClient.mc().player.blockPosition().distSqr(Travel.get().target())))), trip.health);
    }
}
