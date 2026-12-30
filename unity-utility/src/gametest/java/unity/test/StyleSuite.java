package unity.test;

import static unity.test.Driver.LOG;
import static unity.test.Driver.same;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import unity.modules.render.Knives;
import unity.rendering.items.knife.KnifeMoves.Frame;
import unity.rendering.items.knife.KnifeShape;
import unity.rendering.items.knife.KnifeSkin;
import unity.setting.BoolSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;

/** What only changes how you look: knives, and what you wear. */
@SuppressWarnings("UnstableApiUsage")
final class StyleSuite {
    private StyleSuite() {}

    static void run(Driver d) {
        if (!Driver.wants("style:")) return;
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            d.game.getInput().resizeWindow(1280, 720);
            run(world, "gamerule minecraft:spawn_mobs false", "time set noon", "gamemode survival Player0", "tp Player0 0.5 -60 0.5 0 0", "effect give Player0 resistance infinite 5 true", "effect give Player0 saturation infinite 1 true");
            d.check("style: knives in every place", () -> knives(d, world));
            d.check("style: tricks, cuts and the way back", () -> tricks(d, world));
            d.check("style: counts what you kill with the knife, and nothing else", () -> kills(d, world));
            d.check("style: skins, wear and pictures of your own", () -> skins(d, world));
        }
    }

    private static void run(TestSingleplayerContext world, String... commands) {
        for (String c : commands) world.getServer().runCommand(c);
    }

    private static Knives knives(Driver d) {
        return (Knives) d.module("knives");
    }

    private static void knife(Driver d, KnifeShape shape, KnifeSkin skin) {
        d.<ModeSetting<KnifeShape>>set("knives", "Knife", s -> s.set(shape));
        d.<ModeSetting<KnifeSkin>>set("knives", "Skin", s -> s.set(skin));
        // It's painted beside the game.
        d.game.waitTicks(16);
    }

    private static void knives(Driver d, TestSingleplayerContext world) {
        ServerPlayer vega = Worlds.join(world.getServer(), "Vega");
        run(world, "clear Player0", "item replace entity Player0 weapon.mainhand with diamond_sword[enchantments={sharpness:5}]", "give Player0 netherite_sword", "give Player0 iron_axe", "summon item 1.5 -60 3 {Item:{id:\"iron_sword\",count:1},PickupDelay:32767}",
            "fill -1 -60 6 1 -58 6 stone", "summon item_frame 0 -59 5 {Facing:2b,Item:{id:\"golden_sword\",count:1}}", "tp Vega -1.6 -60 4 160 0", "item replace entity Vega weapon.mainhand with diamond_sword");
        d.game.waitTicks(10);
        d.shot("knife-before");
        d.enable("knives");
        for (KnifeShape shape : KnifeShape.values()) {
            knife(d, shape, KnifeSkin.MIDNIGHT);
            d.game.waitTicks(10);
            same(Frame.REST, d.ask(() -> knives(d).frame()), "how it's held at rest");
            d.shot("knife-" + shape.name().toLowerCase(Locale.ROOT));
            d.tell(() -> Minecraft.getInstance().options.setCameraType(CameraType.THIRD_PERSON_FRONT));
            d.game.waitTicks(4);
            d.shot("knife-" + shape.name().toLowerCase(Locale.ROOT) + "-third");
            d.tell(() -> Minecraft.getInstance().options.setCameraType(CameraType.FIRST_PERSON));
        }
        // The axe and Vega's sword stay what they are until it's asked for.
        d.<BoolSetting>set("knives", "Others too", s -> s.set(true));
        run(world, "item replace entity Player0 weapon.offhand with stone_sword");
        d.game.waitTicks(10);
        d.shot("knife-others-and-offhand");
        d.game.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
        d.game.waitTicks(6);
        d.shot("knife-inventory");
        d.<BoolSetting>set("knives", "In the inventory too", s -> s.set(false));
        d.game.waitTicks(4);
        d.shot("knife-inventory-usual");
        d.<BoolSetting>set("knives", "In the inventory too", s -> s.set(true));
        d.game.setScreen(() -> null);
        run(world, "time set midnight");
        d.game.waitTicks(20);
        d.shot("knife-night");
        run(world, "time set noon", "item replace entity Player0 weapon.offhand with air", "kill @e[type=item]", "kill @e[type=item_frame]", "fill -1 -60 6 1 -58 6 air");
        world.getServer().runOnServer(s -> s.getPlayerList().remove(vega));
        d.<BoolSetting>set("knives", "Others too", s -> s.set(false));
        d.game.waitTicks(5);
    }

    private static void tricks(Driver d, TestSingleplayerContext world) {
        for (KnifeShape shape : KnifeShape.values()) {
            knife(d, shape, KnifeSkin.FADE);
            // Taken out: from another slot to this one.
            d.game.getInput().pressKey(o -> o.keyHotbarSlots[4]);
            d.game.waitTicks(12);
            that(!d.ask(() -> knives(d).busy()), "an empty hand does a trick");
            d.game.getInput().pressKey(o -> o.keyHotbarSlots[0]);
            d.until(shape + " to be drawn", 20, () -> knives(d).busy());
            // The hand has to come up first.
            d.game.waitTicks(5);
            d.shot("knife-draw-" + shape.name().toLowerCase(Locale.ROOT));
            d.game.waitTicks(30);
            that(!d.ask(() -> knives(d).busy()), shape + " never stops being drawn");
            for (Knives.Trick trick : Knives.Trick.values()) {
                if (trick == Knives.Trick.ANY) continue;
                d.<ModeSetting<Knives.Trick>>set("knives", "Trick", s -> s.set(trick));
                d.tell(() -> knives(d).inspect());
                // By the clock and not by ticks, as movements go on when a slow machine ticks more slowly.
                if (trick == Knives.Trick.TOSS) d.until("the knife to be in the air", 40, () -> knives(d).frame().lift() > 0.2f);
                else d.game.waitTicks(12);
                that(d.ask(() -> knives(d).busy()), trick + " doesn't begin");
                Frame f = d.ask(() -> knives(d).frame());
                that(!f.equals(Frame.REST), trick + " doesn't move");
                d.shot("knife-" + trick.name().toLowerCase(Locale.ROOT) + "-" + shape.name().toLowerCase(Locale.ROOT));
                d.game.waitTicks(60);
                same(Frame.REST, d.ask(() -> knives(d).frame()), "how it's held after " + trick);
            }
        }
        // A hit ends a trick at once, and cuts from side to side.
        d.tell(() -> knives(d).inspect());
        d.game.waitTicks(15);
        d.game.getInput().pressMouse(0);
        d.game.waitTicks(1);
        d.game.waitTicks(2);
        d.shot("knife-cut");
        // Minecraft has dropped the hand by now, and the knife is still up.
        float usual = d.ask(() -> 1 - Driver.<Float>peek(Minecraft.getInstance().gameRenderer.itemInHandRenderer, ItemInHandRenderer.class, "mainHandHeight"));
        that(usual > 0.5f, "Minecraft doesn't lower the hand after a hit: " + usual);
        same(0f, d.ask(() -> knives(d).lowered(InteractionHand.MAIN_HAND, Minecraft.getInstance().player.getMainHandItem(), usual)), "how far the knife is lowered after a hit");
        that(!d.ask(() -> knives(d).busy()), "the trick goes on while hitting");
        boolean first = d.ask(() -> Driver.<Boolean>peek(knives(d), Knives.class, "back"));
        d.game.waitTicks(15);
        same(Frame.REST, d.ask(() -> knives(d).frame()), "how it's held after the cut");
        d.game.getInput().pressMouse(0);
        d.game.waitTicks(3);
        that(first != d.ask(() -> Driver.<Boolean>peek(knives(d), Knives.class, "back")), "cuts the same way twice");
        d.shot("knife-cut-back");
        d.game.waitTicks(15);
        // A pickaxe looks like it too, and mines as ever.
        run(world, "gamemode survival Player0", "tp Player0 0.5 -60 0.5 0 18", "setblock 0 -60 2 stone", "setblock 0 -59 2 stone", "item replace entity Player0 weapon.mainhand with diamond_pickaxe");
        knife(d, KnifeShape.MINECRAFT_KARAMBIT, KnifeSkin.BY_ITEM);
        d.game.waitTicks(40);
        d.shot("knife-pickaxe");
        that(d.ask(() -> knives(d).knife(Minecraft.getInstance().player.getMainHandItem())), "a pickaxe is no knife");
        d.game.getInput().holdKey(o -> o.keyAttack);
        d.game.waitTicks(4);
        d.shot("knife-mining");
        d.until("the block in front mined", 200, () -> Minecraft.getInstance().level.getBlockState(new net.minecraft.core.BlockPos(0, -59, 2)).isAir());
        d.game.getInput().releaseKey(o -> o.keyAttack);
        run(world, "gamemode creative Player0", "setblock 0 -60 2 air", "tp Player0 0.5 -60 0.5 0 25", "item replace entity Player0 weapon.mainhand with diamond_sword[enchantments={sharpness:5}]");
        d.game.waitTicks(30);
        // By its key, and by itself after standing still for a while.
        d.<BoolSetting>set("knives", "Now and then", s -> s.set(true));
        d.game.waitTicks(180);
        that(!d.ask(() -> knives(d).busy()), "shows off too early");
        d.until("a trick by itself", 60, () -> knives(d).busy());
        d.<BoolSetting>set("knives", "Now and then", s -> s.set(false));
        d.game.waitTicks(70);
    }

    private static void kills(Driver d, TestSingleplayerContext world) {
        knife(d, KnifeShape.BAYONET, KnifeSkin.WEB);
        int before = d.ask(() -> knives(d).kills(KnifeShape.BAYONET));
        // One hit is enough for a chicken with this one.
        for (int i = 0; i < 2; i++) {
            run(world, "summon chicken 0.5 -60 2.3 {NoAI:1b,Silent:1b}", "tp Player0 0.5 -60 0.5 0 35");
            d.game.waitTicks(20);
            d.game.getInput().pressMouse(0);
            d.game.waitTicks(30);
        }
        same(before + 2, d.ask(() -> knives(d).kills(KnifeShape.BAYONET)), "kills after two chickens");
        same(0, d.ask(() -> knives(d).kills(KnifeShape.BUTTERFLY)), "kills of the other knife");
        d.shot("knife-counter");
        // Hit, but it dies much later of something else.
        run(world, "summon zombie 0.5 -60 2.3 {NoAI:1b,Silent:1b,Health:20f,attributes:[{id:\"minecraft:max_health\",base:1000}]}", "data merge entity @e[type=zombie,limit=1] {Health:1000f}", "tp Player0 0.5 -60 0.5 0 0");
        d.game.waitTicks(20);
        d.game.getInput().pressMouse(0);
        d.game.waitTicks(130);
        run(world, "kill @e[type=zombie]");
        d.game.waitTicks(30);
        same(before + 2, d.ask(() -> knives(d).kills(KnifeShape.BAYONET)), "kills after a zombie died by itself");
        // With something else in the hand.
        run(world, "summon chicken 0.5 -60 2.3 {NoAI:1b,Silent:1b,Health:1f}", "tp Player0 0.5 -60 0.5 0 35", "item replace entity Player0 hotbar.3 with stick");
        d.game.getInput().pressKey(o -> o.keyHotbarSlots[3]);
        d.game.waitTicks(20);
        d.game.getInput().pressMouse(0);
        d.game.waitTicks(30);
        same(before + 2, d.ask(() -> knives(d).kills(KnifeShape.BAYONET)), "kills after a chicken was hit with a stick");
        d.game.getInput().pressKey(o -> o.keyHotbarSlots[0]);
        d.game.waitTicks(80);
        String kept = d.ask(() -> {
            try {
                return java.nio.file.Files.readString(unity().config.folder.resolve("knives.json"));
            } catch (java.io.IOException e) {
                return e.toString();
            }
        });
        that(kept.contains("\"bayonet\": " + (before + 2)), "what's kept: " + kept);
    }

    private static void skins(Driver d, TestSingleplayerContext world) {
        java.nio.file.Path away = d.ask(() -> unity().config.folder.resolve("pictures"));
        Pics.png(away.resolve("stripes.png"), 400, 80, (x, y) -> x / 20 % 2 == 0 ? 0xFFFF2BD6 : 0xFF19E6FF);
        d.tell(unity.rendering.pictures.OwnPictures::changed);
        d.<unity.setting.ChoiceSetting>set("knives", "Picture on it", s -> s.set("stripes.png"));
        int i = 0;
        long begun = System.nanoTime();
        for (KnifeSkin skin : KnifeSkin.values()) {
            knife(d, KnifeShape.values()[i++ % 3], skin);
            if (skin == KnifeSkin.YOUR_PICTURE) d.game.waitTicks(20);
            d.shot("knife-skin-" + skin.name().toLowerCase(Locale.ROOT));
        }
        LOG.info("RESULT {} skins in {} ms", i, (System.nanoTime() - begun) / 1_000_000);
        knife(d, KnifeShape.KARAMBIT, KnifeSkin.TIGER);
        d.<NumberSetting>set("knives", "Wear", s -> s.set(60.0));
        d.<BoolSetting>set("knives", "Your hand", s -> s.set(false));
        d.<BoolSetting>set("knives", "Enchantment shine", s -> s.set(true));
        d.game.waitTicks(20);
        d.shot("knife-worn");
        d.<BoolSetting>set("knives", "Enchantment shine", s -> s.set(false));
        // The settings of the module, with its long lists.
        d.open("render");
        d.reveal("card/knives");
        d.click("card/knives");
        d.settle();
        d.shot("knife-settings");
        d.close();
        d.disable("knives");
        d.game.waitTicks(5);
        d.shot("knife-off");
        that(d.ask(() -> Minecraft.getInstance().player.getItemInHand(InteractionHand.MAIN_HAND).getHoverName().getString()).equals("Diamond Sword"), "it isn't a sword any more");
    }
}
