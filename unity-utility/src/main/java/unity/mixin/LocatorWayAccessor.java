package unity.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Which way somebody far off is, as the locator bar has it. */
@Mixin(targets = "net.minecraft.world.waypoints.TrackedWaypoint$AzimuthWaypoint")
public interface LocatorWayAccessor {
    @Accessor("angle")
    float unity$angle();
}
