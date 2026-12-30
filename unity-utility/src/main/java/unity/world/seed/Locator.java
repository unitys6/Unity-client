package unity.world.seed;

import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.structures.StrongholdPieces;

/**
 * Finds the structures nearest to a place by building them from the seed, the way a server would: whether the biome
 * takes them, how high they stand and which rooms they have. For {@code Workers.land}.
 */
public final class Locator {
    /** Whatever one may want to go to. The sets are Minecraft's: one of them can hold several kinds. */
    public enum Kind {
        END_SHIP("End ships", "End ship", "the_end", "end_cities", "end_city"),
        END_CITY("End cities", "End city", "the_end", "end_cities", "end_city"),
        STRONGHOLD("Strongholds", "Stronghold", "overworld", "strongholds", "stronghold"),
        BASTION("Bastions", "Bastion", "the_nether", "nether_complexes", "bastion"),
        FORTRESS("Nether fortresses", "Nether fortress", "the_nether", "nether_complexes", "fortress"),
        TRIAL_CHAMBERS("Trial chambers", "Trial chamber", "overworld", "trial_chambers", "trial"),
        ANCIENT_CITY("Ancient cities", "Ancient city", "overworld", "ancient_cities", "ancient"),
        MANSION("Mansions", "Mansion", "overworld", "woodland_mansions", "mansion"),
        MONUMENT("Ocean monuments", "Ocean monument", "overworld", "ocean_monuments", "monument"),
        VILLAGE("Villages", "Village", "overworld", "villages", "village"),
        OUTPOST("Pillager outposts", "Pillager outpost", "overworld", "pillager_outposts", "outpost"),
        TREASURE("Buried treasure", "Buried treasure", "overworld", "buried_treasures", "treasure"),
        PORTAL("Ruined portals", "Ruined portal", null, "ruined_portals", "portal"),
        SHIPWRECK("Shipwrecks", "Shipwreck", "overworld", "shipwrecks", "shipwreck"),
        DESERT("Desert pyramids", "Desert pyramid", "overworld", "desert_pyramids", "pyramid"),
        JUNGLE("Jungle temples", "Jungle temple", "overworld", "jungle_temples", "jungle"),
        HUT("Swamp huts", "Swamp hut", "overworld", "swamp_huts", "hut"),
        IGLOO("Igloos", "Igloo", "overworld", "igloos", "igloo"),
        TRAILS("Trail ruins", "Trail ruins", "overworld", "trail_ruins", "trail");

        public final String label, one;
        /** Null for those that are in more than one. */
        public final String dimension;
        private final String set, part;

        Kind(String label, String one, String dimension, String set, String part) {
            this.label = label;
            this.one = one;
            this.dimension = dimension;
            this.set = set;
            this.part = part;
        }

        /** Kinds of the same set share their places. */
        public String set() {
            return set;
        }

        public boolean in(String where) {
            return dimension == null ? !where.equals("the_end") : dimension.equals(where);
        }
    }

    /**
     * @param x    the part of it that's worth going to: the portal room, the ship, the middle
     * @param y    meaningless unless {@code sure}
     * @param type which of its kind, such as "treasure room", or ""
     * @param sure whether it's known to be there. Otherwise it's only where one could be
     * @param box  all of it
     */
    public record Place(Kind kind, int x, int y, int z, String type, boolean sure, int[] box) {
        public String title() {
            return type.isEmpty() ? kind.one : kind.one + ", " + type;
        }
    }

    /** Treasures can lie anywhere on a beach, so there's a place to look at in every chunk. */
    private static final int NEAR = 80;
    private final SeedWorld world;
    private final String dimension;
    private final boolean whole;
    private final Map<String, Optional<Place>> looked = new HashMap<>();

    /** @param whole whether every digit of the seed is known. Without the first few the Overworld's biomes aren't, and with them what stands there */
    public Locator(SeedWorld world, boolean whole) {
        this.world = world;
        dimension = world.dimension.identifier().getPath();
        this.whole = whole || !dimension.equals("overworld");
    }

