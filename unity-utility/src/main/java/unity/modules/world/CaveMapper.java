package unity.modules.world;

import java.util.BitSet;
import java.util.function.BiFunction;
import unity.world.mapping.MapPainter;
import unity.UnityClient;
import unity.events.Events;
import unity.gui.clickgui.UnityScreen;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.*;
import unity.rendering.fonts.Face;
import unity.setting.*;
import unity.utils.*;
import unity.world.WorldIntel;
import unity.world.analysis.*;

@ModuleInfo(id = "cave-mapper", name = "CaveMapper", category = Category.WORLD, icon = "map", description = "Maps the surface and the caves of every chunk you've loaded, layer by layer, and remembers them.")
public final class CaveMapper extends Module {
    /** What the chunks on the map are coloured by. */
    public enum Shade { NONE, SEEN, VISITS }

    public final ModeSetting<MapPainter.Mode> mode = add(new ModeSetting<>("Show", "The surface from above, a slice of the caves, the height of the ground, or what changed since your last visit.", MapPainter.Mode.CAVES));
    public final BoolSetting follow = add(new BoolSetting("Follow my height", "The cave layer moves with you.", true));
    public final NumberSetting layer = add(Setting.when(() -> !follow.get(), new NumberSetting("Layer height", "Bottom of the cave layer.", 0, -64, 304, 4, "")));
    public final NumberSetting depth = add(new NumberSetting("Layer depth", "How many blocks tall the layer is.", 24, 4, 96, 4, ""));
    public final ModeSetting<Shade> shade = add(new ModeSetting<>("Colour chunks by", "Nothing, when you last saw them, or how often you've been near.", Shade.NONE));
    public final BoolSetting grid = add(new BoolSetting("Chunk grid", "Chunk edges on the map.", true));
    public final BoolSetting remembered = add(new BoolSetting("Earlier visits", "Also shows chunks remembered from before, dimmed.", true));

    public CaveMapper() {
        add(new ActionSetting("Map", "Drag to move, scroll to zoom.", "Open", () -> UnityScreen.open("map")));
    }

    /** Which light in a chunk is likely somebody's, if Light Debug wants the light in the caves drawn too; or null. */
    public BiFunction<Integer, Integer, BitSet> lights() {
        LightDebug module = UnityClient.get().modules.get(LightDebug.class);
        return module.mapped() ? module::somebodys : null;
    }

    public int floor() {
        if (!follow.get() || mc.player == null) return layer.i();
        return Math.floorDiv(mc.player.getBlockY() - depth.i() / 2, 4) * 4;
    }
}
