package unity.test;

import static unity.test.Driver.same;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import unity.UnityClient;
import unity.modules.combat.AutoTotem;
import unity.modules.player.AutoSort;
import unity.modules.render.StorageEsp;
import unity.setting.NumberSetting;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Evidence;

/** Storage ESP, totems, sorting, the map on the HUD, and what counts as a sus chunk. */
@SuppressWarnings("UnstableApiUsage")
final class KitSuite {
    private KitSuite() {}

    static void run(Driver d) {
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            commands(world, "difficulty peaceful", "gamemode survival Player0", "clear Player0", "tp Player0 0.5 -60 0.5 0 5");
            d.check("Storage ESP lights a chest nobody has seen", () -> storage(d, world));
            d.check("Auto Totem", () -> totem(d, world));
            d.check("Auto Sort", () -> sort(d, world));
            d.check("only changes underground count", () -> activity(d, world));
            d.check("packed chests in hidden ground, and the map on the HUD", () -> packed(d, world));
        }
    }

    private static void commands(TestSingleplayerContext world, String... all) {
        for (String c : all) world.getServer().runCommand(c);
    }

    private static ServerPlayer me(TestSingleplayerContext world) {
        return world.getServer().computeOnServer(s -> s.getPlayerList().getPlayerByName("Player0"));
    }

    private static void storage(Driver d, TestSingleplayerContext world) {
        commands(world, "fill 3 -60 10 7 -56 14 stone", "setblock 5 -58 12 chest", "setblock -4 -60 9 barrel");
        d.enable("storage-esp");
        BlockPos walled = new BlockPos(5, -58, 12);
        d.until("the chest in the rock", 200, () -> unity().modules.get(StorageEsp.class).containers().stream().anyMatch(c -> c.pos().equals(walled)));
        d.settle();
        d.game.waitTicks(5);
        d.shot("storage-esp");
        d.disable("storage-esp");
    }

    private static void totem(Driver d, TestSingleplayerContext world) {
        ServerPlayer me = me(world);
        commands(world, "item replace entity Player0 inventory.3 with totem_of_undying", "item replace entity Player0 inventory.12 with totem_of_undying", "item replace entity Player0 inventory.13 with dirt 5");
        boolean[] opened = new boolean[2], stood = new boolean[1];
        d.enable("auto-totem");
        d.game.getInput().holdKey(o -> o.keyUp);
        for (int round = 1; round <= 2; round++) {
            int left = 2 - round;
            boolean there = false;
            for (int i = 0; i < 60 && !there; i++) {
                d.game.waitTick();
                there = world.getServer().computeOnServer(s -> me.getOffhandItem().is(Items.TOTEM_OF_UNDYING));
                if (d.ask(() -> UnityClient.mc().screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen)) {
                    if (!opened[round - 1]) d.shot("auto-totem-" + round);
                    opened[round - 1] = true;
                }
                if (there) stood[0] = d.ask(() -> unity.utils.Clicks.still());
            }
            that(opened[round - 1], "it didn't open the inventory, round " + round);
            that(stood[0], "it clicked while you moved, round " + round);
            that(there, "no totem in the offhand, round " + round);
            same(left, world.getServer().computeOnServer(s -> me.getInventory().countItem(Items.TOTEM_OF_UNDYING) - 1), "totems left");
            that(world.getServer().computeOnServer(s -> me.containerMenu.getCarried().isEmpty()), "something is on the cursor");
            if (round == 1) commands(world, "item replace entity Player0 weapon.offhand with air");
        }
        d.game.getInput().releaseKey(o -> o.keyUp);
        d.until("the inventory to close", 40, () -> UnityClient.mc().screen == null);
        same(2, d.ask(() -> unity().modules.get(AutoTotem.class).swaps()), "swaps");
        d.disable("auto-totem");
        commands(world, "clear Player0");
    }

    private static Map<String, Integer> contents(Container c) {
        Map<String, Integer> out = new TreeMap<>();
        for (int i = 0; i < c.getContainerSize(); i++) if (!c.getItem(i).isEmpty()) out.merge(BuiltInRegistries.ITEM.getKey(c.getItem(i).getItem()).getPath(), c.getItem(i).getCount(), Integer::sum);
        return out;
    }

    private static void sort(Driver d, TestSingleplayerContext world) {
        ServerPlayer me = me(world);
        BlockPos at = new BlockPos(0, -60, 3);
        commands(world, "setblock 0 -60 3 chest");
        String[] stacks = {"26:dirt:20", "3:diamond_sword:1", "9:dirt:50", "14:bread:7", "1:stone:64", "22:bread:60", "5:oak_log:12", "18:stone:3", "24:diamond:5"};
        for (String s : stacks) commands(world, "item replace block 0 -60 3 container." + s.split(":")[0] + " with " + s.split(":")[1] + " " + s.split(":")[2]);
        Map<String, Integer> before = world.getServer().computeOnServer(s -> contents((Container) s.overworld().getBlockEntity(at)));
        d.enable("auto-sort");
        world.getServer().runOnServer(s -> me.openMenu((MenuProvider) s.overworld().getBlockEntity(at)));
        d.until("the first move", 60, () -> unity().modules.get(AutoSort.class).moves() > 0);
        d.until("it to be sorted", 600, () -> !unity().modules.get(AutoSort.class).sorting());
        d.game.waitTicks(10);
        d.shot("auto-sort");
        same(before, world.getServer().computeOnServer(s -> contents((Container) s.overworld().getBlockEntity(at))), "contents");
        // Everything at the front, and the halves of a stack together: dirt 64 + 6, stone 64 + 3, bread 64 + 3.
        same(9, world.getServer().computeOnServer(s -> {
            Container c = (Container) s.overworld().getBlockEntity(at);
            int n = 0;
            while (n < c.getContainerSize() && !c.getItem(n).isEmpty()) n++;
            for (int i = n; i < c.getContainerSize(); i++) if (!c.getItem(i).isEmpty()) return -1;
            for (int i = 1; i < n; i++) {
                ItemStack a = c.getItem(i - 1), b = c.getItem(i);
                if (a.is(b.getItem()) && a.getCount() < a.getMaxStackSize()) return -2;
            }
            return n;
        }), "filled slots, in one piece");
        that(world.getServer().computeOnServer(s -> me.containerMenu.getCarried().isEmpty()), "something is on the cursor");
        d.tell(() -> UnityClient.mc().player.closeContainer());
        d.disable("auto-sort");
    }

    /** How many changes have counted for a chunk so far. */
    private static int counted(int x, int z) {
        return Driver.<Map<Long, Integer>>peek(unity().world, unity.world.WorldIntel.class, "activity").getOrDefault(net.minecraft.world.level.ChunkPos.asLong(x, z), 0);
    }

    private static boolean active(int x, int z) {
        return unity().world.report(x, z).evidence.stream().anyMatch(e -> e.kind() == Evidence.Kind.ACTIVITY);
    }

    private static void activity(Driver d, TestSingleplayerContext world) {
        // Two hills, one worked on from the top, the other from inside.
        commands(world, "gamemode creative Player0", "tp Player0 1000.5 0 1000.5 0 60");
        d.game.waitTicks(40);
        // Layers, as rock of one kind only is what a server that hides the ground sends.
        for (int z : new int[] {1008, 1040}) commands(world, "fill 1024 -60 " + z + " 1039 -46 " + (z + 15) + " andesite", "fill 1024 -45 " + z + " 1039 -30 " + (z + 15) + " granite");
        d.game.waitTicks(40);
        d.<NumberSetting>set("chunk-sleuth", "Rescan every", s -> s.set(5.0));
        d.enable("chunk-sleuth");
        d.until("both hills", 400, () -> unity().world.report(64, 63) != null && unity().world.report(64, 65) != null && unity().world.waiting() == 0);
        // Putting the hills there has counted already: their upper half may arrive first.
        d.game.waitTicks(40);
        int top = d.ask(() -> counted(64, 63)), inside = d.ask(() -> counted(64, 65));
        for (int i = 0; i < 60; i++) {
            int x = 1026 + i % 12, z = 1010 + i / 12;
            commands(world, "setblock " + x + " -29 " + z + " oak_planks", "setblock " + x + " -50 " + (z + 32) + " oak_planks");
        }
        // Seen as the server sent them: planks on top of one hill and inside the other.
        d.until("the blocks to arrive", 200, () -> UnityClient.mc().level.getBlockState(new BlockPos(1037, -50, 1046)).is(net.minecraft.world.level.block.Blocks.OAK_PLANKS));
        d.until("the changes inside", 600, () -> counted(64, 65) == inside + 60 && active(64, 65));
        d.until("another look at the top", 600, () -> unity().world.report(64, 63).blocks.getOrDefault("oak_planks", 0) == 60);
        d.game.waitTicks(20);
        same(top, d.ask(() -> counted(64, 63)), "changes counted on the surface");
        d.disable("chunk-sleuth");
    }

    private static void packed(Driver d, TestSingleplayerContext world) {
        commands(world, "forceload add 3008 3008 3023 3023", "fill 3008 -60 3008 3023 -40 3023 stone", "fill 3010 -58 3010 3020 -56 3016 air", "fill 3012 -58 3012 3017 -58 3012 barrel");
        d.game.waitTicks(40);
        Hiding.mode = Hiding.Mode.BLOCKS;
        try {
            commands(world, "gamemode spectator Player0", "tp Player0 3015 20 3038 180 60");
            d.enable("chunk-sleuth", "deep-scan", "underground-map");
            int cx = 3008 >> 4, cz = 3008 >> 4;
            d.until("the report", 600, () -> unity().world.report(cx, cz) != null && !unity().world.report(cx, cz).spots.isEmpty());
            ChunkReport r = d.ask(() -> unity().world.report(cx, cz));
            that(r.score >= 35 && r.spots.size() == 6, r.score + " with " + r.spots + " " + r.evidence);
            d.game.waitTicks(60);
            d.game.getInput().resizeWindow(1600, 900);
            d.game.waitTicks(5);
            d.shot("underground-map");
            d.game.getInput().resizeWindow(854, 480);
        } finally {
            Hiding.mode = Hiding.Mode.NOTHING;
            d.disable("chunk-sleuth", "deep-scan", "underground-map");
        }
    }
}
