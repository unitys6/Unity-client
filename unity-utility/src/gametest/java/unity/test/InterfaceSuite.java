package unity.test;

import static unity.test.Driver.that;
import static unity.test.Driver.same;
import static unity.test.Driver.unity;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import org.lwjgl.glfw.GLFW;
import unity.UnityClient;
import unity.config.JsonStore;
import unity.config.ProfileKind;
import unity.core.Keybind;
import unity.gui.clickgui.UnityScreen;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.hud.HudRenderer;
import unity.hud.editor.HudEditorScreen;
import unity.modules.Module;
import unity.setting.BoolSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;

/** Modules, the window, commands, keys, profiles and the HUD editor, in a flat world. */
@SuppressWarnings("UnstableApiUsage")
final class InterfaceSuite {
    private InterfaceSuite() {}

    /** The second half, in a game of its own so the two can run side by side. */
    static void arranging(Driver d) {
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            d.game.getInput().resizeWindow(1280, 720);
            profiles(d);
            hud(d);
            onTop(d);
            sizes(d);
            d.close();
        }
    }

    static void run(Driver d) {
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            d.game.getInput().resizeWindow(1280, 720);
            d.check("starts and registers every module", () -> {
                that(d.ask(UnityClient::ready), "not ready");
                same(144, d.ask(() -> unity().modules.all().size()), "modules");
                for (unity.modules.Category c : unity.modules.Category.values()) if (c != unity.modules.Category.DIAGNOSTICS) that(d.ask(() -> !unity().modules.in(c).isEmpty()), c + " is empty");
                d.tell(() -> {
                    for (Module m : unity().modules.all()) {
                        that(!m.description.isBlank(), m.id + " has no description");
                        for (Setting<?> s : m.settings()) that(!s.description.isBlank(), m.id + "/" + s.name + " has no description");
                    }
                });
            });
            modules(d);
            window(d);
            keys(d);
            commands(d);
            d.close();
        }
        d.check("puts things away after leaving", () -> {
            d.game.waitTicks(5);
            that(d.ask(() -> !unity().world.active() && unity().world.reports().isEmpty()), "the world engine is still running");
        });
    }

    private static void modules(Driver d) {
        d.check("every module switches on, runs and off again without errors or leaks", () -> {
            List<String> were = d.ask(() -> unity().modules.all().stream().filter(Module::isEnabled).map(m -> m.id).toList());
            d.tell(() -> unity().modules.all().forEach(m -> m.setEnabled(false)));
            // Sus Chunk listens a moment longer, while its sheets fade out.
            d.game.waitTicks(40);
            int listeners = d.ask(() -> unity().events.size());
            d.tell(() -> unity().modules.all().forEach(m -> m.setEnabled(true)));
            d.game.waitTicks(60);
            List<String> died = d.ask(() -> unity().modules.all().stream().filter(m -> !m.isEnabled()).map(m -> m.id).toList());
            // Auto Elytra Fly can't without an elytra, and Encase not without a block to look at. They say so and switch off.
            same(List.of("auto-elytra-fly", "encase"), died, "switched themselves off");
            d.shot("everything-on");
            d.tell(() -> unity().modules.all().forEach(m -> m.setEnabled(false)));
            d.game.waitTicks(40);
            same(listeners, d.ask(() -> unity().events.size()), "listeners afterwards");
            d.tell(() -> were.forEach(id -> unity().modules.byId(id).setEnabled(true)));
        });
    }

    private static void window(Driver d) {
        d.check("opens with its key and closes with Escape", () -> {
            d.game.getInput().pressKey(GLFW.GLFW_KEY_RIGHT_SHIFT);
            d.game.waitForScreen(UnityScreen.class);
            d.settle();
            d.game.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
            d.until("the window to close", 20, () -> UnityClient.mc().screen == null);
        });
        d.check("navigates to every page", () -> {
            d.open("home");
            for (String page : List.of("Combat", "Movement", "Render", "World", "Player", "Utility", "Exploration", "World Intel", "DeepScan", "Waypoints", "Screenshots", "Settings")) {
                d.click("nav/" + page);
                same(page, d.ask(() -> ((UnityScreen) UnityClient.mc().screen).page().label), "page");
            }
        });
        d.check("a card's switch, right click and star work", () -> {
            d.open("render");
            d.disable("fullbright");
            d.reveal("card/fullbright");
            d.click("card/fullbright/switch");
            that(d.on("fullbright"), "the switch did nothing");
            d.click(UnityScreen.ui(), "card/fullbright", 1);
            that(!d.on("fullbright"), "right click did nothing");
            d.point(UnityScreen.ui(), "card/fullbright");
            d.settle();
            d.click("card/fullbright/star");
            that(d.ask(() -> unity().layout.favourite(d.module("fullbright"))), "not a favourite");
            d.click("nav/Overview");
            d.settle();
            d.find(UnityScreen.ui(), "card/fullbright");
        });
        d.check("settings change and reset", () -> {
            d.open("render");
            d.click("card/esp");
            d.settle();
            NumberSetting number = d.ask(() -> (NumberSetting) d.module("esp").settings().stream().filter(s -> s instanceof NumberSetting).findFirst().orElseThrow());
            double before = number.get();
            // A bound key adds a row above the settings. The slider may only peek above the footer.
            float[] reset = d.find(UnityScreen.ui(), "inspect/reset");
            d.move(reset[0] + reset[2] / 2, reset[1] - 45);
            d.game.getInput().scroll(-1);
            d.settle();
            d.tell(() -> UnityScreen.ui().placed = new java.util.HashMap<>());
            d.game.waitTicks(2);
            String id = d.ask(() -> UnityScreen.ui().placed.keySet().stream().filter(k -> k.endsWith("/" + number.id)).findFirst().orElse(null));
            that(id != null, "no slider for " + number.name);
            d.drag(UnityScreen.ui(), id, 60, 0);
            double moved = number.get();
            that(moved != before || !number.isDefault(), "the slider did nothing");
            d.click("inspect/reset");
            d.settle();
            d.click("confirm/yes");
            d.settle();
            that(d.ask(number::isDefault), "reset did nothing");
        });
        d.check("typing anywhere searches, and Escape clears it", () -> {
            d.open("combat");
            d.game.getInput().typeChars("tracer");
            d.settle();
            d.shot("search");
            d.click("card/tracers/switch");
            that(d.on("tracers"), "the result's switch did nothing");
            d.disable("tracers");
            d.game.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
            d.game.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
            d.settle();
            d.open("combat");
        });
        d.check("moves, resizes and remembers its place", () -> {
            d.open("home");
            float x = d.ask(() -> unity().layout.centreX), w = d.ask(() -> unity().layout.width);
            d.drag(UnityScreen.ui(), "window/size", -120, -60);
            that(d.ask(() -> unity().layout.width) < w, "didn't resize");
            // The header, away from the search box and the buttons.
            float[] at = d.find(UnityScreen.ui(), "window/move");
            d.move(at[0] + at[2] * 0.66, at[1] + 6);
            d.game.getInput().holdMouse(0);
            d.game.waitTick();
            d.move(at[0] + at[2] * 0.66 + 50, at[1] + 40);
            d.game.getInput().releaseMouse(0);
            d.game.waitTick();
            that(d.ask(() -> unity().layout.centreX) != x, "didn't move");
            d.tell(() -> unity().layout.resetWindow());
        });
    }

    private static void keys(Driver d) {
        d.check("a key set in the window switches the module in game, held keys only while held", () -> {
            d.open("render");
            d.disable("fullbright");
            d.reveal("card/fullbright");
            d.click("card/fullbright");
            d.settle();
            d.click("inspect/bind");
            d.game.getInput().pressKey(GLFW.GLFW_KEY_J);
            d.game.waitTicks(2);
            same(GLFW.GLFW_KEY_J, d.ask(() -> d.module("fullbright").bind.key), "key");
            d.close();
            d.game.getInput().pressKey(GLFW.GLFW_KEY_J);
            d.game.waitTicks(2);
            that(d.on("fullbright"), "J did nothing");
            d.game.getInput().pressKey(GLFW.GLFW_KEY_J);
            d.game.waitTicks(2);
            that(!d.on("fullbright"), "J didn't switch it off");
            d.tell(() -> d.module("fullbright").bind.hold = true);
            d.game.getInput().holdKey(GLFW.GLFW_KEY_J);
            d.game.waitTicks(2);
            that(d.on("fullbright"), "not on while held");
            d.game.getInput().releaseKey(GLFW.GLFW_KEY_J);
            d.game.waitTicks(2);
            that(!d.on("fullbright"), "still on after letting go");
            d.tell(() -> d.module("fullbright").bind.clear());
        });
    }

    private static void commands(Driver d) {
        d.check("commands work and never reach the server", () -> {
            d.tell(() -> unity().events.on(unity.events.Events.PacketOut.class, e -> {
                if (e.packet() instanceof net.minecraft.network.protocol.game.ServerboundChatPacket) SENT.add(e.packet().toString());
            }));
            d.chat(".toggle esp on");
            that(d.on("esp"), "esp is off");
            that(d.lastChat().contains("ESP is on"), "said: " + d.lastChat());
            d.chat(".t esp");
            that(!d.on("esp"), "esp is on");
            d.chat(".togle esp");
            that(d.lastChat().contains("Did you mean toggle"), "said: " + d.lastChat());
            d.chat(".toggle esq");
            that(d.lastChat().contains("Did you mean esp"), "said: " + d.lastChat());
            d.chat(".bind sprint k");
            same(GLFW.GLFW_KEY_K, d.ask(() -> d.module("sprint").bind.key), "bind");
            d.chat(".bind sprint none");
            same(Keybind.NONE, d.ask(() -> d.module("sprint").bind.key), "bind");
            d.chat(".waypoint add \"My base\" 100 70 -200");
            same(-200, d.ask(() -> unity().waypoints.find("My base").z), "z");
            d.chat(".wps");
            that(d.lastChat().contains("My base"), "said: " + d.lastChat());
            d.chat(".waypoint add bad 1 2");
            that(d.lastChat().contains("all three coordinates"), "said: " + d.lastChat());
            d.chat(".waypoint rename \"My base\" Home");
            d.chat(".waypoint delete Home");
            that(d.ask(() -> unity().waypoints.all().isEmpty()), "not deleted");
            d.chat(".theme abyss");
            same("Abyss", d.ask(() -> Theme.palette().name()), "theme");
            d.chat(".theme midnight");
            d.chat(".friend add Nobody123");
            that(d.lastChat().contains("isn't online"), "said: " + d.lastChat());
            d.chat(".hud fps off");
            that(!d.on("fps"), "fps is on");
            d.chat(".hud fps on");
            d.chat(".help waypoint");
            that(d.lastChat().contains("Usage: .waypoint"), "said: " + d.lastChat());
            d.chat(".config new theme Night sky");
            that(d.lastChat().contains("Night sky created"), "said: " + d.lastChat());
            d.chat(".config rename theme \"Night sky\" Dusk");
            that(d.ask(() -> unity().config.profiles().names(unity.config.ProfileKind.THEME)).contains("Dusk"), "not renamed: " + d.lastChat());
            d.chat(".config duplicate theme dusk");
            that(d.ask(() -> unity().config.profiles().names(unity.config.ProfileKind.THEME)).contains("Dusk 2"), "not copied: " + d.lastChat());
            d.chat(".config export theme Dusk");
            d.chat(".config import theme Shared");
            that(d.lastChat().contains("Shared added"), "said: " + d.lastChat());
            d.tell(() -> UnityClient.mc().keyboardHandler.setClipboard("nonsense"));
            d.chat(".config import theme Broken");
            that(!d.ask(() -> unity().config.profiles().names(unity.config.ProfileKind.THEME)).contains("Broken"), "took nonsense");
            for (String name : List.of("Shared", "Dusk 2", "Dusk")) d.chat(".config delete theme " + name);
            same(List.of("Default"), d.ask(() -> unity().config.profiles().names(unity.config.ProfileKind.THEME)), "themes left");
            d.chat(".reload");
            that(d.lastChat().contains("Reloaded"), "said: " + d.lastChat());
            d.chat(".menu waypoints");
            d.game.waitForScreen(UnityScreen.class);
            d.close();
            that(SENT.isEmpty(), "sent to the server: " + SENT);
            d.chat("... hello");
            that(SENT.size() == 1, "ordinary chat was swallowed");
        });
        d.check("Tab completes commands", () -> {
            d.game.getInput().pressKey(o -> o.keyChat);
            d.game.waitForScreen(net.minecraft.client.gui.screens.ChatScreen.class);
            d.game.getInput().typeChars(".toggle ful");
            d.game.waitTicks(4);
            d.shot("completion");
            d.game.getInput().pressKey(GLFW.GLFW_KEY_TAB);
            d.game.waitTicks(2);
            String text = d.ask(() -> Driver.<net.minecraft.client.gui.components.EditBox>peek(UnityClient.mc().screen, net.minecraft.client.gui.screens.ChatScreen.class, "input").getValue());
            d.close();
            same(".toggle fullbright", text, "completed to");
        });
    }

    private static final List<String> SENT = new ArrayList<>();

    private static void profiles(Driver d) {
        d.check("profiles save, load, rename, copy, export, import and delete", () -> {
            d.tell(() -> {
                var c = unity().config;
                d.module("esp").setEnabled(true);
                same(null + "", c.create(ProfileKind.MODULES, "Raid") + "", "create");
                d.module("esp").setEnabled(false);
                same("null", c.use(ProfileKind.MODULES, "Default") + "", "use");
                that(d.module("esp").isEnabled(), "Default should still have ESP on");
                d.module("esp").setEnabled(false);
                same("null", c.use(ProfileKind.MODULES, "Raid") + "", "use");
                that(!d.module("esp").isEnabled(), "Raid was changed while active, so it should have ESP off");
                same("null", c.rename(ProfileKind.MODULES, "Raid", "Raid 2") + "", "rename");
                same("Raid 2", c.active(ProfileKind.MODULES), "active");
                same("null", c.profiles().duplicate(ProfileKind.MODULES, "Raid 2") + "", "duplicate");
                same(3, c.profiles().names(ProfileKind.MODULES).size(), "profiles");
                String text = c.profiles().exportText(ProfileKind.MODULES, "Raid 2");
                same("null", c.profiles().importText(ProfileKind.MODULES, "Shared", text) + "", "import");
                that(c.profiles().importText(ProfileKind.MODULES, "Broken", "{nope") != null, "accepted nonsense");
                that(c.create(ProfileKind.MODULES, "../evil") != null, "accepted a path");
                that(c.create(ProfileKind.MODULES, "shared") != null, "accepted a duplicate name");
                for (String name : List.copyOf(c.profiles().names(ProfileKind.MODULES))) if (!name.equals("Default")) same("null", c.delete(ProfileKind.MODULES, name) + "", "delete " + name);
                same("Default", c.active(ProfileKind.MODULES), "active");
                that(c.delete(ProfileKind.MODULES, "Default") != null, "deleted Default");
            });
        });
        d.check("changes save by themselves and survive a damaged file", () -> {
            Path file = d.ask(() -> unity().config.profiles().file(ProfileKind.MODULES, "Default"));
            d.tell(() -> unity().config.save(true));
            d.set("esp", "Distance", (NumberSetting n) -> n.set(48.0));
            d.enable("breadcrumbs");
            d.until("autosave", 200, () -> Files.readString(file).contains("48"));
            that(JsonStore.parse(Files.readString(file)) != null, "not JSON");
            d.tell(() -> {
                try {
                    // By hand: one bad value among good ones.
                    String text = Files.readString(file).replaceFirst("48(\\.0)?", "\"far\"");
                    Files.writeString(file, text);
                    var loaded = unity().config.profiles().load(ProfileKind.MODULES, "Default");
                    that(loaded.problem() == null && loaded.skipped().size() == 1, "skipped " + loaded.skipped());
                    that(d.module("breadcrumbs").isEnabled(), "the good values were lost");
                    Files.writeString(file, "{ broken");
                    that(unity().config.profiles().load(ProfileKind.MODULES, "Default").problem() != null, "accepted a broken file");
                    that(Files.exists(file.resolveSibling(file.getFileName() + ".corrupt")), "didn't keep the broken file");
                    unity().config.save(true);
                } catch (java.io.IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            });
            d.disable("breadcrumbs");
            d.tell(() -> d.module("esp").resetSettings());
        });
        d.check("makes a profile through the window", () -> {
            d.open("profiles");
            d.click("profiles/new");
            d.settle();
            d.game.getInput().typeChars("Clicked");
            d.game.getInput().pressKey(GLFW.GLFW_KEY_ENTER);
            d.settle();
            that(d.ask(() -> unity().config.profiles().names(ProfileKind.MODULES).contains("Clicked")), "no profile");
            d.shot("profiles");
            d.tell(() -> unity().config.delete(ProfileKind.MODULES, "Clicked"));
        });
        d.check("switches themes by clicking one", () -> {
            d.open("themes");
            d.click("theme/Umbra");
            same("Umbra", d.ask(() -> Theme.palette().name()), "theme");
            d.settle();
            d.shot("umbra");
            d.click("theme/Midnight");
        });
    }

    private static void hud(Driver d) {
        d.check("no two HUD elements overlap where they start out", () -> {
            List<String> were = d.ask(() -> unity().modules.all().stream().filter(Module::isEnabled).map(m -> m.id).toList());
            d.tell(() -> {
                unity().modules.all().forEach(m -> m.setEnabled(m instanceof HudModule));
                unity().modules.hud().forEach(HudModule::resetPlacement);
                UnityClient.mc().setScreen(new HudEditorScreen(null));
            });
            d.settle();
            d.shot("hud-defaults");
            StringBuilder clashes = new StringBuilder(), places = new StringBuilder();
            d.tell(() -> {
                float unit = HudRenderer.unit(), sw = 1280 / unit, sh = 720 / unit;
                List<HudModule> all = unity().modules.hud();
                for (HudModule a : all) {
                    places.append(String.format("%n  %-22s %4.0f %4.0f  %3.0f x %3.0f", a.id, a.x(sw), a.y(sh), a.width(), a.height()));
                    for (HudModule b : all) {
                        if (all.indexOf(b) > all.indexOf(a) && a.x(sw) < b.x(sw) + b.width() && b.x(sw) < a.x(sw) + a.width() && a.y(sh) < b.y(sh) + b.height() && b.y(sh) < a.y(sh) + a.height()) clashes.append(a.id).append(" and ").append(b.id).append("; ");
                    }
                }
                unity().modules.all().forEach(m -> m.setEnabled(were.contains(m.id)));
            });
            d.close();
            that(clashes.isEmpty(), clashes + places.toString());
        });
        d.check("the HUD editor drags, resizes, edits and saves layouts", () -> {
            d.enable("coordinates", "fps");
            d.tell(() -> UnityClient.mc().setScreen(new HudEditorScreen(null)));
            d.settle();
            HudModule fps = d.ask(() -> (HudModule) d.module("fps"));
            float unit = d.ask(HudRenderer::unit), sw = 1280 / unit;
            float x = d.ask(() -> fps.x(sw));
            // The panel starts on the left, over the FPS element.
            d.click(HudEditorScreen.ui(), "editor/side", 0);
            d.drag(HudEditorScreen.ui(), "element/fps", 300, 200);
            float moved = d.ask(() -> fps.x(sw));
            that(Math.abs(moved - x - 300 / unit) < 8, "moved by " + (moved - x) + " instead of " + 300 / unit);
            float scale = d.ask(() -> fps.scale.f());
            d.drag(HudEditorScreen.ui(), "element/fps/size", 40, 16);
            that(d.ask(() -> fps.scale.f()) > scale, "didn't grow");
            d.game.waitTicks(4);
            d.shot("hud-editor");
            d.tell(() -> {
                // Read now, in the same frame: the element shifts a little whenever its number gets wider.
                float placed = fps.x(sw), size = fps.scale.f();
                same("null", unity().config.create(ProfileKind.HUD, "Fighting") + "", "create");
                fps.resetPlacement();
                same("null", unity().config.use(ProfileKind.HUD, "Default") + "", "use");
                that(Math.abs(fps.x(sw) - placed) < 0.01 && fps.scale.f() == size, "Default lost its layout: " + fps.x(sw) + " x" + fps.scale.f() + " instead of " + placed + " x" + size + ", dragged to " + moved);
                same("null", unity().config.use(ProfileKind.HUD, "Fighting") + "", "use");
                that(Math.abs(fps.x(sw) - placed) > 50, "Fighting lost its layout");
                unity().config.delete(ProfileKind.HUD, "Fighting");
                fps.resetPlacement();
            });
            d.close();
        });
    }

    /** Part of a HUD element's box in a picture that isn't the red another mod painted there. */
    private static double drawn(Driver d, String id, java.nio.file.Path file) {
        float unit = d.ask(HudRenderer::unit);
        float[] at = d.ask(() -> {
            HudModule m = (HudModule) d.module(id);
            return new float[] {m.x(1280 / unit) * unit, m.y(720 / unit) * unit, m.width() * unit, m.height() * unit};
        });
        try (var in = java.nio.file.Files.newInputStream(file); var image = com.mojang.blaze3d.platform.NativeImage.read(in)) {
            int n = 0, other = 0;
            for (int y = (int) at[1] + 2; y < at[1] + at[3] - 2; y++) for (int x = (int) at[0] + 2; x < at[0] + at[2] - 2; x++) {
                int c = image.getPixel(x, y);
                n++;
                if ((c >> 16 & 255) < 240 || (c >> 8 & 255) > 15 || (c & 255) > 15) other++;
            }
            return other / (double) Math.max(1, n);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static void onTop(Driver d) {
        d.check("the HUD is above whatever other mods draw", () -> {
            d.enable("fps", "info-bar", "coordinates", "watermark");
            d.close();
            d.game.waitTicks(20);
            try {
                Meddling.cover = true;
                d.game.waitTicks(3);
                var file = d.game.takeScreenshot("hud-over-another-mod");
                for (String id : List.of("fps", "info-bar", "coordinates")) that(drawn(d, id, file) > 0.9, id + " is covered: " + drawn(d, id, file));
                d.game.setScreen(() -> new net.minecraft.client.gui.screens.inventory.InventoryScreen(UnityClient.mc().player));
                d.game.waitTicks(15);
                file = d.game.takeScreenshot("hud-over-an-inventory");
                that(drawn(d, "fps", file) > 0.9, "covered while an inventory is open");
                d.tell(() -> unity().options.hudOnTop.set(false));
                d.game.waitTicks(3);
                file = d.game.takeScreenshot("hud-under-an-inventory");
                that(drawn(d, "fps", file) < 0.05, "still above a window with the option off");
            } finally {
                Meddling.cover = false;
                d.tell(() -> unity().options.hudOnTop.set(true));
                d.close();
            }
        });
        d.check("the HUD is there when another mod removes Minecraft's own", () -> {
            try {
                Meddling.cancel = true;
                Meddling.cover = true;
                d.game.waitTicks(20);
                var file = d.game.takeScreenshot("hud-without-minecrafts");
                for (String id : List.of("fps", "info-bar", "coordinates")) that(drawn(d, id, file) > 0.9, id + " is gone: " + drawn(d, id, file));
            } finally {
                Meddling.cancel = Meddling.cover = false;
            }
        });
        d.check("debug lines that are always on don't take the HUD away, F3 does", () -> {
            var fps = net.minecraft.client.gui.components.debug.DebugScreenEntries.FPS;
            var status = net.minecraft.client.gui.components.debug.DebugScreenEntryStatus.ALWAYS_ON;
            var was = d.ask(() -> UnityClient.mc().debugEntries.getStatus(fps));
            d.tell(() -> UnityClient.mc().debugEntries.setStatus(fps, status));
            d.game.waitTicks(15);
            boolean shown = d.ask(() -> ((HudModule) d.module("info-bar")).showing());
            d.tell(() -> UnityClient.mc().debugEntries.setOverlayVisible(true));
            d.game.waitTicks(15);
            boolean under = d.ask(() -> ((HudModule) d.module("info-bar")).showing());
            d.tell(() -> {
                UnityClient.mc().debugEntries.setOverlayVisible(false);
                UnityClient.mc().debugEntries.setStatus(fps, was);
            });
            that(shown, "gone with one line always on");
            that(!under, "still there under F3");
        });
    }

    private static void sizes(Driver d) {
        d.check("fits every window size, whatever Minecraft's GUI scale", () -> {
            d.tell(() -> UnityClient.mc().options.menuBackgroundBlurriness().set(0));
            int[][] sizes = {{640, 480}, {854, 480}, {1024, 768}, {2560, 1080}};
            for (int i = 0; i < sizes.length; i++) {
                int scale = i;
                int[] size = sizes[i];
                d.game.getInput().resizeWindow(size[0], size[1]);
                d.tell(() -> UnityClient.mc().options.guiScale().set(scale));
                d.tell(() -> UnityClient.mc().resizeDisplay());
                for (String page : List.of("render", "sleuth", "settings")) {
                    d.open(page);
                    d.tell(() -> UnityScreen.ui().placed = new java.util.HashMap<>());
                    d.game.waitTicks(2);
                    d.tell(() -> {
                        for (String id : List.of("close", "nav/Settings", "window/size", "nav/Overview")) {
                            float[] at = UnityScreen.ui().placed.get(id);
                            that(at != null && at[0] >= 0 && at[1] >= 0 && at[0] + at[2] <= size[0] + 1 && at[1] + at[3] <= size[1] + 1, id + " is off the screen at " + size[0] + "x" + size[1]);
                        }
                    });
                    if (i != 2) d.shot(size[0] + "x" + size[1] + "-" + page);
                }
            }
            d.game.getInput().resizeWindow(1280, 720);
            d.tell(() -> UnityClient.mc().options.guiScale().set(0));
            d.tell(() -> UnityClient.mc().resizeDisplay());
        });
        d.check("opens within a frame or two", () -> {
            d.close();
            long[] took = new long[1];
            d.tell(() -> {
                long start = System.nanoTime();
                UnityScreen.open("home");
                took[0] = System.nanoTime() - start;
            });
            that(took[0] < 16_000_000, "opening took " + took[0] / 1e6 + " ms");
        });
    }
}
