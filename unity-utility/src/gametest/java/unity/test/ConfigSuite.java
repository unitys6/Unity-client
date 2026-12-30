package unity.test;

import static unity.test.Driver.same;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import org.lwjgl.glfw.GLFW;
import unity.UnityClient;
import unity.config.Configs;
import unity.config.Ready;
import unity.gui.themes.Theme;
import unity.modules.Module;
import unity.modules.exploration.BaseMode;
import unity.setting.NumberSetting;
import unity.setting.Setting;
import unity.setting.TextSetting;

/** The Configs page: saving, loading, sharing, dropping and going back, all with the mouse. */
@SuppressWarnings("UnstableApiUsage")
final class ConfigSuite {
    private ConfigSuite() {}

    static void run(Driver d) {
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            d.check("config: saves everything, loads it and goes back", () -> saves(d));
            d.check("config: only the parts you choose", () -> parts(d));
            d.check("config: shares by the clipboard and by a dropped file", () -> shares(d));
            d.check("config: the ready ones do what they say, and you can go back", () -> ready(d));
            d.check("config: by command", () -> commands(d));
            d.close();
        }
    }

    /** Everything that's saved, but what Base Mode notes for itself. */
    private static Map<String, String> state(Driver d) {
        return d.ask(() -> {
            Map<String, String> out = new TreeMap<>();
            for (Module m : unity().modules.all()) {
                out.put(m.id, String.valueOf(m.isEnabled()));
                out.put(m.id + " key", String.valueOf(m.bind.key));
                for (Setting<?> s : m.settings()) if (!(m instanceof BaseMode && s.id.equals("before"))) out.put(m.id + "/" + s.id, String.valueOf(s.save()));
            }
            out.put("theme", Theme.palette().name());
            return out;
        });
    }

    private static void sameState(Map<String, String> before, Map<String, String> after, String what) {
        same(List.of(), before.keySet().stream().filter(k -> !before.get(k).equals(after.get(k))).map(k -> k + " " + before.get(k) + " -> " + after.get(k)).toList(), what);
    }

    private static Configs configs() {
        return unity().config.configs;
    }

    private static List<String> names(Driver d) {
        return d.ask(() -> configs().all().stream().map(Configs.Entry::name).toList());
    }

    private static void type(Driver d, String button, String text) {
        d.click(button);
        d.game.waitTicks(4);
        d.game.getInput().holdControl();
        d.game.getInput().pressKey(GLFW.GLFW_KEY_A);
        d.game.getInput().releaseControl();
        d.game.getInput().typeChars(text);
        d.game.waitTicks(2);
        d.game.getInput().pressKey(GLFW.GLFW_KEY_ENTER);
        d.game.waitTicks(4);
    }

    private static void theme(String name) {
        Theme.use(Theme.ALL.stream().filter(p -> p.name().equals(name)).findFirst().orElseThrow());
    }

    private static void mine(Driver d) {
        d.enable("esp");
        d.<NumberSetting>set("storage-esp", "Range", s -> s.set(96.0));
        d.tell(() -> {
            d.module("esp").bind.key = GLFW.GLFW_KEY_K;
            theme("Abyss");
        });
        d.game.waitTicks(3);
    }

    private static void other(Driver d) {
        d.disable("esp");
        d.<NumberSetting>set("storage-esp", "Range", s -> s.set(32.0));
        d.tell(() -> {
            d.module("esp").bind.key = GLFW.GLFW_KEY_J;
            theme("Midnight");
        });
        d.game.waitTicks(3);
    }

    private static void saves(Driver d) {
        d.open("configs");
        d.shot("configs-none");
        mine(d);
        Map<String, String> mine = state(d);
        type(d, "configs/new", "Raid");
        same(List.of("Raid"), names(d), "saved");
        other(d);
        Map<String, String> other = state(d);
        type(d, "configs/new", "Chill 2");
        d.click("configs/Raid/load");
        d.game.waitTicks(4);
        sameState(mine, state(d), "after loading");
        same("Raid", d.ask(() -> configs().current()), "which one it is");
        d.shot("configs-two");
        d.click("configs/undo");
        d.game.waitTicks(4);
        sameState(other, state(d), "after going back");
        same("Chill 2", d.ask(() -> configs().current()), "which one it is again");
        that(d.ask(() -> configs().before() == null), "it can go back twice");
        // What you change afterwards doesn't get into it.
        d.click("configs/Raid/load");
        d.game.waitTicks(4);
        d.disable("esp");
        d.game.waitTicks(60);
        d.click("configs/Raid/load");
        d.game.waitTicks(4);
        sameState(mine, state(d), "loaded once more");
    }

    private static void parts(Driver d) {
        other(d);
        d.open("configs");
        for (String p : List.of("KEYBINDS", "THEME")) d.click("configs/part/" + p);
        d.click("configs/Raid/load");
        d.game.waitTicks(4);
        that(d.on("esp"), "the modules weren't loaded");
        same(GLFW.GLFW_KEY_J, d.ask(() -> d.module("esp").bind.key), "the key");
        same("Midnight", d.ask(() -> Theme.palette().name()), "the theme");
        for (String p : List.of("KEYBINDS", "THEME")) d.click("configs/part/" + p);
    }

    private static void shares(Driver d) {
        d.<TextSetting>set("auto-reconnect", "Then send", s -> s.set("/login secret"));
        d.open("configs");
        type(d, "configs/new", "Mine");
        d.click("configs/Mine/share");
        d.game.waitTicks(3);
        String text = d.ask(() -> UnityClient.mc().keyboardHandler.getClipboard());
        Driver.LOG.info("MEASURE a config's code: {} characters, {}", text.length(), text);
        that(text.startsWith("UNITY-"), "copied: " + text);
        that(text.length() < 2000, "too long for one Discord message: " + text.length());
        type(d, "configs/import", "From a friend");
        that(names(d).contains("From a friend"), "not imported: " + names(d));
        // The same for whoever loads it, but what was typed to the server.
        Map<String, String> mine = state(d);
        other(d);
        d.click("configs/From a friend/load");
        d.game.waitTicks(4);
        Map<String, String> theirs = state(d);
        same("\"\"", theirs.remove("auto-reconnect/then-send"), "what you typed to the server");
        mine.remove("auto-reconnect/then-send");
        sameState(mine, theirs, "after loading a code");
        // A file from outside, also one that only holds modules.
        Path away = d.ask(() -> UnityClient.mc().gameDirectory.toPath().resolve("away"));
        try {
            Files.createDirectories(away);
            Files.writeString(away.resolve("Best Base Finding.json"), "{\"format\":1,\"kind\":\"modules\",\"saved-by\":\"2.6.0\",\"news-on\":\"2.6\",\"data\":{\"fullbright\":{\"enabled\":true}}}");
            Files.writeString(away.resolve("package.json"), "{\"name\":\"nothing of ours\"}");
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        d.disable("fullbright");
        d.tell(() -> UnityClient.mc().screen.onFilesDrop(List.of(away.resolve("Best Base Finding.json"), away.resolve("package.json"))));
        d.until("the file to be there", 100, () -> configs().find("Best Base Finding") != null);
        that(!names(d).contains("package"), "it takes anything");
        d.game.waitTicks(25);
        d.click("configs/Best Base Finding/load");
        d.game.waitTicks(4);
        that(d.on("fullbright"), "the dropped one does nothing");
        d.shot("configs-dropped");
        d.click("configs/undo");
        d.game.waitTicks(4);
        type(d, "configs/Mine/rename", "Mine too");
        that(names(d).contains("Mine too") && !names(d).contains("Mine"), "not renamed: " + names(d));
        d.click("configs/Mine too/delete");
        d.game.waitTicks(5);
        d.game.getInput().pressKey(GLFW.GLFW_KEY_ENTER);
        d.game.waitTicks(5);
        that(!names(d).contains("Mine too"), "not deleted: " + names(d));
    }

    private static void ready(Driver d) {
        Map<Ready, List<String>> on = Map.of(Ready.BASES, List.of("base-mode", "base-blocks", "chunk-sleuth", "sound-debug", "fullbright"), Ready.PVP, List.of("auto-totem", "crystal-macro", "target-hud", "player-esp"),
            Ready.LOOKS, List.of("custom-sky", "pet", "knives", "mirror-ground"), Ready.FAST, List.of("farm-boost"), Ready.STREAM, List.of("name-hider"));
        Map<Ready, List<String>> off = Map.of(Ready.BASES, List.of("lines-off", "auto-rtp", "base-hunter"), Ready.PVP, List.of("base-mode", "base-blocks", "storage-esp", "world-finds"), Ready.LOOKS, List.of(),
            Ready.FAST, List.of("custom-sky", "pet", "mirror-ground"), Ready.STREAM, List.of("base-mode", "coordinates", "world-finds"));
        d.enable("custom-sky", "coordinates");
        d.game.waitTicks(3);
        for (Ready r : List.of(Ready.BASES, Ready.PVP, Ready.LOOKS, Ready.FAST, Ready.STREAM)) {
            Map<String, String> before = state(d);
            d.open("configs");
            d.click("configs/ready/" + r);
            d.game.waitTicks(6);
            for (String id : on.get(r)) that(d.on(id), r + " leaves " + id + " off");
            for (String id : off.get(r)) that(!d.on(id), r + " leaves " + id + " on");
            if (r == Ready.PVP) d.shot("configs-pvp");
            d.click("configs/undo");
            d.game.waitTicks(6);
            sameState(before, state(d), "after going back from " + r);
        }
        d.open("configs");
        d.click("configs/ready/" + Ready.FRESH);
        d.game.waitTicks(6);
        d.shot("configs-fresh");
        that(d.on("custom-sky"), "it doesn't ask first");
        d.game.getInput().pressKey(GLFW.GLFW_KEY_ENTER);
        d.game.waitTicks(6);
        that(!d.on("custom-sky") && d.on("base-mode"), "not as it comes");
        d.click("configs/undo");
        d.game.waitTicks(6);
        that(d.on("custom-sky"), "it doesn't go back");
        d.close();
    }

    private static void commands(Driver d) {
        d.chat(".config save Talk");
        that(names(d).contains("Talk"), "said: " + d.lastChat());
        d.disable("esp");
        d.chat(".config load raid");
        that(d.on("esp") && d.lastChat().contains("Raid loaded"), "said: " + d.lastChat());
        d.chat(".config undo");
        that(!d.on("esp"), "said: " + d.lastChat());
        d.chat(".config load pvp");
        that(d.on("crystal-macro") && d.lastChat().contains("PvP loaded"), "said: " + d.lastChat());
        d.chat(".config undo");
        d.chat(".config load nothing");
        that(d.lastChat().contains("no config called nothing"), "said: " + d.lastChat());
        d.chat(".config list");
        that(d.lastChat().contains("Raid") || d.lastChat().contains("Theme"), "said: " + d.lastChat());
        for (String name : names(d)) d.chat(".config delete \"" + name + "\"");
        same(List.of(), names(d), "what's left");
    }
}
