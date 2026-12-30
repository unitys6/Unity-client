package unity.world.seed;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.attribute.EnvironmentAttributeReader;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.ticks.LevelTickAccess;
import net.minecraft.world.ticks.WorldGenTickAccess;

/**
 * What trees, ores and structures are put into while the land around one chunk is made. There's no server behind it, so
 * anything that asks for one gets nothing: creatures aren't made, only blocks.
 */
@SuppressWarnings("deprecation")
public final class SeedLevel implements WorldGenLevel {
    private static final class Data implements LevelData {
        @Override
        public RespawnData getRespawnData() {
            return RespawnData.DEFAULT;
        }

        @Override
        public long getGameTime() {
            return 0;
        }

        @Override
        public long getDayTime() {
            return 0;
        }

        @Override
        public boolean isThundering() {
            return false;
        }

        @Override
        public boolean isRaining() {
            return false;
        }

        @Override
        public void setRaining(boolean raining) {}

        @Override
        public boolean isHardcore() {
            return false;
        }

        @Override
        public Difficulty getDifficulty() {
            return Difficulty.NORMAL;
        }

        @Override
        public boolean isDifficultyLocked() {
            return false;
        }
    }

    private static final LevelData DATA = new Data();
    private final SeedWorld world;
    private final SeedChunks chunks;
    /** The chunk that's being filled. */
    final ChunkAccess center;
    private final RandomSource random;
    private final BiomeManager biomes;
    private final AtomicLong ticks = new AtomicLong();
    private final WorldGenTickAccess<Block> blockTicks = new WorldGenTickAccess<>(p -> getChunk(p).getBlockTicks());
    private final WorldGenTickAccess<Fluid> fluidTicks = new WorldGenTickAccess<>(p -> getChunk(p).getFluidTicks());

    SeedLevel(SeedWorld world, SeedChunks chunks, ChunkAccess center) {
        this.world = world;
        this.chunks = chunks;
        this.center = center;
        random = world.random.getOrCreateRandomFactory(net.minecraft.resources.Identifier.withDefaultNamespace("worldgen_region_random")).at(center.getPos().getWorldPosition());
        biomes = new BiomeManager(this, BiomeManager.obfuscateSeed(world.seed));
    }

    // ------------------------------------------------------------ blocks

