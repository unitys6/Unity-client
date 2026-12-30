package unity.builder;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import unity.mixin.SpriteImageAccessor;

/**
 * How blocks look, as plain numbers: their boxes, and sixteen by sixteen colours for each side. Taken from the resource
 * pack on the game's own thread; after that any thread may draw with it.
 */
final class Skins {
    /**
     * @param boxes six numbers each, from 0 to 1; null for a whole block
     * @param sides for each {@link Direction}, 256 colours, or null for a side without a picture
     */
    record Skin(float[] boxes, int[][] sides, int plain) {}

    private static final Map<BlockState, Skin> KNOWN = new IdentityHashMap<>();
    private static final int MOST_BOXES = 8;

    private Skins() {}

    static Skin of(BlockState state) {
        return KNOWN.computeIfAbsent(state, Skins::read);
    }

    private static Skin read(BlockState state) {
        Minecraft mc = Minecraft.getInstance();
        int[][] sides = new int[6][];
        int plain = 0xFF8090A0;
        try {
            var model = mc.getBlockRenderer().getBlockModel(state);
            List<BlockModelPart> parts = model.collectParts(RandomSource.create(42));
            Map<TextureAtlasSprite, int[]> read = new IdentityHashMap<>();
            for (Direction d : Direction.values()) {
                for (BlockModelPart part : parts) {
                    BakedQuad quad = first(part.getQuads(d), null);
                    if (quad == null) quad = first(part.getQuads(null), d);
                    if (quad == null) continue;
                    int tint = quad.tintIndex() < 0 ? -1 : mc.getBlockColors().getColor(state, null, null, quad.tintIndex());
                    sides[d.get3DDataValue()] = colours(quad.sprite(), tint);
                    break;
                }
            }
            int[] any = colours(model.particleIcon(), -1);
            for (int i = 0; i < 6; i++) if (sides[i] == null) sides[i] = any;
            plain = average(sides[1]);
        } catch (RuntimeException e) {
            // A block of another mod with a model of its own kind: drawn in one colour.
            java.util.Arrays.fill(sides, null);
        }
        List<AABB> boxes = state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs();
        if (boxes.isEmpty() || boxes.size() == 1 && boxes.getFirst().getSize() > 0.999) return new Skin(boxes.isEmpty() && state.getFluidState().isEmpty() ? new float[] {0.3f, 0, 0.3f, 0.7f, 0.6f, 0.7f} : null, sides, plain);
        float[] out = new float[Math.min(MOST_BOXES, boxes.size()) * 6];
        for (int i = 0; i < out.length / 6; i++) {
            AABB b = boxes.get(i);
            double[] n = {b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ};
            for (int k = 0; k < 6; k++) out[i * 6 + k] = (float) Math.clamp(n[k], 0, 1);
        }
        return new Skin(out, sides, plain);
    }

    private static BakedQuad first(List<BakedQuad> quads, Direction facing) {
        for (BakedQuad q : quads) if (facing == null || q.direction() == facing) return q;
        return null;
    }

    private static int[] colours(TextureAtlasSprite sprite, int tint) {
        NativeImage image = ((SpriteImageAccessor) sprite.contents()).unity$image();
        int w = sprite.contents().width(), h = sprite.contents().height();
        int[] out = new int[256];
        for (int v = 0; v < 16; v++) for (int u = 0; u < 16; u++) {
            int c = image.getPixel(u * w / 16, v * h / 16);
            if (tint != -1) c = c & 0xFF000000 | mix(c >> 16, tint >> 16) << 16 | mix(c >> 8, tint >> 8) << 8 | mix(c, tint);
            out[v * 16 + u] = c;
        }
        return out;
    }

    private static int mix(int a, int b) {
        return (a & 0xFF) * (b & 0xFF) / 255;
    }

    private static int average(int[] of) {
        if (of == null) return 0xFF8090A0;
        long r = 0, g = 0, b = 0;
        int n = 0;
        for (int c : of) {
            if (c >>> 24 < 100) continue;
            r += c >> 16 & 0xFF;
            g += c >> 8 & 0xFF;
            b += c & 0xFF;
            n++;
        }
        return n == 0 ? 0xFF8090A0 : (int) (0xFF000000L | r / n << 16 | g / n << 8 | b / n);
    }
}
