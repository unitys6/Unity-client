package unity.world.chunks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import unity.world.analysis.BlockTraits;
import unity.world.analysis.NameLog;

/**
 * Copies a loaded chunk. {@link #take} runs on the client thread and only clones Minecraft's packed
 * sections (tens of microseconds); {@link #unpack} does the slow part on a worker.
 */
public final class ChunkCapture {
    public final int x, z;
    private final int minY;
    private final PalettedContainer<BlockState>[] sections;

    private ChunkCapture(int x, int z, int minY, PalettedContainer<BlockState>[] sections) {
        this.x = x;
        this.z = z;
        this.minY = minY;
        this.sections = sections;
    }

    @SuppressWarnings("unchecked")
    public static ChunkCapture take(LevelChunk chunk) {
        LevelChunkSection[] from = chunk.getSections();
        PalettedContainer<BlockState>[] copies = new PalettedContainer[from.length];
        for (int i = 0; i < from.length; i++) copies[i] = from[i].hasOnlyAir() ? null : from[i].getStates().copy();
        return new ChunkCapture(chunk.getPos().x, chunk.getPos().z, chunk.getMinY(), copies);
    }

    /** Sections that nobody else has, which need no copy. */
    @SuppressWarnings("unchecked")
    public static ChunkCapture of(int x, int z, int minY, LevelChunkSection[] from) {
        PalettedContainer<BlockState>[] own = new PalettedContainer[from.length];
        for (int i = 0; i < from.length; i++) own[i] = from[i].hasOnlyAir() ? null : from[i].getStates();
        return new ChunkCapture(x, z, minY, own);
    }

    public BlockVolume unpack() {
        BlockVolume.Builder out = new BlockVolume.Builder(minY, sections.length * 16);
        Map<Block, Short> ids = new HashMap<>();
        for (int s = 0; s < sections.length; s++) {
            PalettedContainer<BlockState> section = sections[s];
            if (section == null) continue;
            BlockState last = null;
            short id = 0;
            boolean turned = false;
            for (int i = 0; i < 4096; i++) {
                BlockState state = section.get(i & 15, i >> 8, i >> 4 & 15);
                if (state != last) {
                    last = state;
                    id = ids.computeIfAbsent(state.getBlock(), b -> out.id(id(b)));
                    turned = (state.is(Blocks.DEEPSLATE) || state.is(Blocks.INFESTED_DEEPSLATE)) && state.getValue(RotatedPillarBlock.AXIS) != Direction.Axis.Y;
                }
                out.set(s << 12 | i, id);
                if (turned) out.turned(s << 12 | i);
            }
        }
        return out.build();
    }

    /** Blocks that a section's list names though it has none of them, as {@link unity.world.analysis.NameLog} wants them. */
    public List<NameLog.Named> named() {
        List<NameLog.Named> out = new ArrayList<>();
        for (int s = 0; s < sections.length; s++) {
            if (sections[s] == null) continue;
            Set<Block> names = new HashSet<>();
            // Asks for each on the list, and says no to all of them.
            sections[s].maybeHas(state -> {
                if (!state.isAir()) names.add(state.getBlock());
                return false;
            });
            // Most sections are rock and ores, where there's nothing to look for.
            names.removeIf(b -> BlockTraits.of(id(b)).host());
            if (names.isEmpty()) continue;
            for (int i = 0; i < 4096 && !names.isEmpty(); i++) names.remove(sections[s].get(i & 15, i >> 8, i >> 4 & 15).getBlock());
            for (Block b : names) out.add(new NameLog.Named(s, id(b).replace("minecraft:", "")));
        }
        return out;
    }

    public int minY() {
        return minY;
    }

    /** Whether water or lava touches a place. */
    public static boolean wet(BlockGetter level, BlockPos pos) {
        for (Direction side : Direction.values()) if (level != null && !level.getFluidState(pos.relative(side)).isEmpty()) return true;
        return false;
    }

    public int sections() {
        return sections.length;
    }

    /** Whether a section holds a block of some kind. Quick: it only looks at the section's palette. */
    public boolean has(int section, java.util.function.Predicate<BlockState> wanted) {
        return sections[section] != null && sections[section].maybeHas(wanted);
    }

    /** The block at a place, {@code y} counting from the bottom of the world. Null outside the chunk. */
    public BlockState at(int x, int y, int z) {
        if ((x | z) < 0 || x > 15 || z > 15 || y < 0 || y >= sections.length * 16) return null;
        PalettedContainer<BlockState> section = sections[y >> 4];
        return section == null ? Blocks.AIR.defaultBlockState() : section.get(x, y & 15, z);
    }

    private static final Map<Block, String> IDS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Asked for every block that changes, so it's only put together once. */
    public static String id(Block block) {
        String known = IDS.get(block);
        return known != null ? known : IDS.computeIfAbsent(block, b -> BuiltInRegistries.BLOCK.getKey(b).toString());
    }

    /** Map colours (RGB) for a palette. */
    public static int[] colors(String[] palette) {
        int[] colors = new int[palette.length];
        for (int i = 0; i < palette.length; i++) {
            Identifier id = Identifier.tryParse(palette[i]);
            Block block = id == null ? null : BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
            colors[i] = switch (palette[i]) {
                // Minecraft's own map colours for these are far from how they look.
                case "minecraft:grass_block" -> 0x6A9A48;
                case "minecraft:water", "minecraft:kelp", "minecraft:kelp_plant", "minecraft:seagrass", "minecraft:tall_seagrass", "minecraft:bubble_column" -> 0x3463A8;
                case "minecraft:ice", "minecraft:frosted_ice" -> 0x92B9E2;
                case "minecraft:snow" -> 0xEDF3FA;
                default -> block == null ? 0x808080 : palette[i].endsWith("_leaves") ? 0x3F7A34 : block.defaultMapColor().col;
            };
        }
        return colors;
    }
}
