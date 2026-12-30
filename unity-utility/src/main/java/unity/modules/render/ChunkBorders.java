package unity.modules.render;

import net.minecraft.world.phys.Vec3;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.gui.themes.Theme;
import unity.rendering.WorldCanvas;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.NumberSetting;

@ModuleInfo(id = "chunk-borders", name = "Chunk Borders", category = Category.RENDER, icon = "grid-3x3", description = "Shows the edges of the chunk you're in and of those around it.")
public final class ChunkBorders extends Module {
    private final ColorSetting color = add(ColorSetting.accent("Colour", "Of the current chunk.", 0xE0));
    private final NumberSetting radius = add(new NumberSetting("Neighbours", "How many chunks around yours are outlined too.", 1, 0, 4, 1, ""));
    private final NumberSetting height = add(new NumberSetting("Height", "How far above and below you the walls reach.", 24, 4, 128, 4, " m"));
    private final BoolSetting grid = add(new BoolSetting("Grid", "Lines every four blocks on the current chunk's walls.", true));
    private final BoolSetting walls = add(new BoolSetting("Through walls", "Also shows borders behind blocks.", false));

    public ChunkBorders() {
        on(Events.WorldRender.class, e -> {
            WorldCanvas c = e.canvas();
            c.throughWalls(walls.get());
            Vec3 at = mc.player.getPosition(e.partialTick());
            int cx = mc.player.chunkPosition().x * 16, cz = mc.player.chunkPosition().z * 16, r = radius.i();
            double y0 = at.y - height.get(), y1 = at.y + height.get();
            int main = color.argb(), faint = Theme.fade(main, 0.35f);
            for (int i = -r; i <= r + 1; i++) {
                for (int k = -r; k <= r + 1; k++) {
                    boolean own = (i == 0 || i == 1) && (k == 0 || k == 1);
                    post(c, cx + i * 16, cz + k * 16, y0, at.y, y1, own ? main : faint, own ? 2.5f : 1.5f);
                }
            }
            if (!grid.get()) return;
            for (int step = 4; step < 16; step += 4) {
                post(c, cx + step, cz, y0, at.y, y1, faint, 1);
                post(c, cx + step, cz + 16, y0, at.y, y1, faint, 1);
                post(c, cx, cz + step, y0, at.y, y1, faint, 1);
                post(c, cx + 16, cz + step, y0, at.y, y1, faint, 1);
            }
            for (int y = (int) Math.ceil(y0 / 4) * 4; y <= y1; y += 4) {
                // Section borders, every 16 blocks, stand out.
                boolean section = Math.floorMod(y, 16) == 0;
                int line = Theme.fade(section ? main : faint, 1 - 0.85f * (float) (Math.abs(y - at.y) / height.get()));
                float w = section ? 2 : 1;
                c.line(cx, y, cz, cx + 16, y, cz, w, line);
                c.line(cx, y, cz + 16, cx + 16, y, cz + 16, w, line);
                c.line(cx, y, cz, cx, y, cz + 16, w, line);
                c.line(cx + 16, y, cz, cx + 16, y, cz + 16, w, line);
            }
        });
    }

    /** An upright line fading out towards both ends. */
    private static void post(WorldCanvas c, double x, double z, double y0, double mid, double y1, int color, float width) {
        c.line(x, mid, z, x, y0, z, width, color, Theme.fade(color, 0));
        c.line(x, mid, z, x, y1, z, width, color, Theme.fade(color, 0));
    }
}
