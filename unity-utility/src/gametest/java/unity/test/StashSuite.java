package unity.test;

import java.nio.file.Path;
import java.nio.file.Files;
import unity.config.ProfileKind;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;
import unity.UnityClient;
import unity.builder.DesignReader;
import unity.modules.render.BaseBlocks;
import unity.modules.render.Freecam;
import unity.setting.BoolSetting;
import unity.setting.NumberSetting;
import static unity.test.Driver.*;

/** External Spawnerbase Stash fixture. Only the test server places blocks, with no block entity data. */
public final class StashSuite {
    private static final String PROFILE = System.getenv("UNITY_TEST_PROFILE");

    static void run(Driver d) {
        run(d, false);
    }

    public static boolean maskingUpdates() { return masking || CathedralSuite.masking; }
    private static volatile boolean masking;

    static void runMasked(Driver d) {
        masking = true;
        Hiding.mode = Hiding.Mode.EVERYTHING;
        try {
            run(d, true);
        } finally {
            masking = false;
            Hiding.mode = Hiding.Mode.NOTHING;
        }
    }

    private static void run(Driver d, boolean masked) {
        try (var world = Worlds.normal(d, "4242", true)) {
            var server = world.getServer();
            server.runCommand("gamemode survival Player0");
            d.until("Survival", 1200, () -> UnityClient.mc().screen == null && UnityClient.mc().player != null
                && UnityClient.mc().gameMode.getPlayerMode() == GameType.SURVIVAL && UnityClient.mc().player.onGround());
            d.game.getInput().resizeWindow(1152, 648);
            var start = d.ask(() -> UnityClient.mc().player.blockPosition());
            int x = start.getX() - 32, y = d.ask(() -> UnityClient.mc().level.getMinY()) + 7, z = start.getZ() - 9;
            // Build outside tracking range so placement updates cannot disclose the hidden room.
            if (masked) {
                server.runCommand("gamemode spectator Player0");
                server.runCommand("tp Player0 400 120 400");
                d.until("untracked spawn", 1200, () -> !UnityClient.mc().level.getChunkSource().hasChunk(start.getX() >> 4, start.getZ() >> 4));
            }
            d.check("load the external stash below the Survival player", () -> {
                var design = DesignReader.read(Path.of(System.getenv("UNITY_STASH")));
                that(design.wide() == 57 && design.high() == 18 && design.deep() == 19, "expected Spawnerbase Stash");
                Driver.LOG.info("Stash {} blocks at {} {} {}", design.blocks(), x, y, z);
                server.runOnServer(s -> {
                    var level = s.overworld();
                    for (int j = 0; j < design.high(); j++) for (int k = 0; k < design.deep(); k++)
                        for (int i = 0; i < design.wide(); i++)
                            level.setBlock(new BlockPos(x+i, y+j, z+k), design.at(i,j,k), 2 | 16);
                });
                if (masked) {
                    d.game.waitTicks(40);
                    server.runCommand("tp Player0 " + (start.getX()+0.5) + " " + start.getY() + " " + (start.getZ()+0.5));
                    server.runCommand("gamemode survival Player0");
                    d.until("back on surface", 1800, () -> UnityClient.mc().level.getChunkSource().hasChunk(start.getX() >> 4, start.getZ() >> 4)
                        && UnityClient.mc().player.blockPosition().equals(start) && UnityClient.mc().player.onGround());
                    d.until("all stash columns", 1400, () -> {
                        var cache = UnityClient.mc().level.getChunkSource();
                        for (int i = x >> 4; i <= (x+56) >> 4; i++)
                            for (int k = z >> 4; k <= (z+18) >> 4; k++)
                                if (!cache.hasChunk(i,k)) return false;
                        return true;
                    });
                    return;
                }
                d.until("received stash floor", 400, () -> UnityClient.mc().level.getBlockState(new BlockPos(x+32,y+6,z+9))
                    .is(design.at(32,6,9).getBlock()));
            });
            if (masked) {
                d.check("stash only on server", () -> {
                    int chests = server.computeOnServer(s -> {
                        int count = 0;
                        for (var pos : BlockPos.betweenClosed(x,y,z,x+56,y+17,z+18))
                            if (s.overworld().getBlockState(pos).is(net.minecraft.world.level.block.Blocks.CHEST)) count++;
                        return count;
                    });
                    Driver.LOG.info("Server chests {}", chests);
                    that(chests > 0, "missing fixture");
                    if (PROFILE == null) d.enable("base-blocks", "base-debug");
                    else {
                        String json = Files.readString(Path.of(PROFILE));
                        d.tell(() -> {
                            var config = unity().config;
                            var kind = ProfileKind.MODULES;
                            String error = config.profiles().importText(kind, "Requested", json);
                            that(error == null, "profile import " + error);
                            error = config.use(kind, "Requested");
                            that(error == null, "profile load " + error);
                        });
                        d.game.waitTicks(150);
                        if (System.getenv("UNITY_CHECK_VALUES") != null) {
                            // After profile migration, reproduce explicit controls as a user would in the menu.
                            var entries = com.google.gson.JsonParser.parseString(json).getAsJsonObject().getAsJsonObject("data");
                            d.tell(() -> {
                                for (var entry : entries.entrySet()) {
                                    var module = d.module(entry.getKey());
                                    var values = entry.getValue().getAsJsonObject();
                                    module.setEnabled(values.get("enabled").getAsBoolean());
                                    var settings = values.getAsJsonObject("settings");
                                    for (var setting : module.settings()) {
                                        if (setting.id.equals("before") || !settings.has(setting.id)) continue;
                                        that(setting.load(settings.get(setting.id)), "invalid setting " + setting.id);
                                    }
                                }
                            });
                            d.game.waitTicks(60);
                        }
                        snapshot(d,"surface");
                    }
                    d.game.waitTicks(80);
                    verifyHidden(d,x,y,z);
                    d.shot("masked-surface");
                    if (PROFILE != null) {
                        d.tell(() -> UnityClient.mc().player.setXRot(83));
                        d.settle();
                        d.shot("look-down");
                    }
                });
                if (System.getenv("UNITY_TOUR") != null) d.check("menu walkthrough", () -> {
                    try { new Tour(d).record(); } finally { d.close(); }
                });
                d.check("Freecam cannot reveal withheld blocks", () -> {
                    fly(d,y);
                    verifyHidden(d,x,y,z);
                });
                return;
            }
            d.check("surface detection of the downloaded stash", () -> {
                d.enable("base-blocks", "base-debug");
                d.<BoolSetting>set("base-debug", "Compact", s -> s.set(true));
                d.tell(() -> { UnityClient.mc().player.setXRot(79); UnityClient.mc().player.setYRot(90); });
                d.until("a group with stash chests", 400, () -> unity().modules.get(BaseBlocks.class).bases().stream()
                    .anyMatch(g -> g.items().stream().filter(i -> i.name().equals("chest") && i.x() >= x && i.x() < x+57
                        && i.y() >= y && i.y() < y+18 && i.z() >= z && i.z() < z+19).count() >= 6));
                d.game.waitTicks(25);
                d.shot("detection");
            });
            d.check("Freecam descends while Survival player stays on the surface", () -> fly(d, y));
        }
    }

