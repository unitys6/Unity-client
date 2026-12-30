package unity.test;

import static unity.test.Driver.same;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import com.mojang.blaze3d.platform.NativeImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unity.UnityClient;
import unity.modules.render.BreakAnimation;
import unity.modules.render.Freecam;
import unity.modules.render.Freelook;
import unity.modules.render.Shockwave;
import unity.modules.render.StepTiles;
import unity.modules.render.Zoom;
import unity.rendering.camera.View;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;

/** The camera and everything drawn over the world: that it shows, and that nobody else could tell. */
@SuppressWarnings("UnstableApiUsage")
final class VisualSuite {
    private static final Logger LOG = LoggerFactory.getLogger("unity-test");

    private VisualSuite() {}

    /** Where the player stands and looks, for the client and for the server, and where the camera does. */
    private record Poses(Vec3 client, float yaw, float pitch, Vec3 server, float serverYaw, Vec3 camera, float cameraYaw) {}

    private static Poses poses(Driver d, TestSingleplayerContext world) {
        var server = world.getServer().computeOnServer(s -> {
            var p = s.getPlayerList().getPlayers().getFirst();
            return new Object[]{p.position(), p.getYRot()};
        });
        return d.ask(() -> {
            var mc = UnityClient.mc();
            var camera = mc.gameRenderer.getMainCamera();
            return new Poses(mc.player.position(), mc.player.getYRot(), mc.player.getXRot(), (Vec3) server[0], (float) server[1], camera.position(), camera.yRot());
        });
    }

    private static void stayed(Poses before, Poses now) {
        that(before.client.distanceTo(now.client) < 0.01, "the player moved from " + before.client + " to " + now.client);
        that(before.server.distanceTo(now.server) < 0.01, "the server moved the player from " + before.server + " to " + now.server);
        same(before.yaw, now.yaw, "the player's yaw");
        same(before.pitch, now.pitch, "the player's pitch");
        same(before.serverYaw, now.serverYaw, "the yaw the server knows");
    }

    private static <T> T module(Class<T> type) {
        return type.cast(unity().modules.all().stream().filter(type::isInstance).findFirst().orElseThrow());
    }

    private static void set(unity.modules.Module module, String setting, boolean to) {
        module.settings().stream().filter(x -> x.id.equals(setting)).findFirst().orElseThrow().load(new com.google.gson.JsonPrimitive(to));
    }

    private static List<View.Status> statuses(Driver d) {
        return d.ask(() -> unity().camera.statuses());
    }

