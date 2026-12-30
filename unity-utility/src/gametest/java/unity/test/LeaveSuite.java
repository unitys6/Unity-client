package unity.test;

import static unity.test.Driver.LOG;
import static unity.test.Driver.same;
import static unity.test.Driver.that;

import java.util.Properties;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import unity.modules.utility.AutoReconnect;
import unity.setting.BoolSetting;
import unity.setting.NumberSetting;
import unity.setting.TextSetting;

/** Leaving a real server before you die, and coming back to it. */
@SuppressWarnings("UnstableApiUsage")
final class LeaveSuite {
    private LeaveSuite() {}

    static void run(Driver d) {
        if (!Driver.wants("leave:")) return;
        Properties properties = new Properties();
        properties.setProperty("online-mode", "false");
        properties.setProperty("level-type", "minecraft:flat");
        properties.setProperty("spawn-protection", "0");
        try (TestDedicatedServerContext server = d.game.worldBuilder().createServer(properties)) {
            server.connect().getClientWorld().waitForChunksRender(4800);
            for (String c : new String[] {"difficulty peaceful", "gamerule minecraft:natural_health_regeneration false", "gamemode survival Player0"}) server.runCommand(c);
            d.<NumberSetting>set("auto-reconnect", "Wait", s -> s.set(2.0));
            d.<BoolSetting>set("auto-reconnect", "Wait longer each time", s -> s.set(false));
            d.<TextSetting>set("auto-reconnect", "Then send", s -> s.set("back again"));
            d.<NumberSetting>set("auto-reconnect", "Send after", s -> s.set(1.0));
            d.enable("auto-reconnect");
            d.check("leave: comes back after a kick and says so", () -> {
                server.runCommand("kick Player0 Server is restarting");
                gone(d, "Server is restarting");
                that(button(d).startsWith("Joining again in"), "the button says " + button(d));
                d.shot("reconnect");
                back(d);
                for (int i = 0; i < 20 && !String.valueOf(d.lastChat()).contains("back again"); i++) d.game.waitTicks(5);
                that(String.valueOf(d.lastChat()).contains("back again"), "it didn't say anything");
            });
            d.check("leave: not when it's told to stop", () -> {
                server.runCommand("kick Player0 Restarting again");
                gone(d, "Restarting again");
                press(d);
                d.game.waitTicks(70);
                same("Join again", button(d), "the button");
                press(d);
                back(d);
                d.game.waitTicks(50);
            });
            d.check("leave: not after a ban", () -> {
                server.runCommand("kick Player0 You are banned from this server");
                gone(d, "banned");
                d.game.waitTicks(70);
                same("Join again", button(d), "the button");
                d.shot("reconnect-banned");
                press(d);
                back(d);
            });
            d.check("leave: with little health", () -> {
                d.enable("auto-log");
                d.game.waitTicks(10);
                server.runCommand("effect give Player0 minecraft:instant_health 1 5");
                d.game.waitTicks(10);
                server.runCommand("damage Player0 8");
                d.game.waitTicks(20);
                that(d.ask(() -> Minecraft.getInstance().level != null), "left with six hearts");
                server.runCommand("damage Player0 5");
                gone(d, "hearts left");
                that(!d.on("auto-log"), "it would throw you out again");
                d.game.waitTicks(70);
                same("Join again", button(d), "after leaving on purpose, the button");
                d.shot("auto-log");
                press(d);
                back(d);
                that(d.ask(() -> Minecraft.getInstance().player.isAlive()), "died");
            });
            d.check("leave: a totem counts as health", () -> {
                server.runCommand("item replace entity Player0 weapon.offhand with totem_of_undying");
                server.runCommand("give Player0 totem_of_undying 1");
                d.game.waitTicks(10);
                d.enable("auto-log");
                d.game.waitTicks(20);
                that(d.ask(() -> Minecraft.getInstance().level != null), "left although there's a totem in your hand");
                // The first is used up, the second is left in the inventory.
                d.<BoolSetting>set("auto-log", "Running out of totems", s -> s.set(true));
                server.runCommand("damage Player0 100");
                gone(d, "one totem left");
                press(d);
                back(d);
            });
            d.check("leave: falling out of the world", () -> {
                server.runCommand("effect give Player0 minecraft:instant_health 1 5");
                d.game.waitTicks(10);
                d.enable("auto-log");
                server.runCommand("tp Player0 0 -68 0");
                gone(d, "fell out of the world");
                d.disable("auto-log");
                press(d);
                back(d);
                for (String c : new String[] {"gamemode creative Player0", "tp Player0 0 -60 0"}) server.runCommand(c);
                d.game.waitTicks(20);
            });
            d.check("leave: Base Hunter logs out at a base", () -> {
                for (String c : new String[] {"gamemode creative Player0", "fill 60 -60 60 63 -60 60 barrel", "fill 60 -60 63 63 -60 63 furnace", "setblock 61 -60 66 ender_chest"}) server.runCommand(c);
                d.<unity.setting.ModeSetting<unity.modules.exploration.BaseHunter.Then>>set("base-hunter", "When it finds one", s -> s.set(unity.modules.exploration.BaseHunter.Then.DIG_AND_LOG_OUT));
                d.enable("base-hunter");
                d.until("it to log out", 2400, () -> Minecraft.getInstance().screen instanceof DisconnectedScreen);
                String says = d.ask(() -> Minecraft.getInstance().screen.getNarrationMessage().getString());
                LOG.info("RESULT base hunter logged out: {}", says);
                that(says.contains("You found a base!") && says.contains("barrel") && says.matches("(?s).*at 6\\d -60 6\\d.*"), "it says " + says);
                d.game.waitTicks(20);
                d.shot("base-logged-out");
                that(!button(d).startsWith("Joining"), "it would join again by itself: " + button(d));
                press(d);
                back(d);
                d.game.waitTicks(40);
                that(d.ask(() -> Minecraft.getInstance().level != null) && "stopped".equals(d.ask(() -> d.module("base-hunter").status())), "after coming back: " + d.ask(() -> d.module("base-hunter").status()));
                d.disable("base-hunter");
                d.tell(() -> d.module("base-hunter").resetSettings());
                server.runCommand("gamemode survival Player0");
            });
            d.<NumberSetting>set("auto-reconnect", "Give up after", s -> s.set(2.0));
        }
        d.check("leave: gives up on a server that's gone", () -> {
            d.until("the connection is lost", 200, () -> Minecraft.getInstance().screen instanceof DisconnectedScreen);
            d.until("it stops trying", 900, () -> Minecraft.getInstance().screen instanceof DisconnectedScreen && label().equals("Join again"));
            same(2, d.ask(() -> Driver.unity().modules.get(AutoReconnect.class).tried()), "tries");
            d.shot("reconnect-gone");
        });
        d.disable("auto-reconnect", "auto-log");
        d.tell(() -> Minecraft.getInstance().setScreen(new TitleScreen()));
    }