    // Compare the applied profile with the input after modules have ticked.
    private static void snapshot(Driver d, String view) {
        Driver.LOG.info("PROFILE-{} {}", view, d.ask(() -> {
            var state = unity().config.profiles().snapshot(ProfileKind.MODULES);
            var hud = unity().config.profiles().snapshot(ProfileKind.HUD).getAsJsonObject("data");
            state.getAsJsonObject("data").add("sound-debug", hud.get("sound-debug"));
            return state.toString();
        }));
    }

    private static void verifyHidden(Driver d, int x, int y, int z) {
        d.tell(() -> {
            var level = UnityClient.mc().level;
            for (var pos : BlockPos.betweenClosed(x,y,z,x+56,y+17,z+18)) {
                that(level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4), "column missing");
                that(level.getBlockState(pos).isAir(), "received a real block at " + pos);
                that(level.getBlockEntity(pos) == null, "received block entity");
            }
            that(unity().modules.get(BaseBlocks.class).bases().stream().noneMatch(g -> g.items().stream()
                .anyMatch(i -> i.x() >= x && i.x() < x+57 && i.y() >= y && i.y() < y+18 && i.z() >= z && i.z() < z+19)),
                "marked a hidden base");
        });
    }

    private static void fly(Driver d, int floor) {
        d.tell(() -> {
            if (PROFILE == null) for (var m : unity().modules.all()) if (m.isEnabled() && !m.id.equals("fullbright")) m.setEnabled(false);
            UnityClient.mc().player.setXRot(18);
            UnityClient.mc().player.setYRot(90);
        });
        if (PROFILE == null) d.enable("fullbright", "coordinates");
        d.<BoolSetting>set("freecam", "Smooth", s -> s.set(false));
        d.<NumberSetting>set("freecam", "Speed", s -> s.set(Hiding.mode == Hiding.Mode.EVERYTHING ? 0.8 : 3.0));
        d.settle();
        var body = d.ask(() -> UnityClient.mc().player.position());
        var camera = d.ask(() -> unity().modules.get(Freecam.class));
        d.enable("freecam");
        d.until("camera", 40, () -> camera.position() != null);
        try {
            d.shot("surface");
            var input = d.game.getInput();
            input.holdKey(GLFW.GLFW_KEY_LEFT_SHIFT);
            try {
                for (int i = 0; i < 420; i++) {
                    double height = d.ask(() -> camera.position().y);
                    if (height <= floor + 10.75) break;
                    if (height < floor + 17) d.<NumberSetting>set("freecam", "Speed", s -> s.set(0.8));
                    if (Hiding.mode == Hiding.Mode.EVERYTHING || i % 2 == 0) d.shot("descent");
                    d.game.waitTick();
                }
            } finally {
                input.releaseKey(GLFW.GLFW_KEY_LEFT_SHIFT);
            }
            d.settle();
            Vec3 at = d.ask(camera::position);
            Driver.LOG.info("Body {} camera {}", body, at);
            that(at.y > floor + 7 && at.y < floor + 13, "camera missed the room " + at);
            d.shot("inside");
            if (PROFILE != null) snapshot(d,"inside");
            if (Hiding.mode == Hiding.Mode.EVERYTHING) {
                var p = BlockPos.containing(body);
                verifyHidden(d,p.getX()-32,floor,p.getZ()-9);
            }
            for (int i = 0; i < (Hiding.mode == Hiding.Mode.EVERYTHING ? 4 : 90); i++) {
                d.tell(() -> camera.turn(4.0 / 0.15, 0));
                d.game.waitTick();
                d.shot("pan");
            }
            same(GameType.SURVIVAL, d.ask(() -> UnityClient.mc().gameMode.getPlayerMode()), "mode");
            that(d.ask(() -> UnityClient.mc().player.position().distanceTo(body)) < 0.1, "player moved");
        } finally {
            d.disable("freecam");
        }
        d.settle();
        d.shot("return");
    }
}