    /** Average colour of a part of the picture, given in fractions: red, green, blue from 0 to 255. */
    private static double[] color(Driver d, String name, double x0, double y0, double x1, double y1) {
        Path file = d.game.takeScreenshot(name);
        try (var in = Files.newInputStream(file); NativeImage image = NativeImage.read(in)) {
            double[] sum = new double[3];
            int n = 0;
            for (int y = (int) (y0 * image.getHeight()); y < y1 * image.getHeight(); y += 2) {
                for (int x = (int) (x0 * image.getWidth()); x < x1 * image.getWidth(); x += 2, n++) {
                    int c = image.getPixel(x, y);
                    sum[0] += c >> 16 & 255;
                    sum[1] += c >> 8 & 255;
                    sum[2] += c & 255;
                }
            }
            for (int i = 0; i < 3; i++) sum[i] /= n;
            return sum;
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** How many pixels of two pictures clearly differ, as a part of all of them. */
    private static double changed(Driver d, String first, Runnable between, String second) {
        Path a = d.game.takeScreenshot(first);
        between.run();
        Path b = d.game.takeScreenshot(second);
        try (var in = Files.newInputStream(a); var in2 = Files.newInputStream(b); NativeImage one = NativeImage.read(in); NativeImage two = NativeImage.read(in2)) {
            int n = 0, all = 0;
            // The lower half: the HUD's numbers are at the top.
            for (int y = one.getHeight() / 2; y < one.getHeight(); y += 2) {
                for (int x = 0; x < one.getWidth(); x += 2, all++) {
                    int p = one.getPixel(x, y), q = two.getPixel(x, y);
                    if (Math.abs((p >> 16 & 255) - (q >> 16 & 255)) + Math.abs((p >> 8 & 255) - (q >> 8 & 255)) + Math.abs((p & 255) - (q & 255)) > 40) n++;
                }
            }
            return (double) n / all;
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static double[] sky(Driver d, String name) {
        return color(d, name, 0.3, 0.15, 0.7, 0.4);
    }

    private static double away(double[] a, double[] b) {
        return Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) + Math.abs(a[2] - b[2]);
    }

    private static String text(double[] c) {
        return "%.0f %.0f %.0f".formatted(c[0], c[1], c[2]);
    }

    private static double flown(Driver d, TestSingleplayerContext world, int ticks) {
        Vec3 from = poses(d, world).camera;
        long start = System.nanoTime();
        d.game.waitTicks(ticks);
        return poses(d, world).camera.distanceTo(from) / ((System.nanoTime() - start) / 1e9);
    }

    private static void keepGoing(Driver d, TestSingleplayerContext world) {
        world.getServer().runCommand("tp Player0 0 -60 0 0 0");
        d.game.waitTicks(10);
        var in = d.game.getInput();
        in.holdKey(o -> o.keyUp);
        d.game.waitTicks(8);
        d.enable("freecam");
        d.game.waitTicks(10);
        Poses away = poses(d, world);
        d.game.waitTicks(10);
        that(poses(d, world).camera.distanceTo(away.camera) < 0.5, "the key that was held before flies the camera");
        in.releaseKey(o -> o.keyUp);
        d.game.waitTicks(5);
        Poses before = poses(d, world);
        d.game.waitTicks(20);
        Poses now = poses(d, world);
        LOG.info("RESULT the body went on for {} blocks in a second", now.server.distanceTo(before.server));
        that(now.server.distanceTo(before.server) > 3, "only went " + now.server.distanceTo(before.server));
        that(statuses(d).getFirst().value().endsWith("x \u00b7 W"), "says it's doing " + statuses(d).getFirst().value());
        d.shot("keep-going");
        // Pressed again, the key is the camera's, and the body still walks.
        in.holdKey(o -> o.keyUp);
        d.game.waitTicks(20);
        in.releaseKey(o -> o.keyUp);
        Poses flown = poses(d, world);
        that(flown.camera.distanceTo(now.camera) > 3, "the key doesn't fly the camera");
        that(flown.server.distanceTo(now.server) > 3, "the body stopped when the camera flew");
        d.game.setScreen(() -> new net.minecraft.client.gui.screens.ChatScreen("", false));
        d.game.waitTicks(5);
        Vec3 from = poses(d, world).server;
        d.game.waitTicks(20);
        that(poses(d, world).server.distanceTo(from) > 3, "stops while chat is open");
        d.close();
        d.disable("freecam");
        d.game.waitTicks(10);
        from = poses(d, world).server;
        d.game.waitTicks(10);
        that(poses(d, world).server.distanceTo(from) < 0.05, "walks on after the camera is back");
        // Crouching and mining at the same time.
        BlockPos wall = d.ask(() -> UnityClient.mc().player.blockPosition()).offset(0, 1, 2);
        for (int i = 0; i < 3; i++) world.getServer().runCommand("setblock %d %d %d dirt".formatted(wall.getX(), wall.getY(), wall.getZ() + i));
        d.tell(() -> UnityClient.mc().player.setPos(wall.getX() + 0.5, UnityClient.mc().player.getY(), wall.getZ() - 1.5));
        d.game.waitTicks(10);
        in.holdKey(o -> o.keyShift);
        in.holdMouse(0);
        d.game.waitTicks(3);
        d.enable("freecam");
        d.game.waitTicks(3);
        in.releaseMouse(0);
        in.releaseKey(o -> o.keyShift);
        d.until("the body to mine three blocks", 200, () -> UnityClient.mc().level.getBlockState(wall.offset(0, 0, 2)).isAir());
        that(world.getServer().computeOnServer(s -> s.overworld().getBlockState(wall.offset(0, 0, 1)).isAir()), "the server doesn't know about it");
        that(d.ask(() -> UnityClient.mc().player.isShiftKeyDown()), "stopped crouching");
        that(statuses(d).getFirst().value().endsWith("x \u00b7 Sneak + Mine"), "says it's doing " + statuses(d).getFirst().value());
        d.shot("keep-mining");
        d.disable("freecam");
        d.game.waitTicks(5);
        that(!d.ask(() -> UnityClient.mc().options.keyAttack.isDown()), "the mouse button stays down");
        that(!d.ask(() -> UnityClient.mc().player.isShiftKeyDown()), "goes on crouching after the camera is back");
        // Switched off, the body stands still.
        d.tell(() -> set(module(Freecam.class), "keep-going", false));
        in.holdKey(o -> o.keyUp);
        d.game.waitTicks(5);
        d.enable("freecam");
        d.game.waitTicks(10);
        from = poses(d, world).server;
        d.game.waitTicks(10);
        that(poses(d, world).server.distanceTo(from) < 0.05, "walks although that's switched off");
    }

    static void run(Driver d) {
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            d.game.getInput().resizeWindow(1280, 720);
            var server = world.getServer();
            server.runCommand("gamemode survival @p");
            server.runCommand("time set noon");
            d.tell(() -> {
                UnityClient.mc().player.setYRot(0);
                UnityClient.mc().player.setXRot(0);
            });
            d.game.waitTicks(20);
            camera(d, world);
            world(d, world);
            picture(d, world);
            // Last, as they leave you far away.
            d.check("a loading screen ends although the camera was away: another area under the same name", () -> loads(d, world, "area"));
            d.check("a loading screen ends although the camera was away: another dimension", () -> loads(d, world, "dimension"));
        }
    }

    /**
     * Minecraft's loading screen waits until the place your body is in has been drawn, so a camera that stays
     * somewhere else keeps it up. Networks and random teleports often move you between areas that have the same
     * dimension name: the client's world is kept then, and only your body is a new one.
     */
    private static void loads(Driver d, TestSingleplayerContext world, String how) {
        var server = world.getServer();
        server.runCommand("gamemode creative @p");
        for (String camera : List.of("freecam", "freelook", "")) {
            d.tell(() -> {
                UnityClient.mc().player.setYRot(90);
                UnityClient.mc().player.setXRot(-25);
            });
            d.game.waitTicks(3);
            if (!camera.isEmpty()) d.enable(camera);
            if (camera.equals("freecam")) d.game.getInput().holdKeyFor(o -> o.keyUp, 25);
            d.game.waitTicks(5);
            var body = d.ask(() -> UnityClient.mc().player);
            boolean there = d.ask(() -> UnityClient.mc().level.dimension() == net.minecraft.world.level.Level.OVERWORLD);
            server.runOnServer(s -> {
                var player = s.getPlayerList().getPlayers().getFirst();
                if (how.equals("dimension")) {
                    var to = s.getLevel(there ? net.minecraft.world.level.Level.END : net.minecraft.world.level.Level.OVERWORLD);
                    player.teleportTo(to, player.getX() + 400, 120, player.getZ(), java.util.Set.of(), 90, -25, true);
                    return;
                }
                var level = player.level();
                player.connection.send(new net.minecraft.network.protocol.game.ClientboundRespawnPacket(player.createCommonSpawnInfo(level), net.minecraft.network.protocol.game.ClientboundRespawnPacket.KEEP_ALL_DATA));
                player.connection.teleport(player.getX() + 2000, 120, player.getZ(), 90, -25);
                s.getPlayerList().sendLevelInfo(player, level);
                s.getPlayerList().sendAllPlayerInfo(player);
            });
            d.until("the new body", 200, () -> UnityClient.mc().player != null && UnityClient.mc().player != body);
            long from = System.nanoTime();
            d.until("the loading screen to end", 4000, () -> !(UnityClient.mc().screen instanceof net.minecraft.client.gui.screens.LevelLoadingScreen));
            double took = (System.nanoTime() - from) / 1e9;
            LOG.info("Loading another {} with {}: {} s", how, camera.isEmpty() ? "no camera" : camera, took);
            that(took < 15, "it took " + took + " s with " + camera);
            that(camera.isEmpty() || !d.on(camera), camera + " is still on");
            d.game.waitTicks(10);
            Poses now = poses(d, world);
            that(now.camera.distanceTo(now.client) < 2.5, "the camera is " + now.camera.distanceTo(now.client) + " away");
        }
        server.runCommand("gamemode survival @p");
    }

    private static void camera(Driver d, TestSingleplayerContext world) {
        d.check("the wheel's steps come back to where they began", () -> {
            for (double start : new double[]{0.1, 1, 2, 5}) {
                double speed = start;
                int steps = 0;
                for (; speed < 9; steps++) speed = Freecam.faster(speed, true);
                for (; steps > 0; steps--) speed = Freecam.faster(speed, false);
                same(start, speed, "after going up and back down from " + start);
            }
            double speed = 1;
            for (int i = 0; i < 100; i++) speed = Freecam.faster(speed, true);
            same(10.0, speed, "fastest");
            for (int i = 0; i < 100; i++) speed = Freecam.faster(speed, false);
            same(0.1, speed, "slowest");
        });
        d.check("freecam flies while the player stays, for the server too", () -> {
            Poses before = poses(d, world);
            d.enable("freecam");
            d.game.waitTicks(4);
            d.game.getInput().holdKey(o -> o.keyUp);
            d.game.waitTicks(20);
            // Minecraft leaves out the first movement after it took hold of the mouse.
            d.game.getInput().moveCursor(10, 0);
            d.game.waitTick();
            d.game.getInput().moveCursor(200, 60);
            d.game.waitTicks(20);
            d.game.getInput().releaseKey(o -> o.keyUp);
            d.game.waitTicks(10);
            Poses now = poses(d, world);
            stayed(before, now);
            that(now.camera.distanceTo(before.camera) > 3, "the camera only went " + now.camera.distanceTo(before.camera) + " blocks");
            that(Math.abs(now.cameraYaw - before.cameraYaw) > 5, "the camera didn't turn");
            that(d.ask(() -> UnityClient.mc().gameRenderer.getMainCamera().isDetached()), "the body isn't drawn");
            d.shot("freecam");
        });
        d.check("the wheel changes how fast it flies, and says so at the bottom", () -> {
            same("1.0x", statuses(d).getFirst().value(), "speed at first");
            int slot = d.ask(() -> UnityClient.mc().player.getInventory().getSelectedSlot());
            d.game.getInput().holdKey(o -> o.keyUp);
            d.game.waitTicks(15);
            double normal = flown(d, world, 20);
            // Back the way it came: there's an end to how far it may go.
            d.game.getInput().releaseKey(o -> o.keyUp);
            d.game.getInput().holdKey(o -> o.keyDown);
            for (int i = 0; i < 12; i++) d.game.getInput().scroll(1);
            d.game.waitTicks(12);
            same("3.0x", statuses(d).getFirst().value(), "after scrolling up");
            double fast = flown(d, world, 14);
            for (int i = 0; i < 17; i++) d.game.getInput().scroll(-1);
            d.game.waitTicks(15);
            same("0.5x", statuses(d).getFirst().value(), "after scrolling down");
            double slow = flown(d, world, 20);
            d.game.getInput().releaseKey(o -> o.keyDown);
            LOG.info("Freecam: {} b/s at 1x, {} at 3x, {} at 0.5x", normal, fast, slow);
            that(fast > normal * 2 && fast < normal * 4, normal + " at 1x but " + fast + " at 3x");
            that(slow > normal * 0.3 && slow < normal * 0.75, normal + " at 1x but " + slow + " at 0.5x");
            same(slot, d.ask(() -> UnityClient.mc().player.getInventory().getSelectedSlot()), "the hotbar's slot");
            // Below the middle, above the hearts.
            float[] at = d.ask(() -> {
                var pill = (unity.hud.HudModule) d.module("view-status");
                return new float[]{pill.y(720) / 720, (pill.y(720) + pill.height()) / 720};
            });
            that(at[0] > 0.6 && at[1] < 0.85, "the pill is at " + java.util.Arrays.toString(at) + " of the screen's height");
        });
        d.check("clicks don't reach the world meanwhile", () -> {
            BlockPos under = d.ask(() -> UnityClient.mc().player.blockPosition().below());
            Poses before = poses(d, world);
            d.game.getInput().holdMouseFor(0, 20);
            d.game.waitTicks(5);
            stayed(before, poses(d, world));
            that(!d.ask(() -> UnityClient.mc().gameMode.isDestroying()), "it's digging");
            that(d.ask(() -> !UnityClient.mc().level.getBlockState(under).isAir()), "the ground is gone");
        });
        d.check("losing health brings the camera back", () -> {
            that(d.on("freecam"), "it was off already");
            world.getServer().runCommand("damage @p 2");
            d.until("the camera to come back", 40, () -> !d.module("freecam").isEnabled());
            d.game.waitTicks(20);
            Poses now = poses(d, world);
            that(now.camera.distanceTo(now.client) < 2, "the camera is " + now.camera.distanceTo(now.client) + " away");
            same(0, statuses(d).size(), "pills");
            world.getServer().runCommand("effect give @p instant_health 1 3");
        });
        d.check("freelook goes round the player without turning them", () -> {
            Poses before = poses(d, world);
            d.enable("freelook");
            d.game.waitTicks(4);
            d.game.getInput().moveCursor(400, 100);
            d.game.waitTicks(10);
            Poses now = poses(d, world);
            stayed(before, now);
            double distance = now.camera.distanceTo(now.client.add(0, 1.62, 0));
            that(distance > 2 && distance < 4.5, "the camera is " + distance + " away");
            that(Math.abs(now.cameraYaw - before.cameraYaw) > 20, "the camera didn't turn");
            that(d.ask(() -> unity().camera.hidesHands()), "hands are drawn");
            d.shot("freelook");
            d.game.getInput().scroll(1);
            d.game.waitTicks(3);
            that(d.ask(() -> module(Freelook.class).viewing()), "the wheel ended it");
            d.disable("freelook");
            d.game.waitTicks(15);
        });
        d.check("holding Left Alt looks around, letting go ends it", () -> {
            d.close();
            same("L Alt, held", d.ask(() -> d.module("freelook").bind.label() + (d.module("freelook").bind.hold ? ", held" : "")), "freelook's key");
            d.game.getInput().holdKey(org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_ALT);
            d.game.waitTicks(12);
            that(d.on("freelook") && d.ask(() -> module(Freelook.class).away()), "nothing happens while it's held");
            that(statuses(d).stream().anyMatch(s -> s.name().equals("Freelook")), "the pill doesn't say so: " + statuses(d));
            that(d.ask(() -> ((unity.hud.HudModule) d.module("view-status")).showing()), "the pill isn't on the screen");
            d.shot("freelook-held");
            d.game.getInput().releaseKey(org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_ALT);
            d.game.waitTicks(4);
            that(!d.on("freelook"), "it goes on after letting go");
        });
        d.check("in Freecam the body goes on walking, crouching and mining, and stops when it ends", () -> {
            var in = d.game.getInput();
            try {
                keepGoing(d, world);
            } finally {
                d.disable("freecam");
                d.tell(() -> set(module(Freecam.class), "keep-going", true));
                in.releaseMouse(0);
                in.releaseKey(o -> o.keyUp);
                in.releaseKey(o -> o.keyShift);
                d.close();
            }
        });
        d.check("zoom narrows the view, slows the mouse and lets go", () -> {
            d.enable("zoom");
            d.game.waitTicks(20);
            double by = d.ask(() -> module(Zoom.class).magnification());
            that(Math.abs(by - 4) < 0.05, "it magnifies " + by + " times");
            that(d.ask(() -> module(Zoom.class).sensitivity()) < 0.5, "the mouse is as fast as before");
            d.game.getInput().scroll(1);
            d.game.waitTicks(15);
            that(d.ask(() -> module(Zoom.class).magnification()) > by, "the wheel doesn't zoom in further");
            d.disable("zoom");
            d.game.waitTicks(15);
            same(1.0, d.ask(() -> module(Zoom.class).magnification()), "magnification after letting go");
        });
    }

    private static void world(Driver d, TestSingleplayerContext world) {
        var server = world.getServer();
        d.check("steps leave tiles, and jumps and landings rings, that fade away", () -> {
            d.enable("step-tiles", "shockwave", "block-highlight", "aura");
            d.game.getInput().holdKey(o -> o.keyDown);
            d.until("tiles", 60, () -> module(StepTiles.class).count() >= 2);
            d.game.getInput().releaseKey(o -> o.keyDown);
            d.game.getInput().holdKeyFor(o -> o.keyJump, 3);
            d.until("a ring", 30, () -> module(Shockwave.class).count() > 0);
            d.shot("rings-and-tiles");
            d.until("the rings to fade", 200, () -> module(Shockwave.class).count() == 0);
            d.until("the tiles to fade", 200, () -> module(StepTiles.class).count() <= 1);
            d.disable("step-tiles", "shockwave", "aura");
        });
        d.check("the aimed block has its own highlight instead of Minecraft's", () -> {
            BlockPos wall = d.ask(() -> UnityClient.mc().player.blockPosition()).offset(0, 1, 3);
            server.runCommand("setblock %d %d %d white_concrete".formatted(wall.getX(), wall.getY(), wall.getZ()));
            d.tell(() -> {
                var p = UnityClient.mc().player;
                p.setPos(wall.getX() + 0.5, p.getY(), wall.getZ() - 2.5);
                p.setYRot(0);
                p.setXRot(0);
            });
            d.game.waitTicks(20);
            double[] with = color(d, "highlight-on", 0.44, 0.4, 0.56, 0.6);
            d.disable("block-highlight");
            d.game.waitTicks(5);
            double[] without = color(d, "highlight-off", 0.44, 0.4, 0.56, 0.6);
            LOG.info("Block with highlight {}, without {}", text(with), text(without));
            that(away(with, without) > 3, "nothing is drawn on the block: " + text(with) + " and " + text(without));
        });
        d.check("a broken block falls apart and its pieces go away", () -> {
            d.<unity.setting.ModeSetting<unity.modules.render.BreakAnimation.Style>>set("break-animation", "Style", m -> m.set(unity.modules.render.BreakAnimation.Style.BOTH));
            d.enable("break-animation");
            server.runCommand("gamemode creative @p");
            d.until("creative", 40, () -> UnityClient.mc().gameMode.getPlayerMode() == GameType.CREATIVE);
            d.game.getInput().pressMouse(0);
            d.until("pieces", 20, () -> module(BreakAnimation.class).count() > 0);
            same(8, d.ask(() -> module(BreakAnimation.class).count()), "pieces");
            d.game.waitTicks(3);
            d.shot("broken");
            d.until("them to shrink away", 300, () -> module(BreakAnimation.class).count() == 0);
            d.disable("break-animation");
        });
        d.check("a bar shows how far the block is broken", () -> {
            unity.modules.render.BreakAnimation it = d.ask(() -> unity().modules.get(unity.modules.render.BreakAnimation.class));
            d.tell(it::resetSettings);
            for (String c : new String[] {"gamemode survival Player0", "tp Player0 0.5 -60 0.5 0 30", "clear Player0", "setblock 0 -60 2 stone", "setblock 0 -59 2 air"}) server.runCommand(c);
            d.game.waitTicks(20);
            d.enable("break-animation");
            that(d.ask(it::filled) < 0, "a bar with nothing being broken");
            d.game.getInput().holdKey(o -> o.keyAttack);
            float last = 0;
            for (int i = 0; i < 6; i++) {
                d.game.waitTicks(12);
                float now = d.ask(it::filled), truth = d.ask(() -> ((unity.mixin.BreakingAccessor) unity.UnityClient.mc().gameMode).unity$progress());
                that(now > last && Math.abs(now - truth) < 0.05, "the bar is at " + now + " after " + last + ", the block at " + truth);
                last = now;
            }
            d.shot("break-bar");
            d.until("the block broken", 300, () -> unity.UnityClient.mc().level.getBlockState(new net.minecraft.core.BlockPos(0, -60, 2)).isAir());
            d.game.getInput().releaseKey(o -> o.keyAttack);
            d.until("the bar gone", 100, () -> it.filled() < 0);
            d.disable("break-animation");
            server.runCommand("gamemode creative Player0");
        });
    }

    private static void picture(Driver d, TestSingleplayerContext world) {
        var server = world.getServer();
        server.runCommand("item replace entity @p weapon.offhand with totem_of_undying");
        server.runCommand("item replace entity @p weapon.mainhand with diamond_sword");
        d.tell(() -> UnityClient.mc().player.setXRot(-25));
        d.game.waitTicks(30);
        double[] plain = sky(d, "sky-usual");
        d.check("each sky looks different from Minecraft's and from the others", () -> {
            d.enable("custom-sky");
            java.util.Map<String, double[]> seen = new java.util.LinkedHashMap<>();
            for (String name : List.of("MIDNIGHT", "AURORA", "GALAXY", "STORM")) {
                d.<ModeSetting<?>>set("custom-sky", "Sky", s -> s.load(new com.google.gson.JsonPrimitive(name)));
                d.game.waitTicks(4);
                seen.put(name, sky(d, "sky-" + name.toLowerCase(java.util.Locale.ROOT)));
            }
            seen.forEach((name, c) -> LOG.info("Sky {}: {}", name, text(c)));
            for (var a : seen.entrySet()) {
                that(away(a.getValue(), plain) > 60, a.getKey() + " looks like Minecraft's sky");
                for (var b : seen.entrySet()) that(a == b || a.getKey().equals(b.getKey()) || away(a.getValue(), b.getValue()) > 6, a.getKey() + " and " + b.getKey() + " look the same");
            }
            d.disable("custom-sky");
        });
        d.check("another hour and weather, without touching the world's clock", () -> {
            long before = d.ask(() -> UnityClient.mc().level.getDayTime() % 24000);
            d.enable("atmosphere");
            d.<ModeSetting<?>>set("atmosphere", "Time of day", s -> s.load(new com.google.gson.JsonPrimitive("NIGHT")));
            d.game.waitTicks(40);
            double[] night = sky(d, "atmosphere-night");
            LOG.info("Sky usually {}, at night {}", text(plain), text(night));
            that(night[2] < plain[2] / 3, "it isn't dark: " + text(night));
            long now = d.ask(() -> UnityClient.mc().level.getDayTime() % 24000);
            that(now >= before && now < before + 2000, "the time went from " + before + " to " + now);
            that(!d.ask(() -> UnityClient.mc().level.isRaining()), "it rains");
            d.disable("atmosphere");
            d.game.waitTicks(40);
            double[] back = sky(d, "atmosphere-off");
            that(away(back, plain) < 12, "the sky didn't come back: " + text(back));
        });
        d.check("grading changes the picture and black and white has no colour", () -> {
            d.enable("color-grading");
            d.<ModeSetting<?>>set("color-grading", "Look", s -> s.load(new com.google.gson.JsonPrimitive("MONO")));
            d.game.waitTicks(4);
            double[] mono = sky(d, "grading-mono");
            that(Math.abs(mono[0] - mono[1]) < 4 && Math.abs(mono[1] - mono[2]) < 4, "there is colour left: " + text(mono));
            d.<NumberSetting>set("color-grading", "Strength", s -> s.set(50.0));
            d.game.waitTicks(4);
            double[] half = sky(d, "grading-half");
            that(away(half, plain) > 3 && away(half, mono) > 3, "strength does nothing: " + text(half));
            d.<NumberSetting>set("color-grading", "Strength", s -> s.set(100.0));
            d.disable("color-grading");
        });
        d.check("items glow only while it's on", () -> {
            d.game.waitTicks(100); // until the chat has faded
            double still = changed(d, "glow-off", () -> d.game.waitTicks(4), "glow-still-off");
            double lit = changed(d, "glow-off-again", () -> {
                d.enable("item-glow");
                d.game.waitTicks(4);
            }, "glow-on");
            double after = changed(d, "glow-on-again", () -> {
                d.disable("item-glow");
                d.game.waitTicks(4);
            }, "glow-gone");
            LOG.info("Pixels changed: {} by itself, {} with glow, {} without it again", still, lit, after);
            that(lit > 0.004 && lit > still * 5, "only " + lit + " of the picture changed");
            that(Math.abs(after - lit) < 0.01, "switching it off changed " + after + ", switching it on " + lit);
        });
        d.check("the glint takes on another colour, and none at all", () -> {
            server.runCommand("item replace entity @p weapon.mainhand with diamond_sword[enchantment_glint_override=true]");
            d.game.waitTicks(30);
            d.<unity.setting.ColorSetting>set("glint", "Colour", s -> s.load(new com.google.gson.JsonPrimitive("#FFFF2020")));
            d.<NumberSetting>set("glint", "Strength", s -> s.set(300.0));
            d.enable("glint");
            d.game.waitTicks(3);
            double[] red = color(d, "glint-red", 0.8, 0.5, 0.95, 0.9);
            d.<NumberSetting>set("glint", "Strength", s -> s.set(0.0));
            d.game.waitTicks(3);
            double[] none = color(d, "glint-none", 0.8, 0.5, 0.95, 0.9);
            LOG.info("Sword with red glint {}, without {}", text(red), text(none));
            that(red[0] > none[0] + 8 && red[2] < none[2] + 6, "red glint " + text(red) + ", none " + text(none));
            d.disable("glint");
        });
        d.check("another aspect ratio stretches the world but not the interface", () -> {
            float usual = d.ask(() -> UnityClient.mc().gameRenderer.getProjectionMatrix(70).m00());
            d.enable("aspect-ratio");
            d.game.waitTicks(2);
            float wide = d.ask(() -> UnityClient.mc().gameRenderer.getProjectionMatrix(70).m00());
            d.shot("aspect-4-3");
            // 16:9 drawn as 4:3 is a third wider.
            that(Math.abs(wide / usual - 4 / 3f) < 0.02, "stretched by " + wide / usual);
            d.disable("aspect-ratio");
        });
        d.check("spawners are boxed through walls with their mob, and gone once they're broken", () -> {
            var spawners = module(unity.modules.world.SpawnerHighlight.class);
            that(d.ask(spawners::isEnabled), "off from the start");
            String at = " ~%d ~%d ~%d ", zombie = "spawner{SpawnData:{entity:{id:\"minecraft:zombie\"}}}", skeleton = "spawner{SpawnData:{entity:{id:\"minecraft:skeleton\"}}}";
            for (String command : List.of("setblock" + at.formatted(20, 5, 0) + zombie, "setblock" + at.formatted(22, 5, 0) + zombie, "setblock" + at.formatted(40, 5, 30) + skeleton, "setblock" + at.formatted(20, 5, -30) + "trial_spawner",
                "fill" + at.formatted(17, 3, -3) + at.formatted(17, 8, 3).trim() + " stone")) world.getServer().runCommand("execute at Player0 run " + command);
            d.until("all four to be found", 80, () -> spawners.found().size() == 4);
            List<String> mobs = d.ask(() -> spawners.found().stream().filter(f -> !f.trial()).map(f -> String.valueOf(f.mob())).toList());
            same(List.of("Zombie", "Zombie", "Skeleton"), mobs, "the mobs, nearest first");
            that(d.ask(() -> spawners.found().stream().noneMatch(f -> f.hidden())), "the server sent these, but they're called hidden");
            d.tell(() -> {
                UnityClient.mc().player.setYRot(-90);
                UnityClient.mc().player.setXRot(-10);
            });
            d.game.waitTicks(15);
            d.shot("spawners");
            world.getServer().runCommand("execute at Player0 run setblock" + at.formatted(20, 5, 0) + "air");
            d.until("the broken one to go", 80, () -> spawners.found().size() == 3);
            world.getServer().runCommand("execute at Player0 run fill" + at.formatted(17, 3, -30) + at.formatted(40, 8, 30).trim() + " air");
            d.until("none to be left", 80, () -> spawners.found().isEmpty());
        });
        d.check("Clear View takes the clouds off an explosion, and only when that's picked", () -> {
            BlockPos at = d.ask(() -> UnityClient.mc().player.blockPosition()).offset(0, 6, 24);
            int[] seen = new int[2];
            java.util.Set<String> before = d.ask(() -> java.util.Set.copyOf(d.module("clear-view").settings().stream().filter(s -> s.name.equals("Hide")).map(s -> ((unity.setting.MultiSetting) s).get()).findFirst().orElseThrow()));
            for (int round = 0; round < 2; round++) {
                boolean hidden = round == 1;
                d.<unity.setting.MultiSetting>set("clear-view", "Hide", s -> s.set(hidden ? java.util.Set.of(unity.modules.render.ClearView.EXPLOSION) : before));
                d.enable("clear-view");
                server.runCommand("fill %d %d %d %d %d %d dirt".formatted(at.getX() - 2, at.getY() - 2, at.getZ() - 2, at.getX() + 2, at.getY(), at.getZ() + 2));
                d.game.waitTicks(5);
                d.tell(() -> UnityClient.mc().particleEngine.clearParticles());
                server.runOnServer(s -> s.overworld().explode(null, at.getX() + 0.5, at.getY() + 1.5, at.getZ() + 0.5, 6, net.minecraft.world.level.Level.ExplosionInteraction.BLOCK));
                for (int i = 0; i < 8; i++) {
                    d.game.waitTick();
                    seen[round] = Math.max(seen[round], d.ask(() -> Integer.parseInt(UnityClient.mc().particleEngine.countParticles())));
                    if (i == 2) d.shot(hidden ? "explosion-clear" : "explosion-usual");
                }
                that(server.computeOnServer(s -> s.overworld().getBlockState(at).isAir()), "nothing blew up");
            }
            LOG.info("Explosion: {} particles as usual, {} with a clear view", seen[0], seen[1]);
            that(seen[0] > 20, "only " + seen[0] + " to begin with");
            that(seen[1] < seen[0] / 10, seen[1] + " of " + seen[0] + " are still there");
            d.<unity.setting.MultiSetting>set("clear-view", "Hide", s -> s.set(before));
            d.disable("clear-view");
        });
        d.check("under water the view is clear", () -> {
            BlockPos at = d.ask(() -> UnityClient.mc().player.blockPosition()).offset(20, 0, 0);
            server.runCommand("fill %d %d %d %d %d %d water".formatted(at.getX() - 6, at.getY(), at.getZ() - 6, at.getX() + 6, at.getY() + 5, at.getZ() + 6));
            server.runCommand("fill %d %d %d %d %d %d white_concrete".formatted(at.getX() - 6, at.getY(), at.getZ() + 6, at.getX() + 6, at.getY() + 5, at.getZ() + 6));
            server.runCommand("tp @p %d %d %d 0 0".formatted(at.getX(), at.getY() + 1, at.getZ() - 5));
            d.game.waitTicks(40);
            double[] murky = color(d, "water-usual", 0.42, 0.3, 0.58, 0.45);
            d.enable("clear-view");
            d.game.waitTicks(10);
            double[] clear = color(d, "water-clear", 0.42, 0.3, 0.58, 0.45);
            LOG.info("White wall under water {} and {} with a clear view", text(murky), text(clear));
            that(away(murky, clear) > 6, "it makes no difference: " + text(murky) + " and " + text(clear));
            d.disable("clear-view");
        });
    }
}
