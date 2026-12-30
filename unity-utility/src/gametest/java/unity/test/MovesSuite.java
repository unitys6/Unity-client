package unity.test;

import static unity.test.Driver.that;
import static unity.test.Driver.same;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.lwjgl.glfw.GLFW;
import unity.events.Events;
import unity.gui.wheel.EmoteWheel;
import unity.modules.render.Emotes;
import unity.players.moves.Emote;
import unity.players.moves.Figure;
import unity.players.moves.Gait;
import unity.setting.BoolSetting;
import unity.setting.ModeSetting;

/** Emotes and ways to walk, on your own figure and nobody else's. */
final class MovesSuite {
    private MovesSuite() {}

    static void run(Driver d) {
        if (!Driver.wants("moves:")) return;
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            d.game.getInput().resizeWindow(1280, 720);
            run(world, "gamerule minecraft:spawn_mobs false", "time set noon", "gamemode survival Player0", "tp Player0 0.5 -60 0.5 0 8", "effect give Player0 resistance infinite 5 true", "effect give Player0 saturation infinite 1 true");
            d.check("moves: the wheel", () -> wheel(d));
            d.check("moves: every emote, and back to how you stood", () -> emotes(d, world));
            d.check("moves: emotes end when you do something else", () -> ends(d, world));
            d.check("moves: ways to walk", () -> walks(d, world));
            d.check("moves: nothing of it is sent, and others don't move with you", () -> alone(d, world));
        }
    }

    private static void run(TestSingleplayerContext world, String... commands) {
        for (String c : commands) world.getServer().runCommand(c);
    }

    private static Emotes emotes(Driver d) {
        return (Emotes) d.module("emotes");
    }

    /** How the figure's six parts are turned in this frame. */
    private static float[] figure(Driver d) {
        return d.ask(() -> {
            var mc = Minecraft.getInstance();
            var model = mc.getEntityRenderDispatcher().getPlayerRenderer(mc.player).getModel();
            model.setupAnim((AvatarRenderState) mc.getEntityRenderDispatcher().extractEntity(mc.player, 1));
            float[] all = new float[36];
            int i = 0;
            for (ModelPart p : List.of(model.head, model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg)) for (float v : new float[] {p.x, p.y, p.z, p.xRot, p.yRot, p.zRot}) all[i++] = v;
            return all;
        });
    }

    private static float apart(float[] a, float[] b) {
        float most = 0;
        for (int i = 0; i < a.length; i++) most = Math.max(most, Math.abs(a[i] - b[i]));
        return most;
    }

    private static void point(Driver d, Emote emote) {
        float[] at = d.ask(() -> ((EmoteWheel) Minecraft.getInstance().screen).place(emote));
        d.game.getInput().setCursorPos(at[0], at[1]);
        d.game.waitTicks(3);
        same(emote, d.ask(() -> ((EmoteWheel) Minecraft.getInstance().screen).pointed()), "what the mouse points at");
    }

    private static CameraType view(Driver d) {
        return d.ask(() -> Minecraft.getInstance().options.getCameraType());
    }

    private static void wheel(Driver d) {
        d.game.getInput().holdKey(GLFW.GLFW_KEY_B);
        d.game.waitTicks(4);
        that(d.ask(() -> Minecraft.getInstance().screen == null), "the wheel opens while the module is off");
        d.game.getInput().releaseKey(GLFW.GLFW_KEY_B);
        d.enable("emotes");
        d.game.getInput().holdKey(GLFW.GLFW_KEY_B);
        d.until("the wheel", 20, () -> Minecraft.getInstance().screen instanceof EmoteWheel);
        d.game.waitTicks(10);
        d.game.getInput().setCursorPos(640, 360);
        d.game.waitTicks(3);
        d.shot("wheel-middle");
        for (Emote e : Emote.values()) point(d, e);
        point(d, Emote.DAB);
        d.game.waitTicks(10);
        d.shot("wheel-dab");
        point(d, Emote.DANCE);
        d.game.waitTicks(14);
        d.shot("wheel-dance");
        d.game.getInput().releaseKey(GLFW.GLFW_KEY_B);
        d.game.waitTicks(3);
        that(d.ask(() -> Minecraft.getInstance().screen == null), "the wheel stays open after letting go");
        same(Emote.DANCE, d.ask(() -> emotes(d).playing()), "the emote");
        same(CameraType.THIRD_PERSON_FRONT, view(d), "the view");
        d.game.waitTicks(12);
        d.shot("emote-dance");
        // Letting go in the middle ends it.
        d.game.getInput().holdKey(GLFW.GLFW_KEY_B);
        d.game.waitTicks(12);
        d.game.getInput().setCursorPos(640, 360);
        d.game.waitTicks(2);
        d.game.getInput().releaseKey(GLFW.GLFW_KEY_B);
        d.game.waitTicks(3);
        same(null == d.ask(() -> emotes(d).playing()), true, "ended from the middle of the wheel");
        same(CameraType.FIRST_PERSON, view(d), "the view afterwards");
        // A tap leaves it open for a click.
        d.game.getInput().pressKey(GLFW.GLFW_KEY_B);
        d.game.waitTicks(10);
        that(d.ask(() -> Minecraft.getInstance().screen instanceof EmoteWheel), "a tap closes the wheel at once");
        point(d, Emote.WAVE);
        d.game.getInput().pressMouse(0);
        d.game.waitTicks(3);
        same(Emote.WAVE, d.ask(() -> emotes(d).playing()), "the emote after a click");
        d.tell(() -> emotes(d).stop());
        d.game.waitTicks(10);
    }

    private static void emotes(Driver d, TestSingleplayerContext world) {
        d.enable("emotes");
        run(world, "item replace entity Player0 armor.head with diamond_helmet", "item replace entity Player0 armor.chest with netherite_chestplate", "item replace entity Player0 armor.legs with golden_leggings", "item replace entity Player0 weapon.mainhand with diamond_sword");
        d.game.waitTicks(10);
        float[] usual = figure(d);
        for (Emote e : Emote.values()) {
            d.tell(() -> emotes(d).play(e));
            d.game.waitTicks(e == Emote.DANCE ? 40 : 13);
            that(apart(usual, figure(d)) > 0.3f || !d.ask(() -> Figure.of((AvatarRenderState) Minecraft.getInstance().getEntityRenderDispatcher().extractEntity(Minecraft.getInstance().player, 1))).isEmpty() && e == Emote.CHEER, e + " doesn't move the figure");
            d.shot("emote-" + e.name().toLowerCase(Locale.ROOT));
            if (e.length > 0) d.until(e + " to end by itself", 100, () -> emotes(d).playing() == null);
            else d.tell(() -> emotes(d).stop());
            same(CameraType.FIRST_PERSON, view(d), "the view after " + e);
            d.game.waitTicks(12);
            that(apart(usual, figure(d)) < 0.12f, "the figure doesn't stand as before after " + e + ": " + Arrays.toString(figure(d)));
        }
        // With an elytra on, and without anything.
        run(world, "clear Player0", "item replace entity Player0 armor.chest with elytra");
        d.tell(() -> emotes(d).play(Emote.SIT));
        d.game.waitTicks(16);
        d.shot("emote-elytra-sit");
        d.tell(() -> emotes(d).play(Emote.BOW));
        d.game.waitTicks(20);
        d.shot("emote-elytra-bow");
        d.tell(() -> emotes(d).stop());
        run(world, "clear Player0");
        // Again and again, by its setting.
        d.<BoolSetting>set("emotes", "Over and over", s -> s.set(true));
        d.tell(() -> emotes(d).play(Emote.DAB));
        d.game.waitTicks(60);
        same(Emote.DAB, d.ask(() -> emotes(d).playing()), "an emote that should go on");
        d.<BoolSetting>set("emotes", "Over and over", s -> s.set(false));
        d.game.waitTicks(20);
        d.game.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
        d.tell(() -> emotes(d).play(Emote.CHEER));
        d.game.waitTicks(10);
        d.shot("emote-inventory");
        d.game.setScreen(() -> null);
        d.tell(() -> emotes(d).stop());
        d.game.waitTicks(10);
    }

    private static void ends(Driver d, TestSingleplayerContext world) {
        d.enable("emotes");
        // Walking ends those with the whole body, and only gives the view back for the others.
        d.tell(() -> emotes(d).play(Emote.SIT));
        d.game.waitTicks(10);
        d.game.getInput().holdKey(o -> o.keyUp);
        d.game.waitTicks(4);
        same(null == d.ask(() -> emotes(d).playing()), true, "sitting ends by walking");
        same(CameraType.FIRST_PERSON, view(d), "the view after walking off");
        d.game.getInput().releaseKey(o -> o.keyUp);
        d.game.waitTicks(10);
        d.<BoolSetting>set("emotes", "Over and over", s -> s.set(true));
        d.tell(() -> emotes(d).play(Emote.WAVE));
        d.game.getInput().holdKey(o -> o.keyUp);
        d.game.waitTicks(10);
        same(Emote.WAVE, d.ask(() -> emotes(d).playing()), "waving while walking");
        same(CameraType.FIRST_PERSON, view(d), "the view while walking");
        d.game.getInput().releaseKey(o -> o.keyUp);
        run(world, "effect clear Player0 resistance", "damage Player0 1");
        d.until("a hit to end it", 20, () -> emotes(d).playing() == null);
        run(world, "effect give Player0 resistance infinite 5 true");
        // A view chosen meanwhile stays.
        d.game.waitTicks(20);
        d.tell(() -> emotes(d).play(Emote.SIT));
        d.game.waitTicks(5);
        d.game.getInput().pressKey(o -> o.keyTogglePerspective);
        d.game.waitTicks(3);
        CameraType chosen = view(d);
        d.tell(() -> {
            Minecraft.getInstance().options.setCameraType(CameraType.THIRD_PERSON_BACK);
            emotes(d).stop();
        });
        same(CameraType.FIRST_PERSON, chosen, "the view after the key for it");
        same(CameraType.THIRD_PERSON_BACK, view(d), "a view chosen meanwhile");
        d.tell(() -> Minecraft.getInstance().options.setCameraType(CameraType.FIRST_PERSON));
        d.<BoolSetting>set("emotes", "Over and over", s -> s.set(false));
        // Switching it off ends everything.
        d.tell(() -> emotes(d).play(Emote.DANCE));
        d.game.waitTicks(5);
        d.tell(() -> d.module("emotes").setEnabled(false));
        d.game.waitTicks(3);
        same(CameraType.FIRST_PERSON, view(d), "the view after switching it off");
    }

    private static void walks(Driver d, TestSingleplayerContext world) {
        d.enable("walk-style");
        d.<BoolSetting>set("walk-style", "Another one to sprint", s -> s.set(false));
        run(world, "clear Player0");
        Set<String> seen = new HashSet<>();
        for (Gait gait : Gait.values()) {
            d.<ModeSetting<Gait>>set("walk-style", "Walking", s -> s.set(gait));
            run(world, "tp Player0 0.5 -60 0.5 0 8");
            d.game.waitTicks(3);
            d.tell(() -> Minecraft.getInstance().options.setCameraType(gait.ordinal() % 2 == 0 ? CameraType.THIRD_PERSON_FRONT : CameraType.THIRD_PERSON_BACK));
            d.game.getInput().holdKey(o -> o.keyUp);
            d.game.waitTicks(14);
            for (int i = 0; i < 2; i++) {
                d.game.waitTicks(3);
                d.shot("walk-" + gait.name().toLowerCase(Locale.ROOT) + "-" + i);
            }
            float[] walking = figure(d);
            that(seen.add(Arrays.toString(walking)), gait + " looks like another one");
            d.game.getInput().releaseKey(o -> o.keyUp);
            d.game.waitTicks(16);
            // Standing still, all of them stand as usual.
            float[] still = figure(d);
            that(Math.abs(still[21]) < 0.12f && Math.abs(still[27]) < 0.12f && Math.abs(still[9]) < 0.05f, gait + " doesn't stand still: " + Arrays.toString(still));
        }
        // Another one to sprint, and Minecraft's own while crouching.
        d.<ModeSetting<Gait>>set("walk-style", "Walking", s -> s.set(Gait.PENGUIN));
        d.<BoolSetting>set("walk-style", "Another one to sprint", s -> s.set(true));
        d.<ModeSetting<Gait>>set("walk-style", "Sprinting", s -> s.set(Gait.NINJA));
        run(world, "tp Player0 0.5 -60 0.5 0 8", "item replace entity Player0 armor.chest with diamond_chestplate");
        d.game.getInput().holdKey(o -> o.keySprint);
        d.game.getInput().holdKey(o -> o.keyUp);
        d.game.waitTicks(24);
        d.shot("walk-sprint");
        that(figure(d)[9] > 0.4f, "the back isn't bent while sprinting: " + figure(d)[9]);
        d.game.getInput().releaseKey(o -> o.keySprint);
        d.game.getInput().releaseKey(o -> o.keyUp);
        d.game.waitTicks(12);
        d.game.getInput().holdKey(o -> o.keyShift);
        d.game.getInput().holdKey(o -> o.keyUp);
        d.game.waitTicks(14);
        same(true, d.ask(() -> Figure.of((AvatarRenderState) Minecraft.getInstance().getEntityRenderDispatcher().extractEntity(Minecraft.getInstance().player, 1)).isEmpty()), "crouching as usual");
        d.game.getInput().releaseKey(o -> o.keyShift);
        d.game.getInput().releaseKey(o -> o.keyUp);
        d.tell(() -> Minecraft.getInstance().options.setCameraType(CameraType.FIRST_PERSON));
        d.game.waitTicks(10);
    }

    private static void alone(Driver d, TestSingleplayerContext world) {
        var vega = Worlds.join(world.getServer(), "Vega");
        run(world, "tp Vega 2.5 -60 4 160 0", "tp Player0 0.5 -60 0.5 0 8");
        d.game.waitTicks(30);
        Set<String> usual = new HashSet<>(), sent = new HashSet<>();
        var into = new java.util.concurrent.atomic.AtomicReference<>(usual);
        d.tell(() -> Driver.unity().events.on(Events.PacketOut.class, e -> into.get().add(e.packet().getClass().getSimpleName())));
        d.game.waitTicks(60);
        into.set(sent);
        d.enable("emotes");
        d.tell(() -> emotes(d).play(Emote.DANCE));
        d.game.waitTicks(40);
        d.shot("emote-beside-somebody");
        that(d.ask(() -> Figure.of((AvatarRenderState) Minecraft.getInstance().getEntityRenderDispatcher().extractEntity(Minecraft.getInstance().level.players().stream().filter(p -> p != Minecraft.getInstance().player).findFirst().orElseThrow(), 1)).isEmpty()), "somebody else dances, too");
        d.tell(() -> emotes(d).stop());
        d.game.waitTicks(10);
        into.set(new HashSet<>());
        Driver.LOG.info("RESULT sent while standing {}, while dancing {}", usual, sent);
        that(usual.containsAll(sent), "something else is sent: " + sent + " and not only " + usual);
        world.getServer().runOnServer(s -> s.getPlayerList().remove(vega));
    }
}
