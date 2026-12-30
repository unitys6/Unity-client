package unity.modules.utility;

import unity.hud.HudPicture;
import unity.modules.Category;
import unity.modules.ModuleInfo;

@ModuleInfo(id = "picture-2", name = "Picture 2", category = Category.UTILITY, icon = "image", since = "1.9", description = "Room for a second picture on the HUD.")
public final class Picture2 extends HudPicture {
    public Picture2() {
        super(0.8074f, 0.6597f);
    }
}
