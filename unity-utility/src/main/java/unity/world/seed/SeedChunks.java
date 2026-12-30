package unity.world.seed;

import it.unimi.dsi.fastutil.ints.IntRBTreeSet;
import it.unimi.dsi.fastutil.ints.IntSortedSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.carver.CarvingContext;
import net.minecraft.world.level.levelgen.carver.ConfiguredWorldCarver;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.StructureManager;

/**
 * Makes chunks from a seed the way a server does: rock and caves, the ground on top, carved tunnels, then structures,
 * ores and plants, which reach over into the chunks beside. Keeps what it needs for the next ones.
 */
@SuppressWarnings("deprecation")
public final class SeedChunks {
    /** A chunk that's being made. */
    private static final class Made {
        final Rough chunk;
        /** Whether there's rock in it yet, and not just what grows where. */
        boolean solid;
        /** Whether what belongs to it was put in: into itself and the chunks beside. */
        boolean filled;
        /** Which of the nine around it have put something in, and whether one did so twice. */
        int from;
        boolean twice;

        Made(Rough chunk) {
            this.chunk = chunk;
        }
    }

    private static final class Rough extends ProtoChunk {
        Rough(ChunkPos at, LevelHeightAccessor height, PalettedContainerFactory containers) {
            super(at, UpgradeData.EMPTY, height, containers, null);
        }

        /** What the rock was worked out with takes more room than the rock itself, and is of no use once it's there. */
        void settle() {
            noiseChunk = null;
        }
    }

    /** So many chunks are kept, those that weren't needed for the longest go first. Enough for a ring around you at a distance of 16. */
    private static final int KEPT = 700;

    /** Structures as they're needed while chunks are made, from {@link SeedWorld#starts} instead of from chunks. */
    private final class Structures extends StructureManager {
        Structures() {
            super(null, new WorldOptions(world.seed, true, false), null);
        }

        @Override
        public List<StructureStart> startsForStructure(ChunkPos at, Predicate<Structure> which) {
            List<StructureStart> out = new ArrayList<>();
            for (StructureStart s : around(at.x, at.z)) if (which.test(s.getStructure())) out.add(s);
            return out;
        }

        @Override
        public List<StructureStart> startsForStructure(SectionPos at, Structure structure) {
            return startsForStructure(at.chunk(), s -> s == structure);
        }

        @Override
        public void fillStartsForStructure(Structure structure, LongSet chunks, Consumer<StructureStart> out) {
            for (long at : chunks) for (StructureStart s : world.starts(ChunkPos.getX(at), ChunkPos.getZ(at))) if (s.getStructure() == structure) out.accept(s);
        }

        @Override
        public RegistryAccess registryAccess() {
            return world.registries;
        }
    }

    private final SeedWorld world;
    private final PalettedContainerFactory containers;
    private final Structures structures;
    private final List<FeatureSorter.StepFeatureData> features;
    private final Map<Integer, List<Structure>> bySteps = new HashMap<>();
    private final Map<Long, Made> made = new LinkedHashMap<>(1024, 0.75f, true);
    private final Map<Long, ProtoChunk> empty = new HashMap<>();
    private final boolean whole;
    private final int mediumDiamond;
    /** What couldn't be put in, because it needs a server. */
    private final Map<String, Integer> failed = new TreeMap<>();

    /** @param whole whether every digit of the seed is known. Without the first few there's no telling where ores and plants go */
    public SeedChunks(SeedWorld world, boolean whole) {
        this(world, whole, Lands.OreProfile.CURRENT);
    }

    SeedChunks(SeedWorld world, boolean whole, Lands.OreProfile profile) {
        this.world = world;
        this.whole = whole;
        containers = PalettedContainerFactory.create(world.registries);
        structures = new Structures();
        features = FeatureSorter.buildFeaturesPerStep(List.copyOf(world.generator.getBiomeSource().possibleBiomes()), b -> world.generator.getBiomeGenerationSettings(b).features(), true);
        int ores = GenerationStep.Decoration.UNDERGROUND_ORES.ordinal();
        int medium = -1;
        if (profile == Lands.OreProfile.LEGACY && ores < features.size()) {
            var registry = world.registries.lookupOrThrow(Registries.PLACED_FEATURE);
            var list = features.get(ores).features();
            for (int i = 0; i < list.size(); i++) {
                if ("minecraft:ore_diamond_medium".equals(String.valueOf(registry.getKey(list.get(i))))) {
                    medium = i;
                    break;
                }
            }
        }
        mediumDiamond = medium;
        for (Structure s : world.registries.lookupOrThrow(Registries.STRUCTURE)) bySteps.computeIfAbsent(s.step().ordinal(), k -> new ArrayList<>()).add(s);
    }

