package unity.mixin;

import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The chunk the locator bar says somebody further off is in. */
@Mixin(targets = "net.minecraft.world.waypoints.TrackedWaypoint$ChunkWaypoint")
public interface LocatorChunkAccessor {
    @Accessor("chunkPos")
    ChunkPos unity$chunkPos();
}