    /**
     * The nearest of one kind, the nearest first.
     *
     * @param most  how many
     * @param reach how far to look, in blocks
     * @param quit  asked now and then whether to stop
     */
    public List<Place> near(Kind kind, int x, int z, int most, double reach, BooleanSupplier quit) {
        List<Place> out = new ArrayList<>();
        Optional<Holder.Reference<StructureSet>> set = world.registries.lookupOrThrow(Registries.STRUCTURE_SET).get(ResourceKey.create(Registries.STRUCTURE_SET, Identifier.withDefaultNamespace(kind.set)));
        if (!kind.in(dimension) || set.isEmpty()) return out;
        StructureSet s = set.get().value();
        Comparator<Place> nearest = Comparator.comparingDouble(p -> Math.hypot(p.x - x, p.z - z));
        if (s.placement() instanceof ConcentricRingsStructurePlacement rings) {
            List<ChunkPos> all = world.state.getRingPositionsFor(rings);
            if (all == null) return out;
            for (ChunkPos c : all.stream().sorted(Comparator.comparingDouble(c -> away(c, x, z))).limit(most + 2L).toList()) {
                if (quit.getAsBoolean()) return out;
                look(kind, s, c).filter(p -> Math.hypot(p.x - x, p.z - z) <= reach).ifPresent(out::add);
            }
            out.sort(nearest);
            return out.size() > most ? out.subList(0, most) : out;
        }
        if (!(s.placement() instanceof RandomSpreadStructurePlacement spread)) return out;
        int step = spread.spacing(), rx = Math.floorDiv(x >> 4, step), rz = Math.floorDiv(z >> 4, step), rings = Math.min(kind == Kind.TREASURE ? NEAR : 400, (int) (reach / 16 / step) + 1);
        for (int r = 0; r <= rings; r++) {
            // Nothing in this ring is nearer than its inner edge, wherever in the middle square you are.
            if (out.size() >= most && Math.hypot(out.get(most - 1).x - x, out.get(most - 1).z - z) < (r - 1.0) * step * 16) break;
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz += Math.abs(dx) == r || r == 0 ? 1 : 2 * r) {
                if (quit.getAsBoolean()) return out;
                look(kind, s, spread.getPotentialStructureChunk(world.seed, (rx + dx) * step, (rz + dz) * step)).filter(p -> Math.hypot(p.x - x, p.z - z) <= reach).ifPresent(out::add);
            }
            out.sort(nearest);
        }
        return out.size() > most ? List.copyOf(out.subList(0, most)) : out;
    }

    private static double away(ChunkPos c, int x, int z) {
        return Math.hypot(c.getMiddleBlockX() - x, c.getMiddleBlockZ() - z);
    }

    private Optional<Place> look(Kind kind, StructureSet set, ChunkPos at) {
        return looked.computeIfAbsent(kind + "/" + at.x + "/" + at.z, k -> Optional.ofNullable(there(kind, set, at)));
    }

    private Place there(Kind kind, StructureSet set, ChunkPos at) {
        if (!whole) {
            // Which of several kinds it would be is known without the biome, whether it's there isn't.
            boolean rings = set.placement() instanceof ConcentricRingsStructurePlacement;
            if (!rings && !set.placement().isStructureChunk(world.state, at.x, at.z)) return null;
            int x = at.getMiddleBlockX(), z = at.getMiddleBlockZ();
            return new Place(kind, x, 64, z, "", false, new int[] {x - 8, 0, z - 8, x + 7, 128, z + 7});
        }
        StructureStart s = world.make(set, at.x, at.z);
        if (s == null || !world.name(s.getStructure()).contains(kind.part)) return null;
        BoundingBox all = s.getBoundingBox(), goal = all;
        String type = "";
        List<StructurePiece> pieces = s.getPieces();
        String first = name(pieces.getFirst());
        switch (kind) {
            case END_SHIP, END_CITY -> {
                StructurePiece ship = pieces.stream().filter(p -> name(p).equals("ship")).findFirst().orElse(null);
                if (kind == Kind.END_SHIP && ship == null) return null;
                if (kind == Kind.END_CITY && ship != null) type = "with a ship";
                if (kind == Kind.END_SHIP) goal = ship.getBoundingBox();
            }
            case STRONGHOLD -> {
                for (StructurePiece p : pieces) if (p instanceof StrongholdPieces.PortalRoom) {
                    goal = p.getBoundingBox();
                    type = "portal room";
                }
            }
            case BASTION -> {
                type = first.contains("treasure") ? "treasure room" : first.contains("hoglin") ? "hoglin stables" : first.contains("bridge") ? "bridge" : first.contains("units") ? "housing" : "";
                if (!type.isEmpty()) goal = pieces.getFirst().getBoundingBox();
            }
            case VILLAGE -> {
                type = world.name(s.getStructure()).replace("village_", "");
                if (pieces.stream().anyMatch(p -> name(p).contains("zombie"))) type = "abandoned, " + type;
                goal = pieces.getFirst().getBoundingBox();
            }
            case ANCIENT_CITY, OUTPOST -> goal = pieces.getFirst().getBoundingBox();
            case PORTAL -> {
                if (first.contains("giant")) type = "giant";
            }
            case SHIPWRECK -> {
                if (first.contains("with_mast")) type = "with a mast";
            }
            default -> {}
        }
        // Laid out in the air, and let down to the ground once that's there.
        if (kind == Kind.SHIPWRECK) goal = all = sunk(all, world.name(s.getStructure()).contains("beached"));
        BlockPos c = goal.getCenter();
        return new Place(kind, c.getX(), Mth.clamp(goal.minY() + 1, all.minY(), all.maxY()), c.getZ(), type, true, new int[] {all.minX(), all.minY(), all.minZ(), all.maxX(), all.maxY(), all.maxZ()});
    }

    /** About where a wreck ends up: on the sea's floor, or half in the beach. */
    private BoundingBox sunk(BoundingBox box, boolean beached) {
        int sum = 0, low = Integer.MAX_VALUE, n = 0;
        for (int i = 0; i <= 2; i++) for (int k = 0; k <= 2; k++) {
            int y = world.generator.getBaseHeight(box.minX() + (box.getXSpan() - 1) * i / 2, box.minZ() + (box.getZSpan() - 1) * k / 2, beached ? Heightmap.Types.WORLD_SURFACE_WG : Heightmap.Types.OCEAN_FLOOR_WG, world.height, world.random);
            sum += y;
            low = Math.min(low, y);
            n++;
        }
        return box.moved(0, (beached ? low - box.getYSpan() / 2 - 1 : sum / n) - box.minY(), 0);
    }

    /** What a piece is made from, as far as it says. */
    private static String name(StructurePiece piece) {
        if (piece instanceof PoolElementStructurePiece pool) return pool.getElement().toString();
        return piece instanceof TemplateStructurePiece t ? template(t) : "";
    }

    private static String template(TemplateStructurePiece piece) {
        return ((unity.mixin.TemplatePieceAccessor) piece).unity$name();
    }
}
