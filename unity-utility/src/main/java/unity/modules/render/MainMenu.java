package unity.modules.render;

import unity.gui.menu.MenuScene;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.BoolSetting;
import unity.rendering.pictures.OwnPictures;
import unity.setting.ChoiceSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;

@ModuleInfo(id = "main-menu", name = "Main Menu", category = Category.RENDER, icon = "sparkles", since = "1.9", enabled = true, description = "A sky at midnight behind Minecraft's title screen, with stars that move, and your own character beside the buttons. In the colours of your theme.")
public final class MainMenu extends Module {
    public static final String SKY = "Night sky";

    private final ChoiceSetting back = add(new ChoiceSetting("Background", "The night sky, or a picture or GIF of yours from the folder of the Picture module.", SKY, () -> OwnPictures.orNone(SKY)));
    private final NumberSetting stars = add(sky(new NumberSetting("Stars", "How many there are.", 70, 10, 100, 5, "%")));
    private final NumberSetting speed = add(new NumberSetting("Movement", "How fast it moves. 0 stands still.", 1, 0, 4, 0.25, "x"));
    private final BoolSetting moon = add(sky(new BoolSetting("Moon", "Up on the left.", true)));
    private final BoolSetting shooting = add(sky(new BoolSetting("Shooting stars", "One every few seconds.", true)));
    private final BoolSetting hills = add(sky(new BoolSetting("Hills", "Made of blocks, along the bottom.", true)));
    private final BoolSetting character = add(new BoolSetting("Your character", "Stands beside the buttons, looks at the mouse and waves.", true));

    private <S extends Setting<?>> S sky(S setting) {
        return Setting.when(() -> back.get().equals(SKY), setting);
    }

    public MenuScene.Options scene() {
        return new MenuScene.Options(back.get().equals(SKY) ? null : back.get(), stars.f() / 100, speed.f(), moon.get(), shooting.get(), hills.get(), character.get());
    }
}
