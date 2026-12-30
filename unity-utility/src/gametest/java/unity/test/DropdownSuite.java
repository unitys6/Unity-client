package unity.test;

import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import unity.UnityClient;
import net.minecraft.client.CameraType;
import unity.modules.render.FocusView;
import unity.gui.clickgui.Inspector;
import unity.gui.clickgui.UnityScreen;
import unity.modules.render.BaseBlocks;
import static unity.test.Driver.*;

/** Normal Overworld terrain, Survival input and two known rooms near the bedrock floor. */
final class DropdownSuite {
    static void run(Driver d) {
        try (var world = Worlds.normal(d, "4242", true)) {
            var server = world.getServer();
            server.runCommand("gamemode survival Player0");
            d.until("survival", 1200, () -> UnityClient.mc().player != null && UnityClient.mc().screen == null
                && UnityClient.mc().gameMode.getPlayerMode() == GameType.SURVIVAL);
            d.game.getInput().resizeWindow(1280, 720);
            d.check("GUI Switch opens dropdown and inspector", () -> {
                d.tell(() -> unity().options.clicks.set(true));
                same(144, d.ask(() -> unity().modules.all().size()), "module count");
                that(d.ask(() -> !d.module("gui-switch").bind.isSet()), "unexpected shortcut");
                d.enable("focus-view");
                d.open("render");
                d.reveal("card/gui-switch");
                d.click("card/gui-switch/switch");
                d.settle();
                that(d.on("gui-switch"), "dropdown off");
                d.shot("dropdown");
                boolean before = d.on("crosshair");
                d.click("quick/crosshair");
                that(d.on("crosshair") != before, "toggle");
                d.click(UnityScreen.ui(), "quick/crosshair/edit", 1);
                d.settle();
                that(d.ask(() -> Inspector.selected() == d.module("crosshair")), "inspector");
                d.shot("inspector");
                d.close();
            });
            d.check("GUI Switch survives reopening and restores panel", () -> {
                d.tell(() -> UnityClient.mc().setScreen(new UnityScreen()));
                d.settle();
                d.click("quick/gui-switch");
                d.settle();
                that(!d.on("gui-switch"), "back to panel");
                d.find(UnityScreen.ui(), "search");
                d.shot("panel");
                d.close();
            });
            BlockPos spawn = d.ask(() -> UnityClient.mc().player.blockPosition());
            int x = spawn.getX(), y = spawn.getY(), z = spawn.getZ();
            d.check("Halo follows a survival axe strike", () -> {
                d.tell(() -> {
                    var cross = d.module("crosshair");
                    var shape = cross.settings().stream().filter(s -> s.name.equals("Shape")).findFirst().orElseThrow();
                    that(shape.load(new com.google.gson.JsonPrimitive("HALO")), "halo shape");
                    cross.setEnabled(true);
                });
                server.runCommand("fill "+(x-1)+" "+(y-1)+" "+z+" "+(x+1)+" "+(y-1)+" "+(z+3)+" grass_block");
                server.runCommand("fill "+(x-1)+" "+y+" "+z+" "+(x+1)+" "+(y+2)+" "+(z+3)+" air");
                server.runCommand("tp Player0 "+(x+.5)+" "+y+" "+(z+.5)+" 0 15");
                server.runCommand("item replace entity Player0 weapon.mainhand with iron_axe");
                server.runCommand("summon cow "+(x+.5)+" "+y+" "+(z+2.5)+" {NoAI:1b}");
                d.until("cow in reach", 160, () -> UnityClient.mc().hitResult instanceof EntityHitResult hit
                    && hit.getEntity().getType() == net.minecraft.world.entity.EntityType.COW);
                d.until("full strength", 80, () -> charge() == 1);
                d.shot("ready");
                d.game.getInput().pressMouse(0);
                d.until("attack reset", 12, () -> charge() < 0.5f);
                d.game.waitTicks(5);
                float partial = d.ask(DropdownSuite::charge);
                that(partial > 0 && partial < 1, "expected partial charge, got " + partial);
                d.shot("charging");
                d.until("attack ready", 60, () -> charge() == 1);
                d.shot("recharged");
                that(d.on("crosshair"), "crosshair stopped");
            });
            d.check("World Finds spots a chest room near bedrock from Survival", () -> {
                same(GameType.SURVIVAL, d.ask(() -> UnityClient.mc().gameMode.getPlayerMode()), "game mode");
                d.enable("base-blocks", "base-debug");
                d.<unity.setting.BoolSetting>set("base-debug", "Compact", s -> s.set(true));
                room(d, world, x - 28, z + 12, false);
                d.until("west room in World Finds", 600, () -> unity().world.region().sites().stream()
                    .anyMatch(site -> Math.hypot(site.x() - (x - 28), site.z() - (z + 12)) < 16 && site.score() >= 35));
            });
            d.check("Base Blocks locates deep storage from Survival", () -> {
                same(GameType.SURVIVAL, d.ask(() -> UnityClient.mc().gameMode.getPlayerMode()), "game mode");
                room(d, world, x + 28, z + 12, true);
                d.tell(() -> UnityClient.mc().player.setXRot(76));
                d.settle();
                d.shot("near-bedrock");
            });
            d.check("Focus reduces labels and nearby square opacity", () -> {
                d.enable("focus-view");
                same(3, d.ask(() -> FocusView.current().limit(12)), "labels");
                that(d.ask(() -> FocusView.current().square(4,0,3)<0.2f && FocusView.current().square(30,0,0)==1), "fade");
                d.tell(() -> d.module("focus-view").setEnabled(false));
                same(12, d.ask(() -> FocusView.current().limit(12)), "restore");
            });
            d.check("Glide Trails during survival flight", () -> {
                d.enable("glide-trails");
                server.runCommand("time set 12000");
                server.runCommand("item replace entity Player0 armor.chest with elytra");
                server.runCommand("tp Player0 "+x+" 185 "+z+" -90 15");
                d.until("fall",120,()->UnityClient.mc().player.getY()>125 && !UnityClient.mc().player.onGround()
                    && UnityClient.mc().player.getDeltaMovement().y<-.1);
                for (int i=0;i<8&&!d.ask(()->UnityClient.mc().player.isFallFlying());i++){
                    d.game.getInput().holdKeyFor(o->o.keyJump,2);
                    d.game.waitTicks(2);
                }
                that(d.ask(()->UnityClient.mc().player.isFallFlying()),"glide");
                d.tell(()->{
                    UnityClient.mc().gui.getChat().clearMessages(true);
                    UnityClient.mc().options.setCameraType(CameraType.THIRD_PERSON_BACK);
                });
                d.game.waitTicks(18);
                d.shot("trails");
                for (int i=0;i<18;i++){
                    d.tell(()->{
                        var player=UnityClient.mc().player;
                        player.setYRot(player.getYRot()+4);
                        player.setXRot(5);
                    });
                    d.game.waitTicks(1);
                }
                d.shot("turn");
                d.tell(()->UnityClient.mc().options.setCameraType(CameraType.THIRD_PERSON_FRONT));
                d.game.waitTicks(4);
                d.shot("front");
                d.tell(()->UnityClient.mc().options.setCameraType(CameraType.FIRST_PERSON));
            });
        }
    }

