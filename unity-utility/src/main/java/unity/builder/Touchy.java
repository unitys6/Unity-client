package unity.builder;

import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Blocks that do something when they're clicked: chests, doors, buttons. Next to them you sneak to place something. */
final class Touchy {
    private static final Map<Class<?>, Boolean> KNOWN = new IdentityHashMap<>();

    private Touchy() {}

    static boolean is(BlockState state) {
        return KNOWN.computeIfAbsent(state.getBlock().getClass(), Touchy::look);
    }

    /** Whether its class has its own answer to a click. The names differ from version to version; what they take doesn't. */
    private static boolean look(Class<?> type) {
        try {
            for (Class<?> c = type; c != null && c != Block.class && c != BlockBehaviour.class; c = c.getSuperclass()) {
                for (var m : c.getDeclaredMethods()) {
                    if (m.getReturnType() == InteractionResult.class && java.util.Arrays.asList(m.getParameterTypes()).contains(BlockHitResult.class)) return true;
                }
            }
            return false;
        } catch (LinkageError e) {
            return true;
        }
    }
}
