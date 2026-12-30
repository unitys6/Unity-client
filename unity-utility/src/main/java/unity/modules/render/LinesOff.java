package unity.modules.render;

import java.util.List;
import java.util.Set;
import unity.UnityClient;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.MultiSetting;

/** While it's on, what points at things isn't drawn. Nothing is switched off for that, so one more press brings it all back as it was. */
@ModuleInfo(id = "lines-off", name = "Lines Off", category = Category.RENDER, icon = "eye-off", since = "2.1", description = "Puts every tracer, arrow and beam away at once, from all modules. Give it a key: press it for a clear view, press it again and they're back.")
public final class LinesOff extends Module {
    public static final String LINES = "Lines", ARROWS = "Arrows", BEAMS = "Beams", BOXES = "Boxes", LABELS = "Labels";

    private final MultiSetting what = add(new MultiSetting("Put away", "Boxes takes everything that shows through blocks, lines and sheets too. Labels are the names of finds; those of players stay.", List.of(LINES, ARROWS, BEAMS, BOXES, LABELS), Set.of(LINES, ARROWS, BEAMS)));

    /** What isn't to be drawn right now. */
    public static Set<String> away() {
        LinesOff it = UnityClient.get().modules.get(LinesOff.class);
        return it == null || !it.isEnabled() ? Set.of() : it.what.get();
    }
}
