package unity.world.mapping;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.BiFunction;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import unity.UnityClient;
import unity.gui.themes.Theme;
import unity.rendering.Canvas;
import unity.world.WorldIntel;
import unity.world.analysis.ChunkReport;
import unity.world.underground.LitSpace;

/**
 * The world map as textures of 16 x 16 chunks, painted from {@link ChunkMap}s a few chunks per frame.
 * One instance per viewer, as each has its own mode and height layer. Client thread only.
 */
public final class MapTiles implements AutoCloseable {
    private static final int TILE = 256, PAINTS_PER_FRAME = 96, UPLOADS_PER_FRAME = 4, MAX_TILES = 64;
    private static int serial;

    private static final class Tile {
        final Identifier id = UnityClient.id("map/" + serial++);
        final DynamicTexture texture = new DynamicTexture(id::toString, TILE, TILE, true);
        final ChunkMap[] painted = new ChunkMap[256];
        final LitSpace[] lit = new LitSpace[256];
        final BitSet[] somebodys = new BitSet[256];
        final int[] layer = new int[256];
        boolean dirty = true;
        long used;

        Tile() {
            UnityClient.mc().getTextureManager().register(id, texture);
        }

        void close() {
            UnityClient.mc().getTextureManager().release(id);
        }
    }

    private final Map<Long, Tile> tiles = new HashMap<>();
    private MapPainter.Mode mode = MapPainter.Mode.SURFACE;
    private int floor, depth = 16, layer, budget, uploads, deep = deep(), shallow = shallow();
    /** Whether caves show the light in them, and which of it is likely somebody's. */
    private boolean lights;
    private BiFunction<Integer, Integer, BitSet> somebodys = (x, z) -> null;
    private long frame;
    private Object realm;

    /** The colours cave floors run between, from the theme that's chosen. Not the ones it's still fading through. */
    public static int deep() {
        return Theme.mix(Theme.palette().accent(), Theme.palette().background(), 0.58f);
    }

    public static int shallow() {
        return Theme.mix(Theme.palette().accent2(), 0xFFFFFFFF, 0.5f);
    }

    /**
     * Which picture to paint. Chunks already painted differently are redone as they're drawn.
     *
     * @param somebodys the cells of a chunk with light that's likely somebody's, for caves to show the light in them. Null to leave light out
     */
    public void show(MapPainter.Mode mode, int floor, int depth, BiFunction<Integer, Integer, BitSet> somebodys) {
        boolean caves = mode == MapPainter.Mode.CAVES;
        lights = caves && somebodys != null;
        this.somebodys = somebodys;
        if (mode == this.mode && (!caves || floor == this.floor && depth == this.depth && deep == deep() && shallow == shallow())) return;
        deep = deep();
        shallow = shallow();
        this.mode = mode;
        this.floor = floor;
        this.depth = depth;
        layer++;
    }

    private void begin() {
        frame++;
        budget = PAINTS_PER_FRAME;
        uploads = UPLOADS_PER_FRAME;
        Object now = UnityClient.get().session.place() + "|" + UnityClient.get().session.dimension();
        if (!now.equals(realm)) {
            close();
            realm = now;
        }
    }

    /** Brings one chunk of a tile up to date if there's budget left this frame. */
    private void paint(Tile tile, int cx, int cz) {
        if (budget <= 0) return;
        WorldIntel world = UnityClient.get().world;
        int slot = (cz & 15) << 4 | cx & 15;
        ChunkMap map = world.map(cx, cz);
        LitSpace lit = lights ? UnityClient.get().underground.light(cx, cz) : null;
        BitSet marks = lit == null ? null : somebodys.apply(cx, cz);
        if (map == null || tile.painted[slot] == map && tile.lit[slot] == lit && tile.somebodys[slot] == marks && tile.layer[slot] == layer) return;
        int[] pixels = MapPainter.paint(map, world.before(cx, cz), world.compared(cx, cz), mode, floor, depth, deep, shallow, lit, marks);
        NativeImage image = tile.texture.getPixels();
        for (int i = 0; i < 256; i++) image.setPixel((cx & 15) * 16 + (i & 15), (cz & 15) * 16 + (i >> 4), pixels[i]);
        tile.painted[slot] = map;
        tile.lit[slot] = lit;
        tile.somebodys[slot] = marks;
        tile.layer[slot] = layer;
        tile.dirty = true;
        budget--;
    }