    private static void gone(Driver d, String why) {
        d.until("off the server", 100, () -> Minecraft.getInstance().screen instanceof DisconnectedScreen);
        String says = d.ask(() -> Minecraft.getInstance().screen.getNarrationMessage().getString());
        LOG.info("RESULT off the server: {}", says);
        that(says.contains(why), "it says " + says);
    }

    private static void back(Driver d) {
        d.until("back on the server", 400, () -> Minecraft.getInstance().level != null && Minecraft.getInstance().player != null && Minecraft.getInstance().screen == null);
        d.game.waitTicks(20);
    }

    private static Button ours() {
        for (var c : Minecraft.getInstance().screen.children()) if (c instanceof Button b && b.getMessage().getString().toLowerCase(java.util.Locale.ROOT).startsWith("join")) return b;
        throw new AssertionError("no button to join again");
    }

    private static String label() {
        return ours().getMessage().getString();
    }

    private static String button(Driver d) {
        return d.ask(LeaveSuite::label);
    }

    private static void press(Driver d) {
        double[] at = d.ask(() -> {
            var w = Minecraft.getInstance().getWindow();
            Button b = ours();
            return new double[] {(b.getX() + b.getWidth() / 2.0) * w.getScreenWidth() / w.getGuiScaledWidth(), (b.getY() + b.getHeight() / 2.0) * w.getScreenHeight() / w.getGuiScaledHeight()};
        });
        d.game.getInput().setCursorPos(at[0], at[1]);
        d.game.waitTick();
        d.game.getInput().pressMouse(0);
        d.game.waitTicks(2);
    }
}
