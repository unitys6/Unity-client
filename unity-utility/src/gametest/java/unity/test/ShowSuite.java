package unity.test;

import static unity.test.Driver.LOG;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.function.IntPredicate;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.world.entity.player.PlayerModelType;
import org.lwjgl.glfw.GLFW;
import unity.UnityClient;
import unity.modules.render.CustomPearls;
import unity.modules.render.CustomSkins;
import unity.modules.render.CustomSky;
import unity.modules.render.CustomTotems;
import unity.modules.render.Hitbox;
import unity.modules.render.Knives;
import unity.rendering.items.Showing;
import unity.rendering.items.Tone;
import unity.rendering.pictures.OwnPictures;
import unity.setting.BoolSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;

/** How things look: your hands, hitboxes, the shield, totems, pearls, wet ground and the light around you. */
@SuppressWarnings("UnstableApiUsage")
final class ShowSuite {
    private static final List<String> HELD = List.of("diamond_sword", "netherite_pickaxe", "diamond_axe", "mace", "trident", "stick", "blaze_rod", "torch", "stone", "oak_stairs", "chest", "totem_of_undying", "golden_apple",
        "end_crystal", "ender_pearl", "shield", "bow", "crossbow", "spyglass", "fishing_rod", "white_banner", "flint_and_steel", "water_bucket", "poppy");

    private ShowSuite() {}

