package unity.test;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import unity.UnityClient;
import unity.modules.exploration.PlayerFinder;
import unity.world.underground.Clue;
import static unity.test.Driver.*;

/** Compare the same construction with and without underground updates in a local Survival world. */
final class ConstructionSuite {
    static void run(Driver d) {
        CathedralSuite.masking = true;
        Hiding.mode = Hiding.Mode.EVERYTHING;
        try (var world = Worlds.normal(d, "4242", true)) {
            var server = world.getServer();
            server.runCommand("gamemode survival Player0");
            d.until("spawn",1500,()->UnityClient.mc().player!=null && UnityClient.mc().screen==null
                && UnityClient.mc().player.onGround());
            d.enable("player-finder");
            BlockPos pos = d.ask(()->UnityClient.mc().player.blockPosition().offset(-28,0,12).atY(-56));
            int x = pos.getX(), z = pos.getZ();
            d.until("room chunk",400,()->UnityClient.mc().level.hasChunkAt(pos));
            for (boolean masked : new boolean[]{true,false}) {
                d.check(masked ? "hidden construction" : "visible construction control", () -> {
                    if (!masked) {
                        server.runCommand("fill "+(x-4)+" -57 "+(z-4)+" "+(x+4)+" -52 "+(z+4)+" deepslate");
                        d.game.waitTicks(10);
                        CathedralSuite.masking = false;
                        Hiding.mode = Hiding.Mode.NOTHING;
                        server.runOnServer(s -> {
                            var player = s.getPlayerList().getPlayerByName("Player0");
                            for (int i=(x-4)>>4;i<=((x+4)>>4);i++)
                                for (int j=(z-4)>>4;j<=((z+4)>>4);j++)
                                    Hiding.reveal(player,s.overworld().getChunk(i,j),Hiding.Reveal.CHUNK);
                        });
                        d.until("control floor",300,()->UnityClient.mc().level.getBlockState(pos).is(Blocks.DEEPSLATE));
                        d.game.waitTicks(40);
                    }
                    server.runCommand("fill "+(x-4)+" -57 "+(z-4)+" "+(x+4)+" -52 "+(z+4)+" stone_bricks hollow");
                    server.runCommand("fill "+(x-3)+" -56 "+(z-3)+" "+(x+2)+" -56 "+(z-3)+" chest");
                    server.runCommand("setblock "+x+" -56 "+z+" crafting_table");
                    server.runCommand("setblock "+(x+2)+" -56 "+z+" ender_chest");
                    that(server.computeOnServer(s->s.overworld().getBlockState(pos).is(Blocks.CRAFTING_TABLE)),"missing build");
                    int peak = 0, areas = 0;
                    for (int i=0;i<20;i++) {
                        d.game.waitTicks(4);
                        peak = Math.max(peak,d.ask(()->(int)unity().underground.clues().stream()
                            .filter(c->c.kind()==Clue.Kind.CHANGED && c.y()>=-57 && c.y()<=-52
                                && Math.abs(c.x()-x)<=4 && Math.abs(c.z()-z)<=4).count()));
                        areas = Math.max(areas,d.ask(()->(int)unity().modules.get(PlayerFinder.class).areas().stream()
                            .filter(a->a.because().stream().anyMatch(h->h.y()>=-57 && h.y()<-51
                                && Math.abs(h.x()-x)<=5 && Math.abs(h.z()-z)<=5)).count()));
                    }
                    LOG.info("Construction masked={} peak clues={} areas={}",masked,peak,areas);
                    same(!masked,d.ask(()->UnityClient.mc().level.getBlockState(pos).is(Blocks.CRAFTING_TABLE)),"workbench visibility");
                    same(!masked,peak>0,"construction evidence");
                    if (masked) same(0,areas,"unexpected player area");
                });
            }
        } finally {
            CathedralSuite.masking = false;
            Hiding.mode = Hiding.Mode.NOTHING;
        }
    }
}
