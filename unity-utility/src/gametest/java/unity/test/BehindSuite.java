package unity.test;

import static unity.test.Driver.LOG;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import unity.UnityClient;
import unity.gui.clickgui.UnityScreen;
import unity.hud.editor.HudEditorScreen;
import unity.modules.exploration.BaseHunter;
import unity.modules.exploration.DigDown;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;
import unity.travel.Travel;

/** Searching goes on behind Unity's menu, the HUD editor and the chat, and in long ways instead of circles. */
@SuppressWarnings("UnstableApiUsage")
final class BehindSuite {
    private BehindSuite() {}

    private static LocalPlayer me() {
        return UnityClient.mc().player;
    }

    private static void run(TestSingleplayerContext world, String... commands) {
        for (String c : commands) world.getServer().runCommand(c);
    }

    static void run(Driver d) {
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            run(world, "gamemode survival Player0", "difficulty peaceful", "time set noon", "gamerule spawn_mobs false", "forceload add 0 0 47 47");
            for (int y = -60; y < 20; y += 25) run(world, "fill 0 " + y + " 0 31 " + Math.min(20, y + 24) + " 31 stone");
            // On a server the pause menu stops nothing. Here only once others could join.
            world.getServer().runOnServer(s -> s.publishServer(null, true, 25597));
            d.game.waitTicks(40);
            d.check("behind: walks on while the menu is open", () -> walks(d, world));
            d.check("behind: digs down while the menu is open", () -> digs(d, world));
            d.check("behind: eats in the pause menu, and not while you type", () -> eats(d, world));
            d.check("behind: armor and totems in the menu, which comes back", () -> wears(d, world));
            d.check("behind: flies long ways while the menu is open, not in circles", () -> flies(d, world));
        }
    }

    private static void hunter(Driver d, Travel.Way way) {
        d.disable("base-hunter");
        d.tell(() -> d.module("base-hunter").resetSettings());
        d.<ModeSetting<Travel.Way>>set("base-hunter", "Way", s -> s.set(way));
    }

    private static double[] at(Driver d) {
        return d.ask(() -> new double[] {me().getX(), me().getZ()});
    }

    private static double moved(Driver d, double[] from) {
        double[] now = at(d);
        return Math.hypot(now[0] - from[0], now[1] - from[1]);
    }

    private static void open(Driver d, java.util.function.Supplier<Screen> screen) {
        d.tell(() -> UnityClient.mc().setScreen(screen.get()));
        d.game.waitTicks(4);
    }

    private static void walks(Driver d, TestSingleplayerContext world) {
        run(world, "tp Player0 100 -60 100 0 0");
        d.game.waitTicks(20);
        hunter(d, Travel.Way.WALK);
        d.enable("base-hunter");
        d.until("it to walk", 600, () -> Travel.get().state() == Travel.State.MOVING);
        for (java.util.function.Supplier<Screen> screen : List.<java.util.function.Supplier<Screen>>of(UnityScreen::new, () -> new HudEditorScreen(null), () -> new PauseScreen(true))) {
            open(d, screen);
            double[] from = at(d);
            d.game.waitTicks(60);
            String name = d.ask(() -> UnityClient.mc().screen == null ? "nothing" : UnityClient.mc().screen.getClass().getSimpleName());
            LOG.info("MEASURE walked {} m in 3 s behind {}", Math.round(moved(d, from) * 10) / 10.0, name);
            that(moved(d, from) > 8, "stands still behind " + name + ": " + d.ask(() -> Travel.get().reason()));
            if (name.equals("UnityScreen")) d.shot("behind-menu");
        }
        // In the inventory and while you type it waits.
        for (java.util.function.Supplier<Screen> screen : List.<java.util.function.Supplier<Screen>>of(() -> new InventoryScreen(me()), () -> new ChatScreen("", false))) {
            open(d, screen);
            d.game.waitTicks(10);
            double[] from = at(d);
            d.game.waitTicks(30);
            that(moved(d, from) < 0.5, "walks in the inventory or while you type: " + moved(d, from));
        }
        d.tell(() -> me().closeContainer());
        d.game.waitTicks(5);
        d.disable("base-hunter");
    }

    private static void digs(Driver d, TestSingleplayerContext world) {
        run(world, "clear Player0", "item replace entity Player0 hotbar.0 with diamond_pickaxe[enchantments={efficiency:5}]", "tp Player0 16.5 21 16.5 0 0");
        d.game.waitTicks(20);
        d.set("dig-down", "Dig to", (ModeSetting<DigDown.Where> m) -> m.set(DigDown.Where.HEIGHT));
        d.set("dig-down", "Height", (NumberSetting n) -> n.set(-5.0));
        that(d.ask(() -> me().getBlockY()) >= 20, "there's no rock to dig in");
        d.enable("dig-down");
        open(d, UnityScreen::new);
        int began = d.ask(() -> me().tickCount);
        d.until("down there", 900, () -> me().getBlockY() <= 0);
        LOG.info("MEASURE dug from 21 to 0 behind the menu in {} ticks, health {}", d.ask(() -> me().tickCount) - began, d.ask(() -> me().getHealth()));
        that(d.ask(() -> me().getHealth()) > 19, "it fell");
        that(d.ask(() -> UnityClient.mc().screen instanceof UnityScreen), "the menu closed");
        d.until("the end", 600, () -> !d.module("dig-down").isEnabled());
        open(d, () -> null);
        LOG.info("RESULT {}", d.lastChat());
        that(d.ask(() -> me().getBlockY()) <= -4 && d.ask(() -> me().getBlockY()) >= -6, "stands at " + d.ask(() -> me().position()));
        that(!d.ask(() -> UnityClient.mc().options.keyAttack.isDown()), "still holds the attack key");
    }

    private static void eats(Driver d, TestSingleplayerContext world) {
        run(world, "tp Player0 100 -60 100 0 0", "clear Player0", "item replace entity Player0 hotbar.1 with bread 9");
        d.game.waitTicks(20);
        d.enable("auto-eat");
        open(d, () -> new ChatScreen("", false));
        world.getServer().runOnServer(s -> s.getPlayerList().getPlayers().getFirst().getFoodData().setFoodLevel(8));
        d.game.waitTicks(60);
        that(d.ask(() -> me().getInventory().getItem(1).getCount()) == 9, "eats while you type");
        open(d, () -> new PauseScreen(true));
        d.until("bread eaten", 300, () -> me().getInventory().getItem(1).getCount() == 8);
        that(d.ask(() -> UnityClient.mc().screen instanceof PauseScreen), "the pause menu closed");
        d.disable("auto-eat");
        open(d, () -> null);
    }

    private static void wears(Driver d, TestSingleplayerContext world) {
        run(world, "tp Player0 100 -60 100 0 0", "clear Player0");
        d.game.waitTicks(20);
        d.enable("auto-totem");
        d.enable("auto-armor");
        for (java.util.function.Supplier<Screen> screen : List.<java.util.function.Supplier<Screen>>of(UnityScreen::new, () -> new PauseScreen(true))) {
            open(d, screen);
            Screen before = d.ask(() -> UnityClient.mc().screen);
            // Not the same piece twice: one that comes off again right away was refused, and is left alone for a while.
            boolean first = before instanceof UnityScreen;
            run(world, "item replace entity Player0 container.20 with totem_of_undying", "item replace entity Player0 container.21 with " + (first ? "diamond" : "netherite") + "_chestplate");
            d.until("a totem in the offhand", 200, () -> me().getOffhandItem().is(net.minecraft.world.item.Items.TOTEM_OF_UNDYING));
            d.until("the chestplate on", 200, () -> me().getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).is(first ? net.minecraft.world.item.Items.DIAMOND_CHESTPLATE : net.minecraft.world.item.Items.NETHERITE_CHESTPLATE));
            d.game.waitTicks(20);
            that(d.ask(() -> UnityClient.mc().screen == before), "the menu didn't come back: " + d.ask(() -> UnityClient.mc().screen));
            open(d, () -> null);
            run(world, "clear Player0");
            d.game.waitTicks(20);
        }
        d.disable("auto-totem");
        d.disable("auto-armor");
    }

    private static void flies(Driver d, TestSingleplayerContext world) {
        run(world, "clear Player0", "effect give Player0 instant_health 1 5 true", "item replace entity Player0 armor.chest with elytra[unbreakable={}]", "item replace entity Player0 hotbar.4 with firework_rocket[fireworks={flight_duration:1}] 64", "tp Player0 100 -60 100 -90 0");
        d.game.waitTicks(20);
        hunter(d, Travel.Way.FLY);
        // Short ones, so that a few fit into the time.
        d.set("base-hunter", "Way length", (NumberSetting n) -> n.set(600.0));
        d.enable("base-hunter");
        d.until("it to fly", 900, () -> me().isFallFlying());
        open(d, UnityScreen::new);
        double[] start = at(d), last = start;
        double way = 0, turned = 0, before = Double.NaN;
        java.util.Set<Long> squares = new java.util.HashSet<>();
        int landings = 0;
        java.util.Set<String> ends = new java.util.LinkedHashSet<>();
        for (int i = 0; i < 90; i++) {
            d.game.waitTicks(20);
            double[] now = at(d);
            double dx = now[0] - last[0], dz = now[1] - last[1], far = Math.hypot(dx, dz);
            way += far;
            if (far > 5) {
                double by = Math.atan2(dz, dx);
                if (!Double.isNaN(before)) turned += Math.abs(Math.IEEEremainder(by - before, Math.PI * 2));
                before = by;
            }
            last = now;
            squares.add(((long) Math.floor(now[0] / 96) << 32) ^ ((long) Math.floor(now[1] / 96) & 0xFFFFFFFFL));
            int[] to = d.ask(() -> unity().modules.get(BaseHunter.class).heading());
            if (i % 4 == 0) LOG.info("flying: {}", d.ask(() -> me().blockPosition() + " gliding " + me().isFallFlying() + " " + Travel.get().state() + " " + Travel.get().reason() + ", hunter " + d.module("base-hunter").status() + ", rockets " + unity.travel.Rockets.count() + " wear " + unity.travel.Rockets.wear() + " health " + me().getHealth()));
            if (Travel.get().reason().startsWith("Landing")) landings++;
            if (to != null) ends.add(to[0] * 16 + " " + to[1] * 16);
        }
        LOG.info("MEASURE flew {} m in 90 s, turned {} degrees in all, over {} squares of 96 m, to {}", Math.round(way), Math.round(Math.toDegrees(turned)), squares.size(), ends);
        that(d.ask(() -> UnityClient.mc().screen instanceof UnityScreen), "the menu closed");
        that(way > 1200, "flew only " + way);
        that(landings == 0, "came down " + landings + " times on the way");
        that(Math.toDegrees(turned) / way < 0.2, "it turns all the time");
        that(squares.size() * 96 > way * 0.6, "it comes back to where it was");
        open(d, () -> null);
        d.disable("base-hunter");
        d.game.waitTicks(100);
    }
}
