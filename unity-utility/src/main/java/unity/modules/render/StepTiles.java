package unity.modules.render;

import java.util.ArrayDeque;
import java.util.Iterator;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import unity.events.Events;
import unity.gui.animations.Anim;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.WorldCanvas;
import unity.setting.ColorSetting;
import unity.setting.NumberSetting;

@ModuleInfo(id = "step-tiles", name = "Step Tiles", category = Category.RENDER, icon = "footprints", description = "Lights up the blocks you've just walked over.", since = "1.2")
public final class StepTiles extends Module {
    /** One lit block: where, how high its top is, and since when. */
    private static final class Tile {
        final BlockPos pos;
        final double top;
        final long lit = System.nanoTime();
        /** When you left it; until then it doesn't fade. */
        long left;

        Tile(BlockPos pos, double top) {
            this.pos = pos;
            this.top = top;
        }
    }

    private static final int MAX = 64;
    private final ColorSetting color = add(new ColorSetting("Outline", "Around each tile.", 0xFFF1F5FC));
    private final ColorSetting fill = add(ColorSetting.accent("Fill", "On each tile.", 0x38));
    private final NumberSetting seconds = add(new NumberSetting("Fades after", "How long a tile stays once you've left it.", 1.2, 0.2, 8, 0.1, " s"));
    private final NumberSetting width = add(new NumberSetting("Line width", "In pixels on a 1080p screen.", 2, 1, 6, 0.5, " px"));
    private final ArrayDeque<Tile> tiles = new ArrayDeque<>();

    public StepTiles() {
        on(Events.WorldChange.class, e -> tiles.clear());
        on(Events.Tick.class, e -> step());
        on(Events.WorldRender.class, e -> draw(e.canvas()));
    }

    @Override
    protected void onDisable() {
        tiles.clear();
    }

    private void step() {
        Tile under = mc.player.onGround() ? under() : null;
        long now = System.nanoTime();
        boolean known = false;
        for (Tile t : tiles) {
            boolean here = under != null && t.pos.equals(under.pos);
            if (here) t.left = 0;
            else if (t.left == 0) t.left = now;
            known |= here;
        }
        if (under != null && !known) tiles.addLast(under);
        while (tiles.size() > MAX) tiles.removeFirst();
    }

    /** The block you stand on, which on slabs and carpets is the one your feet are in. */
    private Tile under() {
        Vec3 feet = mc.player.position();
        for (BlockPos pos : new BlockPos[] {BlockPos.containing(feet.x, feet.y + 0.01, feet.z), BlockPos.containing(feet.x, feet.y - 0.2, feet.z)}) {
            VoxelShape shape = mc.level.getBlockState(pos).getCollisionShape(mc.level, pos);
            if (!shape.isEmpty()) return new Tile(pos, pos.getY() + shape.max(net.minecraft.core.Direction.Axis.Y));
        }
        return null;
    }

    private void draw(WorldCanvas c) {
        c.throughWalls(false);
        long now = System.nanoTime();
        for (Iterator<Tile> all = tiles.iterator(); all.hasNext(); ) {
            Tile t = all.next();
            double gone = t.left == 0 ? 0 : (now - t.left) / 1e9 / seconds.get();
            if (gone >= 1) {
                all.remove();
                continue;
            }
            float in = Anim.smooth((now - t.lit) / 1.6e8f), a = in * (1 - Anim.smooth((float) gone));
            // Grows from its middle when stepped on.
            double half = 0.5 * (0.6 + 0.4 * in) - 0.01, x = t.pos.getX() + 0.5, z = t.pos.getZ() + 0.5, y = t.top + 0.008;
            int face = Theme.fade(fill.argb(), a), edge = Theme.fade(color.argb(), a);
            c.quad(x - half, y, z - half, face, x - half, y, z + half, face, x + half, y, z + half, face, x + half, y, z - half, face);
            c.line(x - half, y, z - half, x + half, y, z - half, width.f(), edge);
            c.line(x + half, y, z - half, x + half, y, z + half, width.f(), edge);
            c.line(x + half, y, z + half, x - half, y, z + half, width.f(), edge);
            c.line(x - half, y, z + half, x - half, y, z - half, width.f(), edge);
        }
    }

    /** Blocks lit at the moment. */
    public int count() {
        return tiles.size();
    }
}
