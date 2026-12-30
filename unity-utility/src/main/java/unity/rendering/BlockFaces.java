package unity.rendering;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockModelPart;
import net.minecraft.client.renderer.block.model.BlockStateModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** What each side of a block looks like: its picture in the block atlas and the colour it's tinted with. */
public final class BlockFaces {
    /** Corners of each side, counter-clockwise from outside. A corner's bits say whether it's at the far end in x (1), y (2) and z (4). */
    public static final int[][] CORNERS = new int[6][];
    private static final int WHITE = 0xFFFFFFFF;

    static {
        CORNERS[Direction.DOWN.ordinal()] = new int[] {0, 1, 5, 4};
        CORNERS[Direction.UP.ordinal()] = new int[] {2, 6, 7, 3};
        CORNERS[Direction.NORTH.ordinal()] = new int[] {0, 2, 3, 1};
        CORNERS[Direction.SOUTH.ordinal()] = new int[] {4, 5, 7, 6};
        CORNERS[Direction.WEST.ordinal()] = new int[] {0, 4, 6, 2};
        CORNERS[Direction.EAST.ordinal()] = new int[] {1, 3, 7, 5};
    }

    private final TextureAtlasSprite[] sprites = new TextureAtlasSprite[6];
    private final int[] tints = new int[6];

    private BlockFaces() {}

    public static BlockFaces of(BlockState state, ClientLevel level, BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        BlockFaces faces = new BlockFaces();
        BlockStateModel model = mc.getBlockRenderer().getBlockModel(state);
        List<BlockModelPart> parts = model.collectParts(RandomSource.create(state.getSeed(pos)));
        for (Direction side : Direction.values()) {
            BakedQuad quad = first(parts, side);
            int i = side.ordinal();
            faces.sprites[i] = quad == null ? model.particleIcon() : quad.sprite();
            // Pieces without a side of their own take the block's particle, whose tint only grass doesn't share.
            int tint = quad == null ? 0 : quad.tintIndex();
            faces.tints[i] = quad != null && !quad.isTinted() || quad == null && !tinted(parts) ? WHITE : mc.getBlockColors().getColor(state, level, pos, tint) | 0xFF000000;
        }
        return faces;
    }

    private static BakedQuad first(List<BlockModelPart> parts, Direction side) {
        for (BlockModelPart part : parts) {
            if (!part.getQuads(side).isEmpty()) return part.getQuads(side).getFirst();
            for (BakedQuad quad : part.getQuads(null)) if (quad.direction() == side) return quad;
        }
        return null;
    }

    private static boolean tinted(List<BlockModelPart> parts) {
        for (BlockModelPart part : parts) {
            for (BakedQuad quad : part.getQuads(null)) if (quad.isTinted()) return true;
            for (Direction side : Direction.values()) for (BakedQuad quad : part.getQuads(side)) if (quad.isTinted()) return true;
        }
        return false;
    }

    public int tint(Direction side) {
        return tints[side.ordinal()];
    }

    /** Where a corner of a piece lies in the atlas. {@code part} is the piece's place in the block. */
    public float u(Direction side, AABB part, int corner) {
        double x = (corner & 1) == 0 ? part.minX : part.maxX, z = (corner & 4) == 0 ? part.minZ : part.maxZ;
        double across = switch (side) {
            case NORTH -> 1 - x;
            case EAST -> 1 - z;
            case WEST -> z;
            default -> x;
        };
        return sprites[side.ordinal()].getU((float) Math.max(0, Math.min(1, across)));
    }

    public float v(Direction side, AABB part, int corner) {
        double y = (corner & 2) == 0 ? part.minY : part.maxY, z = (corner & 4) == 0 ? part.minZ : part.maxZ;
        double down = switch (side) {
            case UP -> z;
            case DOWN -> 1 - z;
            default -> 1 - y;
        };
        return sprites[side.ordinal()].getV((float) Math.max(0, Math.min(1, down)));
    }

    public static int shade(int color, float by) {
        return color & 0xFF000000 | Math.round((color >> 16 & 0xFF) * by) << 16 | Math.round((color >> 8 & 0xFF) * by) << 8 | Math.round((color & 0xFF) * by);
    }

    /** The two sides that meet in the edge from {@code corner} along the axis of {@code bit}. */
    public static int[] sidesOfEdge(int corner, int bit) {
        int x = (corner & 1) == 0 ? Direction.WEST.ordinal() : Direction.EAST.ordinal();
        int y = (corner & 2) == 0 ? Direction.DOWN.ordinal() : Direction.UP.ordinal();
        int z = (corner & 4) == 0 ? Direction.NORTH.ordinal() : Direction.SOUTH.ordinal();
        return bit == 1 ? new int[] {y, z} : bit == 2 ? new int[] {x, z} : new int[] {x, y};
    }
}
