package unity.test;

import static unity.test.Driver.LOG;
import static unity.test.Driver.same;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import unity.UnityClient;
import unity.config.ProfileKind;
import unity.modules.Module;
import unity.modules.exploration.BaseMode;
import unity.setting.BoolSetting;
import unity.setting.ModeSetting;
import unity.setting.Setting;
import unity.setting.TextSetting;

/** Every base finder on at once: what it switches, what it puts back, and how it looks beside a base. */
@SuppressWarnings("UnstableApiUsage")
final class ModeSuite {
    private ModeSuite() {}

    static void run(Driver d) {
        try (TestSingleplayerContext world = d.game.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> s.setSeed("4242")).create()) {
            world.getClientWorld().waitForChunksRender(4800);
            d.check("mode: switches every finder on and puts everything back", () -> switches(d));
            d.check("mode: stays as you leave it when the game starts again", () -> restarts(d));
            d.check("mode: an older setup gets the new one, and keeps what's yours", () -> updates(d));
            d.check("mode: beside a base, with everything on", () -> looks(d, world));
        }
    }

    /** Every module's state and settings, as they're saved. */
    private static Map<String, String> state(Driver d) {
        return d.ask(() -> {
            Map<String, String> out = new TreeMap<>();
            for (Module m : unity().modules.all()) {
                if (m instanceof BaseMode) continue;
                out.put(m.id, String.valueOf(m.isEnabled()));
                for (Setting<?> s : m.settings()) out.put(m.id + "/" + s.id, String.valueOf(s.save()));
            }
            return out;
        });
    }

    private static void switches(Driver d) {
        d.disable("base-blocks", "sound-debug", "hole-esp");
        d.<BoolSetting>set("storage-esp", "Tracers", s -> s.set(false));
        d.<BoolSetting>set("player-esp", "Tracers", s -> s.set(false));
        Map<String, String> before = state(d);
        d.enable("base-mode");
        d.game.waitTicks(3);
        that(d.on("base-blocks") && d.on("sound-debug") && d.on("hole-esp") && d.on("light-debug") && d.on("deep-scan") && d.on("chunk-sleuth"), "not all of them are on");
        for (String line : LINES) that(yes(d, line), "no line at " + line);
        that(d.on("fullbright") && d.on("logout-spots") && d.on("base-debug"), "the extras are off");
        that(!d.on("auto-rtp") && !d.on("base-hunter") && !d.on("crystal-macro"), "something that moves you is on");
        // What you change in between stays.
        d.<BoolSetting>set("light-debug", "Caves", s -> s.set(false));
        d.disable("base-mode");
        Map<String, String> after = state(d);
        same("false", after.get("light-debug/caves"), "a setting changed by hand");
        after.put("light-debug/caves", before.get("light-debug/caves"));
        List<String> other = before.keySet().stream().filter(k -> !before.get(k).equals(after.get(k))).map(k -> k + " " + before.get(k) + " -> " + after.get(k)).toList();
        same(List.of(), other, "what isn't back as it was");
        d.<BoolSetting>set("light-debug", "Caves", s -> s.set(true));
    }

    private static void restarts(Driver d) {
        d.enable("base-mode");
        d.game.waitTicks(3);
        d.disable("sound-debug", "new-chunks", "player-esp");
        d.<BoolSetting>set("storage-esp", "Tracers", s -> s.set(false));
        // Reading a profile is all that happens when the game starts.
        that(d.ask(() -> unity().config.create(ProfileKind.MODULES, "Trial")) == null, "making a profile");
        that(d.ask(() -> unity().config.use(ProfileKind.MODULES, "Trial")) == null, "reading it");
        d.game.waitTicks(5);
        that(d.on("base-mode") && !d.on("sound-debug") && !d.on("new-chunks") && !d.on("player-esp"), "what was switched off is on again");
        that(!yes(d, "storage-esp/tracers"), "a setting was changed again");
        d.disable("base-mode");
        that(d.on("new-chunks") == false, "switching it off switched something on");
        d.tell(() -> unity().config.delete(ProfileKind.MODULES, "Trial"));
        d.tell(() -> unity().modules.all().forEach(m -> {
            m.resetSettings();
            if (!(m instanceof BaseMode)) m.setEnabled(m.enabledByDefault);
        }));
    }

    /** What 2.5 left behind: its look had few lines, and nothing said which version made it. */
    private static void updates(Driver d) {
        d.disable("base-mode");
        d.<ModeSetting<?>>set("base-mode", "Setup", s -> s.load(new JsonPrimitive("CLEAN")));
        d.enable("base-mode");
        d.game.waitTicks(3);
        that(!yes(d, "storage-esp/tracers") && !yes(d, "world-finds/tracers"), "Clean draws lines to everything");
        d.disable("sound-debug");
        d.<BoolSetting>set("world-finds", "Beams", s -> s.set(false));
        d.<BoolSetting>set("light-debug", "Also nature's", s -> s.set(true));
        d.<ModeSetting<?>>set("base-mode", "Setup", s -> s.load(new JsonPrimitive("BEST")));
        d.<TextSetting>set("base-mode", "Before", s -> {
            JsonObject old = JsonParser.parseString(s.get()).getAsJsonObject();
            old.remove("made");
            old.remove("yours");
            s.set(old.toString());
        });
        d.game.waitTicks(3);
        for (String line : LINES) that(yes(d, line), "no line at " + line);
        that(!d.on("sound-debug"), "what was switched off is on again");
        that(yes(d, "light-debug/also-nature-s"), "a setting changed by hand is gone");
        d.disable("base-mode");
        that(!yes(d, "player-esp/tracers") && !yes(d, "spawner-highlight/tracer"), "the lines stay when it's switched off");
        d.tell(() -> unity().modules.all().forEach(m -> {
            m.resetSettings();
            if (!(m instanceof BaseMode)) m.setEnabled(m.enabledByDefault);
        }));
    }

    private static final List<String> LINES = List.of("storage-esp/tracers", "base-blocks/tracers", "world-finds/tracers", "player-esp/tracers", "player-finder/tracer", "spawner-highlight/tracer");

    private static boolean yes(Driver d, String at) {
        String[] part = at.split("/");
        return d.ask(() -> unity().modules.byId(part[0]).settings().stream().filter(s -> s.id.equals(part[1])).map(s -> (Boolean) s.get()).findFirst().orElseThrow());
    }

    private static void looks(Driver d, TestSingleplayerContext world) {
        // A small base under the ground, a shaft down to it that was filled in, and lamps.
        String[] base = {"gamemode spectator Player0", "time set noon", "gamerule advance_time false", "weather clear", "fill 300 -32 300 316 -26 312 deepslate_bricks", "fill 301 -31 301 315 -27 311 air",
            "fill 302 -31 302 308 -31 302 chest", "fill 302 -31 310 304 -29 310 barrel", "setblock 310 -31 302 crafting_table", "setblock 311 -31 302 furnace", "setblock 312 -31 302 enchanting_table", "setblock 313 -31 302 anvil",
            "setblock 312 -31 310 ender_chest", "setblock 313 -31 310 purple_shulker_box", "setblock 306 -31 310 hopper", "fill 308 -31 306 308 -31 307 red_bed", "setblock 302 -28 302 lantern", "setblock 314 -28 310 lantern", "setblock 302 -28 310 lantern",
            "fill 308 -26 298 308 58 298 cobblestone"};
        world.getServer().runCommand("forceload add 280 280 340 340");
        d.game.waitTicks(40);
        for (String c : base) world.getServer().runCommand(c);
        world.getServer().runCommand("tp Player0 296 -20 318 -145 22");
        d.enable("base-mode");
        d.game.waitTicks(20);
        world.getClientWorld().waitForChunksRender(4800);
        d.until("the base marked", 1200, () -> unity().modules.get(unity.modules.render.BaseBlocks.class).status() != null);
        d.game.waitTicks(200);
        d.settle();
        d.shot("base-mode-near");
        world.getServer().runCommand("tp Player0 270 95 340 -145 40");
        d.game.waitTicks(200);
        d.settle();
        d.shot("base-mode-above");
        LOG.info("MEASURE with every finder on: {} frames a second; without: {}", rate(d), without(d));
    }

    private static int rate(Driver d) {
        d.game.waitTicks(60);
        return d.ask(() -> UnityClient.mc().getFps());
    }

    private static int without(Driver d) {
        d.disable("base-mode");
        d.tell(() -> unity().modules.all().forEach(m -> m.setEnabled(false)));
        return rate(d);
    }
}
