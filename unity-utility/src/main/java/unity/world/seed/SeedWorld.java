package unity.world.seed;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagLoader;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.LevelStorageSource;

/**
 * One dimension as Minecraft's own generator makes it from a seed, worked out on this computer: no server is asked.
 * Right for worlds with the normal settings of this version. For one thread at a time, and not the game's.
 */
public final class SeedWorld {
    /** What comes with the game: biomes, noise, structures and what they're built of. */
    private record Data(RegistryAccess.Frozen registries, StructureTemplateManager templates) {}

    private static Data data;

    public final long seed;
    public final ResourceKey<Level> dimension;
    final RegistryAccess registries;
    final StructureTemplateManager templates;
    final NoiseBasedChunkGenerator generator;
    final RandomState random;
    final ChunkGeneratorStructureState state;
    final DimensionType type;
    final LevelHeightAccessor height;
    private final Map<Long, List<StructureStart>> starts = new ConcurrentHashMap<>();

    /** @param dimension {@code overworld}, {@code the_nether} or {@code the_end} */
    public SeedWorld(long seed, String dimension) {
        Data d = data();
        this.seed = seed;
        this.dimension = ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace(dimension));
        registries = d.registries;
        templates = d.templates;
        LevelStem stem = registries.lookupOrThrow(Registries.WORLD_PRESET).getValueOrThrow(WorldPresets.NORMAL).createWorldDimensions().dimensions().get(ResourceKey.create(Registries.LEVEL_STEM, Identifier.withDefaultNamespace(dimension)));
        type = stem.type().value();
        height = LevelHeightAccessor.create(type.minY(), type.height());
        generator = (NoiseBasedChunkGenerator) stem.generator();
        random = RandomState.create(generator.generatorSettings().value(), registries.lookupOrThrow(Registries.NOISE), seed);
        state = generator.createState(registries.lookupOrThrow(Registries.STRUCTURE_SET), random, seed);
    }

    /** Loaded once and kept: it takes about a second. */
    private static synchronized Data data() {
        if (data != null) return data;
        ResourceManager resources = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(ServerPacksSource.createVanillaPackSource()));
        LayeredRegistryAccess<RegistryLayer> layers = RegistryLayer.createRegistryAccess();
        // The tags of blocks are only read here, never set: the game goes by those of the server.
        List<HolderLookup.RegistryLookup<?>> fixed = TagLoader.buildUpdatedLookups(layers.getAccessForLoading(RegistryLayer.WORLDGEN), TagLoader.loadTagsForExistingRegistries(resources, layers.getLayer(RegistryLayer.STATIC)));
        RegistryAccess.Frozen made = RegistryDataLoader.load(resources, fixed, RegistryDataLoader.WORLDGEN_REGISTRIES);
        RegistryAccess.Frozen all = new RegistryAccess.ImmutableRegistryAccess(Stream.concat(layers.getLayer(RegistryLayer.STATIC).registries(), made.registries())).freeze();
        return data = new Data(all, templates(resources));
    }

    /** It wants a world's folder, for structures somebody saved in it. This one has none. */
    private static StructureTemplateManager templates(ResourceManager resources) {
        try {
            Path folder = Files.createTempDirectory("unity-seed");
            try (LevelStorageSource.LevelStorageAccess none = LevelStorageSource.createDefault(folder).createAccess("none")) {
                return new StructureTemplateManager(resources, none, DataFixers.getDataFixer(), BuiltInRegistries.BLOCK);
            } finally {
                try (Stream<Path> files = Files.walk(folder)) {
                    for (Path p : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
                }
            }
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    // ------------------------------------------------------------ structures

    /** The structures that begin in a chunk, with every piece they consist of. */
    public List<StructureStart> starts(int x, int z) {
        return starts.computeIfAbsent(ChunkPos.asLong(x, z), k -> make(x, z));
    }

    private List<StructureStart> make(int x, int z) {
        List<StructureStart> out = new ArrayList<>(0);
        for (Holder<StructureSet> set : state.possibleStructureSets()) {
            StructureStart s = make(set.value(), x, z);
            if (s != null) out.add(s);
        }
        return out.isEmpty() ? List.of() : out;
    }

    /** What a set of structures puts into a chunk, or null. */
    StructureStart make(StructureSet set, int x, int z) {
        if (!set.placement().isStructureChunk(state, x, z)) return null;
        List<StructureSet.StructureSelectionEntry> left = new ArrayList<>(set.structures());
        WorldgenRandom pick = new WorldgenRandom(new LegacyRandomSource(0));
        pick.setLargeFeatureSeed(seed, x, z);
        int all = left.stream().mapToInt(StructureSet.StructureSelectionEntry::weight).sum();
        while (!left.isEmpty()) {
            // With one kind there's nothing to draw.
            int at = 0;
            if (set.structures().size() > 1) for (int n = pick.nextInt(all); (n -= left.get(at).weight()) >= 0; ) at++;
            StructureSet.StructureSelectionEntry entry = left.remove(at);
            StructureStart s = make(entry.structure(), x, z);
            if (s != null) return s;
            all -= entry.weight();
        }
        return null;
    }

    private StructureStart make(Holder<Structure> structure, int x, int z) {
        HolderSet<Biome> biomes = structure.value().biomes();
        StructureStart s = structure.value().generate(structure, dimension, registries, generator, generator.getBiomeSource(), random, templates, seed, new ChunkPos(x, z), 0, height, biomes::contains);
        return s.isValid() ? s : null;
    }

    public String name(Structure structure) {
        Identifier id = registries.lookupOrThrow(Registries.STRUCTURE).getKey(structure);
        return id == null ? "" : id.getPath();
    }

    /** Forgets what's further from a chunk than this. */
    void forget(int x, int z, int reach) {
        starts.keySet().removeIf(k -> Math.abs(ChunkPos.getX(k) - x) > reach || Math.abs(ChunkPos.getZ(k) - z) > reach);
    }
}
