package unity.test;

import static unity.test.Driver.same;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import unity.modules.exploration.AutoRtp;
import unity.setting.BoolSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;

/** Auto RTP on a server with a random teleport that hides the ground and still lists its chests. */
@SuppressWarnings("UnstableApiUsage")
final class RtpSuite {
    /** Empty ground, a trial chamber, and somebody's chests. */
    private static final int[] PLACES = {3000, 5000, 7000}, ON_SHOW = {3000, 9000};
    private static volatile int[] places = PLACES;
    private static volatile int sent, clicked;
    private static volatile boolean menu;

    private RtpSuite() {}

    static void run(Driver d) {
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            world.getServer().runCommand("gamemode creative Player0");
            world.getServer().runCommand("setblock 0 39 0 barrier");
            world.getServer().runOnServer(s -> s.getCommands().getDispatcher().register(Commands.literal("rtp").executes(c -> {
                ServerPlayer player = c.getSource().getPlayerOrException();
                if (menu) player.openMenu(new SimpleMenuProvider((id, inventory, who) -> new ChestMenu(MenuType.GENERIC_9x3, id, inventory, new SimpleContainer(27), 3) {
                    @Override
                    public void clicked(int slot, int button, ClickType type, Player by) {
                        clicked = slot;
                        ((ServerPlayer) by).closeContainer();
                        teleport((ServerPlayer) by);
                    }
                }, Component.literal("Where to?")));
                else teleport(player);
                return 1;
            })));
            for (int x : new int[] {3000, 5000, 7000, 9000, 11000}) world.getServer().runCommand("forceload add " + (x - 16) + " " + (x - 16) + " " + (x + 31) + " " + (x + 31));
            for (int x : new int[] {3008, 5008, 7008, 9008, 11008}) world.getServer().runCommand("setblock " + x + " 39 " + x + " barrier");
            world.getServer().runCommand("fill 4995 -60 4995 5015 -40 5015 stone");
            // Chambers are always under ground, and the server shows that.
            world.getServer().runCommand("fill 4984 12 4984 5039 14 5039 stone");
            for (String b : new String[] {"5000 -55 5000 vault", "5004 -55 5000 trial_spawner", "5008 -55 5000 decorated_pot", "5000 -55 5006 decorated_pot", "5006 -55 5006 barrel", "5010 -55 5010 hopper", "5002 -52 5012 dispenser"}) world.getServer().runCommand("setblock " + b);
            world.getServer().runCommand("fill 6995 -60 6995 7015 -40 7015 stone");
            world.getServer().runCommand("fill 7000 -55 7000 7005 -55 7000 barrel");
            world.getServer().runCommand("setblock 7003 -55 7003 ender_chest");
            world.getServer().runCommand("fill 10995 -60 10995 11015 -40 11015 stone");
            world.getServer().runCommand("setblock 11002 -55 11002 chest");
            // A tower to dig down in, with somebody's room under it, and a place next to the first one.
            world.getServer().runCommand("forceload add 12984 12984 13031 13031");
            world.getServer().runCommand("forceload add 3200 3200 3215 3215");
            d.game.waitTicks(40);
            for (int y = -60; y < 40; y += 50) world.getServer().runCommand("fill 13000 " + y + " 13000 13017 " + (y + 49) + " 13017 " + (y < 0 ? "deepslate" : "stone"));
            world.getServer().runCommand("setblock 3208 39 3208 barrier");
            world.getServer().runCommand("fill 13006 -30 13006 13011 -27 13011 air");
            world.getServer().runCommand("fill 13006 -30 13006 13009 -30 13006 barrel");
            world.getServer().runCommand("fill 13006 -30 13011 13008 -30 13011 furnace");
            world.getServer().runCommand("setblock 13011 -30 13011 ender_chest");
            // High enough for the server to show it.
            world.getServer().runCommand("fill 9000 20 9000 9003 20 9000 furnace");
            d.game.waitTicks(40);
            Hiding.mode = Hiding.Mode.BLOCKS;
            try {
                d.<NumberSetting>set("auto-rtp", "Wait between", s -> s.set(5.0));
                d.<ModeSetting<AutoRtp.Then>>set("auto-rtp", "When it finds one", s -> s.set(AutoRtp.Then.STOP));
                d.<BoolSetting>set("auto-rtp", "Skip the same place", s -> s.set(false));
                d.check("goes on until something is hidden", () -> search(d, world, false));
                d.check("a single hidden chest is enough", () -> single(d, world));
                d.check("also stops while it waits for the next teleport", () -> late(d, world));
                d.check("stops where players were", () -> players(d, world));
                d.check("a menu is only clicked when it's told where", () -> menu(d, world));
                d.check("through a menu", () -> search(d, world, true));
                d.check("skips the same place, digs down and is certain", () -> certain(d, world));
            } finally {
                Hiding.mode = Hiding.Mode.NOTHING;
                d.disable("auto-rtp");
            }
        }
    }

    private static void teleport(ServerPlayer p) {
        int[] all = places;
        int x = all[Math.min(sent++, all.length - 1)];
        p.teleportTo(p.level(), x + 8.5, 40, x + 8.5, Set.of(), 0, 60, true);
    }

    private static void home(Driver d, TestSingleplayerContext world, boolean withMenu) {
        d.disable("auto-rtp");
        sent = 0;
        clicked = -1;
        menu = withMenu;
        world.getServer().runCommand("tp Player0 0.5 40 0.5");
        d.game.waitTicks(20);
    }

    private static void search(Driver d, TestSingleplayerContext world, boolean withMenu) {
        home(d, world, withMenu);
        if (withMenu) d.<NumberSetting>set("auto-rtp", "Menu slot", s -> s.set(5.0));
        d.enable("auto-rtp");
        d.until("the hidden chests, status " + d.ask(() -> d.module("auto-rtp").status()), 3000, () -> unity().modules.get(AutoRtp.class).found() != null);
        same(3, sent, "teleports");
        if (withMenu) same(4, clicked, "slot");
        String at = d.ask(() -> unity().modules.get(AutoRtp.class).found());
        String[] p = at.split(" ");
        that(Math.abs(Integer.parseInt(p[0]) - 7002) <= 4 && Integer.parseInt(p[1]) == -55 && Math.abs(Integer.parseInt(p[2]) - 7001) <= 3, "found at " + at);
        that(d.lastChat().contains(at) && d.lastChat().contains("6 barrel") && d.lastChat().contains("1 ender chest"), "chat: " + d.lastChat());
        d.shot("auto-rtp" + (withMenu ? "-menu" : ""));
        d.game.waitTicks(300);
        same(3, sent, "teleports after it was found");
    }

    private static void single(Driver d, TestSingleplayerContext world) {
        home(d, world, false);
        int[] all = places;
        places = new int[] {3000, 11000, 3000};
        d.enable("auto-rtp");
        d.until("the chest", 2400, () -> unity().modules.get(AutoRtp.class).found() != null);
        places = all;
        same(2, sent, "teleports");
        that(d.lastChat().contains("1 chest") && d.lastChat().contains("11002 -55 11002"), "chat: " + d.lastChat());
        d.game.waitTicks(200);
        same(2, sent, "teleports after it was found");
    }

    /** What it's to stop at turns up only once it has decided to go on. */
    private static void late(Driver d, TestSingleplayerContext world) {
        home(d, world, false);
        int[] all = places;
        places = new int[] {11000, 3000};
        d.<unity.setting.MultiSetting>set("auto-rtp", "Stop at", s -> s.set(java.util.Set.of()));
        d.<NumberSetting>set("auto-rtp", "Wait between", s -> s.set(60.0));
        d.enable("auto-rtp");
        d.until("the first teleport", 400, () -> sent == 1);
        d.until("it to wait again", 1200, () -> String.valueOf(d.module("auto-rtp").status()).startsWith("waiting"));
        d.<unity.setting.MultiSetting>set("auto-rtp", "Stop at", s -> s.reset());
        d.until("it to stop", 60, () -> unity().modules.get(AutoRtp.class).found() != null);
        places = all;
        d.<NumberSetting>set("auto-rtp", "Wait between", s -> s.set(5.0));
        same(1, sent, "teleports");
    }

    private static void players(Driver d, TestSingleplayerContext world) {
        home(d, world, false);
        places = ON_SHOW;
        d.enable("auto-rtp");
        d.until("the furnaces", 2400, () -> unity().modules.get(AutoRtp.class).found() != null);
        places = PLACES;
        same(2, sent, "teleports");
        that(d.lastChat().contains("Signs of players") && d.lastChat().contains("4 containers side by side"), "chat: " + d.lastChat());
    }

    private static void certain(Driver d, TestSingleplayerContext world) {
        home(d, world, false);
        d.<NumberSetting>set("auto-rtp", "Menu slot", s -> s.reset());
        d.<ModeSetting<AutoRtp.Then>>set("auto-rtp", "When it finds one", s -> s.set(AutoRtp.Then.DIG));
        d.<BoolSetting>set("auto-rtp", "Skip the same place", s -> s.set(true));
        // The first is new because this has never looked anywhere with that switched on, the second is right beside it.
        places = new int[] {3000, 3200, 13000};
        try {
            d.enable("auto-rtp");
            d.until("the third teleport", 3000, () -> sent == 3);
            that(d.ask(() -> d.module("auto-rtp").status()) != null, "no status");
            d.until("it to dig", 1200, () -> String.valueOf(d.module("auto-rtp").status()).startsWith("digging"));
            org.slf4j.LoggerFactory.getLogger("unity-test").info("MEASURE rtp check begins: {} chat {}", d.ask(() -> d.module("auto-rtp").status()), d.lastChat());
            d.game.waitTicks(60);
            d.shot("auto-rtp-digging");
            // A server like this one sends the ground once somebody is right over it.
            d.until("it to get to where nothing was sent", 2400, () -> net.minecraft.client.Minecraft.getInstance().player.getY() <= Hiding.TOP + 3);
            world.getServer().runOnServer(s -> {
                ServerPlayer me = s.getPlayerList().getPlayers().getFirst();
                for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) Hiding.reveal(me, s.overworld().getChunk(me.chunkPosition().x + x, me.chunkPosition().z + z), Hiding.Reveal.CHUNK);
            });
            d.until("it to be certain", 3000, () -> unity().modules.get(AutoRtp.class).found() != null || "stopped".equals(d.module("auto-rtp").status()));
            org.slf4j.LoggerFactory.getLogger("unity-test").info("MEASURE rtp check ends: {} chat {} at {}", d.ask(() -> d.module("auto-rtp").status()), d.lastChat(), d.ask(() -> net.minecraft.client.Minecraft.getInstance().player.position()));
            that(d.lastChat().contains("for certain") && d.lastChat().contains("4 barrel"), "chat: " + d.lastChat());
            that(d.ask(() -> net.minecraft.client.Minecraft.getInstance().player.getY()) <= Hiding.TOP + 4, "it didn't dig down");
            same(3, sent, "teleports");
            d.shot("auto-rtp-certain");
        } finally {
            places = PLACES;
        }
    }

    private static void menu(Driver d, TestSingleplayerContext world) {
        home(d, world, true);
        d.enable("auto-rtp");
        d.until("it to stop", 400, () -> "stopped".equals(d.module("auto-rtp").status()));
        same(-1, clicked, "slot");
        that(d.lastChat().contains("Menu slot"), "chat: " + d.lastChat());
        d.tell(() -> net.minecraft.client.Minecraft.getInstance().player.closeContainer());
    }
}