    private static float charge() {
        return UnityClient.mc().player.getAttackStrengthScale(0.5f);
    }

    private static void room(Driver d, TestSingleplayerContext world, int x, int z, boolean storage) {
        var server = world.getServer();
        int floor = d.ask(() -> UnityClient.mc().level.getMinY()) + 7;
        d.until("room chunk", 400, () -> UnityClient.mc().level.hasChunkAt(new BlockPos(x, floor, z)));
        server.runCommand("fill "+(x-4)+" "+floor+" "+(z-4)+" "+(x+4)+" "+(floor+5)+" "+(z+4)+" stone_bricks hollow");
        server.runCommand("fill "+(x-3)+" "+(floor+1)+" "+(z-3)+" "+(x+2)+" "+(floor+1)+" "+(z-3)+" chest");
        server.runCommand("setblock "+x+" "+(floor+1)+" "+z+" crafting_table");
        server.runCommand("setblock "+(x+2)+" "+(floor+1)+" "+z+" ender_chest");
        d.until("received workbench", 600, () -> UnityClient.mc().level.getBlockState(new BlockPos(x, floor+1, z))
            .is(net.minecraft.world.level.block.Blocks.CRAFTING_TABLE));
        if (!storage) return;
        server.runCommand("fill "+(x-3)+" "+(floor+1)+" "+(z+3)+" "+(x+2)+" "+(floor+1)+" "+(z+3)+" hopper");
        d.until("workbench at Y " + (floor+1), 600, () -> unity().modules.get(BaseBlocks.class).bases().stream()
            .anyMatch(g -> g.items().stream().anyMatch(i -> i.x() == x && i.y() == floor+1 && i.z() == z)));
    }
}
