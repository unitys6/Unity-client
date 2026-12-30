package unity.modules.render;

import java.util.List;
import java.util.Set;
import net.minecraft.world.level.material.FogType;
import unity.UnityClient;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.MultiSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;

@ModuleInfo(id = "clear-view", name = "Clear View", category = Category.RENDER, icon = "eye", description = "Takes away what Minecraft lays over your view: fire, water, pumpkins, frost and more.", since = "1.2")
public final class ClearView extends Module {
    public static final String BLOCKS = "Inside of blocks", WATER = "Water film", PUMPKIN = "Carved pumpkin", FROST = "Frost", VIGNETTE = "Vignette",
        PORTAL = "Portal and nausea", TOTEM = "Totem animation", TILT = "Damage tilt", EXPLOSION = "Explosion particles";
    private static final String IN_WATER = "Water", IN_LAVA = "Lava", IN_SNOW = "Powder snow", BLIND = "Blindness";

    private final MultiSetting hide = add(new MultiSetting("Hide", "What isn't drawn any more.", List.of(BLOCKS, WATER, PUMPKIN, FROST, VIGNETTE, PORTAL, TOTEM, TILT, EXPLOSION), Set.of(BLOCKS, WATER, PUMPKIN, FROST)));
    private final NumberSetting fire = add(new NumberSetting("Fire height", "How far up the flames reach when you burn. 0 for none.", 40, 0, 100, 5, "%"));
    private final MultiSetting through = add(new MultiSetting("See through", "Where the fog moves further away.", List.of(IN_WATER, IN_LAVA, IN_SNOW, BLIND), Set.of(IN_WATER, IN_LAVA)));
    private final NumberSetting sight = add(Setting.when(() -> !through.get().isEmpty(), new NumberSetting("Sight", "How far you see in there.", 64, 8, 256, 8, " m")));

    /** Null while it's off or the client is still starting. */
    private static ClearView active() {
        if (!UnityClient.ready()) return null;
        ClearView view = UnityClient.get().modules.get(ClearView.class);
        return view.isEnabled() ? view : null;
    }

    /** Whether one of the overlays above is hidden. */
    public static boolean hides(String what) {
        ClearView view = active();
        return view != null && view.hide.has(what);
    }

    /** Height of the flames, 1 for Minecraft's. */
    public static float fire() {
        ClearView view = active();
        return view == null ? 1 : view.fire.f() / 100;
    }

    /** How far to see in one kind of fog, or 0 for as far as usual. */
    public float sight(FogType type) {
        if (!isEnabled()) return 0;
        String name = switch (type) {
            case WATER -> IN_WATER;
            case LAVA -> IN_LAVA;
            case POWDER_SNOW -> IN_SNOW;
            default -> BLIND;
        };
        return through.has(name) ? sight.f() : 0;
    }
}
