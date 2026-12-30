package unity.modules.utility;

import unity.hud.HudPicture;
import unity.modules.Category;
import unity.modules.ModuleInfo;

@ModuleInfo(id = "picture-3", name = "Picture 3", category = Category.UTILITY, icon = "image", since = "1.9", description = "Room for a third picture on the HUD.")
public final class Picture3 extends HudPicture {
    public Picture3() {
        super(0, 0.8404f);
    }
}
