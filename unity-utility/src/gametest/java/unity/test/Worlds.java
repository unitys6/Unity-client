package unity.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** Real terrain, and other players to look at. */
@SuppressWarnings("UnstableApiUsage")
final class Worlds {
    private Worlds() {}

    static TestSingleplayerContext normal(Driver d, String seed) {
        return normal(d, seed, false);
    }

    /** @param structures the test framework leaves them out unless it's told */
    static TestSingleplayerContext normal(Driver d, String seed, boolean structures) {
        return d.game.worldBuilder().adjustSettings(s -> {
            s.setWorldType(new WorldCreationUiState.WorldTypeEntry(s.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)));
            s.setSeed(seed);
            s.setGenerateStructures(structures);
        }).create();
    }

    /** The middle of a square of chunks that is all sea with kelp, well away from where the world starts. */
    static ChunkPos sea(TestServerContext server, int reach, int from) {
        return server.computeOnServer(s -> {
            var source = s.overworld().getChunkSource();
            var biomes = source.getGenerator().getBiomeSource();
            ChunkPos best = null;
            int most = -1;
            for (int z = -160; z <= 160; z += 8) {
                for (int x = from; x <= from + 160; x += 8) {
                    int here = 0;
                    for (int dz = -reach; dz <= reach; dz += 2) for (int dx = -reach; dx <= reach; dx += 2) {
                        String biome = biomes.getNoiseBiome((x + dx) * 4 + 2, 12, (z + dz) * 4 + 2, source.randomState().sampler()).unwrapKey().map(k -> k.identifier().getPath()).orElse("");
                        if (biome.endsWith("ocean") && !biome.contains("frozen") && !biome.contains("warm_ocean") || biome.contains("lukewarm")) here++;
                    }
                    if (here <= most) continue;
                    most = here;
                    best = new ChunkPos(x, z);
                }
            }
            return best;
        });
    }

    /** Another player, connected to the server through a channel that goes nowhere. */
    static ServerPlayer join(TestServerContext server, String name) {
        return join(server, name, null);
    }

    /** @param hurt is told what each hit takes instead of the health going down, as on a server that hides it */
    static ServerPlayer join(TestServerContext server, String name, java.util.function.Consumer<Float> hurt) {
        return server.computeOnServer(s -> {
            CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name), false);
            ServerPlayer player = new ServerPlayer(s, s.overworld(), cookie.gameProfile(), ClientInformation.createDefault()) {
                @Override
                public void setHealth(float health) {
                    if (hurt != null && health < getHealth()) hurt.accept(getHealth() - health);
                    else super.setHealth(health);
                }
            };
            // What it's sent is dropped here: the test framework counts every packet that enters a real channel.
            Connection connection = new Connection(PacketFlow.SERVERBOUND) {
                @Override
                public void send(net.minecraft.network.protocol.Packet<?> packet, io.netty.channel.ChannelFutureListener listener, boolean flush) {}
            };
            new EmbeddedChannel(connection);
            s.getPlayerList().placeNewPlayer(connection, player, cookie);
            // Its connection ticks nowhere, and the locator bar leaves out whoever never has.
            player.doTick();
            return player;
        });
    }
}