    /** Those that reach into a chunk. */
    public List<StructureStart> around(int x, int z) {
        List<StructureStart> out = new ArrayList<>();
        int x0 = x * 16, z0 = z * 16;
        for (int cx = x - 8; cx <= x + 8; cx++) for (int cz = z - 8; cz <= z + 8; cz++) for (StructureStart s : world.starts(cx, cz)) if (s.getBoundingBox().intersects(x0, z0, x0 + 15, z0 + 15)) out.add(s);
        return out;
    }

    /**
     * A finished chunk, as it looks before anything in it grows, flows or falls. Nothing changes it any more.
     */
    public LevelChunkSection[] chunk(int x, int z) {
        // What a chunk beside it put into one that was dropped since would be missing.
        Made own = made.get(ChunkPos.asLong(x, z));
        boolean torn = own != null && own.twice;
        for (int i = 0; i < 9; i++) {
            Made m = made.get(ChunkPos.asLong(x + i % 3 - 1, z + i / 3 - 1));
            torn |= m != null && m.filled && (own == null || (own.from & 1 << i) == 0);
        }
        if (torn) for (int i = 0; i < 25; i++) made.remove(ChunkPos.asLong(x + i % 5 - 2, z + i / 5 - 2));
        for (int i = 0; i < 25; i++) base(x + i % 5 - 2, z + i / 5 - 2);
        for (int i = 0; i < 9; i++) fill(x + i % 3 - 1, z + i / 3 - 1);
        LevelChunkSection[] out = base(x, z).chunk.getSections();
        for (Iterator<Made> it = made.values().iterator(); made.size() > KEPT && it.hasNext(); ) {
            it.next();
            it.remove();
        }
        if (empty.size() > KEPT) empty.clear();
        world.forget(x, z, 64);
        return out;
    }

    public int kept() {
        return made.size();
    }

    /** What couldn't be made and how often. */
    public Map<String, Integer> failed() {
        return failed;
    }

    /** A chunk as far as it has got: beyond those that are being made there's nothing in it. */
    ChunkAccess any(int x, int z) {
        Made m = made.get(ChunkPos.asLong(x, z));
        return m != null ? m.chunk : empty.computeIfAbsent(ChunkPos.asLong(x, z), k -> rough(x, z));
    }

    private Rough rough(int x, int z) {
        return new Rough(new ChunkPos(x, z), world.height, containers);
    }

    // ------------------------------------------------------------ rock and caves

    private Made biomes(int x, int z) {
        return made.computeIfAbsent(ChunkPos.asLong(x, z), k -> {
            Rough chunk = rough(x, z);
            world.generator.createBiomes(world.random, Blender.empty(), structures, chunk).join();
            chunk.setPersistedStatus(ChunkStatus.CARVERS);
            return new Made(chunk);
        });
    }

    private Made base(int x, int z) {
        Made m = biomes(x, z);
        if (m.solid) return m;
        m.solid = true;
        Rough chunk = m.chunk;
        NoiseBasedChunkGenerator g = world.generator;
        // The ground goes by the biomes, which blur into those of the chunks beside.
        Made[] near = new Made[9];
        for (int i = 0; i < 9; i++) near[i] = biomes(x + i % 3 - 1, z + i / 3 - 1);
        g.fillFromNoise(Blender.empty(), world.random, structures, chunk).join();
        BiomeManager biomes = new BiomeManager((qx, qy, qz) -> {
            int i = QuartPos.toSection(qx) - x + 1, k = QuartPos.toSection(qz) - z + 1;
            return i < 0 || i > 2 || k < 0 || k > 2 ? g.getBiomeSource().getNoiseBiome(qx, qy, qz, world.random.sampler()) : near[k * 3 + i].chunk.getNoiseBiome(qx, qy, qz);
        }, BiomeManager.obfuscateSeed(world.seed));
        g.buildSurface(chunk, new WorldGenerationContext(g, world.height), world.random, structures, biomes, world.registries.lookupOrThrow(Registries.BIOME), Blender.empty());
        carve(chunk, biomes);
        chunk.settle();
        return m;
    }