    @Override
    public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean must) {
        return chunks.any(x, z);
    }

    @Override
    public boolean hasChunk(int x, int z) {
        return center.getPos().getChessboardDistance(x, z) <= 8;
    }

    @Override
    public BlockState getBlockState(BlockPos p) {
        return getChunk(p).getBlockState(p);
    }

    @Override
    public FluidState getFluidState(BlockPos p) {
        return getChunk(p).getFluidState(p);
    }

    @Override
    public boolean ensureCanWrite(BlockPos p) {
        return center.getPos().getChessboardDistance(p.getX() >> 4, p.getZ() >> 4) <= 1;
    }

    @Override
    public boolean setBlock(BlockPos p, BlockState state, int flags, int limit) {
        if (!ensureCanWrite(p)) return false;
        ChunkAccess chunk = getChunk(p);
        BlockState before = chunk.setBlockState(p, state, flags);
        if (state.hasBlockEntity()) {
            CompoundTag tag = new CompoundTag();
            tag.putInt("x", p.getX());
            tag.putInt("y", p.getY());
            tag.putInt("z", p.getZ());
            tag.putString("id", "DUMMY");
            chunk.setBlockEntityNbt(tag);
        } else if (before != null && before.hasBlockEntity()) chunk.removeBlockEntity(p);
        return true;
    }

    @Override
    public boolean removeBlock(BlockPos p, boolean moved) {
        return setBlock(p, Blocks.AIR.defaultBlockState(), 3);
    }

    @Override
    public boolean destroyBlock(BlockPos p, boolean drop, Entity by, int limit) {
        return !getBlockState(p).isAir() && setBlock(p, Blocks.AIR.defaultBlockState(), 3, limit);
    }

    @Override
    public BlockEntity getBlockEntity(BlockPos p) {
        ChunkAccess chunk = getChunk(p);
        BlockEntity there = chunk.getBlockEntity(p);
        if (there != null) return there;
        BlockState state = chunk.getBlockState(p);
        if (chunk.getBlockEntityNbt(p) == null || !(state.getBlock() instanceof EntityBlock block)) return null;
        BlockEntity made = block.newBlockEntity(p, state);
        if (made != null) chunk.setBlockEntity(made);
        return made;
    }

    @Override
    public int getHeight(Heightmap.Types type, int x, int z) {
        return getChunk(x >> 4, z >> 4).getHeight(type, x & 15, z & 15) + 1;
    }

    @Override
    public boolean isStateAtPosition(BlockPos p, Predicate<BlockState> test) {
        return test.test(getBlockState(p));
    }

    @Override
    public boolean isFluidAtPosition(BlockPos p, Predicate<FluidState> test) {
        return test.test(getFluidState(p));
    }

    // ------------------------------------------------------------ the world

    @Override
    public long getSeed() {
        return world.seed;
    }

    @Override
    public RegistryAccess registryAccess() {
        return world.registries;
    }

    @Override
    public DimensionType dimensionType() {
        return world.type;
    }

    @Override
    public int getSeaLevel() {
        return world.generator.getSeaLevel();
    }

    @Override
    public BiomeManager getBiomeManager() {
        return biomes;
    }

    @Override
    public Holder<Biome> getUncachedNoiseBiome(int x, int y, int z) {
        return world.generator.getBiomeSource().getNoiseBiome(x, y, z, world.random.sampler());
    }

    @Override
    public RandomSource getRandom() {
        return random;
    }

    @Override
    public LevelData getLevelData() {
        return DATA;
    }

    @Override
    public FeatureFlagSet enabledFeatures() {
        return FeatureFlags.DEFAULT_FLAGS;
    }

    @Override
    public EnvironmentAttributeReader environmentAttributes() {
        return EnvironmentAttributeReader.EMPTY;
    }

    @Override
    public DifficultyInstance getCurrentDifficultyAt(BlockPos p) {
        return new DifficultyInstance(Difficulty.NORMAL, 0, 0, 0);
    }

    @Override
    public long nextSubTickCount() {
        return ticks.getAndIncrement();
    }

    @Override
    public LevelTickAccess<Block> getBlockTicks() {
        return blockTicks;
    }

    @Override
    public LevelTickAccess<Fluid> getFluidTicks() {
        return fluidTicks;
    }

    @Override
    public WorldBorder getWorldBorder() {
        return new WorldBorder();
    }

    @Override
    public LevelLightEngine getLightEngine() {
        return LevelLightEngine.EMPTY;
    }

    @Override
    public int getSkyDarken() {
        return 0;
    }

    @Override
    public float getShade(Direction side, boolean shaded) {
        return 1;
    }

    @Override
    public boolean isClientSide() {
        return false;
    }

    // ------------------------------------------------------------ what there's none of

    @Override
    public ServerLevel getLevel() {
        return null;
    }

    @Override
    public MinecraftServer getServer() {
        return null;
    }

    @Override
    public ChunkSource getChunkSource() {
        return null;
    }

    @Override
    public boolean addFreshEntity(Entity entity) {
        return true;
    }

    @Override
    public <T extends Entity> List<T> getEntities(EntityTypeTest<Entity, T> type, AABB box, Predicate<? super T> test) {
        return List.of();
    }

    @Override
    public List<Entity> getEntities(Entity but, AABB box, Predicate<? super Entity> test) {
        return List.of();
    }

    @Override
    public List<? extends Player> players() {
        return List.of();
    }

    @Override
    public void playSound(Entity by, BlockPos p, SoundEvent sound, SoundSource source, float volume, float pitch) {}

    @Override
    public void addParticle(ParticleOptions what, double x, double y, double z, double dx, double dy, double dz) {}

    @Override
    public void levelEvent(Entity by, int type, BlockPos p, int data) {}

    @Override
    public void gameEvent(Holder<GameEvent> event, Vec3 at, GameEvent.Context context) {}
}
