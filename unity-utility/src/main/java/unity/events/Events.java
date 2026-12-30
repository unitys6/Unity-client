package unity.events;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import unity.rendering.Canvas;
import unity.rendering.WorldCanvas;
import unity.rendering.WorldLabels;

/** Every event the client posts. */
public final class Events {
    private Events() {}

    /** End of each client tick with a player in a world. */
    public record Tick() {}

    /** The world was entered, left or changed (level is null in the menus). */
    public record WorldChange(ClientLevel level) {}

    /**
     * You have a new body: in another world, after dying, or when a server moves you to another area whose
     * dimension has the same name. In that last case the world stays the same one, so there's no {@link WorldChange}.
     */
    public record NewBody() {}

    /** Shapes in the world. */
    public record WorldRender(WorldCanvas canvas, float partialTick) {}

    /** Screen-space drawing in HUD units, under every HUD element. What's added to {@code labels} is drawn last. */
    public record HudRender(Canvas canvas, float width, float height, DeltaTracker delta, WorldLabels labels) {}

    /** Posted on the network thread. */
    public record PacketIn(Packet<?> packet, long nanos) {}

    /** Posted on whichever thread sends. */
    public record PacketOut(Packet<?> packet, long nanos) {}

    /** The server changed a block (not the chunk's first load). */
    public record BlockChange(BlockPos pos, BlockState before, BlockState after) {}

    /** The server sent a single block, changed or not. Servers that hide their ores only make up whole chunks: this is what's really there. */
    public record BlockSent(BlockPos pos, BlockState state) {}

    public record ChunkLoad(LevelChunk chunk) {}

    public record ChunkUnload(LevelChunk chunk) {}

    /**
     * New light the server sent for a chunk that was already there has just been put in place.
     *
     * @param sections whose light from blocks was sent, counted from the one below the world
     */
    public record LightChange(int x, int z, java.util.BitSet sections) {}

    /**
     * Light has arrived for a chunk, with its blocks or later on. What isn't among these sections the server hasn't
     * sent, whatever Minecraft makes up for it. Counted from the one below the world.
     *
     * @param data   just as it came. Minecraft goes on to work with a copy
     * @param update whether the chunk was here before
     */
    public record LightArrived(int x, int z, java.util.BitSet block, java.util.BitSet sky, net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData data, boolean update) {}

    /** The server sent something new, and it's in the world now. */
    public record EntityArrived(Entity entity) {}

    public record EntityRemoved(Entity entity) {}

    /** The player attacked an entity. */
    public record Attack(Entity target) {}

    /** The player started breaking a block; posted before the first hit is sent. */
    public record BlockHit(BlockPos pos) {}

    /** A mouse button went down in the world (not in a screen). */
    public record Click(int button, long nanos) {}

    /** The server moved the player: where the client was, and where it was put. */
    public record Correction(Vec3 before, Vec3 after) {}

    /** The server turned the player. */
    public record ServerRotation(float yaw, float pitch) {}

    /** The server set the player's own velocity. */
    public record Knockback(Vec3 before, Vec3 sent) {}

    /**
     * A module came across something worth knowing about, for those that write it down or pass it on. Each thing is
     * mentioned once.
     *
     * @param title a few words, such as "Base found"
     * @param what  what it is in detail, or ""
     */
    public record Found(Kind kind, String title, String what, int x, int y, int z) {
        public enum Kind {
            BASE("Bases", 0xFFFFB454), HIDDEN("Hidden blocks", 0xFFB07CFF), CHANGED("Not from the seed", 0xFF35D0FF), PLACE("Suspicious places", 0xFFF5B83D), STAYED("Somebody stayed", 0xFF3DD68C),
            ELYTRA("Elytras", 0xFFB07CFF), SHIP("End ships", 0xFF4DC3FF), PEARL("Pearls", 0xFF2EE6A8), SPAWNER("Spawners", 0xFFFF7A45), PLAYER("Players nearby", 0xFFFF4358), AREA("Hidden players", 0xFFFF2E3E), DEATH("Your deaths", 0xFFF2555A), STOPPED("Something stopped", 0xFF8FB4FF);

            public final String label;
            public final int color;

            Kind(String label, int color) {
                this.label = label;
                this.color = color;
            }
        }
    }

    /** A chat or action bar line from the server, as plain text. */
    public record ServerMessage(String text) {}

    /** The answer to /seed, which only operators get. */
    public record SeedTold(long seed) {}
}