    private void carve(ProtoChunk chunk, BiomeManager biomes) {
        NoiseBasedChunkGenerator g = world.generator;
        WorldgenRandom dice = new WorldgenRandom(new LegacyRandomSource(0));
        NoiseChunk noise = chunk.getOrCreateNoiseChunk(c -> {
            throw new IllegalStateException("carved before there was rock");
        });
        CarvingContext context = new CarvingContext(g, world.registries, chunk.getHeightAccessorForGeneration(), noise, world.random, g.generatorSettings().value().surfaceRule());
        CarvingMask mask = chunk.getOrCreateCarvingMask();
        ChunkPos at = chunk.getPos();
        for (int dx = -8; dx <= 8; dx++) {
            for (int dz = -8; dz <= 8; dz++) {
                ChunkPos from = new ChunkPos(at.x + dx, at.z + dz);
                BiomeGenerationSettings settings = g.getBiomeGenerationSettings(g.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(from.getMinBlockX()), 0, QuartPos.fromBlock(from.getMinBlockZ()), world.random.sampler()));
                int i = 0;
                for (Holder<ConfiguredWorldCarver<?>> carver : settings.getCarvers()) {
                    dice.setLargeFeatureSeed(world.seed + i++, from.x, from.z);
                    if (carver.value().isStartChunk(dice)) carver.value().carve(context, chunk, biomes::getBiome, dice, noise.aquifer(), from, mask);
                }
            }
        }
    }

    // ------------------------------------------------------------ structures, ores and plants

    /** Piece by piece, so that one that can't be built without a server doesn't cost the others. */
    private void build(StructureStart s, SeedLevel level, WorldgenRandom dice, BoundingBox room, ChunkPos at) {
        if (s.getPieces().isEmpty()) return;
        BoundingBox first = s.getPieces().getFirst().getBoundingBox();
        BlockPos middle = new BlockPos(first.getCenter().getX(), first.minY(), first.getCenter().getZ());
        for (StructurePiece piece : s.getPieces()) {
            if (!piece.getBoundingBox().intersects(room)) continue;
            try {
                piece.postProcess(level, structures, world.generator, dice, room, at, middle);
            } catch (RuntimeException needsServer) {
                failed.merge(world.name(s.getStructure()) + ": " + needsServer, 1, Integer::sum);
            }
        }
        s.getStructure().afterPlace(level, structures, world.generator, dice, room, at, new PiecesContainer(s.getPieces()));
    }

    private void fill(int x, int z) {
        Made m = base(x, z);
        if (m.filled) return;
        m.filled = true;
        for (int i = 0; i < 9; i++) {
            Made to = made.get(ChunkPos.asLong(x + i % 3 - 1, z + i / 3 - 1));
            // Seen from there it lies the other way.
            int bit = 1 << 8 - i;
            if (to == null) continue;
            to.twice |= (to.from & bit) != 0;
            to.from |= bit;
        }
        ProtoChunk chunk = m.chunk;
        Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.MOTION_BLOCKING, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Heightmap.Types.OCEAN_FLOOR, Heightmap.Types.WORLD_SURFACE));
        SeedLevel level = new SeedLevel(world, this, chunk);
        ChunkPos at = chunk.getPos();
        SectionPos section = SectionPos.of(at, world.height.getMinSectionY());
        BlockPos corner = section.origin();
        WorldgenRandom dice = new WorldgenRandom(new XoroshiroRandomSource(0));
        long decoration = dice.setDecorationSeed(world.seed, corner.getX(), corner.getZ());
        Set<Holder<Biome>> biomes = new HashSet<>();
        for (int i = 0; i < 9; i++) for (LevelChunkSection s : any(x + i % 3 - 1, z + i / 3 - 1).getSections()) s.getBiomes().getAll(biomes::add);
        biomes.retainAll(world.generator.getBiomeSource().possibleBiomes());
        BoundingBox room = new BoundingBox(at.getMinBlockX(), world.height.getMinY() + 1, at.getMinBlockZ(), at.getMaxBlockX(), world.height.getMaxY(), at.getMaxBlockZ());
        List<StructureStart> here = around(x, z);
        for (int step = 0; step < Math.max(GenerationStep.Decoration.values().length, features.size()); step++) {
            int i = 0;
            for (Structure structure : bySteps.getOrDefault(step, List.of())) {
                dice.setFeatureSeed(decoration, i++, step);
                for (StructureStart s : here) {
                    if (s.getStructure() == structure) build(s, level, dice, room, at);
                }
            }
            if (!whole || step >= features.size()) continue;
            FeatureSorter.StepFeatureData data = features.get(step);
            IntSortedSet which = new IntRBTreeSet();
            for (Holder<Biome> biome : biomes) {
                List<HolderSet<PlacedFeature>> all = world.generator.getBiomeGenerationSettings(biome).features();
                if (step < all.size()) for (Holder<PlacedFeature> f : all.get(step)) which.add(data.indexMapping().applyAsInt(f.value()));
            }
            for (int f : which) {
                // 1.20.1 omitted the medium diamond pass. Later placements use the preceding seed index.
                int index = f;
                if (mediumDiamond >= 0 && step == GenerationStep.Decoration.UNDERGROUND_ORES.ordinal()) {
                    if (f == mediumDiamond) continue;
                    if (f > mediumDiamond) index--;
                }
                dice.setFeatureSeed(decoration, index, step);
                PlacedFeature feature = data.features().get(f);
                try {
                    feature.placeWithBiomeCheck(level, world.generator, dice, corner);
                } catch (RuntimeException needsServer) {
                    failed.merge(world.registries.lookupOrThrow(Registries.PLACED_FEATURE).getKey(feature) + ": " + needsServer, 1, Integer::sum);
                }
            }
        }
    }
}
