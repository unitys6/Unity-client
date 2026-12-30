package unity.test;

import static unity.test.Driver.that;

import java.util.Locale;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import unity.modules.render.Cape;
import unity.modules.render.Wings;
import unity.rendering.wear.CapeDesign;
import unity.rendering.wear.Cloth;
import unity.rendering.wear.Emblem;
import unity.rendering.wear.WingKind;
import unity.setting.BoolSetting;
import unity.setting.ChoiceSetting;
import unity.setting.ColorSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;

/** Capes and wings on your own back. */
final class WearSuite {
    private WearSuite() {}

    static void run(Driver d) {
        if (!Driver.wants("wear:")) return;
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            d.game.getInput().resizeWindow(1280, 720);
            run(world, "gamerule minecraft:spawn_mobs false", "time set noon", "gamemode survival Player0", "tp Player0 0.5 -60 0.5 0 8", "effect give Player0 resistance infinite 5 true", "effect give Player0 saturation infinite 1 true");
            d.check("wear: a cape that moves like cloth", () -> cape(d, world));
            d.check("wear: designs, emblems, cuts and own pictures", () -> designs(d, world));
            d.check("wear: every kind of wings, standing, jumping, crouching and gliding", () -> wings(d, world));
            d.check("wear: together, in the inventory, and nothing left when off", () -> together(d, world));
        }
    }

    private static void run(TestSingleplayerContext world, String... commands) {
        for (String c : commands) world.getServer().runCommand(c);
    }

    private static void view(Driver d, CameraType type) {
        d.tell(() -> Minecraft.getInstance().options.setCameraType(type));
        d.game.waitTicks(2);
    }

    private static float[] end(Driver d) {
        return d.ask(() -> {
            Cloth c = ((Cape) d.module("cape")).cloth();
            return new float[] {c.x(Cloth.ROWS), c.y(Cloth.ROWS), c.z(Cloth.ROWS)};
        });
    }

    /** How far the end stands off, over two seconds: it waves in the wind, so a moment says little. */
    private static float lifted(Driver d) {
        float all = 0;
        for (int i = 0; i < 20; i++) {
            d.game.waitTicks(2);
            all += end(d)[2];
        }
        return all / 20;
    }

    private static void cape(Driver d, TestSingleplayerContext world) {
        view(d, CameraType.THIRD_PERSON_BACK);
        d.shot("cape-before");
        d.enable("cape");
        d.game.waitTicks(30);
        d.shot("cape-standing");
        float[] still = end(d);
        that(still[1] > 15 && still[2] < 4, "it doesn't hang down: " + java.util.Arrays.toString(still));
        // From the side, with Freelook's view.
        d.tell(() -> Minecraft.getInstance().player.setYBodyRot(70));
        d.game.waitTicks(1);
        d.shot("cape-side");
        d.game.getInput().holdKey(o -> o.keyUp);
        d.game.waitTicks(20);
        float walking = lifted(d);
        d.shot("cape-walking");
        d.game.getInput().holdKey(o -> o.keySprint);
        d.game.waitTicks(20);
        that(d.ask(() -> Minecraft.getInstance().player.isSprinting()), "doesn't sprint");
        float running = lifted(d);
        d.shot("cape-running");
        d.game.getInput().releaseKey(o -> o.keySprint);
        d.game.getInput().releaseKey(o -> o.keyUp);
        that(walking > still[2] + 2 && running > walking, "it doesn't lift: " + still[2] + ", walking " + walking + ", running " + running);
        d.game.waitTicks(30);
        that(end(d)[2] < walking, "it doesn't come down again");
        d.game.getInput().holdKey(o -> o.keyShift);
        d.game.waitTicks(16);
        d.shot("cape-crouching");
        d.game.getInput().releaseKey(o -> o.keyShift);
        run(world, "item replace entity Player0 armor.chest with diamond_chestplate");
        d.game.waitTicks(16);
        d.shot("cape-armour");
        run(world, "item replace entity Player0 armor.chest with elytra");
        d.game.waitTicks(10);
        d.shot("cape-elytra");
        run(world, "clear Player0", "effect give Player0 slow_falling 1 0 true", "tp Player0 0.5 0 0.5 0 8");
        d.game.waitTicks(46);
        d.shot("cape-falling");
        that(end(d)[1] < 6, "falling doesn't blow it up: " + end(d)[1]);
        d.until("the ground", 200, () -> Minecraft.getInstance().player.onGround());
        run(world, "time set midnight");
        d.game.waitTicks(30);
        d.shot("cape-night");
        run(world, "time set noon");
    }

    private static void design(Driver d, CapeDesign.Pattern pattern, Emblem emblem, CapeDesign.Cut cut, int first, int second, int sign, boolean trim) {
        d.<ModeSetting<CapeDesign.Pattern>>set("cape", "Design", s -> s.set(pattern));
        d.<ModeSetting<Emblem>>set("cape", "Emblem", s -> s.set(emblem));
        d.<ModeSetting<CapeDesign.Cut>>set("cape", "Lower edge", s -> s.set(cut));
        d.<ColorSetting>set("cape", "Colour", s -> s.set(first));
        d.<ColorSetting>set("cape", "Second colour", s -> s.set(second));
        d.<ColorSetting>set("cape", "Emblem and trim", s -> s.set(sign));
        d.<BoolSetting>set("cape", "Trim", s -> s.set(trim));
        d.game.waitTicks(16);
    }

    private static void designs(Driver d, TestSingleplayerContext world) throws Exception {
        d.enable("cape");
        d.page("render", "cape");
        view(d, CameraType.THIRD_PERSON_BACK);
        int[][] colours = {{0xFF0B1024, 0xFF2589FF, 0xFFCFE2FF}, {0xFF2B0A12, 0xFFC02040, 0xFFF2CB62}, {0xFF07131F, 0xFF3FD0C9, 0xFFFFFFFF}, {0xFF150A24, 0xFF8B4DFF, 0xFFE8C9FF}};
        CapeDesign.Pattern[] patterns = CapeDesign.Pattern.values();
        for (int i = 0; i < patterns.length - 1; i++) {
            int[] c = colours[i % 4];
            design(d, patterns[i], Emblem.values()[1 + i], CapeDesign.Cut.values()[i % 4], c[0], c[1], c[2], i % 3 != 1);
            d.shot("design-" + patterns[i].name().toLowerCase(Locale.ROOT));
        }
        java.nio.file.Path folder = d.ask(unity.rendering.pictures.OwnPictures::folder);
        java.nio.file.Files.createDirectories(folder);
        // A target on stripes, and a ball that goes from left to right.
        Pics.png(folder.resolve("badge.png"), 200, 260, (x, y) -> (int) (Math.hypot(x - 100, y - 110) / 18) % 2 == 0 && Math.hypot(x - 100, y - 110) < 90 ? 0xFFE02040 : y / 26 % 2 == 0 ? 0xFFF4F4F4 : 0xFFC9D6F2);
        Pics.gif(folder.resolve("party.gif"), 160, 160, 4, 120, (f, x, y) -> Math.hypot(x - 50 - f * 20, y - 80) < 26 ? 0xFFFFC020 : (x / 20 + y / 20) % 2 == 0 ? 0xFF203070 : 0xFF102040);
        d.tell(unity.rendering.pictures.OwnPictures::changed);
        design(d, CapeDesign.Pattern.YOUR_PICTURE, Emblem.NONE, CapeDesign.Cut.STRAIGHT, colours[0][0], colours[0][1], colours[0][2], true);
        for (String name : new String[] {"badge.png", "party.gif"}) {
            d.<ChoiceSetting>set("cape", "Picture", s -> s.set(name));
            d.game.waitTicks(30);
            d.shot("design-own-" + name.replace('.', '-'));
        }
        d.tell(() -> d.module("cape").settings().forEach(unity.setting.Setting::reset));
        d.game.waitTicks(16);
    }

    private static void wings(Driver d, TestSingleplayerContext world) {
        d.tell(() -> d.module("cape").setEnabled(false));
        d.enable("wings");
        d.page("render", "wings");
        for (WingKind kind : WingKind.values()) {
            String name = "wings-" + kind.name().toLowerCase(Locale.ROOT);
            d.<ModeSetting<WingKind>>set("wings", "Kind", s -> s.set(kind));
            run(world, "tp Player0 0.5 -60 0.5 0 8", "clear Player0");
            view(d, CameraType.THIRD_PERSON_BACK);
            d.game.waitTicks(30);
            d.shot(name + "-standing");
            float rest = spread(d);
            view(d, CameraType.THIRD_PERSON_FRONT);
            d.shot(name + "-front");
            view(d, CameraType.THIRD_PERSON_BACK);
            d.game.getInput().holdKey(o -> o.keyShift);
            d.game.waitTicks(16);
            float low = spread(d);
            if (kind == WingKind.ANGEL) d.shot(name + "-crouching");
            d.game.getInput().releaseKey(o -> o.keyShift);
            run(world, "item replace entity Player0 armor.chest with elytra", "tp Player0 0.5 20 0.5 0 8");
            d.game.waitTicks(12);
            if (kind == WingKind.ANGEL) d.shot(name + "-falling");
            d.game.getInput().holdKeyFor(o -> o.keyJump, 3);
            d.until("gliding", 40, () -> Minecraft.getInstance().player.isFallFlying());
            d.game.waitTicks(14);
            float wide = spread(d);
            d.shot(name + "-gliding");
            that(low < rest - 0.1f && wide > 0.8f, kind + " isn't folded and spread: crouching " + low + ", standing " + rest + ", gliding " + wide);
        }
        run(world, "tp Player0 0.5 -60 0.5 0 8");
        d.game.waitTicks(20);
        d.<BoolSetting>set("wings", "In place of the elytra", s -> s.set(false));
        d.<ModeSetting<WingKind>>set("wings", "Kind", s -> s.set(WingKind.DRAGON));
        d.<BoolSetting>set("wings", "Own colours", s -> s.set(true));
        d.<NumberSetting>set("wings", "Size", s -> s.set(140.0));
        d.game.waitTicks(30);
        d.shot("wings-own-colours-over-elytra");
        d.tell(() -> d.module("wings").settings().forEach(unity.setting.Setting::reset));
        run(world, "clear Player0", "time set midnight");
        d.<ModeSetting<WingKind>>set("wings", "Kind", s -> s.set(WingKind.ENERGY));
        d.game.waitTicks(30);
        d.shot("wings-night");
        run(world, "time set noon");
    }

    private static float spread(Driver d) {
        return d.ask(() -> ((Wings) d.module("wings")).flight().spread());
    }

    private static void together(Driver d, TestSingleplayerContext world) {
        d.enable("cape");
        d.<ModeSetting<WingKind>>set("wings", "Kind", s -> s.set(WingKind.ANGEL));
        var vega = Worlds.join(world.getServer(), "Vega");
        run(world, "tp Vega 2.5 -60 3 0 8", "item replace entity Player0 armor.chest with iron_chestplate");
        view(d, CameraType.THIRD_PERSON_BACK);
        d.game.waitTicks(30);
        d.shot("wear-together");
        d.enable("emotes");
        d.tell(() -> ((unity.modules.render.Emotes) d.module("emotes")).play(unity.players.moves.Emote.BOW));
        view(d, CameraType.THIRD_PERSON_BACK);
        d.game.waitTicks(16);
        d.shot("wear-bowing");
        d.game.waitTicks(40);
        d.game.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
        d.game.waitTicks(10);
        d.shot("wear-inventory");
        d.game.setScreen(() -> null);
        run(world, "effect give Player0 invisibility 5 0 true");
        d.game.waitTicks(10);
        d.shot("wear-invisible");
        run(world, "effect clear Player0 invisibility", "clear Player0");
        d.tell(() -> {
            for (String id : new String[] {"cape", "wings", "emotes"}) d.module(id).setEnabled(false);
        });
        d.game.waitTicks(6);
        d.shot("wear-off");
        d.tell(() -> d.module("cape").settings().forEach(unity.setting.Setting::reset));
        world.getServer().runOnServer(s -> s.getPlayerList().remove(vega));
        view(d, CameraType.FIRST_PERSON);
    }
}
