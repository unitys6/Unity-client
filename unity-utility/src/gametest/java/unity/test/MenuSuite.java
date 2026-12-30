package unity.test;

import static unity.test.Driver.LOG;
import static unity.test.Driver.that;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import unity.modules.render.MainMenu;
import unity.setting.BoolSetting;

/** Minecraft's menus before a world is open. */
@SuppressWarnings("UnstableApiUsage")
final class MenuSuite {
    private MenuSuite() {}

    static void run(Driver d) {
        if (!Driver.wants("menu:")) return;
        d.check("menu: the night sky with your character", () -> sky(d));
        d.check("menu: every window size", () -> sizes(d));
        d.check("menu: a picture of your own behind it", () -> own(d));
        d.check("menu: switched off it's Minecraft's own", () -> off(d));
    }

    private static int[] pixels(Driver d) {
        var file = d.game.takeScreenshot("menu-now");
        try {
            var image = javax.imageio.ImageIO.read(file.toFile());
            return image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    private static double different(int[] a, int[] b) {
        int n = 0;
        for (int i = 0; i < a.length; i++) if (Math.abs((a[i] >> 8 & 255) - (b[i] >> 8 & 255)) > 12) n++;
        return n / (double) a.length;
    }

    private static void sky(Driver d) {
        d.game.getInput().resizeWindow(1600, 900);
        d.tell(() -> Minecraft.getInstance().setScreen(new TitleScreen()));
        d.game.waitTicks(20);
        d.game.getInput().setCursorPos(500, 300);
        d.game.waitTicks(20);
        String drawn = Seen.in(d, 2);
        that(Seen.has(drawn, "Singleplayer") && Seen.has(drawn, d.ask(() -> Minecraft.getInstance().getUser().getName())), "the buttons or the name are missing: " + drawn.replace('\n', '|'));
        d.shot("menu");
        int[] one = pixels(d);
        d.game.waitTicks(40);
        double moved = different(one, pixels(d));
        LOG.info("RESULT {} % of the picture changed in two seconds", Math.round(moved * 1000) / 10d);
        that(moved > 0.001, "nothing moves");
        d.game.getInput().setCursorPos(1500, 850);
        d.game.waitTicks(20);
        d.shot("menu-looking");
        d.<BoolSetting>set("main-menu", "Your character", s -> s.set(false));
        d.game.waitTicks(3);
        that(!Seen.has(Seen.in(d, 2), d.ask(() -> Minecraft.getInstance().getUser().getName())), "the character is still there");
        d.<BoolSetting>set("main-menu", "Your character", s -> s.set(true));
        d.tell(() -> Minecraft.getInstance().setScreen(new SelectWorldScreen(new TitleScreen())));
        d.game.waitTicks(30);
        d.shot("menu-worlds");
        d.tell(() -> Minecraft.getInstance().setScreen(new OptionsScreen(new TitleScreen(), Minecraft.getInstance().options)));
        d.game.waitTicks(10);
        d.shot("menu-options");
        d.tell(() -> Minecraft.getInstance().setScreen(new TitleScreen()));
    }

    private static void sizes(Driver d) {
        for (int[] size : new int[][] {{854, 480}, {1920, 1080}, {640, 900}}) {
            d.game.getInput().resizeWindow(size[0], size[1]);
            d.game.waitTicks(15);
            d.shot("menu-" + size[0]);
        }
        d.game.getInput().resizeWindow(1280, 720);
        d.game.waitTicks(5);
    }

    private static void own(Driver d) {
        d.<BoolSetting>set("main-menu", "Your character", s -> s.set(true));
        // Something that can be told apart from everything else: green, with a red stripe.
        Pics.png(unity.rendering.pictures.OwnPictures.folder().resolve("back.png"), 1600, 900, (x, y) -> y > 440 && y < 460 ? 0xFFFF0000 : 0xFF00A040);
        unity.rendering.pictures.OwnPictures.changed();
        d.<unity.setting.ChoiceSetting>set("main-menu", "Background", s -> s.set("back.png"));
        d.game.waitTicks(20);
        int[] now = pixels(d);
        int green = 0;
        for (int c : now) if ((c >> 8 & 255) > 150 && (c >> 16 & 255) < 20) green++;
        LOG.info("RESULT {} % of the window is the picture", green * 100 / now.length);
        that(green > now.length / 2, "the picture isn't there");
        d.shot("menu-picture");
        d.<unity.setting.ChoiceSetting>set("main-menu", "Background", s -> s.set("gone.png"));
        d.game.waitTicks(20);
        d.shot("menu-picture-gone");
        d.<unity.setting.ChoiceSetting>set("main-menu", "Background", s -> s.set(MainMenu.SKY));
        d.game.waitTicks(5);
    }

    private static void off(Driver d) {
        int[] on = pixels(d);
        d.disable("main-menu");
        d.game.waitTicks(10);
        that(different(on, pixels(d)) > 0.3, "the sky is still there");
        that(d.ask(() -> !Driver.unity().modules.get(MainMenu.class).isEnabled()), "the module is on");
        d.shot("menu-off");
        d.enable("main-menu");
        d.game.waitTicks(3);
    }
}
