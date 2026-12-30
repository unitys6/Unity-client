package unity.test;

import static unity.test.Driver.same;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import java.util.ArrayDeque;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unity.UnityClient;
import unity.events.Events;
import unity.modules.movement.AutoFly;
import unity.modules.movement.ElytraHud;
import unity.setting.*;
import unity.travel.Pace;
import unity.travel.Rockets;
import unity.travel.Travel;

/** Auto Elytra Fly, as a player in survival who can fall to death. */
@SuppressWarnings("UnstableApiUsage")
final class FlySuite {
    private static final Logger LOG = LoggerFactory.getLogger("unity-test");
    private static final String ID = "auto-elytra-fly";

    private FlySuite() {}

    /** What the flight was like since {@link #begin}. */
    private static final class Log {
        private final ArrayDeque<String> lines = new ArrayDeque<>();
        private boolean on;
        private int ticks, glided, bumps, first;
        private double top, lowest, flown, x, z;
        private float health;

        Log() {
            unity().events.on(Events.Tick.class, e -> tick());
        }

        void begin() {
            lines.clear();
            ticks = glided = bumps = 0;
            top = -999;
            lowest = 9999;
            flown = 0;
            health = 99;
            x = me().getX();
            z = me().getZ();
            first = Rockets.carried();
            on = true;
        }

        private void tick() {
            if (!on) return;
            LocalPlayer me = me();
            ticks++;
            if (me.isFallFlying()) glided++;
            if (me.horizontalCollision) bumps++;
            top = Math.max(top, me.getY());
            lowest = Math.min(lowest, me.getY());
            health = Math.min(health, me.getHealth());
            flown += Math.hypot(me.getX() - x, me.getZ() - z);
            x = me.getX();
            z = me.getZ();
            if (ticks % 5 != 0) return;
            lines.add(String.format(Locale.ROOT, "%d (%.1f %.1f %.1f) v(%.2f %.2f) look %.0f/%.0f %s%s health %.0f rockets %d wear %d, %s: %s", ticks, me.getX(), me.getY(), me.getZ(), me.getDeltaMovement().horizontalDistance(), me.getDeltaMovement().y, me.getYRot(), me.getXRot(),
                me.isFallFlying() ? "gliding" : me.onGround() ? "standing" : "in the air", me.horizontalCollision ? " bumping" : "", me.getHealth(), Rockets.carried(), Rockets.wear(), Travel.get().state(), Travel.get().reason()));
            if (lines.size() > 900) lines.removeFirst();
        }

        String sum() {
            return String.format(Locale.ROOT, "%d ticks, %.0f blocks at %.1f a second, y %.1f to %.1f, %d rockets, %d bumps, least health %.0f", ticks, flown, flown / Math.max(1, ticks) * 20, lowest, top, first - Rockets.carried(), bumps, health);
        }
    }

    private static LocalPlayer me() {
        return UnityClient.mc().player;
    }

    private static AutoFly fly() {
        return unity().modules.get(AutoFly.class);
    }

