package unity.test;

import static unity.test.Driver.unity;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import unity.UnityClient;
import unity.gui.clickgui.UnityScreen;
import unity.setting.Setting;

/**
 * Not a test: a game to look around in. Does what the lines of a file say, as they're added to it, until one says quit.
 * {@code UNITY_LOOK} names the file; {@code UNITY_LOOK_SEED} the world. For working on how things look without
 * starting Minecraft over and over.
 */
@SuppressWarnings("UnstableApiUsage")
final class LookSuite {
    private LookSuite() {}

    static void run(Driver d) {
        Path script = Path.of(System.getenv("UNITY_LOOK"));
        String seed = System.getenv().getOrDefault("UNITY_LOOK_SEED", "4242");
        String server = System.getenv("UNITY_LOOK_SERVER");
        if (server != null) {
            // A server that's running already, such as a Paper one with its anti-x-ray on.
            join(d, server);
            follow(d, null, script);
            leave(d);
            return;
        }
        try (TestSingleplayerContext world = seed.equals("flat") ? d.game.worldBuilder().create() : Worlds.normal(d, seed)) {
            world.getClientWorld().waitForChunksRender(4800);
            follow(d, world, script);
            d.close();
        }
    }

    private static void follow(Driver d, TestSingleplayerContext world, Path script) {
        int done = 0;
        while (true) {
            List<String> lines;
            try {
                lines = Files.exists(script) ? Files.readAllLines(script) : List.of();
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            if (lines.size() <= done) {
                d.game.waitTicks(2);
                continue;
            }
            String line = lines.get(done++).strip();
            if (line.equals("quit")) return;
            if (line.isEmpty() || line.startsWith("#")) continue;
            try {
                act(d, world, line);
                System.out.println("LOOK ok " + line);
            } catch (Throwable error) {
                System.out.println("LOOK failed " + line + ": " + error);
            }
        }
    }

    private static void join(Driver d, String address) {
        d.tell(() -> {
            var data = new net.minecraft.client.multiplayer.ServerData("Test", address, net.minecraft.client.multiplayer.ServerData.Type.OTHER);
            net.minecraft.client.gui.screens.ConnectScreen.startConnecting(new net.minecraft.client.gui.screens.TitleScreen(), UnityClient.mc(), net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(address), data, false, null);
        });
        d.until("the server to let us in", 1200, () -> UnityClient.mc().player != null && UnityClient.mc().screen == null);
    }

    private static void leave(Driver d) {
        d.tell(() -> UnityClient.mc().disconnectFromWorld(net.minecraft.client.multiplayer.ClientLevel.DEFAULT_QUIT_MESSAGE));
        d.game.waitTicks(20);
    }

    private static void act(Driver d, TestSingleplayerContext world, String line) {
        String[] part = line.split("\\s+", 2);
        String rest = part.length > 1 ? part[1] : "";
        String[] args = rest.isEmpty() ? new String[0] : rest.split("\\s+");
        switch (part[0]) {
            case "size" -> d.game.getInput().resizeWindow(Integer.parseInt(args[0]), Integer.parseInt(args[1]));
            case "open" -> d.open(rest);
            case "opening" -> {
                // The window's entrance, so many ticks in.
                d.tell(() -> UnityScreen.open(args[0]));
                d.game.waitTicks(Integer.parseInt(args[1]));
            }
            case "hudeditor" -> d.tell(() -> UnityClient.mc().setScreen(new unity.hud.editor.HudEditorScreen(null)));
            case "close" -> d.close();
            case "click" -> d.click(rest);
            case "point" -> d.point(UnityScreen.ui(), rest);
            case "enable" -> d.enable(args);
            case "disable" -> d.disable(args);
            case "only" -> {
                d.tell(() -> unity().modules.all().forEach(m -> m.setEnabled(false)));
                d.enable(args);
            }
            case "option" -> d.tell(() -> set(unity().options.all(), rest));
            case "set" -> d.tell(() -> set(d.module(args[0]).settings(), rest.substring(args[0].length()).strip()));
            case "command" -> world.getServer().runCommand(rest);
            case "chat" -> d.chat(rest);
            case "turn" -> d.tell(() -> {
                UnityClient.mc().player.setYRot(Float.parseFloat(args[0]));
                UnityClient.mc().player.setXRot(Float.parseFloat(args[1]));
            });
            case "mouse" -> {
                // In steps, as a hand moves it.
                for (int i = 0; i < 10; i++) {
                    d.game.getInput().moveCursor(Double.parseDouble(args[0]) / 10, Double.parseDouble(args[1]) / 10);
                    d.game.waitTick();
                }
            }
            case "wheel" -> d.game.getInput().scroll(Double.parseDouble(rest));
            case "button" -> d.game.getInput().pressMouse(Integer.parseInt(rest));
            case "holdbutton" -> d.game.getInput().holdMouse(Integer.parseInt(rest));
            case "letgo" -> d.game.getInput().releaseMouse(Integer.parseInt(rest));
            case "pose" -> d.tell(() -> {
                var mc = UnityClient.mc();
                var camera = mc.gameRenderer.getMainCamera();
                System.out.println("LOOK pose player " + mc.player.position() + " " + mc.player.getYRot() + " " + mc.player.getXRot() + " camera " + camera.position() + " " + camera.yRot() + " " + camera.xRot() + " detached " + camera.isDetached());
            });
            // What the body is looking at and which buttons are down.
            case "aim" -> d.tell(() -> {
                var mc = UnityClient.mc();
                System.out.println("LOOK aim " + (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult b ? b.getType() + " " + b.getBlockPos().toShortString() + " " + mc.level.getBlockState(b.getBlockPos()) : mc.hitResult) + " attack " + mc.options.keyAttack.isDown() + " grabbed " + mc.mouseHandler.isMouseGrabbed() + " screen " + mc.screen + " destroying " + mc.gameMode.isDestroying() + " mode " + mc.gameMode.getPlayerMode() + " sneaking " + mc.player.isShiftKeyDown() + " at " + mc.player.position());
            });
            case "loaded" -> d.tell(() -> {
                var mc = UnityClient.mc();
                int n = 0, r = 0, cx = mc.player.chunkPosition().x, cz = mc.player.chunkPosition().z;
                for (int x = cx - 5; x <= cx + 5; x++) for (int z = cz - 5; z <= cz + 5; z++) {
                    if (mc.level.getChunkSource().hasChunk(x, z)) n++;
                    if (unity().world.report(x, z) != null) r++;
                }
                System.out.println("LOOK loaded " + rest + ": " + n + " of 121 within 5, all " + mc.level.getChunkSource().getLoadedChunksCount() + ", reports " + r + ", waiting " + unity().world.waiting() + ", asks for " + Driver.rate(mc) + " a tick");
            });
            // x y z: that block and its six neighbours as the server has them, with their light here.
            case "around" -> {
                for (int[] o : new int[][] {{0, 0, 0}, {-1, 0, 0}, {1, 0, 0}, {0, 0, -1}, {0, 0, 1}, {0, -1, 0}, {0, 1, 0}}) {
                    var at = new net.minecraft.core.BlockPos(Integer.parseInt(args[0]) + o[0], Integer.parseInt(args[1]) + o[1], Integer.parseInt(args[2]) + o[2]);
                    String real = world.getServer().computeOnServer(s -> s.overworld().getBlockState(at).toString());
                    d.tell(() -> System.out.println("LOOK around " + java.util.Arrays.toString(o) + " " + real + " light " + UnityClient.mc().level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, at)));
                }
            }
            // x y z: what's known about the light there, on both sides.
            case "lit" -> {
                var at = new net.minecraft.core.BlockPos(Integer.parseInt(args[0]), Integer.parseInt(args[1]), Integer.parseInt(args[2]));
                String real = world.getServer().computeOnServer(s -> s.overworld().getBlockState(at) + " light " + s.overworld().getBrightness(net.minecraft.world.level.LightLayer.BLOCK, at));
                d.tell(() -> {
                    var report = unity().underground.report(at.getX() >> 4, at.getZ() >> 4);
                    var section = report == null ? null : report.at(at.getY());
                    System.out.println("LOOK lit " + at.toShortString() + " server " + real + " | client " + UnityClient.mc().level.getBlockState(at) + " light " + UnityClient.mc().level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, at)
                        + " | report " + (section == null ? "none" : section.availability() + " brightest " + section.blockLight() + ", clues " + report.clues()));
                });
            }
            case "rejoin" -> {
                leave(d);
                join(d, System.getenv("UNITY_LOOK_SERVER"));
            }
            // x z reach label: everything found below y 0 within reach of there, and what the server really sent of it.
            case "debris" -> d.tell(() -> {
                var finder = unity().modules.get(unity.modules.world.NetheriteFinder.class);
                System.out.println("LOOK pose debris areas " + finder.areas().stream().limit(12).map(a -> a.box().minX + " " + a.box().minY + " " + a.box().minZ + " to " + a.box().maxX + " " + a.box().maxY + " " + a.box().maxZ).toList() + " of " + finder.areas().size() + ", seed " + finder.made().size() + " " + finder.made().stream().limit(20).map(p -> p.getX() + " " + p.getY() + " " + p.getZ()).toList());
                System.out.println("LOOK pose debris " + finder.found().size() + " status " + finder.status() + ": " + finder.found().stream().limit(40).map(p -> p.getX() + " " + p.getY() + " " + p.getZ()).toList());
            });
            case "found" -> d.tell(() -> Found.print(Integer.parseInt(args[0]), Integer.parseInt(args[1]), Integer.parseInt(args[2]), args[3]));
            // What the detectors make of everything loaded.
            case "survey" -> d.tell(() -> {
                var w = unity().world;
                var kinds = new java.util.TreeMap<String, Integer>();
                int changed = 0;
                long total = 0;
                for (var r : w.reports()) {
                    kinds.merge(r.classification.name(), 1, Integer::sum);
                    if (r.changes != null && r.changes.total() > 0) {
                        changed++;
                        total += r.changes.total();
                    }
                }
                System.out.println("LOOK survey " + rest + ": " + w.reports().size() + " reports, waiting " + w.waiting() + ", " + kinds + ", " + changed + " changed by " + total + ", sites " + w.region().sites().size() + ", clues " + unity().underground.clues().stream().collect(java.util.stream.Collectors.groupingBy(c -> c.kind(), java.util.TreeMap::new, java.util.stream.Collectors.counting())));
                w.region().sites().stream().limit(8).forEach(s -> System.out.println("LOOK site " + s.title() + " " + s.chunks() + " chunks, " + s.score() + " at " + s.x() + " " + s.y() + " " + s.z() + " " + s.tags()));
                w.reports().stream().filter(r -> r.classification != unity.world.analysis.Classification.NORMAL).sorted(java.util.Comparator.comparingInt(r -> -r.score)).limit(10).forEach(r -> System.out.println("LOOK chunk " + r.x + " " + r.z + " " + r.classification + " " + r.score + " " + r.evidence.stream().map(e -> e.title() + " " + Math.round(e.weight() * 100) + ": " + e.detail()).toList()));
                var masks = new java.util.TreeMap<String, Integer>();
                for (var r : w.reports()) masks.merge(r.masked + "", 1, Integer::sum);
                System.out.println("LOOK masks " + masks);
            });
            case "hide" -> Hiding.mode = Hiding.Mode.valueOf(rest);
            case "type" -> d.game.getInput().typeChars(rest);
            case "hold" -> d.game.getInput().holdKey(com.mojang.blaze3d.platform.InputConstants.getKey(args[0]).getValue());
            case "release" -> d.game.getInput().releaseKey(com.mojang.blaze3d.platform.InputConstants.getKey(args[0]).getValue());
            case "press" -> d.game.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.getKey(args[0]).getValue());
            case "distance" -> d.tell(() -> UnityClient.mc().options.renderDistance().set(Integer.parseInt(rest)));
            case "chunks" -> world.getClientWorld().waitForChunksRender(4800);
            case "clues" -> d.tell(() -> unity().underground.clues().forEach(c -> System.out.println("LOOK clue " + c)));
            case "predictions" -> d.tell(() -> unity().predictions.all().forEach(p -> System.out.println("LOOK prediction " + p)));
            case "scroll" -> d.tell(() -> UnityScreen.ui().scrollTo(args[0], Float.parseFloat(args[1])));
            case "players" -> d.tell(() -> {
                var finder = unity().modules.get(unity.modules.exploration.PlayerFinder.class);
                System.out.println("LOOK pose players status " + finder.status() + ", in sight " + UnityClient.mc().level.players().stream().filter(p -> p != UnityClient.mc().player).map(p -> p.blockPosition().toShortString()).toList());
                finder.areas().forEach(a -> System.out.println("LOOK pose players area " + a));
                finder.reaches().forEach(r -> System.out.println("LOOK pose players reach " + r));
                finder.located().forEach(l -> System.out.println("LOOK pose players located " + l));
                System.out.println("LOOK pose players numbers " + finder.counted());
            });
            case "status" -> d.tell(() -> System.out.println("LOOK pose " + rest + " on " + d.module(rest).isEnabled() + ": " + d.module(rest).status() + ", slot " + UnityClient.mc().player.getInventory().getSelectedSlot() + ", holds " + UnityClient.mc().player.getMainHandItem() + ", line " + UnityClient.mc().player.fishing));
            case "go" -> d.tell(() -> System.out.println("LOOK pose going " + unity.travel.Travel.get().go(d.module("base-book"), new net.minecraft.core.BlockPos(Integer.parseInt(args[0]), Integer.parseInt(args[1]), Integer.parseInt(args[2])), 1, unity.travel.Travel.Way.valueOf(args[3]))));
            case "gone" -> d.tell(() -> System.out.println("LOOK pose " + unity.travel.Travel.get().state() + " " + unity.travel.Travel.get().reason() + " at " + UnityClient.mc().player.position()));
            case "wait" -> d.game.waitTicks(Integer.parseInt(rest));
            case "shot" -> d.game.takeScreenshot(rest);
            default -> throw new IllegalArgumentException("Can't " + part[0]);
        }
    }

    /** "Name = value", as the setting would be saved. */
    private static void set(List<Setting<?>> settings, String text) {
        String[] sides = text.split("\\s*=\\s*", 2);
        Setting<?> setting = settings.stream().filter(s -> s.name.equalsIgnoreCase(sides[0])).findFirst().orElseThrow(() -> new IllegalArgumentException("No setting " + sides[0]));
        com.google.gson.JsonElement value;
        try {
            value = com.google.gson.JsonParser.parseString(sides[1]);
        } catch (com.google.gson.JsonParseException e) {
            value = new com.google.gson.JsonPrimitive(sides[1]);
        }
        if (!setting.load(value)) throw new IllegalArgumentException(sides[0] + " can't be " + sides[1]);
    }
}