    private Tile tile(int tx, int tz) {
        Tile tile = tiles.computeIfAbsent(ChunkReport.key(tx, tz), k -> new Tile());
        tile.used = frame;
        return tile;
    }

    /**
     * Draws the map into a box.
     *
     * @param cx   world position in the middle of the box
     * @param zoom canvas units per block
     */
    public void draw(Canvas c, float x, float y, float w, float h, double cx, double cz, double zoom) {
        begin();
        double left = cx - w / 2 / zoom, top = cz - h / 2 / zoom;
        int tx0 = (int) Math.floor(left / TILE), tz0 = (int) Math.floor(top / TILE);
        int tx1 = (int) Math.floor((left + w / zoom) / TILE), tz1 = (int) Math.floor((top + h / zoom) / TILE);
        int c0x = (int) Math.floor(left / 16), c1x = (int) Math.floor((left + w / zoom) / 16), c0z = (int) Math.floor(top / 16), c1z = (int) Math.floor((top + h / zoom) / 16);
        c.clip(x, y, w, h);
        for (int tz = tz0; tz <= tz1; tz++) {
            for (int tx = tx0; tx <= tx1; tx++) {
                Tile tile = tile(tx, tz);
                for (int z = Math.max(c0z, tz * 16); z <= Math.min(c1z, tz * 16 + 15); z++) for (int a = Math.max(c0x, tx * 16); a <= Math.min(c1x, tx * 16 + 15); a++) paint(tile, a, z);
                if (tile.dirty && uploads-- > 0) {
                    tile.texture.upload();
                    tile.dirty = false;
                }
                // Edges on whole pixels, so neighbours meet without a seam.
                float ax = snap(c, x + (tx * TILE - left) * zoom), ay = snap(c, y + (tz * TILE - top) * zoom);
                c.image(tile.id, ax, ay, snap(c, x + ((tx + 1) * TILE - left) * zoom) - ax, snap(c, y + ((tz + 1) * TILE - top) * zoom) - ay, 0, 0, TILE, TILE, TILE, TILE, -1);
            }
        }
        c.unclip();
        trim();
    }

    private static float snap(Canvas c, double v) {
        return Math.round(v / c.pixel()) * c.pixel();
    }

    /** Prepares the area around a point for {@link #pixel}. */
    public void prepare(double cx, double cz, double radius) {
        begin();
        for (int z = (int) Math.floor((cz - radius) / 16); z <= Math.floor((cz + radius) / 16); z++) {
            for (int a = (int) Math.floor((cx - radius) / 16); a <= Math.floor((cx + radius) / 16); a++) paint(tile(a >> 4, z >> 4), a, z);
        }
        trim();
    }

    /** The colour at a block, 0 where nothing is known. Only after {@link #prepare}. */
    public int pixel(int x, int z) {
        Tile tile = tiles.get(ChunkReport.key(x >> 8, z >> 8));
        return tile == null ? 0 : tile.texture.getPixels().getPixel(x & 255, z & 255);
    }

    private void trim() {
        if (tiles.size() <= MAX_TILES) return;
        for (Iterator<Tile> it = tiles.values().iterator(); it.hasNext(); ) {
            Tile tile = it.next();
            if (tile.used < frame - 2) {
                tile.close();
                it.remove();
            }
        }
    }

    @Override
    public void close() {
        tiles.values().forEach(Tile::close);
        tiles.clear();
    }

    public int size() {
        return tiles.size();
    }
}
