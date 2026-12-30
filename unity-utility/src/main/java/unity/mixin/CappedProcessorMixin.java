package unity.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.CappedProcessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import unity.world.seed.SeedLevel;

/** Trail ruins ask the server for the seed, and land that's made again from it has no server behind it. */
@Mixin(CappedProcessor.class)
public abstract class CappedProcessorMixin {
    @WrapOperation(method = "finalizeProcessing", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;getSeed()J"))
    private long unity$seed(ServerLevel server, Operation<Long> original, @Local(argsOnly = true) ServerLevelAccessor level) {
        return level instanceof SeedLevel made ? made.getSeed() : original.call(server);
    }
}
