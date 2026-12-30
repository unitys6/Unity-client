package unity.modules.utility;

import unity.hud.HudPicture;
import unity.modules.Category;
import unity.modules.ModuleInfo;

@ModuleInfo(id = "picture", name = "Picture", category = Category.UTILITY, icon = "image", since = "1.9", description = "A picture of yours on the HUD, moving ones too. Drop a PNG, JPG or GIF file onto Unity's window and it's there.")
public final class Picture1 extends HudPicture {
    public Picture1() {
        super(0.9954f, 0.4958f);
    }
}