    static void run(Driver d) {
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            d.game.getInput().resizeWindow(1280, 720);
            run(world, "gamerule minecraft:spawn_mobs false", "gamerule minecraft:advance_time false", "gamerule minecraft:advance_weather false", "time set noon", "gamemode survival Player0", "tp Player0 0.5 -60 0.5 0 0",
                "effect give Player0 saturation infinite 5 true");
            // What they find in the things built here would be in the pictures.
            d.disable("player-finder", "base-blocks", "world-finds", "storage-esp", "chunk-sleuth", "underground-map");
            d.game.waitTicks(20);
            d.check("Real Hands hold every kind of item", () -> hands(d, world));
            d.check("Real Hands draw a bow and a crossbow with both", () -> strings(d, world));
            d.check("Inspect shows the item in every way, and puts it back", () -> inspect(d, world));
            d.check("Glass Skin turns you and your armour into glass", () -> glass(d, world));
            d.check("Custom Skins wear a PNG, an old one, and somebody else's", () -> skins(d, world));
            d.check("View Model lowers the shield, held and raised", () -> shield(d, world));
            d.check("Hitbox changes its colour in reach", () -> hitbox(d, world));
            d.check("Custom Totems recolour the item and the pop", () -> totems(d, world));
            d.check("Custom Pearls recolour pearls, and light up where they land", () -> pearls(d, world));
            d.check("Mirror Ground mirrors the world in flat ground", () -> mirror(d, world));
            d.check("Shaders shade corners and leave the sky alone", () -> shaders(d, world));
            d.check("Custom Sky has planets and falling stars", () -> planets(d, world));
            d.check("Glowing Outline goes around your own player", () -> glow(d));
        }
    }

    private static void run(TestSingleplayerContext world, String... commands) {
        for (String c : commands) world.getServer().runCommand(c);
    }

    private static void hold(Driver d, TestSingleplayerContext world, String item, String other) {
        run(world, "item replace entity Player0 weapon.mainhand with " + item, "item replace entity Player0 weapon.offhand with " + other);
        d.game.waitTicks(5);
        // Slow weapons take their time to come up.
        d.until("the hand to come up", 80, () -> up("mainHandHeight") && up("offHandHeight"));
        d.game.waitTicks(2);
    }

    private static boolean up(String height) {
        return Driver.<Float>peek(UnityClient.mc().gameRenderer.itemInHandRenderer, ItemInHandRenderer.class, height) > 0.999f;
    }

    /** How many dots in a part of the screen, in percent of it, are of a kind. */
    private static int count(Driver d, String name, int left, int top, int right, int bottom, IntPredicate kind) {
        BufferedImage image = picture(d, name);
        int w = image.getWidth(), h = image.getHeight(), n = 0;
        for (int y = h * top / 100; y < h * bottom / 100; y++) for (int x = w * left / 100; x < w * right / 100; x++) if (kind.test(image.getRGB(x, y))) n++;
        return n;
    }

    private static BufferedImage picture(Driver d, String name) {
        try {
            return ImageIO.read(d.game.takeScreenshot(name).toFile());
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    /** How many dots differ between two pictures, in a part of them in percent. */
    private static int differ(BufferedImage a, BufferedImage b, int left, int top, int right, int bottom) {
        int w = a.getWidth(), h = a.getHeight(), n = 0;
        for (int y = h * top / 100; y < h * bottom / 100; y++) for (int x = w * left / 100; x < w * right / 100; x++) {
            int p = a.getRGB(x, y), q = b.getRGB(x, y);
            if (Math.abs((p >> 16 & 255) - (q >> 16 & 255)) + Math.abs((p >> 8 & 255) - (q >> 8 & 255)) + Math.abs((p & 255) - (q & 255)) > 24) n++;
        }
        return n;
    }

    private static void hands(Driver d, TestSingleplayerContext world) {
        // It would put the totem into the other hand.
        d.disable("auto-totem");
        d.enable("real-hands");
        List<String> without = new java.util.ArrayList<>();
        for (String item : HELD) {
            hold(d, world, item, "air");
            // A thicker arm changes nothing but the arm, so what differs is where one shows.
            BufferedImage[] arms = new BufferedImage[2];
            for (int i = 0; i < 2; i++) {
                double thick = i == 0 ? 100 : 60;
                d.<NumberSetting>set("real-hands", "Arm size", s -> s.set(thick));
                d.game.waitTicks(3);
                arms[i] = picture(d, "hand-" + item + (i == 0 ? "" : "-thin"));
            }
            int more = differ(arms[0], arms[1], 45, 30, 100, 85);
            LOG.info("MEASURE a hand at {}: {} dots", item, more);
            if (more < 600) without.add(item + " " + more);
        }
        d.<NumberSetting>set("real-hands", "Arm size", s -> s.set(100.0));
        hold(d, world, "diamond_sword", "shield");
        d.shot("hands-sword-and-shield");
        hold(d, world, "torch", "totem_of_undying");
        d.shot("hands-torch-and-totem");
        hold(d, world, "filled_map", "air");
        d.shot("hands-map");
        that(without.isEmpty(), "no hand holds " + without);

        // With nothing in it: fingers instead of Minecraft's block, and that again when it's switched off.
        hold(d, world, "air", "air");
        BufferedImage fingers = picture(d, "hands-empty");
        d.<BoolSetting>set("real-hands", "Empty hand", s -> s.set(false));
        d.game.waitTicks(2);
        int other = differ(fingers, picture(d, "hands-empty-plain"), 45, 30, 100, 85);
        d.<BoolSetting>set("real-hands", "Empty hand", s -> s.set(true));
        that(other > 2000, "an empty hand has no fingers: " + other + " dots differ");
        hold(d, world, "diamond_sword", "air");
        List<BufferedImage> kinds = new java.util.ArrayList<>();
        for (unity.rendering.items.Gloves.Look look : unity.rendering.items.Gloves.Look.values()) {
            d.<ModeSetting<unity.rendering.items.Gloves.Look>>set("real-hands", "Gloves", s -> s.set(look));
            d.game.waitTicks(2);
            BufferedImage now = picture(d, "glove-" + look.name().toLowerCase(Locale.ROOT));
            for (BufferedImage before : kinds) that(differ(before, now, 45, 30, 100, 85) > 800, look + " looks like another one");
            kinds.add(now);
        }
        d.<ModeSetting<unity.modules.render.RealHands.Style>>set("real-hands", "Style", s -> s.set(unity.modules.render.RealHands.Style.BLOCKY));
        d.game.waitTicks(2);
        that(differ(kinds.getLast(), picture(d, "hands-blocky"), 45, 30, 100, 85) > 800, "blocky looks like fingers");
        d.<ModeSetting<unity.modules.render.RealHands.Style>>set("real-hands", "Style", s -> s.set(unity.modules.render.RealHands.Style.FINGERS));
        d.<ModeSetting<unity.rendering.items.Gloves.Look>>set("real-hands", "Gloves", s -> s.set(unity.rendering.items.Gloves.Look.MIDNIGHT));
        d.enable("knives");
        d.game.waitTicks(12);
        d.shot("hands-knife");
        d.disable("knives");
        d.disable("real-hands");
    }

    private static void strings(Driver d, TestSingleplayerContext world) {
        run(world, "clear Player0", "item replace entity Player0 inventory.5 with arrow 64");
        for (String item : new String[] {"bow", "crossbow"}) {
            hold(d, world, item, "air");
            d.enable("real-hands");
            d.game.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            for (int i = 0; i < 3; i++) {
                d.game.waitTicks(i == 0 ? 5 : 7);
                d.shot("string-" + item + "-" + i);
            }
            BufferedImage both = picture(d, "string-" + item + "-both");
            d.<BoolSetting>set("real-hands", "Draw with both", s -> s.set(false));
            d.game.waitTicks(2);
            int more = differ(both, picture(d, "string-" + item + "-one"), 0, 30, 100, 85);
            LOG.info("MEASURE the other hand at the string of a {}: {} dots", item, more);
            d.<BoolSetting>set("real-hands", "Draw with both", s -> s.set(true));
            d.game.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            d.game.waitTicks(10);
            d.disable("real-hands");
            that(more > 500, "nothing pulls the string of a " + item + ": " + more + " dots");
        }
    }

    private static void inspect(Driver d, TestSingleplayerContext world) {
        hold(d, world, "netherite_sword", "air");
        d.enable("knives", "real-hands");
        d.<unity.setting.MultiSetting>set("knives", "Instead of", m -> m.set(java.util.Set.of()));
        for (Showing.Style style : Showing.Style.values()) {
            // Anew each time: the light changes as the day goes on.
            BufferedImage rest = picture(d, "inspect-rest");
            d.<ModeSetting<Knives.Way>>set("knives", "Other items", s -> s.set(Knives.Way.valueOf(style.name())));
            d.game.getInput().pressKey(GLFW.GLFW_KEY_H);
            d.until(style + " to begin", 5, Showing::busy);
            d.game.waitTicks(14);
            BufferedImage a = picture(d, "inspect-" + style.name().toLowerCase(Locale.ROOT) + "-1");
            d.game.waitTicks(10);
            BufferedImage b = picture(d, "inspect-" + style.name().toLowerCase(Locale.ROOT) + "-2");
            that(differ(rest, a, 0, 0, 100, 85) > 3000, style + " doesn't show the item");
            that(differ(a, b, 0, 0, 100, 85) > 1000, style + " doesn't move");
            d.until(style + " to end", 100, () -> !Showing.busy());
            d.game.waitTicks(4);
            // Its name above the hotbar fades in the meantime.
            int left = differ(rest, picture(d, "inspect-after"), 65, 20, 100, 85);
            that(left < 400, style + " doesn't put it back: " + left + " dots differ");
        }
        hold(d, world, "air", "air");
        d.game.getInput().pressKey(GLFW.GLFW_KEY_H);
        d.game.waitTicks(2);
        that(!d.ask(Showing::busy), "an empty hand is shown off");
        d.<unity.setting.MultiSetting>set("knives", "Instead of", m -> m.reset());
        d.disable("real-hands", "knives");
    }

    private static void shield(Driver d, TestSingleplayerContext world) {
        hold(d, world, "diamond_sword", "shield");
        BufferedImage usual = picture(d, "shield-usual");
        d.enable("view-model");
        d.game.waitTicks(20);
        that(differ(usual, picture(d, "shield-low"), 0, 20, 45, 85) > 3000, "a shield you carry isn't lower");
        d.disable("view-model");
        d.game.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        d.game.waitTicks(15);
        that(d.ask(() -> UnityClient.mc().player.isBlocking()), "it doesn't block");
        BufferedImage raised = picture(d, "shield-blocking-usual");
        d.enable("view-model");
        d.game.waitTicks(20);
        int moved = differ(raised, picture(d, "shield-blocking-low"), 0, 0, 100, 85);
        that(d.ask(() -> UnityClient.mc().player.isBlocking()), "it stops blocking");
        d.game.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        d.disable("view-model");
        that(moved > 3000, "a raised shield isn't lower: " + moved);
    }

    private static void hitbox(Driver d, TestSingleplayerContext world) {
        hold(d, world, "air", "air");
        run(world, "summon husk 0.5 -60 6.5 {NoAI:1b,Silent:1b,Rotation:[180f,0f],Tags:[\"box\"]}", "summon cow 3 -60 7 {NoAI:1b,Silent:1b,Tags:[\"box\"]}");
        d.<unity.setting.MultiSetting>set("hitbox", "Entities", s -> s.set(java.util.Set.copyOf(s.options)));
        d.enable("hitbox");
        d.<BoolSetting>set("hitbox", "Eye line", s -> s.set(true));
        d.game.waitTicks(10);
        IntPredicate white = p -> (p >> 16 & 255) > 205 && (p >> 8 & 255) > 205 && (p & 255) > 205, red = p -> (p >> 16 & 255) > 190 && (p >> 8 & 255) < 120 && (p & 255) < 130;
        int far = count(d, "hitbox-far", 40, 30, 62, 80, white), farRed = count(d, "hitbox-far", 40, 30, 62, 80, red);
        run(world, "tp Player0 0.5 -60 4 0 10");
        d.game.waitTicks(10);
        int near = count(d, "hitbox-near", 30, 5, 70, 95, red);
        LOG.info("MEASURE hitbox: {} white and {} red dots from afar, {} red ones close by", far, farRed, near);
        that(d.ask(() -> Hitbox.reaches(UnityClient.mc().player.getEyePosition(), UnityClient.mc().level.getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Husk.class, UnityClient.mc().player.getBoundingBox().inflate(8)).getFirst().getBoundingBox())), "it isn't in reach");
        that(far > 60 && farRed < 30, "from afar it isn't in its usual colour");
        that(near > 300, "close by it isn't red");
        d.disable("hitbox");
        d.tell(() -> d.module("hitbox").resetSettings());
        run(world, "kill @e[tag=box]", "tp Player0 0.5 -60 0.5 0 0");
        d.game.waitTicks(10);
    }

    private static void totems(Driver d, TestSingleplayerContext world) {
        hold(d, world, "totem_of_undying", "totem_of_undying");
        BufferedImage usual = picture(d, "totem-usual");
        d.enable("custom-totems");
        for (Tone tone : Tone.values()) {
            d.<ModeSetting<Tone>>set("custom-totems", "Style", s -> s.set(tone));
            run(world, "item replace entity Player0 weapon.mainhand with totem_of_undying", "effect clear Player0 absorption");
            // It's painted beside the game.
            d.game.waitTicks(16);
            String name = tone.name().toLowerCase(Locale.ROOT);
            int other = differ(usual, picture(d, "totem-" + name), 0, 40, 100, 85);
            that(other > 3000, tone + " looks like Minecraft's own: " + other);
            d.tell(() -> UnityClient.mc().options.setCameraType(CameraType.THIRD_PERSON_FRONT));
            run(world, "damage Player0 200 minecraft:fall");
            d.until("the totem to pop", 40, () -> unity().modules.get(CustomTotems.class).count() > 0);
            d.game.waitTicks(4);
            d.shot("totem-pop-" + name + "-1");
            d.game.waitTicks(10);
            d.shot("totem-pop-" + name + "-2");
            that(d.ask(() -> UnityClient.mc().player.isAlive()), "the totem didn't save anyone");
            d.tell(() -> UnityClient.mc().options.setCameraType(CameraType.FIRST_PERSON));
            d.until("the pop to end", 100, () -> unity().modules.get(CustomTotems.class).count() == 0);
        }
        d.game.setScreen(() -> new InventoryScreen(UnityClient.mc().player));
        d.game.waitTicks(6);
        d.shot("totem-inventory");
        d.game.setScreen(() -> null);
        d.disable("custom-totems");
    }

    private static void pearls(Driver d, TestSingleplayerContext world) {
        hold(d, world, "ender_pearl[max_stack_size=64] 16", "air");
        BufferedImage usual = picture(d, "pearl-usual");
        d.enable("custom-pearls");
        for (Tone tone : new Tone[] {Tone.VOID, Tone.FROST, Tone.EMBER, Tone.BLOSSOM}) {
            d.<ModeSetting<Tone>>set("custom-pearls", "Style", s -> s.set(tone));
            run(world, "tp Player0 0.5 -60 0.5 0 -8", "effect give Player0 resistance infinite 5 true");
            d.game.waitTicks(20);
            String name = tone.name().toLowerCase(Locale.ROOT);
            int other = differ(usual, picture(d, "pearl-" + name), 45, 30, 100, 85);
            that(other > 1500, tone + " looks like Minecraft's own: " + other);
            d.game.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            d.game.waitTicks(4);
            that(d.ask(() -> unity().modules.get(CustomPearls.class).ribbons()) == 1, "it leaves no trail");
            d.shot("pearl-" + name + "-flies");
            d.until("the pearl to land", 200, () -> unity().modules.get(CustomPearls.class).count() > 0);
            d.tell(() -> UnityClient.mc().options.setCameraType(CameraType.THIRD_PERSON_BACK));
            d.game.waitTicks(4);
            d.shot("pearl-" + name + "-lands");
            d.tell(() -> UnityClient.mc().options.setCameraType(CameraType.FIRST_PERSON));
            d.game.waitTicks(30);
        }
        d.disable("custom-pearls");
    }

    private static void mirror(Driver d, TestSingleplayerContext world) {
        hold(d, world, "diamond_sword", "air");
        // What the totem left is still at work, and its swirls would show up in the pictures.
        run(world, "effect clear Player0", "effect give Player0 saturation infinite 5 true");
        run(world, "tp Player0 0.5 -60 0.5 0 6", "fill -12 -61 -4 14 -61 40 grass_block", "fill -8 -60 14 -5 -52 17 gold_block", "fill 4 -60 16 7 -56 19 red_concrete", "fill -2 -60 24 2 -49 26 quartz_block", "fill 9 -60 8 9 -58 8 sea_lantern",
            "summon cow -1.5 -60 8 {NoAI:1b,Silent:1b,Tags:[\"box\"]}");
        d.game.waitTicks(40);
        BufferedImage dry = picture(d, "mirror-off");
        d.enable("mirror-ground");
        d.game.waitTicks(30);
        BufferedImage wet = picture(d, "mirror-on");
        int ground = differ(dry, wet, 0, 60, 60, 85), above = differ(dry, wet, 0, 0, 100, 35);
        LOG.info("MEASURE mirror: {} dots of the ground changed, {} above the horizon", ground, above);
        that(ground > 40_000, "the ground isn't wet: " + ground);
        that(above < 2500, "it changes what doesn't lie flat: " + above);
        d.<NumberSetting>set("mirror-ground", "Ripples", s -> s.set(0.0));
        d.game.waitTicks(5);
        d.shot("mirror-still");
        d.<NumberSetting>set("mirror-ground", "Ripples", s -> s.set(20.0));
        run(world, "time set 13000");
        d.game.waitTicks(30);
        d.shot("mirror-dusk");
        run(world, "time set midnight");
        d.game.waitTicks(30);
        d.shot("mirror-night");
        d.enable("custom-sky");
        d.game.waitTicks(20);
        d.shot("mirror-sky");
        d.disable("custom-sky");
        run(world, "time set noon", "fill -14 -56 -6 16 -56 42 stone");
        d.game.waitTicks(60);
        d.shot("mirror-roof");
        run(world, "fill -14 -56 -6 16 -56 42 air", "tp Player0 0.5 -60 0.5 0 70");
        d.game.waitTicks(40);
        d.shot("mirror-down");
        // Dry again while the sun shines, if that's asked for.
        d.<BoolSetting>set("mirror-ground", "Only in rain", s -> s.set(true));
        d.game.waitTicks(60);
        int left = differ(picture(d, "mirror-sunny"), picture(d, "mirror-sunny-2"), 0, 40, 60, 85);
        LOG.info("MEASURE mirror with sun: {} dots move", left);
        d.disable("mirror-ground");
        d.game.waitTicks(3);
        that(differ(picture(d, "mirror-sunny-3"), picture(d, "mirror-gone"), 0, 40, 60, 85) < 1500, "it stays after it was switched off");
        d.tell(() -> d.module("mirror-ground").resetSettings());
        run(world, "kill @e[tag=box]", "tp Player0 0.5 -60 0.5 0 0");
        d.game.waitTicks(10);
    }

    private static void glass(Driver d, TestSingleplayerContext world) {
        hold(d, world, "air", "air");
        BufferedImage arm = picture(d, "glass-arm-usual");
        d.enable("glass-skin");
        d.game.waitTicks(4);
        that(differ(arm, picture(d, "glass-arm"), 50, 40, 100, 85) > 3000, "your arm isn't glass");
        hold(d, world, "diamond_sword", "shield");
        d.tell(() -> UnityClient.mc().options.setCameraType(CameraType.THIRD_PERSON_FRONT));
        d.game.waitTicks(6);
        d.shot("glass-front");
        d.tell(() -> d.module("glass-skin").setEnabled(false));
        run(world, "item replace entity Player0 armor.head with diamond_helmet", "item replace entity Player0 armor.chest with netherite_chestplate[enchantments={protection:4}]", "item replace entity Player0 armor.legs with golden_leggings", "item replace entity Player0 armor.feet with leather_boots");
        d.game.waitTicks(10);
        BufferedImage usual = picture(d, "glass-armor-usual");
        d.enable("glass-skin");
        d.game.waitTicks(4);
        that(differ(usual, picture(d, "glass-armor"), 35, 10, 65, 90) > 3000, "armour isn't glass");
        d.<BoolSetting>set("glass-skin", "Armour too", s -> s.set(false));
        d.game.waitTicks(4);
        d.shot("glass-real-armor");
        d.<BoolSetting>set("glass-skin", "Armour too", s -> s.set(true));
        d.enable("player-glow");
        d.game.waitTicks(4);
        d.shot("glass-glow");
        d.disable("player-glow");
        d.game.setScreen(() -> new InventoryScreen(UnityClient.mc().player));
        d.game.waitTicks(6);
        d.shot("glass-inventory");
        d.game.setScreen(() -> null);
        d.disable("glass-skin");
        run(world, "clear Player0");
        d.tell(() -> UnityClient.mc().options.setCameraType(CameraType.FIRST_PERSON));
    }

    /** Draws a skin whose parts each have their own colour. */
    private static void skin(String name, int w, int h, boolean slim) {
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int k = w / 64;
        for (int[] p : new int[][] {{0, 0, 32, 16, 0xFFE0A070}, {16, 16, 24, 16, 0xFFFF2020}, {40, 16, slim ? 14 : 16, 16, 0xFF20FF20}, {32, 48, slim ? 14 : 16, 16, 0xFF20FF20}, {0, 16, 16, 16, 0xFF2020FF}, {16, 48, 16, 16, 0xFF2020FF}})
            for (int y = p[1] * k; y < Math.min(h, (p[1] + p[3]) * k); y++) for (int x = p[0] * k; x < (p[0] + p[2]) * k; x++) image.setRGB(x, y, p[4]);
        try {
            java.nio.file.Files.createDirectories(OwnPictures.folder());
            ImageIO.write(image, "png", OwnPictures.folder().resolve(name).toFile());
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static void skins(Driver d, TestSingleplayerContext world) {
        hold(d, world, "air", "air");
        skin("test-skin.png", 64, 64, true);
        skin("test-old.png", 64, 32, false);
        skin("test-large.png", 128, 128, false);
        skin("test-wrong.png", 100, 40, false);
        d.tell(OwnPictures::changed);
        d.tell(() -> UnityClient.mc().options.setCameraType(CameraType.THIRD_PERSON_FRONT));
        d.<ModeSetting<CustomSkins.From>>set("custom-skins", "From", s -> s.set(CustomSkins.From.PICTURE));
        d.enable("custom-skins");
        IntPredicate red = p -> (p >> 16 & 255) > 120 && (p >> 8 & 255) < 40 && (p & 255) < 40, green = p -> (p >> 8 & 255) > 120 && (p >> 16 & 255) < 50 && (p & 255) < 50, blue = p -> (p & 255) > 90 && (p >> 16 & 255) < 40 && (p >> 8 & 255) < 40;
        for (String name : new String[] {"test-skin.png", "test-old.png", "test-large.png"}) {
            d.<unity.setting.ChoiceSetting>set("custom-skins", "Picture", s -> s.set(name));
            d.game.waitTicks(20);
            int body = count(d, "skin-" + name, 35, 10, 65, 90, red), arms = count(d, "skin-" + name, 35, 10, 65, 90, green), legs = count(d, "skin-" + name, 35, 10, 65, 90, blue);
            LOG.info("MEASURE {}: {} dots of body, {} of arms, {} of legs", name, body, arms, legs);
            that(body > 400 && arms > 400 && legs > 400, name + " isn't worn");
            that(d.ask(() -> UnityClient.mc().player.getSkin().model()) == (name.equals("test-skin.png") ? PlayerModelType.SLIM : PlayerModelType.WIDE), name + " has the wrong arms");
        }
        d.<unity.setting.ChoiceSetting>set("custom-skins", "Picture", s -> s.set("test-wrong.png"));
        d.game.waitTicks(20);
        d.shot("skin-wrong");
        d.<ModeSetting<CustomSkins.From>>set("custom-skins", "From", s -> s.set(CustomSkins.From.PLAYER));
        var own = d.ask(() -> UnityClient.mc().player.getSkin());
        d.<unity.setting.TextSetting>set("custom-skins", "Player", s -> s.set("jeb_"));
        // Needs Mojang's servers, which this machine may not reach.
        boolean theirs = false;
        for (int i = 0; i < 200 && !theirs; i++) {
            d.game.waitTicks(1);
            theirs = !d.ask(() -> UnityClient.mc().player.getSkin()).body().equals(own.body());
        }
        LOG.info("MEASURE a skin by name: {}", theirs ? "arrived" : "nothing arrived");
        d.game.waitTicks(10);
        d.shot("skin-by-name");
        d.disable("custom-skins");
        d.game.waitTicks(4);
        that(d.ask(() -> UnityClient.mc().player.getSkin()).body().equals(own.body()), "your own skin doesn't come back");
        d.tell(() -> d.module("custom-skins").resetSettings());
        d.tell(() -> UnityClient.mc().options.setCameraType(CameraType.FIRST_PERSON));
    }

    private static void shaders(Driver d, TestSingleplayerContext world) {
        hold(d, world, "diamond_sword", "air");
        run(world, "time set 2500", "tp Player0 0.5 -60 0.5 20 10", "fill -12 -61 -4 14 -61 40 smooth_stone", "fill -8 -60 14 -5 -52 17 gold_block", "fill 4 -60 16 7 -56 19 red_concrete", "fill -2 -60 22 2 -49 24 quartz_block", "fill -4 -60 8 -4 -58 8 sea_lantern",
            "fill -6 -60 9 -5 -59 11 oak_planks", "setblock 0 -60 6 oak_stairs", "setblock 1 -60 6 stone");
        d.game.waitTicks(40);
        BufferedImage plain = picture(d, "shaders-off");
        d.enable("shaders");
        d.game.waitTicks(5);
        BufferedImage shaded = picture(d, "shaders-on");
        int land = differ(plain, shaded, 0, 50, 60, 85), sky = differ(plain, shaded, 60, 15, 100, 35);
        LOG.info("MEASURE shaders: {} dots of the land changed, {} of the sky", land, sky);
        that(land > 8000, "nothing is shaded: " + land);
        that(sky < 200, "the sky changes: " + sky);
        for (String only : new String[] {"Corners", "Sun shadows", "Bounced light"}) {
            for (String s : new String[] {"Corners", "Sun shadows", "Bounced light"}) d.<NumberSetting>set("shaders", s, n -> n.set(s.equals(only) ? 100.0 : 0.0));
            d.game.waitTicks(4);
            d.shot("shaders-only-" + only.toLowerCase(Locale.ROOT).replace(' ', '-'));
        }
        d.tell(() -> d.module("shaders").resetSettings());
        d.enable("mirror-ground");
        d.game.waitTicks(20);
        d.shot("shaders-mirror");
        d.disable("mirror-ground", "shaders");
        run(world, "time set noon", "fill -12 -61 -4 14 -61 40 grass_block", "fill -12 -60 4 14 -49 40 air", "tp Player0 0.5 -60 0.5 0 0");
        d.game.waitTicks(20);
    }

    private static void planets(Driver d, TestSingleplayerContext world) {
        hold(d, world, "air", "air");
        run(world, "time set midnight");
        d.enable("custom-sky", "mirror-ground");
        d.<BoolSetting>set("custom-sky", "Sun and moon", s -> s.set(false));
        d.<NumberSetting>set("custom-sky", "Planets", s -> s.set(100.0));
        for (CustomSky.Style style : CustomSky.Style.values()) {
            d.<ModeSetting<CustomSky.Style>>set("custom-sky", "Sky", s -> s.set(style));
            run(world, "tp Player0 0.5 -60 0.5 -132 -8");
            d.game.waitTicks(12);
            d.shot("planets-" + style.name().toLowerCase(Locale.ROOT) + "-giant");
            run(world, "tp Player0 0.5 -60 0.5 50 -8");
            d.game.waitTicks(12);
            d.shot("planets-" + style.name().toLowerCase(Locale.ROOT) + "-moon");
        }
        d.<ModeSetting<CustomSky.Style>>set("custom-sky", "Sky", s -> s.set(CustomSky.Style.GALAXY));
        run(world, "tp Player0 0.5 -60 0.5 -132 -8");
        d.game.waitTicks(12);
        BufferedImage with = picture(d, "planets-with");
        d.<NumberSetting>set("custom-sky", "Planets", s -> s.set(0.0));
        d.game.waitTicks(4);
        int sky = differ(with, picture(d, "planets-without"), 20, 10, 80, 50);
        LOG.info("MEASURE planets: {} dots of the sky", sky);
        that(sky > 15_000, "there's no planet: " + sky);
        d.disable("custom-sky", "mirror-ground");
        d.tell(() -> d.module("custom-sky").resetSettings());
        run(world, "time set noon", "tp Player0 0.5 -60 0.5 0 0");
        d.game.waitTicks(10);
    }

    private static void glow(Driver d) {
        d.tell(() -> UnityClient.mc().options.setCameraType(CameraType.THIRD_PERSON_BACK));
        d.game.waitTicks(10);
        BufferedImage without = picture(d, "glow-off");
        d.enable("player-glow");
        d.game.waitTicks(10);
        BufferedImage with = picture(d, "glow-on");
        int lit = differ(without, with, 30, 20, 70, 85), rest = differ(without, with, 0, 20, 25, 85);
        LOG.info("MEASURE glow around yourself: {} dots, {} elsewhere", lit, rest);
        that(lit > 3000, "nothing glows: " + lit);
        that(rest < 500, "it glows elsewhere: " + rest);
        // With ESP's light at the same time.
        d.enable("esp");
        d.game.waitTicks(10);
        d.shot("glow-with-esp");
        d.disable("esp", "player-glow");
        d.tell(() -> UnityClient.mc().options.setCameraType(CameraType.FIRST_PERSON));
    }
}