    static void run(Driver d) {
        Log log = d.ask(Log::new);
        d.enable("elytra-hud");
        if (Driver.wants("flat:")) try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            run(world, "gamemode survival Player0", "difficulty peaceful", "gamerule fall_damage true", "gamerule random_tick_speed 0", "time set noon");
            d.check("flat: takes off and keeps its height", () -> holds(d, world, log));
            d.check("flat: the line shows where it will fly, and turns are smooth between ticks", () -> line(d, world, log));
            d.check("flat: the line shows where you get to when you steer yourself", () -> yourself(d, world, log));
            d.check("flat: steers with the mouse and the keys", () -> steers(d, world, log));
            d.check("flat: off in the air gives you control, or lands", () -> off(d, world, log));
            d.check("flat: flies in waves without rockets", () -> waves(d, world, log));
            d.check("flat: changes a worn elytra and fetches rockets", () -> supplies(d, world, log));
            d.check("flat: lands before the elytra is worn out", () -> worn(d, world, log));
            d.check("flat: to coordinates and to a waypoint", () -> places(d, world, log));
            d.check("flat: circles over a find", () -> finds(d, world, log));
            d.check("flat: says why it can't", () -> cant(d, world));
        }
        if (Driver.wants("hills:")) try (TestSingleplayerContext world = Worlds.normal(d, "20261227")) {
            world.getClientWorld().waitForChunksRender(4800);
            run(world, "gamemode survival Player0", "difficulty peaceful", "time set noon", "gamerule fall_damage true");
            d.check("hills: over mountains higher than it flies", () -> hills(d, world, log));
        }
        d.disable(ID, "elytra-hud");
    }

    private static void run(TestSingleplayerContext world, String... commands) {
        for (String c : commands) world.getServer().runCommand(c);
    }

    private static void defaults(Driver d) {
        d.disable(ID);
        d.tell(() -> fly().resetSettings());
    }

    private static void equip(TestSingleplayerContext world, int rockets, String elytra) {
        run(world, "effect give Player0 instant_health 1 5 true", "effect give Player0 saturation 1 5 true", "clear Player0", "item replace entity Player0 armor.chest with " + elytra);
        if (rockets > 0) run(world, "item replace entity Player0 hotbar.4 with firework_rocket[fireworks={flight_duration:1}] " + rockets);
        run(world, "item replace entity Player0 hotbar.0 with stone_sword");
    }

    private static void ground(Driver d) {
        d.until("the ground around", 600, () -> {
            var at = me().chunkPosition();
            for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) if (!UnityClient.mc().level.getChunkSource().hasChunk(at.x + x, at.z + z)) return false;
            return true;
        });
        d.game.waitTicks(10);
    }

    private static void good(Driver d, Log log, boolean fine, String otherwise) {
        if (fine) return;
        d.tell(() -> log.lines.forEach(l -> LOG.info("TRIP {}", l)));
        throw new AssertionError(otherwise + ": " + d.ask(log::sum) + "; " + d.ask(() -> Travel.get().state() + " " + Travel.get().reason() + " at " + me().position() + ", status " + fly().status()));
    }

    /** Puts you in the air, gliding. */
    private static void drop(Driver d, TestSingleplayerContext world, int x, int y, int z) {
        run(world, "tp Player0 " + x + ".5 " + y + " " + z + ".5 -90 0");
        d.until("falling there", 100, () -> me().getY() > y - 30 && me().getY() < y && Math.abs(me().getX() - x) < 40 && !me().onGround() && me().getDeltaMovement().y < -0.1);
        for (int i = 0; i < 8 && !d.ask(() -> me().isFallFlying()); i++) {
            d.game.getInput().holdKeyFor(o -> o.keyJump, 2);
            d.game.waitTicks(2);
        }
        that(d.ask(() -> me().isFallFlying()), "doesn't glide");
    }

    private static void down(Driver d, TestSingleplayerContext world) {
        d.disable(ID);
        run(world, "effect give Player0 slow_falling 30 0 true", "tp Player0 0.5 -60 0.5 -90 0");
        d.until("standing", 200, () -> me().onGround());
        run(world, "effect clear Player0");
        d.game.waitTicks(5);
    }

    // ------------------------------------------------------------

    private static void holds(Driver d, TestSingleplayerContext world, Log log) {
        defaults(d);
        run(world, "tp Player0 0.5 -60 0.5 -90 0");
        equip(world, 64, "elytra");
        ground(d);
        d.set(ID, "Set height", (NumberSetting s) -> s.set(100.0));
        for (Pace pace : new Pace[] {Pace.NORMAL, Pace.SAVE_ROCKETS, Pace.FAST}) {
            d.set(ID, "Rockets", (ModeSetting<Pace> s) -> s.set(pace));
            if (pace == Pace.NORMAL) {
                d.tell(log::begin);
                d.enable(ID);
                d.until("the height", 1200, () -> me().getY() > 98);
                good(d, log, d.ask(() -> log.health) > 19, "hurt taking off");
                LOG.info("MEASURE climb: {}", d.ask(log::sum));
                d.game.waitTicks(40);
            }
            d.tell(log::begin);
            d.game.waitTicks(500);
            LOG.info("MEASURE {} level: {}", pace, d.ask(log::sum));
            good(d, log, d.ask(() -> log.lowest > 94 && log.top < 106), "doesn't keep its height");
            good(d, log, d.ask(() -> log.glided == log.ticks && log.flown > 400), "doesn't fly on");
            good(d, log, d.ask(() -> Math.abs(me().getZ()) < 6), "not straight on");
            if (pace == Pace.NORMAL) {
                d.shot("fly-level");
                double range = d.ask(() -> unity().modules.get(ElytraHud.class).range());
                LOG.info("MEASURE range {}, {} rockets used", range, d.ask(() -> unity().modules.get(ElytraHud.class).spent()));
                that(range > 1500 && range < 14_000, "range " + range);
            }
        }
        same("Y 100", d.ask(() -> fly().status()), "status");
        same(0, d.ask(() -> { var o = UnityClient.mc().options; return o.keyUp.isDown() || o.keyShift.isDown() ? 1 : 0; }), "keys held");
    }

    /** How far it passes from the place where the arrow was. */
    private static double missed(Driver d, int points) {
        java.util.List<net.minecraft.world.phys.Vec3> way = d.ask(() -> Travel.get().flight(points));
        same(points, way.size(), "points of the way");
        net.minecraft.world.phys.Vec3 end = way.getLast();
        double least = 999;
        for (int i = 0; i < 110; i++) {
            d.game.waitTick();
            least = Math.min(least, d.ask(() -> me().position()).distanceTo(end));
        }
        return least;
    }

    private static void line(Driver d, TestSingleplayerContext world, Log log) {
        defaults(d);
        down(d, world);
        equip(world, 64, "elytra");
        ground(d);
        d.set(ID, "Set height", (NumberSetting s) -> s.set(40.0));
        d.enable(ID);
        d.until("up there", 900, () -> me().getY() > 38);
        d.game.waitTicks(60);
        that(d.ask(() -> hud().line().shown()) > 0.95, "no line");
        double level = missed(d, 37);
        d.shot("line-ahead");
        // A quarter to the right: it bends that way before you're round.
        d.game.getInput().holdKeyFor(o -> o.keyRight, 22);
        double[] steps = new double[3];
        d.tell(() -> {
            float from = me().getViewYRot(0), mid = me().getViewYRot(0.5f), to = me().getViewYRot(1);
            steps[0] = Mth.wrapDegrees(to - from);
            steps[1] = Mth.wrapDegrees(mid - from);
            steps[2] = Mth.wrapDegrees(to - me().getYRot());
        });
        LOG.info("MEASURE a turn of {} in a tick is at {} halfway", steps[0], steps[1]);
        that(Math.abs(steps[0]) > 0.5 && Math.abs(steps[1] - steps[0] / 2) < 0.01 && Math.abs(steps[2]) < 1e-4, "between ticks: " + java.util.Arrays.toString(steps));
        d.shot("line-turn");
        double bent = missed(d, 30);
        d.set(ID, "Set height", (NumberSetting s) -> s.set(70.0));
        d.tell(() -> UnityClient.mc().options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK));
        d.game.getInput().holdKeyFor(o -> o.keyLeft, 22);
        d.shot("line-behind");
        d.game.waitTicks(20);
        d.shot("line-climb");
        d.tell(() -> UnityClient.mc().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
        LOG.info("MEASURE it passes {} from the ring in level flight, {} after a turn", level, bent);
        that(level < 6 && bent < 12, "it doesn't fly where the ring is: " + level + " and " + bent);
        d.disable(ID);
        d.<BoolSetting>set("elytra-hud", "When you steer", s -> s.set(false));
        d.until("the line gone", 60, () -> hud().line().shown() < 0.02);
        d.<BoolSetting>set("elytra-hud", "When you steer", s -> s.reset());
    }

    private static ElytraHud hud() {
        return unity().modules.get(ElytraHud.class);
    }

    /** Gliding by hand, straight ahead and a little down: the line has to end where you get to. */
    private static void yourself(Driver d, TestSingleplayerContext world, Log log) {
        defaults(d);
        d.disable(ID);
        down(d, world);
        equip(world, 0, "elytra");
        ground(d);
        double[] off = new double[2];
        int turn = 0;
        for (float pitch : new float[] {8, -4}) {
            run(world, "tp Player0 0.5 120 0.5 -30 " + pitch);
            d.game.waitTicks(3);
            d.game.getInput().holdKeyFor(o -> o.keyJump, 2);
            d.until("gliding", 40, () -> me().isFallFlying());
            d.game.waitTicks(30);
            that(d.ask(() -> hud().line().shown()) > 0.9, "no line");
            var end = d.ask(() -> hud().line().goal(me().position()));
            double least = 999;
            for (int i = 0; i < 120; i++) {
                d.game.waitTick();
                least = Math.min(least, d.ask(() -> me().position()).distanceTo(end));
            }
            off[turn++] = least;
            d.shot("line-by-hand-" + turn);
        }
        d.tell(() -> UnityClient.mc().options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK));
        d.game.waitTicks(4);
        d.shot("line-by-hand-behind");
        d.tell(() -> UnityClient.mc().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
        LOG.info("MEASURE by hand you pass {} and {} from the ring", off[0], off[1]);
        that(off[0] < 4 && off[1] < 6, "you don't get to where the ring is: " + off[0] + " and " + off[1]);
        down(d, world);
    }

    private static void steers(Driver d, TestSingleplayerContext world, Log log) {
        defaults(d);
        down(d, world);
        equip(world, 64, "elytra");
        ground(d);
        d.set(ID, "Set height", (NumberSetting s) -> s.set(40.0));
        d.enable(ID);
        d.until("up there", 900, () -> me().getY() > 38);
        d.game.waitTicks(20);
        // The real mouse, moved in the game's window.
        double before = d.ask(() -> fly().course());
        for (int i = 0; i < 20; i++) {
            d.game.getInput().moveCursor(30, 0);
            d.game.waitTick();
        }
        d.game.waitTicks(60);
        double turned = Mth.wrapDegrees(d.ask(() -> fly().course()) - before);
        LOG.info("MEASURE the mouse turned it by {}", turned);
        good(d, log, Math.abs(turned) > 20, "the mouse doesn't turn it");
        good(d, log, d.ask(() -> Math.abs(Mth.wrapDegrees(me().getYRot() - (float) fly().course())) < 8), "doesn't look where it flies");
        // It stays there.
        double kept = d.ask(() -> fly().course());
        d.game.waitTicks(60);
        that(Math.abs(Mth.wrapDegrees(d.ask(() -> fly().course()) - kept)) < 3, "turns on by itself, by " + Mth.wrapDegrees(d.ask(() -> fly().course()) - kept));
        d.game.getInput().holdKeyFor(o -> o.keyRight, 15);
        d.game.waitTicks(3);
        double right = Mth.wrapDegrees(d.ask(() -> fly().course()) - kept);
        LOG.info("MEASURE D for 15 ticks turned it by {}", right);
        that(right > 40 && right < 80, "D turns it by " + right);
        d.game.getInput().holdKeyFor(o -> o.keyJump, 30);
        d.game.waitTicks(2);
        double hold = d.ask(() -> fly().hold());
        that(hold > 65 && hold < 75, "Space goes to " + hold);
        d.until("higher", 200, () -> me().getY() > hold - 3);
        d.game.getInput().holdKeyFor(o -> o.keyShift, 40);
        d.game.waitTicks(2);
        double lower = d.ask(() -> fly().hold());
        that(lower < hold - 35, "Shift goes to " + lower);
        d.until("lower", 300, () -> me().getY() < lower + 4);
        good(d, log, d.ask(() -> me().isFallFlying() && me().getHealth() > 19), "not flying any more");
    }

    private static void off(Driver d, TestSingleplayerContext world, Log log) {
        good(d, log, d.ask(() -> me().isFallFlying()), "isn't flying");
        d.disable(ID);
        d.game.waitTicks(2);
        that(d.ask(() -> !Travel.get().travelling() && me().isFallFlying()), "still flies by itself, or stopped gliding");
        float look = d.ask(() -> me().getYRot());
        d.game.waitTicks(10);
        same(look, d.ask(() -> me().getYRot()), "it still turns you");
        // On again in the air goes on from there, at the height it's at.
        d.set(ID, "Height", (ModeSetting<AutoFly.Height> s) -> s.set(AutoFly.Height.WHERE_I_AM));
        d.set(ID, "Switched off", (ModeSetting<AutoFly.Off> s) -> s.set(AutoFly.Off.LAND));
        double y = d.ask(() -> me().getY());
        d.enable(ID);
        d.game.waitTicks(3);
        that(Math.abs(d.ask(() -> fly().hold()) - y) < 3, "keeps " + d.ask(() -> fly().hold()) + " instead of " + y);
        d.game.waitTicks(100);
        that(Math.abs(d.ask(() -> me().getY()) - y) < 8, "at " + d.ask(() -> me().getY()) + " instead of " + y);
        d.tell(log::begin);
        d.disable(ID);
        d.until("down", 900, () -> me().onGround() && !Travel.get().travelling());
        good(d, log, d.ask(() -> log.health) > 19, "hurt landing");
        LOG.info("MEASURE landed: {}", d.ask(log::sum));
    }

    private static void waves(Driver d, TestSingleplayerContext world, Log log) {
        defaults(d);
        down(d, world);
        equip(world, 0, "elytra");
        d.set(ID, "Set height", (NumberSetting s) -> s.set(150.0));
        d.set(ID, "Rockets", (ModeSetting<Pace> s) -> s.set(Pace.NO_ROCKETS));
        drop(d, world, 0, 140, 0);
        d.enable(ID);
        d.game.waitTicks(200);
        d.tell(log::begin);
        d.game.waitTicks(1200);
        LOG.info("MEASURE waves: {}", d.ask(log::sum));
        d.shot("fly-waves");
        good(d, log, d.ask(() -> log.glided == log.ticks && log.lowest > 55 && log.top > 120 && log.top < 170), "waves don't carry it");
        that(d.ask(() -> Travel.get().reason()).contains("ing"), "says " + d.ask(() -> Travel.get().reason()));
    }

    private static void supplies(Driver d, TestSingleplayerContext world, Log log) {
        defaults(d);
        down(d, world);
        equip(world, 6, "elytra[damage=400]");
        run(world, "item replace entity Player0 inventory.5 with elytra", "item replace entity Player0 inventory.12 with firework_rocket 32", "item replace entity Player0 inventory.13 with firework_rocket[fireworks={explosions:[{shape:'star',colors:[I;255]}]}] 64");
        ground(d);
        d.set(ID, "Set height", (NumberSetting s) -> s.set(20.0));
        d.tell(log::begin);
        d.enable(ID);
        // One that's too worn to take off with is changed on the ground, and in the air one that gets there.
        d.until("the other elytra on the ground", 60, () -> me().getItemBySlot(EquipmentSlot.CHEST).getDamageValue() < 5);
        d.until("flying", 200, () -> me().isFallFlying());
        run(world, "item replace entity Player0 armor.chest with elytra[damage=386]", "item replace entity Player0 inventory.6 with elytra[damage=3]");
        d.until("the worn one", 40, () -> me().getItemBySlot(EquipmentSlot.CHEST).getDamageValue() > 380);
        d.until("the third elytra", 60, () -> me().getItemBySlot(EquipmentSlot.CHEST).getDamageValue() < 10);
        good(d, log, d.ask(() -> me().isFallFlying()), "fell when it changed them");
        d.until("rockets from the inventory", 900, () -> Rockets.count() > 8);
        d.game.waitTicks(40);
        good(d, log, d.ask(() -> me().isFallFlying() && log.health > 19), "not flying any more");
        that(d.ask(() -> { for (int i = 0; i < 9; i++) if (me().getInventory().getItem(i).is(net.minecraft.world.item.Items.FIREWORK_ROCKET) && !Rockets.good(me().getInventory().getItem(i))) return false; return true; }), "took rockets that explode");
        that(d.ask(() -> me().getInventory().getItem(0).is(net.minecraft.world.item.Items.STONE_SWORD)), "the sword is gone from its place");
        LOG.info("MEASURE supplies: {}", d.ask(log::sum));
    }

    private static void worn(Driver d, TestSingleplayerContext world, Log log) {
        defaults(d);
        down(d, world);
        equip(world, 32, "elytra[damage=362]");
        ground(d);
        d.set(ID, "Set height", (NumberSetting s) -> s.set(30.0));
        d.tell(log::begin);
        d.enable(ID);
        d.until("flying", 200, () -> me().isFallFlying());
        d.until("off by itself", 2400, () -> !fly().isEnabled());
        good(d, log, d.ask(() -> me().onGround() && log.health > 19 && Rockets.wear() > 0), "not down softly");
        that(d.lastChat().contains("elytra is nearly worn out"), d.lastChat());
        LOG.info("MEASURE worn: {}, {} left", d.ask(log::sum), d.ask(() -> Rockets.wear()));
    }

    private static void places(Driver d, TestSingleplayerContext world, Log log) {
        defaults(d);
        down(d, world);
        equip(world, 64, "elytra");
        ground(d);
        d.set(ID, "Set height", (NumberSetting s) -> s.set(20.0));
        d.set(ID, "Fly to", (ModeSetting<AutoFly.Where> s) -> s.set(AutoFly.Where.COORDINATES));
        d.set(ID, "Coordinates", (TextSetting s) -> s.set("420, 260"));
        d.tell(log::begin);
        d.enable(ID);
        d.until("there", 2400, () -> {
            if (me().tickCount % 40 == 0) LOG.info("going to {} {} {} at {} {}", Travel.get().target(), Travel.get().state(), Travel.get().reason(), me().blockPosition(), me().getYRot());
            return !fly().isEnabled();
        });
        good(d, log, d.ask(() -> Math.hypot(me().getX() - 420, me().getZ() - 260) < 7 && me().onGround() && log.health > 19), "not there");
        LOG.info("MEASURE to coordinates: {}", d.ask(log::sum));
        d.tell(() -> unity().waypoints.add("Fly here", "General", new net.minecraft.core.BlockPos(60, -60, 200), unity().session.dimension(), 0xFF33AAFF));
        d.set(ID, "Fly to", (ModeSetting<AutoFly.Where> s) -> s.set(AutoFly.Where.WAYPOINT));
        d.set(ID, "Waypoint", (TextSetting s) -> s.set("fly HERE"));
        d.tell(log::begin);
        d.enable(ID);
        d.until("at the waypoint", 2400, () -> !fly().isEnabled());
        good(d, log, d.ask(() -> Math.hypot(me().getX() - 60, me().getZ() - 200) < 7 && me().onGround() && log.health > 19), "not at the waypoint");
        d.tell(() -> unity().waypoints.remove(unity().waypoints.find("Fly here")));
    }

    private static void finds(Driver d, TestSingleplayerContext world, Log log) {
        defaults(d);
        down(d, world);
        equip(world, 64, "elytra");
        run(world, "forceload add 240 -20 280 20");
        d.game.waitTicks(20);
        run(world, "fill 256 -60 0 259 -60 1 barrel", "setblock 256 -60 3 ender_chest", "setblock 258 -60 3 enchanting_table", "setblock 257 -60 4 anvil", "setblock 259 -60 4 red_bed", "forceload remove all");
        ground(d);
        d.set(ID, "Set height", (NumberSetting s) -> s.set(10.0));
        d.set(ID, "Circle over finds", (BoolSetting s) -> s.set(true));
        d.tell(log::begin);
        d.enable(ID);
        d.until("a find", 1500, () -> fly().over() != null);
        LOG.info("MEASURE circles over {}", d.ask(() -> fly().over()));
        good(d, log, d.ask(() -> Math.abs(fly().over().x() - 257) < 20 && Math.abs(fly().over().z()) < 20), "something else");
        d.game.waitTicks(300);
        d.tell(log::begin);
        for (int i = 0; i < 6; i++) {
            d.game.waitTicks(50);
            double off = d.ask(() -> Math.hypot(me().getX() - 257, me().getZ() - 1));
            good(d, log, off < 90 && off > 12, "circles " + off + " away");
        }
        d.shot("fly-circle");
        same("circling", d.ask(() -> fly().status()), "status");
        d.tell(() -> fly().goOn());
        d.until("on its way again", 300, () -> Math.hypot(me().getX() - 257, me().getZ() - 1) > 180);
        good(d, log, d.ask(() -> fly().over() == null && me().isFallFlying()), "comes back to the same");
    }

    private static void cant(Driver d, TestSingleplayerContext world) {
        defaults(d);
        down(d, world);
        run(world, "clear Player0");
        d.game.waitTicks(3);
        d.enable(ID);
        d.until("off again", 20, () -> !fly().isEnabled());
        that(d.lastChat().contains("elytra"), d.lastChat());
        equip(world, 0, "elytra");
        d.game.waitTicks(3);
        d.enable(ID);
        d.until("off again", 20, () -> !fly().isEnabled());
        that(d.lastChat().contains("rockets"), d.lastChat());
        d.set(ID, "Fly to", (ModeSetting<AutoFly.Where> s) -> s.set(AutoFly.Where.COORDINATES));
        d.enable(ID);
        d.until("off again", 20, () -> !fly().isEnabled());
        that(d.lastChat().contains("coordinates"), d.lastChat());
        defaults(d);
    }

    private static void hills(Driver d, TestSingleplayerContext world, Log log) {
        defaults(d);
        equip(world, 64, "elytra");
        run(world, "item replace entity Player0 inventory.12 with firework_rocket 64");
        ground(d);
        // Lower than the hills around.
        d.set(ID, "Set height", (NumberSetting s) -> s.set(75.0));
        d.tell(log::begin);
        d.enable(ID);
        d.until("flying", 200, () -> me().isFallFlying());
        for (int i = 0; i < 4; i++) {
            d.game.waitTicks(400);
            good(d, log, d.ask(() -> fly().isEnabled() && log.health > 19), "didn't get over it");
            if (i == 1) d.shot("fly-hills");
        }
        LOG.info("MEASURE hills: {}", d.ask(log::sum));
        good(d, log, d.ask(() -> log.flown > 1200 && log.bumps < 5), "bumps into things");
        d.set(ID, "Switched off", (ModeSetting<AutoFly.Off> s) -> s.set(AutoFly.Off.LAND));
        d.disable(ID);
        d.until("down", 1200, () -> !Travel.get().travelling());
        good(d, log, d.ask(() -> log.health > 17), "hurt landing");
    }
}
