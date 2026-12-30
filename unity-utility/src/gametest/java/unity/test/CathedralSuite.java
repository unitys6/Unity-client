package unity.test;

import java.nio.file.Path;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import unity.UnityClient;
import unity.builder.DesignReader;
import unity.modules.world.PearlFinder;
import static unity.test.Driver.*;

/** Separate the stasis entity signal from the cathedral blocks using the integrated server. */
final class CathedralSuite {
    static volatile boolean masking;

    static void run(Driver d) {
        masking = true;
        Hiding.mode = Hiding.Mode.EVERYTHING;
        try (var world = Worlds.normal(d,"4242",true)) {
            var server = world.getServer();
            server.runCommand("gamemode survival Player0");
            server.runCommand("gamerule spawn_mobs false");
            d.until("spawn",1500,()->UnityClient.mc().player!=null && UnityClient.mc().screen==null && UnityClient.mc().player.onGround());
            d.game.getInput().resizeWindow(1152,648);
            d.tell(()->{
                for(var m:unity().modules.all()) if(m.isEnabled())m.setEnabled(false);
            });
            d.enable("pearl-finder","fullbright","coordinates");
            d.check("cathedral below the surface",()->{
                var plan=DesignReader.read(Path.of(System.getenv("UNITY_CATHEDRAL")));
                that(plan.wide()==69 && plan.deep()==108 && plan.high()==38,"different schematic");
                Driver.LOG.info("Cathedral blocks {}",plan.blocks());
                for(int y=0;y<38;y++) {
                    int layer=y;
                    server.runOnServer(s->{
                        for(int z=0;z<108;z++) for(int x=0;x<69;x++)
                            s.overworld().setBlock(new BlockPos(x-32,layer-57,z-48),plan.at(x,layer,z),2|16|32);
                    });
                }
                for(String c:new String[]{"fill 1 -56 5 3 -50 7 glass","fill 2 -55 6 2 -50 6 water","setblock 2 -56 6 soul_sand","setblock 2 -49 6 oak_trapdoor[open=true,facing=north]","tp Player0 2.5 85 -10.5 0 16","effect give Player0 slow_falling 20 0 true"})server.runCommand(c);
                d.until("surface",700,()->UnityClient.mc().player.onGround() && UnityClient.mc().player.getZ() < -10);
                d.game.waitTicks(80);
                that(server.computeOnServer(s->s.overworld().getBlockState(new BlockPos(2,-50,6)).is(Blocks.BUBBLE_COLUMN)),"no bubbles");
                that(d.ask(()->unity().modules.get(PearlFinder.class).found().isEmpty()),"marked empty chamber");
                d.tell(()->UnityClient.mc().gui.getChat().clearMessages(true));
                d.shot("empty");
            });
            d.check("pearl with hidden blocks",()->{
                server.runCommand("summon minecraft:ender_pearl 2.5 -49.5 6.5 {Motion:[0.0d,-0.1d,0.0d]}");
                d.game.waitTicks(95);
                d.shot("surface");
                d.tell(()->UnityClient.mc().player.setXRot(81));
                d.settle();
                d.shot("down");
                Driver.LOG.info("Surface pearls {}",d.ask(()->unity().modules.get(PearlFinder.class).found()));
                that(d.ask(()->UnityClient.mc().level.getBlockState(new BlockPos(2,-50,6)).isAir()),"column visible");
                that(d.ask(()->unity().modules.get(PearlFinder.class).found().size()==1),"no pearl at surface");
            });
            d.check("revealed chamber",()->{
                masking=false;
                Hiding.mode=Hiding.Mode.NOTHING;
                server.runOnServer(s->{
                    var player=s.getPlayerList().getPlayerByName("Player0");
                    for(int x=-2;x<=2;x++)for(int z=-3;z<=3;z++)
                        Hiding.reveal(player,s.overworld().getChunk(x,z),Hiding.Reveal.CHUNK);
                });
                d.until("real floor",400,()->UnityClient.mc().level.getBlockState(new BlockPos(2,-56,6)).is(Blocks.SOUL_SAND));
                server.runCommand("tp Player0 -1.5 -56 -9.5 -14 -17");
                d.game.waitTicks(95);
                d.tell(()->UnityClient.mc().gui.getChat().clearMessages(true));
                d.shot("hall");
                server.runCommand("tp Player0 0.5 -56 -1.5 -14 -27");
                d.settle();
                d.shot("chamber");
                Driver.LOG.info("Inside pearls {}",d.ask(()->unity().modules.get(PearlFinder.class).found()));
                same(GameType.SURVIVAL,d.ask(()->UnityClient.mc().gameMode.getPlayerMode()),"mode");
                that(d.ask(()->unity().modules.get(PearlFinder.class).found().size()==1),"pearl absent");
                server.runCommand("kill @e[type=ender_pearl]");
                d.game.waitTicks(65);
                that(d.ask(()->unity().modules.get(PearlFinder.class).found().isEmpty()),"old marker");
                d.shot("cleared");
            });
        } finally {
            masking=false;
            Hiding.mode=Hiding.Mode.NOTHING;
        }
    }
}
