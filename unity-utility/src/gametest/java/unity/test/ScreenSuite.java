package unity.test;

import static unity.test.Driver.LOG;
import static unity.test.Driver.same;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.server.level.ServerPlayer;
import unity.setting.BoolSetting;
import unity.setting.TextSetting;

/** Other names, other numbers and what's in a box: what really ends up on the screen. */
@SuppressWarnings("UnstableApiUsage")
final class ScreenSuite {
    private ScreenSuite() {}

    static void run(Driver d) {
        if (!Driver.wants("screen:")) return;
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            d.game.getInput().resizeWindow(1280, 720);
            run(world, "gamerule minecraft:spawn_mobs false", "time set noon", "gamemode creative Player0", "tp Player0 0.5 -60 0.5 0 0");
            d.check("screen: your name is gone everywhere", () -> names(d, world));
            d.check("screen: other numbers in the sidebar", () -> stats(d, world));
            d.check("screen: what's in a shulker box", () -> box(d, world));
            d.check("screen: the picture on a map", () -> map(d, world));
            d.check("screen: the player list isn't covered", () -> list(d));
            d.check("screen: sounds of your own", () -> sounds(d));
            d.check("screen: your own pictures on the HUD", () -> pictures(d));
            d.check("screen: a totem with your skin", () -> totem(d, world));
            d.check("screen: a star and a drawing for a crosshair", () -> crosshair(d));
        }
    }

    private static void run(TestSingleplayerContext world, String... commands) {
        for (String c : commands) world.getServer().runCommand(c);
    }

    private static void names(Driver d, TestSingleplayerContext world) {
        ServerPlayer vega = Worlds.join(world.getServer(), "Vega"), sirius = Worlds.join(world.getServer(), "Sirius_7");
        run(world, "tp Vega 1.8 -60 4 180 0", "tp Sirius_7 -1.8 -60 5 180 0", "setblock 0 -59 5 stone", "setblock 0 -59 4 oak_wall_sign[facing=north]{front_text:{messages:[\"\",\"Player0\",\"was here\",\"\"]}}",
            "scoreboard objectives add side dummy \"MIDNIGHT\"", "scoreboard objectives setdisplay sidebar side", "scoreboard players set line1 side 3", "scoreboard players display name line1 side \"Name: Player0\"", "scoreboard players set line2 side 2",
            "scoreboard players display name line2 side \"play.example.net\"", "tellraw @a [{\"text\":\"Pla\",\"color\":\"red\"},{\"text\":\"yer0\",\"color\":\"gold\"},{\"text\":\" beat Vega\",\"color\":\"gray\"}]", "say hello player0");
        d.game.waitTicks(40);
        d.tell(() -> {
            var r = unity().players.remember(vega.getUUID(), "Vega");
            r.friend = true;
            unity().players.changed();
        });
        d.enable("online-players", "target-hud");
        d.game.getInput().holdKey(o -> o.keyPlayerList);
        d.game.waitTicks(5);
        String before = Seen.in(d, 5);
        for (String name : new String[] {"Player0", "Vega", "Sirius_7", "play.example.net"}) that(Seen.has(before, name), name + " isn't on the screen in the first place");
        d.shot("names-before");
        d.<TextSetting>set("name-hider", "Also hide", s -> s.set("play.example.net"));
        d.enable("name-hider");
        d.game.waitTicks(10);
        String after = Seen.in(d, 5);
        for (String name : new String[] {"Player0", "Vega", "play.example.net"}) that(!Seen.has(after, name), name + " is still there: " + around(after, name));
        that(Seen.has(after, "You") && Seen.has(after, "Friend 1") && Seen.has(after, "***") && Seen.has(after, "Sirius_7"), "not what should be there instead");
        that(d.ask(() -> Minecraft.getInstance().player.getSkin().body().texturePath().equals(DefaultPlayerSkin.getDefaultSkin().body().texturePath())), "your own skin");
        d.shot("names-after");
        d.<BoolSetting>set("name-hider", "Everybody else too", s -> s.set(true));
        d.game.waitTicks(10);
        String all = Seen.in(d, 5);
        that(!Seen.has(all, "Sirius") && Seen.has(all, "Player 2"), "the third is still there: " + around(all, "Sirius"));
        d.game.getInput().releaseKey(o -> o.keyPlayerList);
        // In Unity's own windows.
        d.open("players");
        d.settle();
        String page = Seen.in(d, 5);
        that(!Seen.has(page, "Player0") && !Seen.has(page, "Vega") && Seen.has(page, "Friend 1"), "on the Players page: " + around(page, "Vega"));
        d.shot("names-page");
        d.close();
        // What you write goes out as you wrote it.
        d.tell(() -> Minecraft.getInstance().setScreen(new ChatScreen("", false)));
        d.game.getInput().typeChars("Player0 it is");
        d.game.waitTicks(3);
        String typed = Seen.in(d, 3);
        that(!Seen.has(typed, "Player0") && Seen.has(typed, "You it is"), "while typing: " + around(typed, "Player0"));
        d.game.getInput().pressKey(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER);
        d.game.waitTicks(10);
        that(String.valueOf(d.lastChat()).contains("Player0 it is"), "sent " + d.lastChat());
        d.disable("name-hider");
        d.game.waitTicks(3);
        that(Seen.has(Seen.in(d, 3), "Player0"), "the name doesn't come back");
        d.disable("online-players", "target-hud");
        world.getServer().runOnServer(s -> {
            s.getPlayerList().remove(vega);
            s.getPlayerList().remove(sirius);
        });
    }

    private static String around(String text, String what) {
        int i = text.toLowerCase(java.util.Locale.ROOT).indexOf(what.toLowerCase(java.util.Locale.ROOT));
        return i < 0 ? "(not found)" : text.substring(Math.max(0, i - 40), Math.min(text.length(), i + 60)).replace('\n', '|');
    }

    private static void stats(Driver d, TestSingleplayerContext world) {
        run(world, "scoreboard objectives remove side", "scoreboard objectives add stats dummy \"MIDNIGHT\"", "scoreboard objectives setdisplay sidebar stats", "team add cash", "team modify cash prefix {\"text\":\"$ \",\"color\":\"green\"}", "team modify cash suffix {\"text\":\"$12.5K\",\"color\":\"green\"}",
            "scoreboard players set a stats 9", "scoreboard players display name a stats \"ᴍᴏɴᴇʏ \"", "team join cash a", "scoreboard players display numberformat a stats blank",
            "scoreboard players set b stats 8", "scoreboard players display name b stats [{\"text\":\"Playtime \",\"color\":\"gray\"},{\"text\":\"2h 5m\",\"color\":\"yellow\"}]", "scoreboard players display numberformat b stats blank",
            "scoreboard players set c stats 7", "scoreboard players display name c stats \"Kills\"",
            "scoreboard players set e stats 6", "scoreboard players display name e stats \"Deaths: 44\"", "scoreboard players display numberformat e stats blank",
            "scoreboard players set g stats 4", "scoreboard players display name g stats \"⚑ ᴛᴇᴀᴍ: None\"", "scoreboard players display numberformat g stats blank", "scoreboard players set h stats 3", "scoreboard players display name h stats \"play.example.org • ● 21 ᴏɴʟɪɴᴇ\"", "scoreboard players display numberformat h stats blank",
            "scoreboard players set i stats 2", "scoreboard players display name i stats \"someone_ 109ᴍs\"", "scoreboard players display numberformat i stats blank", "scoreboard players set j stats 1", "scoreboard players display name j stats \"ᴋᴇʏᴀʟʟ: 40:47\"", "scoreboard players display numberformat j stats blank",
            "scoreboard players set f stats 5", "scoreboard players display name f stats \"Shards 30\"", "scoreboard players display numberformat f stats blank");
        d.game.waitTicks(20);
        String before = Seen.in(d, 3);
        that(Seen.has(before, "$12.5K") && Seen.has(before, "2h 5m"), "the sidebar isn't there");
        d.shot("stats-before");
        d.<TextSetting>set("fake-stats", "Money", s -> s.set("$4.2B"));
        d.<TextSetting>set("fake-stats", "Kills", s -> s.set("1,337"));
        d.<TextSetting>set("fake-stats", "Playtime", s -> s.set("128d 4h"));
        d.<TextSetting>set("fake-stats", "Other lines", s -> s.set("Shards=9001"));
        d.<TextSetting>set("fake-stats", "Any words", s -> s.set("Midnight=Aurora, play.example.org=my.server"));
        d.tell(() -> ((unity.setting.ActionSetting) d.module("fake-stats").settings().stream().filter(s -> s.name.equals("All at once")).findFirst().orElseThrow()).action.run());
        d.<TextSetting>set("fake-stats", "Deaths", s -> s.set(""));
        d.enable("fake-stats");
        d.game.waitTicks(3);
        String after = Seen.in(d, 3);
        for (String want : new String[] {"$4.2B", "1,337", "128d 4h", "9001", "Deaths: 44", "AURORA", "my.server", "250", "12ᴍs", "10:00"}) that(Seen.has(after, want), want + " isn't there: " + after.replace('\n', '|'));
        for (String old : new String[] {"$12.5K", "2h 5m", "Shards 30", "40:47", "109", "None", "example"}) that(!Seen.has(after, old), old + " is still there");
        d.shot("stats-after");
        d.disable("fake-stats");
        d.game.waitTicks(3);
        that(Seen.has(Seen.in(d, 3), "$12.5K"), "the real ones don't come back");
        run(world, "scoreboard objectives remove stats");
    }

    /** Opens the inventory and points at the first slot of the hotbar. */
    private static void point(Driver d, int slot) {
        d.tell(() -> Minecraft.getInstance().setScreen(new InventoryScreen(Minecraft.getInstance().player)));
        d.game.waitTicks(3);
        double[] at = d.ask(() -> {
            Minecraft mc = Minecraft.getInstance();
            var screen = (AbstractContainerScreen<?>) mc.screen;
            var s = screen.getMenu().slots.get(slot);
            int left = Driver.peek(screen, AbstractContainerScreen.class, "leftPos"), top = Driver.peek(screen, AbstractContainerScreen.class, "topPos");
            double k = mc.getWindow().getScreenWidth() / (double) mc.getWindow().getGuiScaledWidth();
            return new double[] {(left + s.x + 8) * k, (top + s.y + 8) * k};
        });
        d.game.getInput().setCursorPos(at[0], at[1]);
        d.game.waitTicks(4);
    }

    private static void box(Driver d, TestSingleplayerContext world) {
        run(world, "gamemode survival Player0", "clear Player0", "give Player0 blue_shulker_box[container=[{slot:0,item:{id:\"diamond\",count:64}},{slot:1,item:{id:\"ender_pearl\",count:16}},{slot:2,item:{id:\"diamond\",count:12}},{slot:10,item:{id:\"elytra\",count:1,components:{damage:200}}},"
            + "{slot:13,item:{id:\"golden_apple\",count:33}},{slot:20,item:{id:\"netherite_ingot\",count:3}},{slot:26,item:{id:\"totem_of_undying\",count:1}}]]", "give Player0 diamond_sword");
        d.game.waitTicks(10);
        // The hotbar comes after the other 36 slots of the menu.
        point(d, 36);
        String on = Seen.in(d, 3);
        that(!Seen.has(on, "Ender Pearl") && Seen.has(on, "Blue Shulker Box") && Seen.has(on, "33"), "the box looks like " + on.replace('\n', '|'));
        d.shot("box");
        d.<BoolSetting>set("item-preview", "Add up the same items", s -> s.set(true));
        d.game.waitTicks(3);
        that(Seen.has(Seen.in(d, 3), "76"), "64 and 12 diamonds aren't 76");
        d.shot("box-sums");
        d.<BoolSetting>set("item-preview", "Add up the same items", s -> s.set(false));
        d.disable("item-preview");
        d.game.waitTicks(3);
        that(Seen.has(Seen.in(d, 3), "Ender Pearl"), "Minecraft's own list is gone for good");
        d.enable("item-preview");
        d.game.getInput().pressKey(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE);
        d.game.waitTicks(3);
    }

    private static void list(Driver d) {
        that(Seen.has(Seen.in(d, 3), "CLIENT"), "the name of the client isn't at the top");
        d.game.getInput().holdKey(o -> o.keyPlayerList);
        // Alone in a world of your own there's no list.
        var side = d.ask(() -> Minecraft.getInstance().player.connection.scoreboard().addObjective("list", net.minecraft.world.scores.criteria.ObjectiveCriteria.DUMMY, net.minecraft.network.chat.Component.literal("x"), net.minecraft.world.scores.criteria.ObjectiveCriteria.RenderType.INTEGER, false, null));
        d.tell(() -> Minecraft.getInstance().player.connection.scoreboard().setDisplayObjective(net.minecraft.world.scores.DisplaySlot.LIST, side));
        d.game.waitTicks(15);
        String with = Seen.in(d, 3);
        that(Seen.has(with, "Player0") && !Seen.has(with, "CLIENT"), "it's still over the list");
        d.shot("list");
        d.game.getInput().releaseKey(o -> o.keyPlayerList);
        d.game.waitTicks(15);
        that(Seen.has(Seen.in(d, 3), "CLIENT"), "it doesn't come back");
    }

    private static void sounds(Driver d) {
        var heard = new java.util.concurrent.CopyOnWriteArrayList<String>();
        var folder = unity.core.OwnSounds.folder();
        byte[] tone = new byte[8820];
        for (int i = 0; i < tone.length / 2; i++) {
            int v = (int) (Math.sin(i * 0.12) * 9000);
            tone[i * 2] = (byte) v;
            tone[i * 2 + 1] = (byte) (v >> 8);
        }
        try {
            java.nio.file.Files.createDirectories(folder);
            var b = java.nio.ByteBuffer.allocate(44 + tone.length).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            b.put("RIFF".getBytes()).putInt(36 + tone.length).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1).putInt(44100).putInt(88200).putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(tone.length).put(tone);
            java.nio.file.Files.write(folder.resolve("My Ding.wav"), b.array());
            java.nio.file.Files.write(folder.resolve("Broken.ogg"), "no sound at all".getBytes());
            // One of Minecraft's own, as an .ogg file from the internet would be.
            try (var in = d.ask(() -> Minecraft.getInstance().getResourceManager().open(net.minecraft.resources.Identifier.withDefaultNamespace("sounds/random/orb.ogg")))) {
                java.nio.file.Files.write(folder.resolve("orb.ogg"), in.readAllBytes());
            }
        } catch (Exception e) {
            throw new AssertionError(e);
        }
        net.minecraft.client.sounds.SoundEventListener ear = (sound, events, range) -> heard.add(sound.getIdentifier().toString());
        d.tell(() -> Minecraft.getInstance().getSoundManager().addListener(ear));
        d.enable("alert-sounds");
        for (String file : new String[] {"My Ding.wav", "orb.ogg"}) {
            d.<unity.setting.ChoiceSetting>set("alert-sounds", "Bases", s -> s.set(file));
            heard.clear();
            d.tell(() -> unity().events.post(new unity.events.Events.Found(unity.events.Events.Found.Kind.BASE, "Base found", "", 1, 2, 3)));
            d.game.waitTicks(5);
            LOG.info("RESULT heard {} for {}", heard, file);
            same(1, heard.size(), "sounds for a find");
            that(heard.getFirst().startsWith(unity.core.OwnSounds.SPACE), "not my file but " + heard);
            // Whether it could really be read: OpenAL has it now.
            that(d.ask(() -> {
                var engine = Driver.<Object>peek(Minecraft.getInstance().getSoundManager(), net.minecraft.client.sounds.SoundManager.class, "soundEngine");
                var buffers = Driver.<Object>peek(engine, net.minecraft.client.sounds.SoundEngine.class, "soundBuffers");
                java.util.Map<net.minecraft.resources.Identifier, java.util.concurrent.CompletableFuture<?>> cache = Driver.peek(buffers, net.minecraft.client.sounds.SoundBufferLibrary.class, "cache");
                return cache.entrySet().stream().filter(e -> e.getKey().getNamespace().equals(unity.core.OwnSounds.SPACE)).allMatch(e -> e.getValue().isDone() && !e.getValue().isCompletedExceptionally());
            }) || d.ask(() -> !Driver.<Boolean>peek(Driver.<Object>peek(Minecraft.getInstance().getSoundManager(), net.minecraft.client.sounds.SoundManager.class, "soundEngine"), net.minecraft.client.sounds.SoundEngine.class, "loaded")), file + " can't be read");
        }
        // Silence, and everything as usual without the module.
        d.<unity.setting.ChoiceSetting>set("alert-sounds", "Warnings", s -> s.set(unity.modules.utility.AlertSounds.NONE));
        d.game.waitTicks(20);
        heard.clear();
        d.tell(() -> unity().notifications.post(unity.core.NotificationManager.Type.WARNING, "Careful", "This is a test"));
        d.game.waitTicks(5);
        same(0, heard.size(), "sounds for a silent warning");
        d.disable("alert-sounds");
        d.tell(() -> unity().notifications.post(unity.core.NotificationManager.Type.WARNING, "Careful again", "Another test"));
        d.game.waitTicks(5);
        same(1, heard.size(), "sounds for a usual warning");
        // A file that isn't a sound says so instead of doing nothing.
        d.enable("alert-sounds");
        d.<unity.setting.ChoiceSetting>set("alert-sounds", "Bases", s -> s.set("Broken.ogg"));
        d.tell(() -> unity().events.post(new unity.events.Events.Found(unity.events.Events.Found.Kind.BASE, "Base found", "", 1, 2, 3)));
        d.game.waitTicks(20);
        that(Seen.has(Seen.in(d, 3), "Can't play Broken.ogg"), "nothing is said about the broken file");
        settings(d, "utility", "alert-sounds");
        that(Seen.has(Seen.in(d, 3), "Broken.ogg"), "the file isn't in the list");
        d.shot("sounds");
        d.close();
        d.<unity.setting.ChoiceSetting>set("alert-sounds", "Bases", s -> s.set("Level up"));
        d.disable("alert-sounds");
        d.tell(() -> Minecraft.getInstance().getSoundManager().removeListener(ear));
    }

    private static void totem(Driver d, TestSingleplayerContext world) {
        run(world, "gamemode survival Player0", "clear Player0", "give Player0 totem_of_undying", "give Player0 totem_of_undying", "give Player0 golden_apple 5", "item replace entity Player0 weapon.offhand with totem_of_undying",
            "summon item 1.5 -60 3 {Item:{id:\"totem_of_undying\",count:1},PickupDelay:32767}", "fill -1 -60 6 1 -58 6 stone", "summon item_frame 0 -59 5 {Facing:2b,Item:{id:\"totem_of_undying\",count:1}}");
        d.game.waitTicks(10);
        d.shot("totem-before");
        d.enable("totem-skin");
        d.game.waitTicks(10);
        d.shot("totem-hand");
        point(d, 37);
        that(Seen.has(Seen.in(d, 2), "Totem of Undying"), "the item has another name");
        d.shot("totem-inventory");
        d.game.getInput().pressKey(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE);
        for (var pose : unity.rendering.items.Doll.Pose.values()) {
            d.<unity.setting.ModeSetting<unity.rendering.items.Doll.Pose>>set("totem-skin", "Pose", s -> s.set(pose));
            d.game.waitTicks(5);
            d.shot("totem-" + pose.name().toLowerCase(java.util.Locale.ROOT));
        }
        // It still does what a totem does, and shows itself doing it.
        run(world, "damage Player0 1000 minecraft:generic");
        d.game.waitTicks(14);
        d.shot("totem-pop");
        that(d.ask(() -> Minecraft.getInstance().player.isAlive() && Minecraft.getInstance().player.getHealth() > 0), "it didn't save me");
        d.game.waitTicks(60);
        d.disable("totem-skin");
        run(world, "kill @e[type=item]", "kill @e[type=item_frame]", "clear Player0", "effect clear Player0", "effect give Player0 instant_health 1 5");
        d.game.waitTicks(5);
    }

    private static void pictures(Driver d) {
        java.nio.file.Path away = d.ask(() -> unity().config.folder.resolveSibling("somewhere"));
        // A circle on nothing, and four pictures of a ball that moves.
        Pics.png(away.resolve("sticker.png"), 300, 300, (x, y) -> Math.hypot(x - 150, y - 150) < 140 ? 0xFFFF8800 : 0);
        Pics.gif(away.resolve("ball.gif"), 200, 100, 4, 100, (f, x, y) -> Math.hypot(x - 25 - f * 50, y - 50) < 22 ? 0xFFFF0040 : 0xFF102040);
        d.open("utility");
        d.tell(() -> Minecraft.getInstance().screen.onFilesDrop(java.util.List.of(away.resolve("ball.gif"), away.resolve("sticker.png"), away.resolve("notes.txt"))));
        d.game.waitTicks(20);
        that(Seen.has(Seen.in(d, 3), "That didn't work"), "nothing is said about the text file");
        that(d.on("picture") && d.on("picture-2") && !d.on("picture-3"), "the wrong places are taken");
        d.close();
        d.<unity.setting.NumberSetting>set("picture", "Width", s -> s.set(160.0));
        d.game.waitTicks(20);
        var ball = d.ask(() -> unity.rendering.pictures.OwnPictures.get("ball.gif", 200));
        that(d.ask(ball::ready) && ball.frames() == 4, "the animation has " + ball.frames() + " pictures");
        d.shot("pictures");
        // Over a second every one of the four is shown.
        var seen = new java.util.HashSet<Object>();
        for (int i = 0; i < 30; i++) {
            seen.add(d.ask(() -> Driver.<Object>peek(ball, unity.rendering.pictures.OwnPictures.class, "now")));
            d.game.waitTicks(1);
        }
        same(4, seen.size(), "pictures of the animation shown");
        // The same file again takes no second copy; another one with the same name gets a name of its own.
        Pics.png(away.resolve("other/sticker.png"), 60, 60, (x, y) -> 0xFF00FF00);
        d.open("utility");
        d.tell(() -> Minecraft.getInstance().screen.onFilesDrop(java.util.List.of(away.resolve("sticker.png"), away.resolve("other/sticker.png"))));
        d.game.waitTicks(20);
        d.close();
        same(java.util.List.of("ball.gif", "sticker 2.png", "sticker.png"), d.ask(() -> {
            unity.rendering.pictures.OwnPictures.changed();
            return unity.rendering.pictures.OwnPictures.names();
        }), "files in the folder");
        // In the editor each can be moved, and what's switched off gives its memory back.
        d.tell(() -> Minecraft.getInstance().setScreen(new unity.hud.editor.HudEditorScreen(null)));
        d.settle();
        d.shot("pictures-editor");
        d.close();
        d.disable("picture", "picture-2", "picture-3");
        d.game.waitTicks(450);
        same(0, d.ask(unity.rendering.pictures.OwnPictures::loaded), "pictures still in memory");
        for (String id : new String[] {"picture", "picture-2", "picture-3"}) d.<unity.setting.ChoiceSetting>set(id, "Picture", s -> s.set(unity.hud.HudPicture.NONE));
    }

    /** Opens the window at a module with its settings beside it. */
    private static void settings(Driver d, String page, String module) {
        d.open(page);
        d.reveal("card/" + module);
        d.click("card/" + module);
        d.settle();
    }

    private static void crosshair(Driver d) {
        d.enable("crosshair");
        d.<unity.setting.ModeSetting<unity.modules.render.Crosshair.Shape>>set("crosshair", "Shape", s -> s.set(unity.modules.render.Crosshair.Shape.STAR_OF_DAVID));
        d.<unity.setting.NumberSetting>set("crosshair", "Size", s -> s.set(8.0));
        d.game.waitTicks(5);
        d.shot("crosshair-star");
        d.<unity.setting.NumberSetting>set("crosshair", "Spin", s -> s.set(90.0));
        d.game.waitTicks(15);
        d.shot("crosshair-star-turned");
        d.<unity.setting.ModeSetting<unity.modules.render.Crosshair.Shape>>set("crosshair", "Shape", s -> s.set(unity.modules.render.Crosshair.Shape.DRAWN));
        d.game.waitTicks(5);
        d.shot("crosshair-drawn");
        settings(d, "render", "crosshair");
        unity.setting.PixelsSetting drawing = d.ask(() -> (unity.setting.PixelsSetting) d.module("crosshair").settings().stream().filter(s -> s instanceof unity.setting.PixelsSetting).findFirst().orElseThrow());
        d.tell(() -> unity.gui.clickgui.UnityScreen.ui().placed = new java.util.HashMap<>());
        d.game.waitTicks(2);
        String grid = d.ask(() -> unity.gui.clickgui.UnityScreen.ui().placed.keySet().stream().filter(k -> k.endsWith("/drawing/draw")).findFirst().orElseThrow());
        String base = grid.substring(0, grid.length() - 5);
        d.click(base + "/clear");
        that(d.ask(() -> drawing.get().isEmpty()), "the picture isn't empty");
        // A stroke from the middle to the right, as fast as it goes.
        d.drag(unity.gui.clickgui.UnityScreen.ui(), grid, 40, 0);
        int right = d.ask(() -> drawing.get().cardinality());
        that(right >= 4, "a stroke drew " + right + " squares");
        for (int i = 0; i < right; i++) that(drawing.at(8 + i, 8), "a hole in the stroke at " + i);
        d.shot("crosshair-editor");
        d.click(unity.gui.clickgui.UnityScreen.ui(), base + "/wipe", 1);
        that(!drawing.at(8, 8), "the right button doesn't rub out");
        d.click(base + "/mirror");
        that(!drawing.at(10, 8), "the left half isn't on the right");
        d.tell(drawing::reset);
        d.close();
        d.disable("crosshair");
    }

    private static void map(Driver d, TestSingleplayerContext world) {
        run(world, "gamemode survival Player0", "clear Player0", "setblock 0 -59 4 air", "setblock 0 -59 5 air", "fill -20 -61 -20 20 -61 -1 red_wool", "fill -20 -61 0 20 -61 20 blue_wool", "give Player0 filled_map[map_id=77]");
        d.game.waitTicks(10);
        point(d, 36);
        that(Seen.has(Seen.in(d, 3), "Hold it once"), "a map nobody has seen has a picture");
        d.game.getInput().pressKey(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE);
        // A real one, looked at for a while so that it's filled in.
        run(world, "clear Player0", "give Player0 map");
        d.game.waitTicks(5);
        d.game.getInput().pressMouse(1);
        d.game.waitTicks(120);
        that(d.ask(() -> Minecraft.getInstance().player.getMainHandItem().has(net.minecraft.core.component.DataComponents.MAP_ID)), "no map was made");
        point(d, 36);
        that(!Seen.has(Seen.in(d, 3), "Hold it once"), "the picture isn't there");
        d.shot("map");
        int[] middle = d.ask(() -> {
            var mc = Minecraft.getInstance();
            var data = net.minecraft.world.item.MapItem.getSavedData(mc.player.getMainHandItem(), mc.level);
            int n = 0;
            for (byte c : data.colors) if (c != 0) n++;
            return new int[] {n, unity().modules.get(unity.modules.player.ItemPreview.class).isEnabled() ? 1 : 0};
        });
        LOG.info("RESULT {} of 16384 points of the map are filled in", middle[0]);
        that(middle[0] > 500, "the map is empty");
        same(1, middle[1], "the module");
        d.game.getInput().pressKey(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE);
        d.game.waitTicks(3);
    }
}
